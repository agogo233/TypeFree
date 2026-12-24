package com.typefree.ime.ime

import android.content.Context
import android.graphics.Paint
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import kotlin.math.abs
import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.DirectCommandType
import com.typefree.core.ime.enhancer.CodetableCodeDeriver
import com.typefree.core.ime.enhancer.PhraseSuggestion
import com.typefree.core.ime.enhancer.UserEnglishLexiconStore
import com.typefree.core.ime.enhancer.SafeMathEvaluator
import com.typefree.core.ime.enhancer.Utf8Safety
import com.typefree.ime.data.AppRepository
import com.typefree.ime.data.AppSettings
import com.typefree.ime.data.DefaultPresets
import com.typefree.ime.data.HistoryRetention
import com.typefree.ime.data.InputScheme
import com.typefree.ime.data.SnippetEntry
import com.typefree.ime.data.SnippetMatcher
import com.typefree.ime.data.stats.SchemeStatsKeys
import com.typefree.ime.data.stats.TokenFeatureKeys
import com.typefree.ime.i18n.AppStrings
import com.typefree.ime.ime.engine.CodetableEnhancedInputEngine
import com.typefree.ime.ime.engine.EngineResult
import com.typefree.ime.ime.engine.FlypyInputEngine
import com.typefree.ime.ime.engine.InputEngine
import com.typefree.ime.ime.engine.KeyInput
import com.typefree.ime.ime.engine.RimeInputEngine
import com.typefree.ime.ime.expression.EmojiSuggestionEngine
import com.typefree.ime.ime.expression.ExpressionCatalog
import com.typefree.ime.ime.flypy.FlypyDictionary
import com.typefree.ime.ime.predict.AiSentenceCompleter
import com.typefree.ime.ime.predict.EnglishWordSuggester
import com.typefree.core.ime.predict.PassiveCalculatorHelper
import com.typefree.ime.ime.predict.PredictionCoordinator
import com.typefree.ime.ime.predict.PredictionStore
import com.typefree.ime.ime.predict.StaticPredictor
import com.typefree.ime.network.AiPipelineEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.lang.ref.WeakReference

interface ImeHostCallbacks {
    val scope: CoroutineScope
    val repository: AppRepository
    val aiEngine: AiPipelineEngine
    val stateFlow: MutableStateFlow<ImeUiState>

    fun currentInputConnection(): InputConnection?
    fun performKeyFeedback(strong: Boolean = false)
    fun performHaptic(strong: Boolean = false)
    fun performTieredHaptic(tier: HapticTier) {
        performHaptic(strong = tier == HapticTier.MIC_STRONG || tier == HapticTier.GESTURE_CONFIRM)
    }
    fun showQuickActionToast(message: String)

    fun commitDirectText(
        text: String,
        recordUndo: Boolean,
        markManualEdit: Boolean = false,
        playFeedback: Boolean = true
    )

    fun commitTextWithCursorOffset(
        text: String,
        cursorLeftOffset: Int,
        recordUndo: Boolean,
        markManualEdit: Boolean = false,
        playFeedback: Boolean = true
    ) {
        commitDirectText(text, recordUndo, markManualEdit, playFeedback)
    }

    fun commitToAiInlineBufferIfActive(
        text: String,
        cursorLeftOffset: Int = 0,
        playFeedback: Boolean = true
    ): Boolean {
        val curr = stateFlow.value
        if (!curr.isAiInlineInputActive) return false
        if (playFeedback) {
            performKeyFeedback(strong = false)
        }
        stateFlow.update { st ->
            val (nextBuf, nextCur) = AiInlineInputEditor.insertText(
                buffer = st.aiInlineInputBuffer,
                cursor = st.aiInlineInputCursor,
                text = text,
                cursorLeftOffset = cursorLeftOffset
            )
            st.copy(
                aiInlineInputBuffer = nextBuf,
                aiInlineInputCursor = nextCur
            )
        }
        return true
    }

    fun executeDirectCommand(commandType: DirectCommandType) {}
    fun executeCommitAction(action: CommitAction) {}

    fun pushUndoSnapshot(snapshot: UndoSnapshot?)
    fun peekTopUndoSnapshot(): UndoSnapshot?
    fun replaceTopUndoInsertedLength(prevInsertedLength: Int, newInsertedLength: Int) {}
    fun recordManualEditTouch()
    fun tryAutoLearnFromRecentEdit()
    fun onDictationCommittedForAutoLearn(fullBufferAfterCommit: String)
    fun clearAutoLearnBaseline()
    fun currentEditorFieldId(): Int = 0

    fun readSelectedTextSafely(): String
    fun readSurroundingBeforeCursor(maxChars: Int): String
    fun readFullEditorTextSafely(): String
    fun readSystemClipboardText(): String
    fun syncSystemClipboardIfNeeded(allowFreshBanner: Boolean)
    fun copyTextToClipboard(text: String) {}
    fun openHelpMeWriteFromCommand() {}

    fun archiveWavForHistory(wavFile: File, retention: HistoryRetention): File
    fun getLastRecordingWavFile(): File
    fun hasRetryWavFile(): Boolean
}

/**
 * Controller encapsulating QWERTY, Xiaohe Yinxing ([FlypyInputEngine]), Rime ([InputEngine]),
 * L1/L2/L3 prediction strip ([PredictionCoordinator]), punctuation shortcuts, and editor actions.
 */
class TypingController(
    private val host: ImeHostCallbacks,
    val flypyInputEngine: FlypyInputEngine = FlypyInputEngine(),
    val predictionStore: PredictionStore = PredictionStore.fromContextOrInMemory { host as? Context },
    val staticPredictor: StaticPredictor = StaticPredictor(),
    aiSentenceCompleter: AiSentenceCompleter? = null,
    predictionIdleDismissMs: Long = PredictionCoordinator.IDLE_DISMISS_MS,
    private val settingsOverride: (() -> AppSettings)? = null,
    private val clock: () -> Long = { System.currentTimeMillis() },
    val emojiSuggestionEngine: EmojiSuggestionEngine = EmojiSuggestionEngine(),
    private val emojiGlyphSupportOverride: ((String) -> Boolean)? = null
) {
    var isIncognitoMode: Boolean = false
        private set

    var rimeInputEngine: InputEngine? = null
        set(value) {
            field = value
            value?.setIncognitoMode(isIncognitoMode)
            (value as? RimeInputEngine)?.clipboardReader = {
                host.readSystemClipboardText()
            }
        }

    init {
        flypyInputEngine.delegate.clipboardReader = { host.readSystemClipboardText() }
        flypyInputEngine.delegate.incognitoProvider = { isIncognitoMode }
    }

    var codetableEnhancedEngine: CodetableEnhancedInputEngine? = null
        set(value) {
            field = value
            value?.isActiveEnginePredicate = { activeEngine === value }
            if (value != null && activeEngine === value) {
                value.setIncognitoMode(isIncognitoMode)
                value.setFixedCandidateOrder(safeSettings().fixedCandidateOrder)
            }
            value?.updateSnippets(safeSettings().snippets)
        }

    var enhancedSchemePredicate: (InputScheme) -> Boolean = { scheme ->
        (scheme == InputScheme.FLYPY_TABLE && codetableEnhancedEngine?.activeProfile?.schemaId == "flypy") ||
            scheme == InputScheme.RIME_CUSTOM
    }

    var isRimeReady: Boolean = false

    val englishWordSuggester: EnglishWordSuggester = EnglishWordSuggester()
    var userEnglishLexiconStore: UserEnglishLexiconStore? = null
        set(value) {
            field = value
            englishWordSuggester.setUserEnglishLexiconStore(value)
        }
    var personalEnglishAutoLearnEnabled: Boolean = false
    val englishSmartTyper: EnglishSmartTyper = EnglishSmartTyper()
    var reverseLookupMapProvider: () -> Map<String, List<String>> = { emptyMap() }
    var onSaveUserPhrase: ((word: String, code: String) -> Unit)? = null
    var onUndoRequested: (() -> Unit)? = null
    var onHideKeyboardRequested: (() -> Unit)? = null
    var onSubmitAiInlineInput: (() -> Unit)? = null
    private var lastCommittedForRepeat: String = ""
    private var lastCommitDuringDispatch: String = ""
    private var lastOptimisticBeforeCursor: String = ""
    private var lastOptimisticAtMs: Long = 0L
    private var t9CycleActiveIndex: Int = -1
    private var t9CycleLastCommittedSymbol: String = ""
    private var t9CycleLastTapAtMs: Long = 0L
    private var inlinePreeditActiveInHost: Boolean = false
    private var lastInlinePreeditText: String = ""
    private var inlinePreeditConnectionRef: WeakReference<InputConnection>? = null

    val aiCompleter: AiSentenceCompleter = aiSentenceCompleter ?: AiSentenceCompleter(
        scope = host.scope,
        executor = { settings, activeStyle, contextBeforeCursor, targetAppName ->
            host.aiEngine.completeSentence(
                settings = settings,
                activeStyle = activeStyle,
                contextBeforeCursor = contextBeforeCursor,
                targetAppName = targetAppName,
                onTokenUsage = { usage, modelName ->
                    val stateSnap = host.stateFlow.value
                    val isIncognito = stateSnap.isIncognitoMode ||
                        settings.manualIncognitoMode ||
                        ImeLogic.isPasswordEditorInputType(stateSnap.currentInputType)
                    if (!isIncognito && settings.inputStatsEnabled) {
                        runCatching {
                            host.repository.dailyStatsStore.recordTokenUsage(
                                usage = usage,
                                modelName = modelName,
                                featureKey = TokenFeatureKeys.SENTENCE_COMPLETION,
                                enabled = true,
                                incognito = false
                            )
                        }
                    }
                }
            )
        }
    )

    val predictionCoordinator: PredictionCoordinator = PredictionCoordinator(
        scope = host.scope,
        stateFlow = host.stateFlow,
        settingsProvider = ::safeSettings,
        activeStyleResolver = { pkg, inputType ->
            runCatching { host.repository.resolveActiveStyle(pkg, inputType).first }
                .getOrElse { DefaultPresets.defaultStyles().first() }
        },
        surroundingTextReader = { maxChars -> host.readSurroundingBeforeCursor(maxChars) },
        predictionStore = predictionStore,
        staticPredictor = staticPredictor,
        aiSentenceCompleter = aiCompleter,
        idleDismissMs = predictionIdleDismissMs
    )

    private fun safeSettings(): AppSettings {
        return settingsOverride?.invoke()
            ?: runCatching { host.repository.settings.value }.getOrDefault(AppSettings())
    }

    val activeEngine: InputEngine
        get() {
            val scheme = safeSettings().inputScheme
            val enhanced = codetableEnhancedEngine
            if (enhanced != null && isRimeReady && enhancedSchemePredicate(scheme)) {
                return enhanced
            }
            val rime = rimeInputEngine
            return if (scheme.usesRime && isRimeReady && rime != null) {
                rime
            } else {
                flypyInputEngine
            }
        }

    val activeAllowsAutoLearn: Boolean
        get() {
            val eng = activeEngine
            if (eng is CodetableEnhancedInputEngine) {
                return eng.activeProfile.allowAutoLearn
            }
            return safeSettings().inputScheme != InputScheme.FLYPY_TABLE
        }

    val isDictionaryLoaded: Boolean
        get() = flypyInputEngine.dictionary.isLoaded

    val isComposing: Boolean
        get() = activeEngine.state.value.isComposing

    fun updateFlypyDictionary(dict: FlypyDictionary) {
        flypyInputEngine.updateDictionary(dict)
        syncEngineStateToUi()
    }

    fun updateSnippets(snippets: List<SnippetEntry>) {
        flypyInputEngine.updateSnippets(snippets)
        rimeInputEngine?.updateSnippets(snippets)
        codetableEnhancedEngine?.updateSnippets(snippets)
        if (isComposing || inlinePreeditActiveInHost || host.stateFlow.value.isInlinePreeditActiveInHost) {
            syncEngineStateToUi()
        }
    }

    fun setIncognitoMode(incognito: Boolean) {
        isIncognitoMode = incognito
        flypyInputEngine.setIncognitoMode(incognito)
        rimeInputEngine?.setIncognitoMode(incognito)
        codetableEnhancedEngine?.setIncognitoMode(incognito)
        predictionCoordinator.setIncognitoMode(incognito)
    }

    fun setFixedCandidateOrder(fixedOrder: Boolean?) {
        flypyInputEngine.setFixedCandidateOrder(fixedOrder)
        rimeInputEngine?.setFixedCandidateOrder(fixedOrder)
        codetableEnhancedEngine?.setFixedCandidateOrder(fixedOrder)
    }

    fun resetComposing() {
        dismissT9QuickPunctuation()
        flypyInputEngine.clear()
        rimeInputEngine?.clear()
        codetableEnhancedEngine?.clear()
        englishSmartTyper.resetSession()
        predictionCoordinator.onPanelSwitched()
        syncEngineStateToUi()
        refreshEnglishAutoCapState()
    }

    fun clearComposing(): Boolean {
        dismissT9QuickPunctuation()
        val wasComposing = isComposing
        if (!wasComposing) {
            if (inlinePreeditActiveInHost || host.stateFlow.value.isInlinePreeditActiveInHost) {
                clearHostInlinePreedit()
                host.stateFlow.update { it.copy(isInlinePreeditActiveInHost = false) }
            }
            return false
        }
        activeEngine.clear()
        predictionCoordinator.dismissPredictions(resetChain = false)
        syncEngineStateToUi()
        return true
    }

    fun recordExternalCommit(text: String) {
        if (text.isNotEmpty() && inlinePreeditActiveInHost) {
            // Host InputConnection.commitText atomically replaced and ended the active composing span.
            markInlinePreeditReplacedByCommit()
        }
        if (text.isNotBlank()) {
            lastCommittedForRepeat = text
            lastCommitDuringDispatch = text
            flypyInputEngine.recordExternalCommit(text)
            rimeInputEngine?.recordExternalCommit(text)
            codetableEnhancedEngine?.recordExternalCommit(text)
        }
    }

    private fun canRecordInputStats(): Boolean {
        val curr = host.stateFlow.value
        val settings = safeSettings()
        return settings.inputStatsEnabled &&
            !settings.manualIncognitoMode &&
            !isIncognitoMode &&
            !curr.isIncognitoMode &&
            !ImeLogic.isPasswordEditorInputType(curr.currentInputType)
    }

    private fun recordKeyboardCommitIfEligible(text: String) {
        if (text.isBlank() || !canRecordInputStats()) return
        val curr = host.stateFlow.value
        val settings = safeSettings()
        runCatching {
            host.repository.dailyStatsStore.recordKeyboardCommit(
                charCount = text.length,
                schemeKey = SchemeStatsKeys.fromInputScheme(
                    scheme = settings.inputScheme,
                    isChineseMode = curr.isFlypyChineseMode
                ),
                appName = curr.targetAppName
            )
        }
    }

    private fun recordSnippetHitIfEligible(savedChars: Int) {
        if (savedChars <= 0 || !canRecordInputStats()) return
        runCatching {
            host.repository.dailyStatsStore.recordSnippetHit(savedChars = savedChars)
        }
    }

    private fun recordPredictionHitIfEligible(savedKeys: Int) {
        if (savedKeys <= 0 || !canRecordInputStats()) return
        runCatching {
            host.repository.dailyStatsStore.recordPredictionHit(savedKeys = savedKeys)
        }
    }

    private fun detectAndRecordSnippetHitIfMatched(prevCode: String, committedText: String) {
        if (committedText.isEmpty() || committedText == "/") return
        if (!(prevCode.startsWith("/") || prevCode.startsWith(";"))) return
        if (!canRecordInputStats()) return
        val snippets = safeSettings().snippets
        if (snippets.isEmpty()) return
        val matched = snippets.firstOrNull { entry ->
            if (!entry.enabled || entry.content.isBlank()) return@firstOrNull false
            val normCode = SnippetMatcher.normalizeFlypyCode(entry.flypyCode)
            if (normCode.isEmpty()) return@firstOrNull false
            val codeMatches = prevCode == "/" ||
                normCode.startsWith(prevCode) ||
                (prevCode.startsWith(";") && normCode.startsWith("/${prevCode.removePrefix(";")}"))
            codeMatches && (committedText == entry.content || committedText.startsWith(entry.content))
        } ?: return
        val savedChars = (matched.content.length - prevCode.length).coerceAtLeast(1)
        recordSnippetHitIfEligible(savedChars)
    }

    private val emojiGlyphSupportCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private val emojiGlyphPaintLock = Any()
    private val emojiGlyphPaint by lazy { runCatching { Paint() }.getOrNull() }
    private val emojiGlyphPaintOperational by lazy {
        synchronized(emojiGlyphPaintLock) {
            runCatching { emojiGlyphPaint?.hasGlyph("a") == true }.getOrDefault(false)
        }
    }

    private fun isEmojiGlyphSupported(glyph: String): Boolean {
        emojiGlyphSupportOverride?.let { return it(glyph) }
        if (!emojiGlyphPaintOperational) return true
        emojiGlyphSupportCache[glyph]?.let { return it }
        return synchronized(emojiGlyphPaintLock) {
            emojiGlyphSupportCache[glyph]?.let { return@synchronized it }
            val supported = runCatching { emojiGlyphPaint?.hasGlyph(glyph) ?: true }.getOrDefault(true)
            emojiGlyphSupportCache[glyph] = supported
            supported
        }
    }

    private fun refreshPostCommitEmojiSuggestions(committedText: String) {
        val currUi = host.stateFlow.value
        val settingsSnap = safeSettings()
        val emojis = if (
            settingsSnap.inputScheme.supportsEmojiSuggestions &&
            currUi.isFlypyChineseMode &&
            !ImeLogic.isEmojiSuggestionBlockedEditor(currUi.currentInputType, currUi.currentImeOptions)
        ) {
            emojiSuggestionEngine.suggestForCommittedText(
                committedText = committedText,
                skinTonePrefs = settingsSnap.emojiSkinTonePrefs,
                isGlyphSupported = ::isEmojiGlyphSupported
            )
        } else {
            emptyList()
        }
        host.stateFlow.update {
            if (it.postCommitEmojiSuggestions == emojis) it else it.copy(postCommitEmojiSuggestions = emojis)
        }
        if (emojis.isNotEmpty()) {
            predictionCoordinator.ensureIdleDismissTimerRunning()
        }
    }

    private fun recordEmojiRecentIfAllowed(glyph: String) {
        val curr = host.stateFlow.value
        val isPrivate = safeSettings().manualIncognitoMode ||
            isIncognitoMode ||
            curr.isIncognitoMode ||
            ImeLogic.isPasswordEditorInputType(curr.currentInputType)
        if (!isPrivate) {
            runCatching {
                host.repository.recordRecentEmoji(
                    glyph = glyph,
                    baseGlyph = ExpressionCatalog.resolveBaseGlyph(glyph)
                )
            }
        }
    }

    fun selectComposingEmoji(glyph: String) {
        if (glyph.isEmpty()) return
        dismissT9QuickPunctuation()
        predictionCoordinator.onUserKeyPressed()
        host.performKeyFeedback(strong = false)
        activeEngine.clear()
        predictionCoordinator.dismissPredictions(resetChain = true)
        host.commitDirectText(
            text = glyph,
            recordUndo = true,
            markManualEdit = true,
            playFeedback = false
        )
        markInlinePreeditReplacedByCommit()
        syncEngineStateToUi()
        recordEmojiRecentIfAllowed(glyph)
    }

    fun selectPostCommitEmoji(glyph: String) {
        if (glyph.isEmpty()) return
        dismissT9QuickPunctuation()
        predictionCoordinator.clearTextPredictionsKeepEmojiAndRestartTimer()
        host.performKeyFeedback(strong = false)
        host.commitDirectText(
            text = glyph,
            recordUndo = true,
            markManualEdit = true,
            playFeedback = false
        )
        recordEmojiRecentIfAllowed(glyph)
    }

    private fun markInlinePreeditReplacedByCommit() {
        inlinePreeditActiveInHost = false
        lastInlinePreeditText = ""
        inlinePreeditConnectionRef = null
    }

    private fun clearHostInlinePreedit() {
        val wasActive = inlinePreeditActiveInHost
        val trackedIc = inlinePreeditConnectionRef?.get()
        inlinePreeditActiveInHost = false
        lastInlinePreeditText = ""
        inlinePreeditConnectionRef = null
        if (!wasActive) return
        val ic = host.currentInputConnection() ?: return
        // Never wipe composing text on a different InputConnection (e.g. after focus moved
        // to another EditText / URL bar during onStartInput) and never destroy an active selection.
        if (trackedIc != null && trackedIc !== ic) return
        val hasSelection = runCatching {
            !ic.getSelectedText(0).isNullOrEmpty()
        }.getOrDefault(false)
        runCatching {
            ic.beginBatchEdit()
            try {
                if (!hasSelection) {
                    ic.setComposingText("", 1)
                }
                ic.finishComposingText()
            } finally {
                ic.endBatchEdit()
            }
        }
    }

    /**
     * Pre-clears host inline preedit right before a [CodetableEnhancedInputEngine] action that may
     * invoke `deleteSurroundingText` (`UndoLastCommit` / `ReplacePrefix`) or read cursor offsets
     * (`PairedText`) inside `AndroidCommitExecutor`, ensuring zero duplication or cursor drift.
     * Standard `PlainText` commits skip pre-clear so `commitText` atomically replaces composing text.
     */
    private fun clearInlinePreeditIfCodetableSpecialActionPending(
        eng: InputEngine,
        candidateIndex: Int? = null
    ) {
        if (!inlinePreeditActiveInHost || eng !is CodetableEnhancedInputEngine) return
        val snap = eng.coordinator.snapshotUi(maxCandidates = (candidateIndex ?: 2) + 1)
        val raw = snap.rawCode
        val hasSpecialPrefix = raw.startsWith(";") || raw.startsWith("/") || raw.startsWith("'")
        val targetAction = if (candidateIndex != null) {
            snap.candidates.getOrNull(candidateIndex)?.action
        } else {
            snap.candidates.firstOrNull()?.action
        }
        val isNonPlainAction = targetAction != null && targetAction !is CommitAction.PlainText
        if (hasSpecialPrefix || isNonPlainAction) {
            clearHostInlinePreedit()
        }
    }

    private fun syncHostInlinePreedit(
        settingsSnap: AppSettings,
        currUi: ImeUiState,
        effectiveComposing: Boolean,
        inlineText: String
    ): Boolean {
        val ic = host.currentInputConnection()
        val shouldUseInline = settingsSnap.inlinePreeditEnabled &&
            !currUi.isAiInlineInputActive &&
            effectiveComposing &&
            inlineText.isNotEmpty() &&
            currUi.tabMode == KeyboardTabMode.QWERTY &&
            currUi.isFlypyChineseMode &&
            ic != null &&
            isInlinePreeditHostCompatible(
                targetPackage = currUi.targetPackage,
                inputType = currUi.currentInputType,
                imeOptions = currUi.currentImeOptions
            )

        if (ic == null || !shouldUseInline) {
            if (inlinePreeditActiveInHost) {
                clearHostInlinePreedit()
            }
            return false
        }

        val prevTracked = inlinePreeditConnectionRef?.get()
        if (inlinePreeditActiveInHost && prevTracked === ic && lastInlinePreeditText == inlineText) {
            return true
        }

        val accepted = runCatching {
            ic.setComposingText(inlineText, 1)
        }.getOrDefault(false)

        if (accepted) {
            inlinePreeditActiveInHost = true
            lastInlinePreeditText = inlineText
            inlinePreeditConnectionRef = WeakReference(ic)
            return true
        }

        // Host rejected setComposingText -> fall back cleanly so FloatingPreeditCapsule stays visible.
        if (inlinePreeditActiveInHost) {
            clearHostInlinePreedit()
        }
        return false
    }

    fun syncEngineStateToUi() {
        val engineState = activeEngine.state.value
        val code = engineState.rawCode
        val preedit = engineState.preedit.ifEmpty { code }
        val cands = engineState.candidates
        val settingsSnap = safeSettings()
        val scheme = settingsSnap.inputScheme
        val currUi = host.stateFlow.value
        val inlineDisplayText = preedit.ifBlank { code }
        val isInlineActive = syncHostInlinePreedit(
            settingsSnap = settingsSnap,
            currUi = currUi,
            effectiveComposing = engineState.isComposing,
            inlineText = inlineDisplayText
        )
        val composingEmojis = if (
            scheme.supportsEmojiSuggestions &&
            currUi.isFlypyChineseMode &&
            engineState.isComposing &&
            !ImeLogic.isEmojiSuggestionBlockedEditor(currUi.currentInputType, currUi.currentImeOptions)
        ) {
            emojiSuggestionEngine.suggestForComposing(
                candidates = cands,
                preedit = preedit,
                rawCode = code,
                skinTonePrefs = settingsSnap.emojiSkinTonePrefs,
                isGlyphSupported = ::isEmojiGlyphSupported
            )
        } else {
            emptyList()
        }
        val expandThreshold = KeyboardMetrics.expandButtonCandidateThreshold(settingsSnap.candidateFontScale)
        host.stateFlow.update { prev ->
            prev.copy(
                flypyComposingCode = code,
                preeditDisplay = preedit,
                isInlinePreeditActiveInHost = isInlineActive,
                t9Syllables = engineState.t9Syllables,
                flypyCandidates = cands,
                composingEmojiSuggestions = composingEmojis,
                postCommitEmojiSuggestions = if (engineState.isComposing) emptyList() else prev.postCommitEmojiSuggestions,
                hasMoreCandidates = engineState.hasMore,
                isOrqDateActive = engineState.isOrqDateActive,
                orqDateOffsetDays = engineState.orqDateOffsetDays,
                activeInputScheme = scheme,
                isRimeDeploying = scheme.usesRime && !isRimeReady && rimeInputEngine != null,
                isT9QuickPunctuationOpen = if (engineState.isComposing) false else prev.isT9QuickPunctuationOpen,
                activeT9CycleSymbol = if (engineState.isComposing) null else prev.activeT9CycleSymbol,
                passiveMathResult = if (engineState.isComposing) null else prev.passiveMathResult,
                passiveMathExpression = if (engineState.isComposing) null else prev.passiveMathExpression,
                passiveMathEndsWithEquals = if (engineState.isComposing) false else prev.passiveMathEndsWithEquals,
                englishSuggestions = if (engineState.isComposing) emptyList() else prev.englishSuggestions,
                englishSuggestionReplaceLength = if (engineState.isComposing) 0 else prev.englishSuggestionReplaceLength,
                isFlypyCandidateSheetExpanded = if (!engineState.isComposing || (cands.size <= expandThreshold && !engineState.hasMore)) {
                    false
                } else {
                    prev.isFlypyCandidateSheetExpanded
                }
            )
        }
    }

    fun handleEngineResult(result: EngineResult) {
        when (result) {
            EngineResult.Consumed -> {
                syncEngineStateToUi()
                if (isComposing) {
                    predictionCoordinator.onComposingStarted()
                } else {
                    predictionCoordinator.dismissPredictions(resetChain = false)
                }
            }
            EngineResult.PassThrough -> {
                syncEngineStateToUi()
                if (isComposing) {
                    predictionCoordinator.onComposingStarted()
                } else {
                    predictionCoordinator.dismissPredictions(resetChain = false)
                }
            }
            is EngineResult.Command -> {
                syncEngineStateToUi()
                predictionCoordinator.dismissPredictions(resetChain = true)
                host.executeDirectCommand(result.commandType)
            }
            is EngineResult.ExecuteCommitAction -> {
                clearHostInlinePreedit()
                syncEngineStateToUi()
                predictionCoordinator.dismissPredictions(resetChain = true)
                host.executeCommitAction(result.action)
            }
            is EngineResult.Commit -> {
                val stillComposing = result.remainComposing || isComposing
                syncEngineStateToUi()
                if (result.text.isNotEmpty()) {
                    val markManual = activeAllowsAutoLearn
                    if (result.cursorLeftOffset > 0) {
                        clearHostInlinePreedit()
                        host.commitTextWithCursorOffset(
                            text = result.text,
                            cursorLeftOffset = result.cursorLeftOffset,
                            recordUndo = true,
                            markManualEdit = markManual,
                            playFeedback = false
                        )
                    } else {
                        host.commitDirectText(
                            text = result.text,
                            recordUndo = true,
                            markManualEdit = markManual,
                            playFeedback = false
                        )
                        markInlinePreeditReplacedByCommit()
                    }
                    if (!markManual) {
                        recordKeyboardCommitIfEligible(result.text)
                    }
                    onCommittedTextForPhraseTracking(result.text)
                    predictionCoordinator.onWordCommitted(
                        committedText = result.text,
                        isComposing = stillComposing
                    )
                    if (!stillComposing) {
                        refreshPostCommitEmojiSuggestions(result.text)
                        refreshPassiveMathSuggestion()
                    }
                } else if (stillComposing) {
                    predictionCoordinator.onComposingStarted()
                } else {
                    predictionCoordinator.dismissPredictions(resetChain = false)
                }
            }
        }
    }

    fun stepOrqDate(deltaDays: Int) {
        val eng = codetableEnhancedEngine ?: return
        host.performKeyFeedback(strong = false)
        eng.adjustOrqDateOffset(deltaDays)
        syncEngineStateToUi()
    }

    fun handleKeyGesture(binding: KeyGestureBinding) {
        if (!binding.isEnabled) return
        when (binding.type) {
            KeyGestureActionType.NONE,
            KeyGestureActionType.T9_LETTER_STRIP,
            KeyGestureActionType.SPACE_DEFAULT_HOLD -> Unit
            KeyGestureActionType.COMMIT_TEXT -> {
                if (binding.text.isNotEmpty()) {
                    commitSecondarySymbol(binding.text, fromKeyGesture = true)
                }
            }
            KeyGestureActionType.COMMIT_PAIRED -> {
                commitPairedSymbol(binding.text, binding.rightText)
            }
            KeyGestureActionType.UNDO_LAST -> {
                onUndoRequested?.invoke()
            }
            KeyGestureActionType.REPEAT_LAST -> {
                repeatLastCommittedText()
            }
            KeyGestureActionType.EDITOR_SHORTCUT -> {
                binding.editorShortcut?.let(::handleEditorShortcutAction)
            }
            KeyGestureActionType.HIDE_KEYBOARD -> {
                onHideKeyboardRequested?.invoke()
            }
            KeyGestureActionType.DUAL_LOOKUP_OCUL -> {
                handleDualLookupOculGesture(binding.text)
            }
        }
    }

    private fun handleDualLookupOculGesture(fallbackText: String) {
        dismissT9QuickPunctuation()
        val curr = host.stateFlow.value
        val eng = codetableEnhancedEngine
        if (eng != null && activeEngine === eng && curr.isFlypyChineseMode) {
            if (isComposing) {
                selectFlypyCandidate(0)
            } else if (
                safeSettings().useSurroundingContext &&
                !ImeLogic.isPasswordEditorInputType(curr.currentInputType)
            ) {
                eng.coordinator.syncExternalCursorContext(host.readSurroundingBeforeCursor(48))
            }
            if (eng.coordinator.hasMatchingDualLookup("ocul")) {
                host.performKeyFeedback(strong = false)
                lastCommitDuringDispatch = ""
                val result = eng.triggerDualLookup("ocul")
                handleEngineResult(result)
                return
            }
        }
        if (fallbackText.isNotEmpty()) {
            commitSecondarySymbol(fallbackText, fromKeyGesture = true)
        }
    }

    fun repeatLastCommittedText() {
        if (isComposing) {
            flushFlypyComposing()
        }
        val last = codetableEnhancedEngine?.coordinator?.lastCommittedPreview?.ifEmpty { null }
            ?: lastCommittedForRepeat.ifEmpty { null }
            ?: flypyInputEngine.delegate.lastCommittedText.ifEmpty { null }
            ?: return
        host.commitDirectText(
            text = last,
            recordUndo = true,
            markManualEdit = false,
            playFeedback = true
        )
        onCommittedTextForPhraseTracking(last)
        refreshPassiveMathSuggestion()
    }

    fun triggerSwipeUpPeriodSlash() {
        val curr = host.stateFlow.value
        if (curr.tabMode == KeyboardTabMode.QWERTY && curr.isFlypyChineseMode && !isComposing) {
            commitQwertyChar("/")
        } else {
            commitSecondarySymbol("/")
        }
    }

    fun refreshPassiveMathSuggestion() {
        val curr = host.stateFlow.value
        if (isComposing ||
            curr.tabMode != KeyboardTabMode.QWERTY ||
            !safeSettings().passiveCalculatorEnabled ||
            ImeLogic.isPasswordEditorInputType(curr.currentInputType)
        ) {
            if (curr.passiveMathResult != null || curr.passiveMathExpression != null || curr.passiveMathEndsWithEquals) {
                host.stateFlow.update {
                    it.copy(
                        passiveMathResult = null,
                        passiveMathExpression = null,
                        passiveMathEndsWithEquals = false
                    )
                }
            }
            return
        }
        val before = host.readSurroundingBeforeCursor(64)
        val helperRes = PassiveCalculatorHelper.evaluateTrailing(before)
        val coreRes = if (helperRes != null) {
            SafeMathEvaluator.detectTrailingExpression(before)
        } else {
            null
        }
        val nextResult = coreRes?.formattedResult ?: helperRes?.formattedResult
        val nextExpr = coreRes?.expression ?: helperRes?.expression
        val nextEndsWithEquals = coreRes?.endsWithEquals ?: helperRes?.endsWithEquals ?: false
        if (curr.passiveMathResult != nextResult ||
            curr.passiveMathExpression != nextExpr ||
            curr.passiveMathEndsWithEquals != nextEndsWithEquals
        ) {
            host.stateFlow.update {
                it.copy(
                    passiveMathResult = nextResult,
                    passiveMathExpression = nextExpr,
                    passiveMathEndsWithEquals = nextEndsWithEquals
                )
            }
        }
    }

    fun selectPassiveMath(result: String) {
        val clean = result.trim().removePrefix("=").trim()
        if (clean.isEmpty()) return
        val stateEndsWithEquals = host.stateFlow.value.passiveMathEndsWithEquals
        val tail = host.readSurroundingBeforeCursor(4).trimEnd()
        val alreadyHasEquals = stateEndsWithEquals || tail.endsWith('=') || tail.endsWith('＝')
        val textToCommit = if (alreadyHasEquals) clean else "=$clean"
        host.stateFlow.update {
            it.copy(
                passiveMathResult = null,
                passiveMathExpression = null,
                passiveMathEndsWithEquals = false
            )
        }
        host.commitDirectText(
            text = textToCommit,
            recordUndo = true,
            markManualEdit = false,
            playFeedback = true
        )
    }

    fun refreshEnglishWordSuggestions(overrideBeforeCursor: String? = null) {
        val curr = host.stateFlow.value
        if (curr.tabMode != KeyboardTabMode.QWERTY ||
            curr.isFlypyChineseMode ||
            !safeSettings().englishModeWordSuggestionEnabled ||
            ImeLogic.isPasswordEditorInputType(curr.currentInputType)
        ) {
            if (curr.englishSuggestions.isNotEmpty() || curr.englishSuggestionReplaceLength != 0) {
                host.stateFlow.update {
                    it.copy(englishSuggestions = emptyList(), englishSuggestionReplaceLength = 0)
                }
            }
            return
        }
        val before = overrideBeforeCursor ?: host.readSurroundingBeforeCursor(32)
        val suggestion = englishWordSuggester.suggestForBeforeCursor(before, limit = 6)
        val nextWords = suggestion?.suggestions.orEmpty()
        val nextReplace = suggestion?.replaceLength ?: 0
        if (curr.englishSuggestions != nextWords || curr.englishSuggestionReplaceLength != nextReplace) {
            host.stateFlow.update {
                it.copy(
                    englishSuggestions = nextWords,
                    englishSuggestionReplaceLength = nextReplace
                )
            }
        }
    }

    fun selectEnglishSuggestion(word: String) {
        val clean = word.trim()
        if (clean.isEmpty()) return
        val replaceLen = host.stateFlow.value.englishSuggestionReplaceLength
        host.stateFlow.update {
            it.copy(englishSuggestions = emptyList(), englishSuggestionReplaceLength = 0)
        }
        host.performKeyFeedback(strong = false)
        if (host.stateFlow.value.isAiInlineInputActive) {
            host.stateFlow.update { st ->
                val (nextBuf, nextCur) = AiInlineInputEditor.replaceBeforeCursor(
                    buffer = st.aiInlineInputBuffer,
                    cursor = st.aiInlineInputCursor,
                    deleteBeforeLength = replaceLen,
                    insertText = "$clean "
                )
                st.copy(aiInlineInputBuffer = nextBuf, aiInlineInputCursor = nextCur)
            }
            englishSmartTyper.onRegularInputCommitted()
            refreshPassiveMathSuggestion()
            refreshEnglishAutoCapState()
            return
        }
        val ic = host.currentInputConnection()
        if (ic != null) {
            ic.beginBatchEdit()
            if (replaceLen > 0) {
                ic.deleteSurroundingText(replaceLen, 0)
            }
            ic.commitText("$clean ", 1)
            ic.endBatchEdit()
            recordExternalCommit(clean)
            val netAddedChars = (clean.length - replaceLen).coerceAtLeast(0)
            if (netAddedChars > 0) {
                recordKeyboardCommitIfEligible(clean.takeLast(netAddedChars))
            }
            host.recordManualEditTouch()
        } else {
            host.commitDirectText(
                text = "$clean ",
                recordUndo = true,
                markManualEdit = true,
                playFeedback = false
            )
        }
        englishSmartTyper.onRegularInputCommitted()
        observeCommittedEnglishTokenIfEligible(clean)
        refreshPassiveMathSuggestion()
        refreshEnglishAutoCapState()
    }

    fun refreshEnglishAutoCapState(overrideBeforeCursor: String? = null) {
        val curr = host.stateFlow.value
        val settings = safeSettings()
        val shouldCap = if (curr.tabMode != KeyboardTabMode.QWERTY || curr.isFlypyChineseMode) {
            false
        } else {
            val before = overrideBeforeCursor ?: host.readSurroundingBeforeCursor(32)
            EnglishSmartTyper.shouldAutoCapitalize(
                textBeforeCursor = before,
                inputType = curr.currentInputType,
                imeOptions = curr.currentImeOptions,
                isChineseMode = false,
                englishAutoCapEnabled = settings.englishAutoCap
            )
        }
        if (curr.englishAutoCapActive != shouldCap) {
            host.stateFlow.update { it.copy(englishAutoCapActive = shouldCap) }
        }
    }

    private fun tryCommitEnglishAutoCorrectDelimiter(delimiter: String): Boolean {
        val curr = host.stateFlow.value
        if (curr.tabMode != KeyboardTabMode.QWERTY || curr.isFlypyChineseMode) {
            englishSmartTyper.resetSession()
            return false
        }
        val settings = safeSettings()
        val rawBefore = host.readSurroundingBeforeCursor(48)
        val before = if (
            lastOptimisticBeforeCursor.isNotEmpty() &&
            (System.currentTimeMillis() - lastOptimisticAtMs) <= 600L &&
            lastOptimisticBeforeCursor.length > rawBefore.length &&
            lastOptimisticBeforeCursor.startsWith(rawBefore)
        ) {
            lastOptimisticBeforeCursor
        } else {
            rawBefore
        }
        lastOptimisticBeforeCursor = ""
        val commit = englishSmartTyper.onCommitDelimiter(
            textBeforeCursor = before,
            delimiter = delimiter,
            inputType = curr.currentInputType,
            imeOptions = curr.currentImeOptions,
            isChineseMode = false,
            englishAutoCorrectEnabled = settings.englishAutoCorrect
        ) ?: return false

        if (curr.isAiInlineInputActive) {
            host.performKeyFeedback(strong = false)
            host.stateFlow.update { st ->
                val (nextBuf, nextCur) = AiInlineInputEditor.replaceBeforeCursor(
                    buffer = st.aiInlineInputBuffer,
                    cursor = st.aiInlineInputCursor,
                    deleteBeforeLength = commit.deleteBeforeLength,
                    insertText = commit.textToCommit
                )
                st.copy(aiInlineInputBuffer = nextBuf, aiInlineInputCursor = nextCur)
            }
            val updatedBefore = before.dropLast(commit.deleteBeforeLength.coerceAtMost(before.length)) + commit.textToCommit
            refreshEnglishWordSuggestions()
            refreshPassiveMathSuggestion()
            refreshEnglishAutoCapState(overrideBeforeCursor = updatedBefore)
            return true
        }

        val ic = host.currentInputConnection() ?: run {
            englishSmartTyper.resetSession()
            return false
        }
        host.performKeyFeedback(strong = false)
        try {
            ic.beginBatchEdit()
            if (commit.deleteBeforeLength > 0) {
                ic.deleteSurroundingText(commit.deleteBeforeLength, 0)
            }
            ic.commitText(commit.textToCommit, 1)
            ic.endBatchEdit()
            recordExternalCommit(commit.replacementText)
            host.recordManualEditTouch()
        } catch (_: Exception) {
            englishSmartTyper.resetSession()
            return false
        }
        val updatedBefore = before.dropLast(commit.deleteBeforeLength.coerceAtMost(before.length)) + commit.textToCommit
        observeCommittedEnglishTokenIfEligible(commit.replacementText)
        refreshEnglishWordSuggestions()
        refreshPassiveMathSuggestion()
        refreshEnglishAutoCapState(overrideBeforeCursor = updatedBefore)
        return true
    }

    private fun observeCommittedEnglishTokenIfEligible(token: String) {
        if (!personalEnglishAutoLearnEnabled) return
        val store = userEnglishLexiconStore ?: return
        val curr = host.stateFlow.value
        if (isIncognitoMode ||
            curr.isIncognitoMode ||
            ImeLogic.isPasswordEditorInputType(curr.currentInputType)
        ) {
            return
        }
        val clean = token.trim()
        if (clean.length in 3..24 && clean.all { it in 'a'..'z' || it in 'A'..'Z' }) {
            store.observeCommittedText(
                rawText = clean,
                fromChineseRawEnter = false
            )
        }
    }

    private fun observeTrailingEnglishBeforeDelimiterIfEligible() {
        if (!personalEnglishAutoLearnEnabled) return
        val store = userEnglishLexiconStore ?: return
        val curr = host.stateFlow.value
        if (curr.tabMode != KeyboardTabMode.QWERTY ||
            curr.isFlypyChineseMode ||
            isIncognitoMode ||
            curr.isIncognitoMode ||
            ImeLogic.isPasswordEditorInputType(curr.currentInputType)
        ) {
            return
        }
        val rawBefore = host.readSurroundingBeforeCursor(48)
        val before = if (
            lastOptimisticBeforeCursor.isNotEmpty() &&
            (System.currentTimeMillis() - lastOptimisticAtMs) <= 600L &&
            lastOptimisticBeforeCursor.length > rawBefore.length &&
            lastOptimisticBeforeCursor.startsWith(rawBefore)
        ) {
            lastOptimisticBeforeCursor
        } else {
            rawBefore
        }
        var end = before.length
        while (end > 0 && (before[end - 1] in 'a'..'z' || before[end - 1] in 'A'..'Z')) {
            end--
        }
        if (end < before.length) {
            val token = before.substring(end)
            val precededByBoundary = end == 0 ||
                (!before[end - 1].isLetterOrDigit() && before[end - 1] != '@' && before[end - 1] != '/' && before[end - 1] != '.')
            if (precededByBoundary && token.length in 3..24) {
                store.observeCommittedText(
                    rawText = token,
                    fromChineseRawEnter = false
                )
            }
        }
    }

    fun togglePhraseRecording() {
        val curr = host.stateFlow.value
        val nextRecording = !curr.isPhraseRecording
        host.performKeyFeedback(strong = false)
        host.stateFlow.update {
            it.copy(
                isPhraseRecording = nextRecording,
                recordedPhraseBuffer = "",
                recordedPhraseCode = null,
                isToolPanelOpen = if (nextRecording) false else it.isToolPanelOpen,
                isToolPanelHeightExpanded = if (nextRecording) false else it.isToolPanelHeightExpanded,
                isToolPanelSchemeExpanded = if (nextRecording) false else it.isToolPanelSchemeExpanded,
                isToolPanelDoublePinyinSubOpen = if (nextRecording) false else it.isToolPanelDoublePinyinSubOpen
            )
        }
        host.showQuickActionToast(
            if (nextRecording) "🎙️ 造词模式已开启，连续打字后点击顶部芯片保存" else "造词模式已关闭"
        )
    }

    fun onL2PhraseSuggestion(suggestion: PhraseSuggestion?) {
        if (suggestion == null) {
            host.stateFlow.update {
                it.copy(l2PhraseSuggestionWord = null, l2PhraseSuggestionCode = null)
            }
            return
        }
        val curr = host.stateFlow.value
        if (!safeSettings().phraseSuggestionL2Enabled ||
            isIncognitoMode ||
            curr.isIncognitoMode ||
            ImeLogic.isPasswordEditorInputType(curr.currentInputType) ||
            curr.isPhraseRecording
        ) {
            return
        }
        host.stateFlow.update {
            it.copy(
                l2PhraseSuggestionWord = suggestion.word,
                l2PhraseSuggestionCode = suggestion.code
            )
        }
    }

    fun onExternalCommittedTextForV362(committedText: String) {
        onCommittedTextForPhraseTracking(committedText)
        refreshPassiveMathSuggestion()
    }

    fun onCommittedTextForPhraseTracking(committedText: String) {
        val curr = host.stateFlow.value
        if (!curr.isPhraseRecording) return
        if (isIncognitoMode || curr.isIncognitoMode || ImeLogic.isPasswordEditorInputType(curr.currentInputType)) {
            return
        }
        val trimmed = committedText.trim()
        if (trimmed.isEmpty()) return
        val hanzi = Utf8Safety.extractHanziCodePoints(trimmed, limit = 8)
        if (hanzi.isEmpty() || hanzi.joinToString("") != trimmed) return

        val combinedChars = Utf8Safety.extractHanziCodePoints(curr.recordedPhraseBuffer + trimmed, limit = 8)
        val nextPhrase = combinedChars.joinToString("")
        val derivedCode = codetableEnhancedEngine?.deriveXiaohe4Code(nextPhrase)
            ?: CodetableCodeDeriver.deriveXiaohe4Code(nextPhrase, reverseLookupMapProvider())
        host.stateFlow.update {
            it.copy(
                recordedPhraseBuffer = nextPhrase,
                recordedPhraseCode = derivedCode
            )
        }
    }

    fun acceptPhraseSuggestion() {
        val curr = host.stateFlow.value
        if (curr.isPhraseRecording) {
            val word = curr.recordedPhraseBuffer.trim()
            val code = curr.recordedPhraseCode?.trim().orEmpty()
            if (word.codePointCount(0, word.length) < 2 || code.isEmpty()) {
                host.showQuickActionToast("请继续打出至少 2 个汉字以自动生成 4 码")
                return
            }
            host.performKeyFeedback(strong = true)
            host.stateFlow.update {
                it.copy(
                    isPhraseRecording = false,
                    recordedPhraseBuffer = "",
                    recordedPhraseCode = null
                )
            }
            codetableEnhancedEngine?.addRuntimeUserPhrase(word, code)
            codetableEnhancedEngine?.markPhraseSuggestionAccepted(word)
            onSaveUserPhrase?.invoke(word, code)
            return
        }

        val l2Word = curr.l2PhraseSuggestionWord?.trim().orEmpty()
        val l2Code = curr.l2PhraseSuggestionCode?.trim().orEmpty()
        if (l2Word.isEmpty() || l2Code.isEmpty()) return
        host.performKeyFeedback(strong = true)
        host.stateFlow.update {
            it.copy(l2PhraseSuggestionWord = null, l2PhraseSuggestionCode = null)
        }
        codetableEnhancedEngine?.addRuntimeUserPhrase(l2Word, l2Code)
        codetableEnhancedEngine?.markPhraseSuggestionAccepted(l2Word)
        onSaveUserPhrase?.invoke(l2Word, l2Code)
    }

    fun dismissPhraseSuggestion() {
        val curr = host.stateFlow.value
        host.performKeyFeedback(strong = false)
        if (curr.isPhraseRecording) {
            host.stateFlow.update {
                it.copy(
                    isPhraseRecording = false,
                    recordedPhraseBuffer = "",
                    recordedPhraseCode = null
                )
            }
            return
        }
        val l2Word = curr.l2PhraseSuggestionWord?.trim().orEmpty()
        if (l2Word.isNotEmpty()) {
            codetableEnhancedEngine?.markPhraseSuggestionDismissed(l2Word)
        }
        host.stateFlow.update {
            it.copy(l2PhraseSuggestionWord = null, l2PhraseSuggestionCode = null)
        }
    }

    fun toggleFlypyLanguageMode() {
        dismissT9QuickPunctuation()
        host.performKeyFeedback(strong = true)
        val wasChinese = host.stateFlow.value.isFlypyChineseMode
        if (wasChinese && isComposing) {
            clearInlinePreeditIfCodetableSpecialActionPending(activeEngine)
            val res = activeEngine.onKey(KeyInput.Enter)
            if (res is EngineResult.Commit && res.text.isNotEmpty()) {
                host.commitDirectText(
                    text = res.text,
                    recordUndo = true,
                    markManualEdit = true,
                    playFeedback = false
                )
                markInlinePreeditReplacedByCommit()
            } else {
                clearHostInlinePreedit()
            }
            activeEngine.clear()
        } else {
            resetComposing()
        }
        predictionCoordinator.onPanelSwitched()
        val nextChinese = !wasChinese
        val currentInputType = host.stateFlow.value.currentInputType
        if (!ImeLogic.isPasswordEditorInputType(currentInputType)) {
            runCatching {
                host.repository.updateSettings {
                    it.copy(
                        lastKeyboardTab = KeyboardTabMode.QWERTY.name,
                        lastQwertyIsChinese = nextChinese
                    )
                }
            }
        }
        val settings = safeSettings()
        val lang = AppStrings.resolveLang(settings.appLanguage)
        val scheme = settings.inputScheme
        englishSmartTyper.resetSession()
        host.stateFlow.update {
            it.copy(
                isFlypyChineseMode = nextChinese,
                flypyComposingCode = "",
                preeditDisplay = "",
                isInlinePreeditActiveInHost = false,
                t9Syllables = emptyList(),
                flypyCandidates = emptyList(),
                hasMoreCandidates = false,
                isOrqDateActive = false,
                orqDateOffsetDays = 0,
                isFlypyCandidateSheetExpanded = false,
                predictionCandidates = emptyList(),
                composingEmojiSuggestions = emptyList(),
                postCommitEmojiSuggestions = emptyList(),
                aiCompletionSuggestion = null,
                englishSuggestions = emptyList(),
                englishSuggestionReplaceLength = 0
            )
        }
        refreshEnglishAutoCapState()
        val toastText = if (nextChinese) {
            "${AppStrings.inputSchemeShortBadge(scheme, lang)} · ${AppStrings.inputSchemeLabel(scheme, lang, safeSettings().doublePinyinLayout)}"
        } else {
            AppStrings.pick(lang, "EN · 英文键盘", "EN · English Keyboard", "EN · 英文鍵盤")
        }
        host.showQuickActionToast(toastText)
    }

    fun commitQwertyChar(ch: String) {
        if (ch.isEmpty()) return
        dismissT9QuickPunctuation()
        predictionCoordinator.onUserKeyPressed()
        val curr = host.stateFlow.value
        if (curr.tabMode == KeyboardTabMode.QWERTY && curr.isFlypyChineseMode) {
            if (ch.length == 1) {
                host.performKeyFeedback(strong = false)
                val eng = activeEngine
                if (eng is CodetableEnhancedInputEngine &&
                    !eng.state.value.isComposing &&
                    safeSettings().useSurroundingContext &&
                    !ImeLogic.isPasswordEditorInputType(curr.currentInputType)
                ) {
                    eng.coordinator.syncExternalCursorContext(host.readSurroundingBeforeCursor(48))
                }
                val prevCode = eng.state.value.rawCode
                lastCommitDuringDispatch = ""
                clearInlinePreeditIfCodetableSpecialActionPending(eng)
                val result = eng.onKey(KeyInput.CharKey(ch[0]))
                val committed = (result as? EngineResult.Commit)?.text?.ifEmpty { null }
                    ?: lastCommitDuringDispatch
                detectAndRecordSnippetHitIfMatched(prevCode, committed)
                handleEngineResult(result)
                return
            } else {
                val flushed = activeEngine.flush()
                val combined = flushed + ch
                host.commitDirectText(
                    text = combined,
                    recordUndo = true,
                    markManualEdit = true
                )
                markInlinePreeditReplacedByCommit()
                syncEngineStateToUi()
                onCommittedTextForPhraseTracking(combined)
                predictionCoordinator.onWordCommitted(
                    committedText = combined,
                    isComposing = false
                )
                refreshPostCommitEmojiSuggestions(combined)
                refreshPassiveMathSuggestion()
                return
            }
        }
        if (PredictionStore.isPunctuationOrSymbolOnly(ch)) {
            predictionCoordinator.onPunctuationCommitted()
        } else {
            predictionCoordinator.dismissPredictions(resetChain = true)
        }
        englishSmartTyper.onRegularInputCommitted()
        val beforeCommit = host.readSurroundingBeforeCursor(32)
        host.commitDirectText(text = ch, recordUndo = true, markManualEdit = true)
        val liveBefore = host.readSurroundingBeforeCursor(32)
        val optimisticBefore = if (liveBefore.endsWith(ch) && liveBefore.length >= beforeCommit.length + ch.length) {
            liveBefore
        } else {
            (beforeCommit + ch).takeLast(32)
        }
        lastOptimisticBeforeCursor = optimisticBefore
        lastOptimisticAtMs = System.currentTimeMillis()
        refreshEnglishWordSuggestions(overrideBeforeCursor = optimisticBefore)
        refreshPassiveMathSuggestion()
        refreshEnglishAutoCapState(overrideBeforeCursor = optimisticBefore)
    }

    fun handleCommaOrPeriodKey(isComma: Boolean) {
        dismissT9QuickPunctuation()
        predictionCoordinator.onUserKeyPressed()
        val curr = host.stateFlow.value
        val settings = safeSettings()
        if (curr.tabMode == KeyboardTabMode.QWERTY && curr.isFlypyChineseMode) {
            val quickSelect = settings.flypyCommaPeriodQuickSelect
            val defaultCn = if (isComma) "，" else "。"
            val resolvedCn = if (isComma) {
                settings.resolvedSpaceLeftSymbol(true)
            } else {
                settings.resolvedSpaceRightSymbol(true)
            }
            val cands = activeEngine.state.value.candidates
            val isQuickSelectingCandidate = isComposing && quickSelect && (
                (isComma && cands.size >= 2) || (!isComma && cands.size >= 3)
                )
            if (resolvedCn != defaultCn && !isQuickSelectingCandidate) {
                commitSecondarySymbol(resolvedCn)
                return
            }
            host.performKeyFeedback(strong = false)
            val prevCode = activeEngine.state.value.rawCode
            lastCommitDuringDispatch = ""
            val quickIndex = when {
                isQuickSelectingCandidate && isComma -> 1
                isQuickSelectingCandidate -> 2
                else -> 0
            }
            clearInlinePreeditIfCodetableSpecialActionPending(activeEngine, candidateIndex = quickIndex)
            val result = activeEngine.onKey(
                KeyInput.CommaOrPeriod(
                    isComma = isComma,
                    commaPeriodQuickSelect = quickSelect
                )
            )
            val committed = (result as? EngineResult.Commit)?.text?.ifEmpty { null }
                ?: lastCommitDuringDispatch
            detectAndRecordSnippetHitIfMatched(prevCode, committed)
            handleEngineResult(result)
            return
        }
        val defaultEn = if (isComma) "," else "."
        val punct = if (isComma) {
            settings.resolvedSpaceLeftSymbol(false)
        } else {
            settings.resolvedSpaceRightSymbol(false)
        }
        if (punct != defaultEn) {
            commitSecondarySymbol(punct)
            return
        }
        predictionCoordinator.onPunctuationCommitted()
        if (tryCommitEnglishAutoCorrectDelimiter(punct)) {
            return
        }
        observeTrailingEnglishBeforeDelimiterIfEligible()
        host.commitDirectText(
            text = punct,
            recordUndo = true,
            markManualEdit = true
        )
        refreshEnglishWordSuggestions()
        refreshEnglishAutoCapState()
    }

    fun selectFlypyCandidate(index: Int) {
        predictionCoordinator.onUserKeyPressed()
        host.performKeyFeedback(strong = false)
        val prevCode = activeEngine.state.value.rawCode
        lastCommitDuringDispatch = ""
        clearInlinePreeditIfCodetableSpecialActionPending(activeEngine, candidateIndex = index)
        val result = activeEngine.select(index)
        val committed = (result as? EngineResult.Commit)?.text?.ifEmpty { null }
            ?: lastCommitDuringDispatch
        detectAndRecordSnippetHitIfMatched(prevCode, committed)
        handleEngineResult(result)
    }

    fun selectT9Syllable(syllable: String) {
        if (syllable.isBlank()) return
        dismissT9QuickPunctuation()
        val rime = rimeInputEngine as? com.typefree.ime.ime.engine.RimeInputEngine ?: return
        if (activeEngine !== rime) return
        predictionCoordinator.onUserKeyPressed()
        host.performKeyFeedback(strong = false)
        val result = rime.lockT9Syllable(syllable)
        handleEngineResult(result)
    }

    /**
     * Handles tapping T9 Key `1 (，@)` when idle (`!isComposing`, `Issue #12`):
     * - First tap commits `"，"` and opens the top-bar T9 quick punctuation strip (`，`, `。`, `@`, `？`, `！`, `、`, `：`, `；`).
     * - Repeated taps within [ImeLogic.T9_KEY1_CYCLE_WINDOW_MS] (`1200ms`) cycle the just-committed symbol
     *   in-place through `["，", "。", "@", "？", "！"]` (`1st -> ，`, `2nd -> 。`, `3rd -> @`).
     */
    fun handleT9Key1IdleTap() {
        if (isComposing) {
            commitQwertyChar("'")
            return
        }
        val now = clock()
        val curr = host.stateFlow.value
        val cycleItems = ImeLogic.t9Key1CycleSymbols
        val canCycle = curr.isT9QuickPunctuationOpen &&
            t9CycleLastCommittedSymbol.isNotEmpty() &&
            t9CycleActiveIndex in cycleItems.indices &&
            (now - t9CycleLastTapAtMs) in 0L..ImeLogic.T9_KEY1_CYCLE_WINDOW_MS

        if (canCycle) {
            val prevSym = t9CycleLastCommittedSymbol
            val nextIdx = (t9CycleActiveIndex + 1) % cycleItems.size
            val nextSym = cycleItems[nextIdx]
            replaceT9CyclePunctuationInEditor(prevSym = prevSym, nextSym = nextSym)
            t9CycleActiveIndex = nextIdx
            t9CycleLastCommittedSymbol = nextSym
            t9CycleLastTapAtMs = now
            host.stateFlow.update {
                it.copy(
                    isT9QuickPunctuationOpen = true,
                    activeT9CycleSymbol = nextSym
                )
            }
            return
        }

        val firstSym = cycleItems.first()
        predictionCoordinator.onPunctuationCommitted()
        host.commitDirectText(
            text = firstSym,
            recordUndo = true,
            markManualEdit = true,
            playFeedback = true
        )
        t9CycleActiveIndex = 0
        t9CycleLastCommittedSymbol = firstSym
        t9CycleLastTapAtMs = now
        host.stateFlow.update {
            it.copy(
                isT9QuickPunctuationOpen = true,
                activeT9CycleSymbol = firstSym
            )
        }
    }

    /**
     * Tapping any symbol chip (such as `@`) in the top-bar T9 quick punctuation strip while open
     * replaces the just-typed cycle symbol (e.g. `，` -> `@`) and closes the strip.
     */
    fun selectT9QuickPunctuation(symbol: String) {
        if (symbol.isEmpty()) {
            dismissT9QuickPunctuation()
            return
        }
        val prevSym = t9CycleLastCommittedSymbol
        dismissT9QuickPunctuation()
        if (prevSym.isNotEmpty()) {
            if (symbol == prevSym) {
                host.performKeyFeedback(strong = false)
            } else {
                replaceT9CyclePunctuationInEditor(prevSym = prevSym, nextSym = symbol)
            }
        } else {
            commitSecondarySymbol(symbol)
        }
    }

    fun dismissT9QuickPunctuation(playFeedback: Boolean = false) {
        if (playFeedback) {
            host.performKeyFeedback(strong = false)
        }
        t9CycleActiveIndex = -1
        t9CycleLastCommittedSymbol = ""
        t9CycleLastTapAtMs = 0L
        if (host.stateFlow.value.isT9QuickPunctuationOpen || host.stateFlow.value.activeT9CycleSymbol != null) {
            host.stateFlow.update {
                it.copy(
                    isT9QuickPunctuationOpen = false,
                    activeT9CycleSymbol = null
                )
            }
        }
    }

    private fun replaceT9CyclePunctuationInEditor(prevSym: String, nextSym: String) {
        host.performKeyFeedback(strong = false)
        if (host.stateFlow.value.isAiInlineInputActive) {
            host.stateFlow.update { st ->
                val before = AiInlineInputEditor.textBeforeCursor(st.aiInlineInputBuffer, st.aiInlineInputCursor, prevSym.length)
                val delLen = if (before == prevSym) prevSym.length else 0
                val (nextBuf, nextCur) = AiInlineInputEditor.replaceBeforeCursor(
                    buffer = st.aiInlineInputBuffer,
                    cursor = st.aiInlineInputCursor,
                    deleteBeforeLength = delLen,
                    insertText = nextSym
                )
                st.copy(aiInlineInputBuffer = nextBuf, aiInlineInputCursor = nextCur)
            }
            return
        }
        val ic = host.currentInputConnection()
        if (ic != null) {
            ic.beginBatchEdit()
            val before = runCatching {
                ic.getTextBeforeCursor(prevSym.length, 0)?.toString().orEmpty()
            }.getOrDefault("")
            if (before == prevSym || before.isEmpty()) {
                ic.deleteSurroundingText(prevSym.length, 0)
            }
            ic.commitText(nextSym, 1)
            ic.endBatchEdit()
            recordExternalCommit(nextSym)
            host.recordManualEditTouch()
            host.replaceTopUndoInsertedLength(
                prevInsertedLength = prevSym.length,
                newInsertedLength = nextSym.length
            )
        } else {
            host.commitDirectText(
                text = nextSym,
                recordUndo = true,
                markManualEdit = true,
                playFeedback = false
            )
        }
    }

    fun selectPredictionCandidate(index: Int) {
        val picked = host.stateFlow.value.predictionCandidates.getOrNull(index)?.text ?: return
        host.performKeyFeedback(strong = false)
        host.commitDirectText(
            text = picked,
            recordUndo = true,
            markManualEdit = true,
            playFeedback = false
        )
        recordPredictionHitIfEligible(savedKeys = picked.length.coerceAtLeast(1))
        predictionCoordinator.onWordCommitted(
            committedText = picked,
            isComposing = false
        )
        refreshPostCommitEmojiSuggestions(picked)
    }

    fun selectAiCompletion() {
        val suggestion = predictionCoordinator.selectAiCompletion() ?: return
        host.performKeyFeedback(strong = true)
        host.commitDirectText(
            text = suggestion,
            recordUndo = true,
            markManualEdit = true,
            playFeedback = false
        )
    }

    fun dismissPredictions() {
        host.performKeyFeedback(strong = false)
        predictionCoordinator.dismissPredictions(resetChain = false)
        val curr = host.stateFlow.value
        val l2Word = curr.l2PhraseSuggestionWord?.trim().orEmpty()
        if (l2Word.isNotEmpty()) {
            codetableEnhancedEngine?.markPhraseSuggestionDismissed(l2Word)
        }
        host.stateFlow.update {
            it.copy(
                passiveMathResult = null,
                passiveMathExpression = null,
                passiveMathEndsWithEquals = false,
                englishSuggestions = emptyList(),
                englishSuggestionReplaceLength = 0,
                l2PhraseSuggestionWord = null,
                l2PhraseSuggestionCode = null,
                isPhraseRecording = false,
                recordedPhraseBuffer = "",
                recordedPhraseCode = null
            )
        }
    }

    fun onPanelSwitched() {
        dismissT9QuickPunctuation()
        predictionCoordinator.onPanelSwitched()
        host.stateFlow.update {
            it.copy(
                passiveMathResult = null,
                passiveMathExpression = null,
                passiveMathEndsWithEquals = false,
                englishSuggestions = emptyList(),
                englishSuggestionReplaceLength = 0
            )
        }
    }

    fun clearFlypyComposing() {
        host.performKeyFeedback(strong = false)
        clearComposing()
    }

    fun flushFlypyComposing() {
        val flushed = activeEngine.flush()
        if (flushed.isNotEmpty()) {
            host.commitDirectText(
                text = flushed,
                recordUndo = true,
                markManualEdit = true,
                playFeedback = false
            )
            markInlinePreeditReplacedByCommit()
            syncEngineStateToUi()
            predictionCoordinator.onWordCommitted(
                committedText = flushed,
                isComposing = false
            )
            refreshPostCommitEmojiSuggestions(flushed)
        } else {
            syncEngineStateToUi()
            predictionCoordinator.dismissPredictions(resetChain = false)
        }
    }

    fun toggleFlypyCandidateSheet() {
        host.performKeyFeedback(strong = false)
        val nextExpanded = !host.stateFlow.value.isFlypyCandidateSheetExpanded
        if (nextExpanded) {
            if (activeEngine.state.value.candidates.size < RimeInputEngine.INITIAL_EXPANDED_CANDIDATES) {
                activeEngine.requestMoreCandidates(RimeInputEngine.INITIAL_EXPANDED_CANDIDATES)
                syncEngineStateToUi()
            }
        } else {
            activeEngine.resetCandidateWindowToCompact()
        }
        host.stateFlow.update {
            it.copy(isFlypyCandidateSheetExpanded = nextExpanded)
        }
    }

    fun requestMoreCandidates(minCount: Int = 0) {
        activeEngine.requestMoreCandidates(minCount)
        syncEngineStateToUi()
    }

    fun insertSpace() {
        dismissT9QuickPunctuation()
        predictionCoordinator.onUserKeyPressed()
        val curr = host.stateFlow.value
        if (curr.tabMode == KeyboardTabMode.QWERTY && curr.isFlypyChineseMode && isComposing) {
            host.performKeyFeedback(strong = false)
            val prevCode = activeEngine.state.value.rawCode
            lastCommitDuringDispatch = ""
            clearInlinePreeditIfCodetableSpecialActionPending(activeEngine, candidateIndex = 0)
            val result = activeEngine.onKey(KeyInput.Space)
            val committed = (result as? EngineResult.Commit)?.text?.ifEmpty { null }
                ?: lastCommitDuringDispatch
            detectAndRecordSnippetHitIfMatched(prevCode, committed)
            handleEngineResult(result)
            return
        }
        predictionCoordinator.dismissPredictions(resetChain = true)
        host.stateFlow.update {
            it.copy(
                passiveMathResult = null,
                passiveMathExpression = null,
                passiveMathEndsWithEquals = false,
                englishSuggestions = emptyList(),
                englishSuggestionReplaceLength = 0
            )
        }
        if (tryCommitEnglishAutoCorrectDelimiter(" ")) {
            return
        }
        host.tryAutoLearnFromRecentEdit()
        observeTrailingEnglishBeforeDelimiterIfEligible()
        host.commitDirectText(" ", recordUndo = false, markManualEdit = false)
        (activeEngine as? CodetableEnhancedInputEngine)?.coordinator?.onIdleTextPassthrough(" ")
        refreshEnglishAutoCapState()
    }

    fun deleteBackward(repeatTick: Int = 0) {
        dismissT9QuickPunctuation()
        predictionCoordinator.onBackspacePressed()
        val curr = host.stateFlow.value
        if (curr.tabMode == KeyboardTabMode.QWERTY && curr.isFlypyChineseMode) {
            val composingStep = if (repeatTick > 0) {
                ImeLogic.computeComposingBackspaceStep(repeatTick)
            } else {
                1
            }
            val result = activeEngine.onKey(KeyInput.Backspace(count = composingStep))
            if (result != EngineResult.PassThrough) {
                host.performKeyFeedback(strong = false)
                syncEngineStateToUi()
                return
            }
            syncEngineStateToUi()
        }
        host.performKeyFeedback(strong = false)
        if (curr.isAiInlineInputActive) {
            if (!curr.isFlypyChineseMode) {
                val beforeForRevert = AiInlineInputEditor.textBeforeCursor(curr.aiInlineInputBuffer, curr.aiInlineInputCursor, 48)
                val revert = englishSmartTyper.onBackspace(beforeForRevert)
                if (revert != null) {
                    host.stateFlow.update { st ->
                        val (nextBuf, nextCur) = AiInlineInputEditor.replaceBeforeCursor(
                            buffer = st.aiInlineInputBuffer,
                            cursor = st.aiInlineInputCursor,
                            deleteBeforeLength = revert.deleteBeforeLength,
                            insertText = revert.restoredToken
                        )
                        st.copy(aiInlineInputBuffer = nextBuf, aiInlineInputCursor = nextCur)
                    }
                    refreshEnglishWordSuggestions()
                    refreshPassiveMathSuggestion()
                    refreshEnglishAutoCapState()
                    return
                }
            } else {
                englishSmartTyper.resetSession()
            }
            host.stateFlow.update { st ->
                val (nextBuf, nextCur) = AiInlineInputEditor.deleteBeforeCursor(st.aiInlineInputBuffer, st.aiInlineInputCursor)
                st.copy(aiInlineInputBuffer = nextBuf, aiInlineInputCursor = nextCur)
            }
            refreshEnglishWordSuggestions()
            refreshPassiveMathSuggestion()
            refreshEnglishAutoCapState()
            return
        }
        val ic = host.currentInputConnection() ?: return
        try {
            val selected = ic.getSelectedText(0)?.toString().orEmpty()
            if (selected.isNotEmpty()) {
                englishSmartTyper.resetSession()
                ic.commitText("", 1)
            } else {
                if (curr.tabMode == KeyboardTabMode.QWERTY && !curr.isFlypyChineseMode) {
                    val beforeForRevert = ic.getTextBeforeCursor(48, 0)?.toString().orEmpty()
                    val revert = englishSmartTyper.onBackspace(beforeForRevert)
                    if (revert != null) {
                        ic.beginBatchEdit()
                        ic.deleteSurroundingText(revert.deleteBeforeLength, 0)
                        ic.commitText(revert.restoredToken, 1)
                        ic.endBatchEdit()
                        host.recordManualEditTouch()
                        val restoredBefore = beforeForRevert
                            .dropLast(revert.deleteBeforeLength.coerceAtMost(beforeForRevert.length)) +
                            revert.restoredToken
                        refreshEnglishWordSuggestions()
                        refreshPassiveMathSuggestion()
                        refreshEnglishAutoCapState(overrideBeforeCursor = restoredBefore)
                        return
                    }
                } else {
                    englishSmartTyper.resetSession()
                }
                val before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
                val deleteLen = ImeLogic.computeBackspaceDeleteLength(before).coerceAtLeast(1)
                (activeEngine as? CodetableEnhancedInputEngine)?.coordinator?.onIdleBackspace(deleteLen)
                // Prefer standard KEYCODE_DEL so WeChat custom emoji spans ([微笑]), multi-codepoint
                // skin-tone/ZWJ emojis, and remote-desktop/canvas hosts (e.g. webtop) handle
                // single-tap atomic deletion properly; fall back to deleteSurroundingText if unhandled.
                val dispatchedDelKey = runCatching {
                    val downOk = ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
                    if (downOk) {
                        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
                    }
                    downOk
                }.getOrDefault(false)
                if (!dispatchedDelKey) {
                    ic.deleteSurroundingText(deleteLen, 0)
                }
            }
            host.recordManualEditTouch()
        } catch (_: Exception) {
        }
        refreshEnglishWordSuggestions()
        refreshPassiveMathSuggestion()
        refreshEnglishAutoCapState()
    }

    fun performEnterOrNewline(onRunEqualEqualAskAi: (String, String) -> Unit) {
        dismissT9QuickPunctuation()
        predictionCoordinator.onUserKeyPressed()
        val curr = host.stateFlow.value
        if (curr.tabMode == KeyboardTabMode.QWERTY && curr.isFlypyChineseMode && isComposing) {
            clearInlinePreeditIfCodetableSpecialActionPending(activeEngine)
            val res = activeEngine.onKey(KeyInput.Enter)
            when (res) {
                is EngineResult.Commit -> {
                    if (res.text.isNotEmpty()) {
                        predictionCoordinator.dismissPredictions(resetChain = true)
                        host.commitDirectText(
                            text = res.text,
                            recordUndo = true,
                            markManualEdit = true,
                            playFeedback = true
                        )
                        markInlinePreeditReplacedByCommit()
                        syncEngineStateToUi()
                    } else {
                        syncEngineStateToUi()
                    }
                    return
                }
                is EngineResult.Command -> {
                    syncEngineStateToUi()
                    predictionCoordinator.dismissPredictions(resetChain = true)
                    host.performKeyFeedback(strong = false)
                    host.executeDirectCommand(res.commandType)
                    return
                }
                is EngineResult.ExecuteCommitAction -> {
                    clearHostInlinePreedit()
                    syncEngineStateToUi()
                    predictionCoordinator.dismissPredictions(resetChain = true)
                    host.performKeyFeedback(strong = false)
                    host.executeCommitAction(res.action)
                    return
                }
                EngineResult.Consumed -> {
                    syncEngineStateToUi()
                    predictionCoordinator.dismissPredictions(resetChain = true)
                    host.performKeyFeedback(strong = false)
                    refreshPassiveMathSuggestion()
                    return
                }
                EngineResult.PassThrough -> {
                    syncEngineStateToUi()
                }
            }
        }

        observeTrailingEnglishBeforeDelimiterIfEligible()
        predictionCoordinator.dismissPredictions(resetChain = true)
        englishSmartTyper.resetSession()

        if (host.stateFlow.value.isAiInlineInputActive) {
            host.performKeyFeedback(strong = false)
            onSubmitAiInlineInput?.invoke()
            return
        }

        host.performKeyFeedback(strong = false)
        host.tryAutoLearnFromRecentEdit()

        val ic = host.currentInputConnection() ?: return
        val actionInfo = ImeLogic.resolveEnterAction(
            imeOptions = host.stateFlow.value.currentImeOptions,
            inputType = host.stateFlow.value.currentInputType
        )
        val actionId = actionInfo.performEditorActionId
        if (actionId != null) {
            val handled = try {
                ic.performEditorAction(actionId)
            } catch (_: Exception) {
                false
            }
            if (!handled) {
                ic.commitText("\n", 1)
            }
        } else {
            ic.commitText("\n", 1)
        }
        refreshEnglishAutoCapState()
    }

    fun handleEditorShortcutAction(action: EditorShortcutAction) {
        resetComposing()
        host.performHaptic(strong = true)
        val ic = host.currentInputConnection() ?: return
        val lang = AppStrings.resolveLang(safeSettings().appLanguage)
        when (action) {
            EditorShortcutAction.SELECT_ALL -> {
                runCatching { ic.performContextMenuAction(android.R.id.selectAll) }
                host.showQuickActionToast(AppStrings.pick(lang, "✓ 已全选", "✓ Selected All", "✓ 已全選"))
            }
            EditorShortcutAction.CUT -> {
                runCatching { ic.performContextMenuAction(android.R.id.cut) }
                host.recordManualEditTouch()
                host.syncSystemClipboardIfNeeded(allowFreshBanner = true)
                host.showQuickActionToast(AppStrings.pick(lang, "✓ 已剪切", "✓ Cut", "✓ 已剪下"))
            }
            EditorShortcutAction.COPY -> {
                runCatching { ic.performContextMenuAction(android.R.id.copy) }
                host.syncSystemClipboardIfNeeded(allowFreshBanner = true)
                host.showQuickActionToast(AppStrings.pick(lang, "✓ 已复制", "✓ Copied", "✓ 已複製"))
            }
            EditorShortcutAction.PASTE -> {
                val handled = runCatching {
                    ic.performContextMenuAction(android.R.id.paste)
                }.getOrDefault(false)
                if (!handled) {
                    val clipText = host.readSystemClipboardText()
                    if (clipText.isNotEmpty()) {
                        host.commitDirectText(
                            text = clipText,
                            recordUndo = true,
                            markManualEdit = true,
                            playFeedback = false
                        )
                    }
                } else {
                    host.recordManualEditTouch()
                }
                host.showQuickActionToast(AppStrings.pick(lang, "✓ 已粘贴", "✓ Pasted", "✓ 已貼上"))
            }
        }
        refreshEnglishAutoCapState()
    }

    fun commitSecondarySymbol(symbol: String, fromKeyGesture: Boolean = false) {
        if (symbol.isEmpty()) return
        dismissT9QuickPunctuation()
        val state = host.stateFlow.value
        val activeCustomId = codetableEnhancedEngine?.activeProfile?.schemaId.orEmpty()
        // Strictly scope Long-Press Z (`\``) wildcard reverse-lookup (`ji\`` / `\`bo`) ONLY to Xiaohe Yinxing
        if (
            QwertySecondaryKeyMap.shouldRouteBacktickToComposingEngine(
                symbol = symbol,
                inputScheme = state.activeInputScheme,
                isComposing = isComposing,
                isChineseMode = state.isFlypyChineseMode,
                activeCustomSchemaId = activeCustomId,
                fromKeyGesture = fromKeyGesture
            )
        ) {
            commitQwertyChar("`")
            return
        }

        if (isComposing) {
            flushFlypyComposing()
        }
        predictionCoordinator.onPunctuationCommitted()
        if (
            state.tabMode == KeyboardTabMode.QWERTY &&
            !state.isFlypyChineseMode &&
            symbol in setOf(".", ",", "!", "?", ";", ":")
        ) {
            if (tryCommitEnglishAutoCorrectDelimiter(symbol)) {
                return
            }
        } else {
            englishSmartTyper.onRegularInputCommitted()
        }
        host.commitDirectText(
            text = symbol,
            recordUndo = true,
            markManualEdit = true,
            playFeedback = true
        )
        refreshEnglishWordSuggestions()
        refreshPassiveMathSuggestion()
        refreshEnglishAutoCapState()
    }

    fun commitPairedSymbol(open: String, close: String) {
        dismissT9QuickPunctuation()
        if (isComposing) {
            flushFlypyComposing()
        }
        predictionCoordinator.onPunctuationCommitted()
        if (host.commitToAiInlineBufferIfActive("$open$close", cursorLeftOffset = close.length, playFeedback = true)) {
            return
        }
        host.performKeyFeedback(strong = false)
        val ic = host.currentInputConnection() ?: return
        val selected = host.readSelectedTextSafely()
        ic.beginBatchEdit()
        if (selected.isNotEmpty()) {
            ic.commitText("$open$selected$close", 1)
        } else {
            ic.commitText("$open$close", 1)
            val extracted = try {
                ic.getExtractedText(ExtractedTextRequest(), 0)
            } catch (_: Exception) {
                null
            }
            if (extracted != null && extracted.selectionStart >= close.length) {
                val cursorInside = extracted.selectionStart - close.length
                ic.setSelection(cursorInside, cursorInside)
            } else {
                val before = runCatching { ic.getTextBeforeCursor(4000, 0) }.getOrNull()
                if (before != null && before.length >= close.length) {
                    val cursorInside = before.length - close.length
                    ic.setSelection(cursorInside, cursorInside)
                } else {
                    repeat(close.length) {
                        runCatching {
                            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT))
                            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT))
                        }
                    }
                }
            }
        }
        ic.endBatchEdit()
        host.recordManualEditTouch()
    }

    fun insertPairedSymbol(left: String, right: String) {
        commitPairedSymbol(left, right)
    }

    fun moveCursorByChars(delta: Int) {
        if (delta == 0) return
        dismissT9QuickPunctuation()
        if (isComposing) {
            flushFlypyComposing()
        }
        host.performTieredHaptic(HapticTier.CURSOR_TICK)
        if (host.stateFlow.value.isAiInlineInputActive) {
            host.stateFlow.update { st ->
                st.copy(aiInlineInputCursor = AiInlineInputEditor.moveCursor(st.aiInlineInputBuffer, st.aiInlineInputCursor, delta))
            }
            return
        }
        val ic = host.currentInputConnection() ?: return
        val extracted = runCatching {
            ic.getExtractedText(ExtractedTextRequest(), 0)
        }.getOrNull()
        val fullText = extracted?.text
        if (extracted != null && fullText != null) {
            val baseCursor = extracted.selectionEnd.coerceIn(0, fullText.length)
            val target = (baseCursor + delta).coerceIn(0, fullText.length)
            if (target != baseCursor || extracted.selectionStart != extracted.selectionEnd) {
                runCatching { ic.setSelection(target, target) }
            }
            return
        }
        val keyCode = if (delta < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        val steps = abs(delta).coerceIn(1, 32)
        repeat(steps) {
            runCatching {
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            }
        }
    }

    companion object {
        /**
         * Determines whether the current host editor safely supports Android inline composing text
         * (`InputConnection.setComposingText`), automatically falling back to the floating keyboard
         * preedit capsule on incompatible terminals/code editors, `TYPE_NULL` / null `EditorInfo`,
         * password/URI/email fields, or `IME_FLAG_FORCE_ASCII` fields.
         *
         * Note: `TYPE_TEXT_FLAG_NO_SUGGESTIONS` and `TYPE_TEXT_VARIATION_FILTER` are intentionally
         * NOT rejected because QQ (`com.tencent.mobileqq`), WeChat, TIM, and many Chinese IM/search
         * editors set them solely to hide OS spellcheck underlines while fully supporting
         * `setComposingText` (and `syncHostInlinePreedit` still checks its boolean return value for
         * automatic fallback).
         */
        fun isInlinePreeditHostCompatible(
            targetPackage: String,
            inputType: Int,
            imeOptions: Int = 0
        ): Boolean {
            val cleanPkg = targetPackage.trim()
            if (cleanPkg.isNotEmpty() && cleanPkg in StreamingComposer.LIVE_WRITE_BLACKLIST_PACKAGES) {
                return false
            }
            if (inputType == InputType.TYPE_NULL) return false
            if (ImeLogic.isPasswordEditorInputType(inputType)) return false
            if ((imeOptions and EditorInfo.IME_FLAG_FORCE_ASCII) != 0) return false
            val cls = inputType and InputType.TYPE_MASK_CLASS
            if (cls != InputType.TYPE_CLASS_TEXT) return false
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            if (
                variation == InputType.TYPE_TEXT_VARIATION_URI ||
                variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
            ) {
                return false
            }
            return true
        }
    }
}
