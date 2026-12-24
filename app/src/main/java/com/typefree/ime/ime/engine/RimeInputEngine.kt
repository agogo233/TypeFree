package com.typefree.ime.ime.engine

import com.typefree.core.ime.enhancer.UserDirectCommandRegistry
import com.typefree.core.ime.enhancer.UserEnglishLexiconStore
import com.typefree.core.ime.profile.SchemaArchetype
import com.typefree.ime.data.DoublePinyinLayout
import com.typefree.ime.data.InputScheme
import com.typefree.ime.data.SnippetEntry
import com.typefree.ime.ime.flypy.FlypyCandidate
import com.typefree.rime.RimeBridge
import com.typefree.rime.RimeContextSnapshot
import com.typefree.rime.RimeSessionClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * [InputEngine] implementation backed by `:rime` ([RimeSessionClient] / [RimeBridge]) supporting:
 * - [InputScheme.RIME_PINYIN] (`rime_ice`, 雾凇全拼整句)
 * - [InputScheme.RIME_DOUBLE_PINYIN_FLYPY] (`double_pinyin_flypy`, 小鹤双拼整句)
 * - [InputScheme.RIME_CUSTOM] (`custom`, 用户导入的 Rime 方案包)
 *
 * Shares [CandidateMerger] with [FlypyInputEngine] so custom snippets (`;sd`, `;yx`, etc.),
 * dynamic date/time/weekday commands (`orq`, `ouj`, `oxq`), `;x` quick symbols (`;q -> ：“`),
 * and `;f` repeat commit behave identically across all input schemes.
 */
class RimeInputEngine(
    val rimeBridge: RimeSessionClient = RimeBridge(),
    initialScheme: InputScheme = InputScheme.RIME_PINYIN,
    var externalEnhancedSchemePredicate: (InputScheme) -> Boolean = { it == InputScheme.FLYPY_TABLE },
    var customSchemaIdProvider: () -> String = { "custom" },
    var customSchemaArchetypeProvider: () -> SchemaArchetype = { SchemaArchetype.SENTENCE_PINYIN },
    initialDoublePinyinLayout: DoublePinyinLayout = DoublePinyinLayout.FLYPY,
    var onEnsureSchemaDeployed: ((String) -> Boolean)? = null,
    var clipboardReader: () -> String = { "" },
    var userDirectCommandRegistry: UserDirectCommandRegistry? = null,
    var userEnglishLexiconStore: UserEnglishLexiconStore? = null,
    var personalEnglishAutoLearnEnabled: Boolean = false,
    var inlineSnippetCandidatesEnabled: Boolean = false
) : InputEngine {

    var inputScheme: InputScheme = initialScheme
        private set

    var doublePinyinLayout: DoublePinyinLayout = initialDoublePinyinLayout
        private set

    private data class T9FrozenCheckpoint(
        val frozenText: String,
        val frozenRaw: String,
        val consumedLocks: List<Pair<String, String>>
    )

    private var normalizedSnippets: List<SnippetEntry> = emptyList()
    private var currentRawCode: String = ""
    private var currentMaxCandidates: Int = DEFAULT_PAGE_SIZE
    private var t9PendingCommittedPrefix: String = ""
    private val t9LockedSegments: ArrayDeque<Pair<String, String>> = ArrayDeque()
    private val t9AutoFrozenStack: ArrayDeque<T9FrozenCheckpoint> = ArrayDeque()
    private var lastRimePreedit: String = ""
    private var lastT9TopText: String = ""
    private var lastT9TopComment: String = ""

    private val isT9Mode: Boolean
        get() = !isTemporaryXiaoheShuangpinActive && inputScheme == InputScheme.RIME_T9_PINYIN

    private fun allowsSemanticSnippetSuggestions(): Boolean = when (inputScheme) {
        InputScheme.RIME_PINYIN,
        InputScheme.RIME_DOUBLE_PINYIN_FLYPY,
        InputScheme.RIME_T9_PINYIN -> true
        InputScheme.FLYPY_TABLE -> false
        InputScheme.RIME_CUSTOM -> runCatching { customSchemaArchetypeProvider() }
            .getOrDefault(SchemaArchetype.FIXED_SHAPECODE) == SchemaArchetype.SENTENCE_PINYIN
    }

    var isTemporaryXiaoheShuangpinActive: Boolean = false
        private set

    var lastCommittedText: String = ""
        private set

    var isIncognito: Boolean = false
        private set

    var isFixedCandidateOrder: Boolean = false
        private set

    private val _state = MutableStateFlow(EngineState())
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    val isComposing: Boolean
        get() = currentRawCode.isNotEmpty() || t9PendingCommittedPrefix.isNotEmpty()

    init {
        if (!externalEnhancedSchemePredicate(initialScheme)) {
            applySchemeToBridge(initialScheme)
        }
    }

    fun setDoublePinyinLayout(layout: DoublePinyinLayout) {
        if (doublePinyinLayout == layout &&
            (inputScheme != InputScheme.RIME_DOUBLE_PINYIN_FLYPY || rimeBridge.activeSchemaId == layout.rimeSchemaId)
        ) {
            return
        }
        doublePinyinLayout = layout
        if (inputScheme == InputScheme.RIME_DOUBLE_PINYIN_FLYPY && !externalEnhancedSchemePredicate(inputScheme)) {
            applySchemeToBridge(inputScheme)
            clear()
        }
    }

    fun setInputScheme(
        scheme: InputScheme,
        layout: DoublePinyinLayout = doublePinyinLayout,
        forceReapply: Boolean = false
    ) {
        isTemporaryXiaoheShuangpinActive = false
        doublePinyinLayout = layout
        if (externalEnhancedSchemePredicate(scheme)) {
            inputScheme = scheme
            currentRawCode = ""
            resetT9TransientState()
            currentMaxCandidates = DEFAULT_PAGE_SIZE
            _state.value = EngineState()
            return
        }
        val targetSchema = resolveSchemaId(scheme)
        if (!forceReapply && inputScheme == scheme && rimeBridge.activeSchemaId == targetSchema) {
            return
        }
        inputScheme = scheme
        applySchemeToBridge(scheme)
        clear()
    }

    fun activateTemporaryXiaoheShuangpin(
        incognito: Boolean = isIncognito,
        fixedCandidateOrder: Boolean = false
    ): Boolean {
        val targetSchema = DoublePinyinLayout.FLYPY.rimeSchemaId
        rimeBridge.setOption("_temp_incognito", incognito)
        rimeBridge.setOption("_temp_fixed_order", fixedCandidateOrder)
        var entered = rimeBridge.enterTempSchema(targetSchema)
        if (!entered) {
            val deployedViaManager = onEnsureSchemaDeployed?.invoke(targetSchema) == true
            if (!deployedViaManager && rimeBridge.isNativeLoaded && rimeBridge.isDeployed) {
                rimeBridge.deploy(targetSchema)
            }
            rimeBridge.setOption("_temp_incognito", incognito)
            rimeBridge.setOption("_temp_fixed_order", fixedCandidateOrder)
            entered = rimeBridge.enterTempSchema(targetSchema)
        }
        if (!entered && rimeBridge.activeSchemaId != targetSchema) {
            return false
        }
        // When running on non-JNI mock RimeSessionClient (where enterTempSchema delegates to selectSchema),
        // also set standard session options so unit-test mocks reflect active user-dict & dynamic ordering.
        if (!rimeBridge.isNativeLoaded) {
            rimeBridge.setOption("_incognito", incognito)
            rimeBridge.setOption("enable_user_dict", !incognito)
            rimeBridge.setOption("fixed_candidate_order", fixedCandidateOrder)
        }
        isTemporaryXiaoheShuangpinActive = true
        currentRawCode = ""
        resetT9TransientState()
        currentMaxCandidates = DEFAULT_PAGE_SIZE
        rimeBridge.pageSize = DEFAULT_PAGE_SIZE
        _state.value = EngineState()
        return true
    }

    fun deactivateTemporaryXiaoheShuangpin(restoreSchemaId: String = "flypy") {
        if (!isTemporaryXiaoheShuangpinActive) return
        isTemporaryXiaoheShuangpinActive = false
        currentRawCode = ""
        resetT9TransientState()
        currentMaxCandidates = DEFAULT_PAGE_SIZE
        _state.value = EngineState()
        rimeBridge.exitTempSchema(restoreSchemaId)
    }

    private fun resetT9TransientState() {
        t9PendingCommittedPrefix = ""
        t9LockedSegments.clear()
        t9AutoFrozenStack.clear()
        lastRimePreedit = ""
        lastT9TopText = ""
        lastT9TopComment = ""
    }

    private fun resolveSchemaId(scheme: InputScheme): String {
        return when (scheme) {
            InputScheme.RIME_T9_PINYIN -> "t9"
            InputScheme.RIME_DOUBLE_PINYIN_FLYPY -> doublePinyinLayout.rimeSchemaId
            InputScheme.RIME_CUSTOM -> customSchemaIdProvider().ifBlank { "custom" }
            else -> "rime_ice"
        }
    }

    private fun applySchemeToBridge(scheme: InputScheme) {
        val targetSchema = resolveSchemaId(scheme)
        val selected = rimeBridge.selectSchema(targetSchema)
        if (!selected) {
            val deployedViaManager = onEnsureSchemaDeployed?.invoke(targetSchema) == true
            if (!deployedViaManager && rimeBridge.isNativeLoaded && rimeBridge.isDeployed) {
                rimeBridge.deploy(targetSchema)
                rimeBridge.selectSchema(targetSchema)
            } else if (deployedViaManager && rimeBridge.activeSchemaId != targetSchema) {
                rimeBridge.selectSchema(targetSchema)
            }
        }
        applySessionOptions()
    }

    private var syncedIncognitoToBridge: Boolean? = null
    private var syncedFixedOrderToBridge: Boolean? = null

    private fun applySessionOptions() {
        rimeBridge.setOption("_incognito", isIncognito)
        rimeBridge.setOption("enable_user_dict", !isIncognito)
        rimeBridge.setOption("fixed_candidate_order", isFixedCandidateOrder)
        syncedIncognitoToBridge = isIncognito
        syncedFixedOrderToBridge = isFixedCandidateOrder
    }

    override fun updateSnippets(snippets: List<SnippetEntry>, nowMillis: Long) {
        normalizedSnippets = CandidateMerger.normalizeSnippets(snippets)
        if (currentRawCode.isNotEmpty()) {
            syncState(nowMillis)
        }
    }

    override fun recordExternalCommit(text: String) {
        if (text.isNotBlank()) {
            lastCommittedText = text
        }
    }

    override fun requestMoreCandidates(minCount: Int) {
        val target = resolveNextCandidateLimit(currentMaxCandidates, minCount)
        if (target == currentMaxCandidates && rimeBridge.pageSize == target) return
        currentMaxCandidates = target
        rimeBridge.pageSize = target
        if (currentRawCode.isNotEmpty()) {
            syncState()
        }
    }

    override fun resetCandidateWindowToCompact() {
        if (currentMaxCandidates > DEFAULT_PAGE_SIZE) {
            currentMaxCandidates = DEFAULT_PAGE_SIZE
            rimeBridge.pageSize = DEFAULT_PAGE_SIZE
        }
    }

    override fun setIncognitoMode(incognito: Boolean) {
        isIncognito = incognito
        if (isTemporaryXiaoheShuangpinActive) {
            rimeBridge.setOption("_temp_incognito", incognito)
        }
        if (externalEnhancedSchemePredicate(inputScheme)) return
        if (syncedIncognitoToBridge == incognito) return
        syncedIncognitoToBridge = incognito
        rimeBridge.setOption("_incognito", incognito)
        rimeBridge.setOption("enable_user_dict", !incognito)
        if (currentRawCode.isNotEmpty()) {
            syncState()
        }
    }

    override fun setFixedCandidateOrder(fixedOrder: Boolean?) {
        val resolved = fixedOrder ?: false
        isFixedCandidateOrder = resolved
        if (externalEnhancedSchemePredicate(inputScheme)) return
        if (syncedFixedOrderToBridge == resolved) return
        syncedFixedOrderToBridge = resolved
        rimeBridge.setOption("fixed_candidate_order", resolved)
        if (currentRawCode.isNotEmpty()) {
            syncState()
        }
    }

    override fun onKey(key: KeyInput): EngineResult {
        return when (key) {
            is KeyInput.CharKey -> onCharInput(key.char, key.nowMillis)
            is KeyInput.Backspace -> onBackspace(key.nowMillis, key.count)
            KeyInput.Space -> onSpace()
            KeyInput.Enter -> onEnter()
            is KeyInput.CommaOrPeriod -> onCommaOrPeriod(key.isComma, key.commaPeriodQuickSelect)
        }
    }

    override fun select(index: Int): EngineResult {
        val cands = _state.value.candidates
        val picked = cands.getOrNull(index) ?: return EngineResult.Consumed
        if (picked.directCommand != null) {
            clear()
            return EngineResult.Command(picked.directCommand)
        }
        if (picked.directCommitAction != null) {
            clear()
            return EngineResult.ExecuteCommitAction(picked.directCommitAction)
        }
        if (picked.isPersonalEnglish) {
            val finalOut = t9PendingCommittedPrefix + picked.text
            clear()
            lastCommittedText = finalOut
            if (!isIncognito && personalEnglishAutoLearnEnabled) {
                userEnglishLexiconStore?.observeCommittedText(
                    rawText = picked.text,
                    fromChineseRawEnter = false
                )
            }
            return EngineResult.Commit(finalOut, remainComposing = false)
        }
        if (!currentRawCode.startsWith(";") && !currentRawCode.startsWith("/")) {
            val dynCmds = CandidateMerger.dynamicCommandCandidates(currentRawCode)
            val prefixCount = CandidateMerger.exactSnippetsForCode(
                code = currentRawCode,
                normalizedSnippets = normalizedSnippets,
                allowSlashAlias = inlineSnippetCandidatesEnabled || dynCmds.isNotEmpty(),
                clipboardText = safeClipboardText(),
                incognito = isIncognito,
                lastCommittedText = lastCommittedText
            ).size +
                dynCmds.size +
                cands.subList(0, index).count { it.isPersonalEnglish }
            val rimeIdx = index - prefixCount
            if (rimeIdx >= 0) {
                val committed = rimeBridge.selectCandidate(rimeIdx)
                val afterCtx = rimeBridge.getContext(currentMaxCandidates)
                if (committed == null && afterCtx.rawInput.isNotEmpty() && afterCtx.candidates.isNotEmpty()) {
                    // Partial segment selection in multi-syllable composition: stay composing remaining syllables
                    currentRawCode = afterCtx.rawInput
                    syncState(preloadedCtx = afterCtx)
                    return EngineResult.Consumed
                }
                val finalOut = t9PendingCommittedPrefix + (committed?.takeIf { it.isNotEmpty() } ?: picked.text)
                clear()
                lastCommittedText = finalOut
                return EngineResult.Commit(finalOut, remainComposing = false)
            }
        }
        val finalOut = t9PendingCommittedPrefix + picked.text
        val leftOffset = picked.cursorLeftOffset
        clear()
        lastCommittedText = finalOut
        return EngineResult.Commit(finalOut, remainComposing = false, cursorLeftOffset = leftOffset)
    }

    private fun safeClipboardText(): String =
        if (isIncognito) "" else runCatching { clipboardReader() }.getOrDefault("")

    /**
     * Locks the leading unlocked T9 digit span into an explicit Pinyin syllable (e.g. `64426` + `"mi"` -> `"mi'426"`).
     * Works both from the beginning of a sentence and after partial candidate selection.
     */
    fun lockT9Syllable(syllable: String, nowMillis: Long = System.currentTimeMillis()): EngineResult {
        if (!isT9Mode || currentRawCode.isEmpty()) return EngineResult.Consumed
        val cleanSyl = syllable.trim().lowercase().filter { it in 'a'..'z' }
        if (cleanSyl.isEmpty()) return EngineResult.Consumed
        val sylDigits = T9PinyinHelper.syllableToDigits(cleanSyl)
        if (sylDigits.isEmpty()) return EngineResult.Consumed

        val (inCompPrefix, tailCode) = T9PinyinHelper.splitRimePreedit(
            lastRimePreedit.ifEmpty { rimeBridge.getContext(1).preedit }
        )
        val workCode = if (inCompPrefix.isNotEmpty()) {
            t9PendingCommittedPrefix += inCompPrefix
            t9LockedSegments.clear()
            t9AutoFrozenStack.clear()
            tailCode.replace(" ", "")
        } else {
            currentRawCode
        }

        val firstDigitIdx = workCode.indexOfFirst { it in '2'..'9' }
        if (firstDigitIdx < 0) return EngineResult.Consumed

        // Consume exactly sylDigits.length digits starting from firstDigitIdx (skipping any delimiter `'`)
        var cursor = firstDigitIdx
        var matched = 0
        while (cursor < workCode.length && matched < sylDigits.length) {
            val ch = workCode[cursor]
            if (ch == '\'') {
                cursor++
                continue
            }
            if (ch != sylDigits[matched]) {
                return EngineResult.Consumed
            }
            matched++
            cursor++
        }
        if (matched != sylDigits.length) return EngineResult.Consumed

        val rawPrefix = workCode.substring(0, firstDigitIdx)
        val normalizedPrefix = if (rawPrefix.isNotEmpty() && !rawPrefix.endsWith('\'')) {
            "$rawPrefix'"
        } else {
            rawPrefix
        }
        val rawSuffix = workCode.substring(cursor).trimStart('\'')
        val rebuilt = buildString {
            append(normalizedPrefix)
            append(cleanSyl)
            if (rawSuffix.isNotEmpty()) {
                append('\'')
                append(rawSuffix)
            }
        }

        t9LockedSegments.addLast(cleanSyl to sylDigits)
        currentRawCode = rebuilt
        rimeBridge.clearComposition()
        rimeBridge.processKeyText(rebuilt)
        syncState(nowMillis)
        return EngineResult.Consumed
    }

    override fun clear() {
        val wasComposing = currentRawCode.isNotEmpty() || t9PendingCommittedPrefix.isNotEmpty()
        currentRawCode = ""
        resetT9TransientState()
        currentMaxCandidates = DEFAULT_PAGE_SIZE
        if (!externalEnhancedSchemePredicate(inputScheme) || wasComposing) {
            rimeBridge.pageSize = DEFAULT_PAGE_SIZE
            rimeBridge.clearComposition()
        }
        _state.value = EngineState()
    }

    override fun flush(): String {
        if (currentRawCode.isEmpty() && t9PendingCommittedPrefix.isEmpty()) return ""
        val prefix = t9PendingCommittedPrefix
        val cands = _state.value.candidates
        if (cands.isNotEmpty()) {
            if (!currentRawCode.startsWith(";") && !currentRawCode.startsWith("/")) {
                val committed = rimeBridge.commitComposition()
                if (!committed.isNullOrEmpty()) {
                    val full = prefix + committed
                    clear()
                    lastCommittedText = full
                    return full
                }
            }
            val top = cands.first()
            if (top.directCommand != null || top.directCommitAction != null) {
                val raw = prefix + currentRawCode
                clear()
                return raw
            }
            val firstText = prefix + top.text
            clear()
            lastCommittedText = firstText
            return firstText
        }
        val raw = prefix + currentRawCode
        clear()
        lastCommittedText = raw
        return raw
    }

    private fun onCharInput(ch: Char, nowMillis: Long): EngineResult {
        // 0. Slash (`/`): idle enters `/xx` snippet mode (on both 26-key and T9!), `//` commits literal `/`
        if (ch == '/') {
            return when {
                currentRawCode.isEmpty() && t9PendingCommittedPrefix.isEmpty() -> {
                    currentRawCode = "/"
                    rimeBridge.clearComposition()
                    syncState(nowMillis)
                    EngineResult.Consumed
                }
                currentRawCode == "/" -> {
                    clear()
                    lastCommittedText = "/"
                    EngineResult.Commit("/", remainComposing = false)
                }
                else -> {
                    val pushed = flush()
                    val out = pushed + '/'
                    lastCommittedText = out
                    EngineResult.Commit(out, remainComposing = false)
                }
            }
        }

        // 0b. Active `/xx` custom snippet mode (accepts `a-z` on 26-key/T9-strip and `2-9` digits on T9)
        if (currentRawCode.startsWith("/")) {
            if (ch in 'a'..'z' || ch in 'A'..'Z' || (isT9Mode && T9PinyinHelper.isT9Digit(ch))) {
                if (currentRawCode.length < 16) {
                    currentRawCode += ch.lowercaseChar()
                    syncState(nowMillis)
                }
                return EngineResult.Consumed
            }
            if ((ch == ';' || ch == '；') && currentRawCode.length > 1) {
                return when {
                    _state.value.candidates.size >= 2 -> select(1)
                    _state.value.candidates.size == 1 -> select(0)
                    else -> {
                        clear()
                        EngineResult.Consumed
                    }
                }
            }
            if (currentRawCode == "/") {
                clear()
                val out = "/$ch"
                lastCommittedText = out
                return EngineResult.Commit(out, remainComposing = false)
            }
            val pushed = flush()
            val out = pushed + ch
            if (out.isNotBlank()) lastCommittedText = out
            return EngineResult.Commit(out, remainComposing = false)
        }

        // T9 9-key Pinyin mode: route digits `2-9` and syllable delimiter `'` directly into Rime `t9` schema;
        // any other character (punctuation, symbols, 0/1) flushes active composition and commits directly.
        if (isT9Mode) {
            if (rimeBridge.activeSchemaId != "t9") {
                applySchemeToBridge(InputScheme.RIME_T9_PINYIN)
            }
            if (T9PinyinHelper.isT9Digit(ch) || (ch == '\'' && currentRawCode.isNotEmpty())) {
                if (ch == '\'' && currentRawCode.endsWith('\'')) {
                    return EngineResult.Consumed
                }
                if (T9PinyinHelper.isT9Digit(ch) && currentRawCode.length >= T9_SLIDING_FREEZE_TRIGGER_LEN) {
                    maybeFreezeLeadingT9Clause()
                }
                if (currentRawCode.length >= MAX_RIME_INPUT_LENGTH) {
                    return EngineResult.Consumed
                }
                // Auto-insert separator if appending a digit immediately after a locked letter syllable (e.g. "ni" + '4' -> "ni'4")
                if (T9PinyinHelper.isT9Digit(ch) && currentRawCode.lastOrNull() in 'a'..'z') {
                    currentRawCode += '\''
                    rimeBridge.processKey('\''.code, 0)
                }
                currentRawCode += ch
                rimeBridge.processKey(ch.code, 0)
                val autoCommit = rimeBridge.getCommit()
                if (!autoCommit.isNullOrEmpty()) {
                    val afterCtx = rimeBridge.getContext(currentMaxCandidates)
                    if (afterCtx.rawInput.isEmpty()) {
                        val full = t9PendingCommittedPrefix + autoCommit
                        clear()
                        lastCommittedText = full
                        return EngineResult.Commit(full, remainComposing = false)
                    }
                    syncState(nowMillis, preloadedCtx = afterCtx)
                    return EngineResult.Consumed
                }
                syncState(nowMillis)
                return EngineResult.Consumed
            }
            val pushed = flush()
            val out = pushed + ch
            if (out.isNotBlank()) {
                lastCommittedText = out
            }
            return EngineResult.Commit(out, remainComposing = false)
        }

        val isSemicolonShuangpinRhyme = ch == ';' &&
            inputScheme == InputScheme.RIME_DOUBLE_PINYIN_FLYPY &&
            doublePinyinLayout.usesSemicolonKey &&
            currentRawCode.isNotEmpty() &&
            !currentRawCode.startsWith(";") &&
            !currentRawCode.startsWith("/")

        // 1. Semicolon (`;` / `；`) — Quick-symbol prefix when idle, secondary select (`分号次选`) when composing
        //    (except in Microsoft / Sogou / Ziguang Shuangpin where `;` is the `ing` / `uai` phonetic rhyme key).
        if ((ch == ';' || ch == '；') && !isSemicolonShuangpinRhyme) {
            return when {
                currentRawCode.isEmpty() -> {
                    currentRawCode = ";"
                    rimeBridge.clearComposition()
                    syncState(nowMillis)
                    EngineResult.Consumed
                }
                currentRawCode == ";" -> {
                    // Align with Desktop & Codetable OverlaySymbolController: `;;` commits `；` (not `：`)
                    val semiCommit = "；"
                    clear()
                    lastCommittedText = semiCommit
                    EngineResult.Commit(semiCommit, remainComposing = false)
                }
                _state.value.candidates.size >= 2 -> {
                    select(1)
                }
                else -> {
                    val pushed = flush()
                    currentRawCode = ";"
                    rimeBridge.clearComposition()
                    syncState(nowMillis)
                    if (pushed.isNotEmpty()) {
                        lastCommittedText = pushed
                        EngineResult.Commit(pushed, remainComposing = true)
                    } else {
                        EngineResult.Consumed
                    }
                }
            }
        }

        // 2. Uppercase letters (`Shift` / `Caps Lock`): flush active composition + commit uppercase letter
        if (ch in 'A'..'Z') {
            val pushed = flush()
            val out = pushed + ch
            lastCommittedText = out
            return EngineResult.Commit(out, remainComposing = false)
        }

        // 3. Semicolon quick symbols (`;q -> ：“`, `;w -> ？`), `;f` repeat, and `;xx` custom snippets
        if (currentRawCode.startsWith(";")) {
            if (ch !in 'a'..'z') {
                val pushed = flush()
                val out = pushed + ch
                if (out.isNotBlank()) lastCommittedText = out
                return EngineResult.Commit(out, remainComposing = false)
            }
            if (currentRawCode.length >= 6) {
                val pushed = flush()
                val follow = onCharInput(ch, nowMillis)
                return mergePushedWithFollowUp(pushed, follow)
            }
            val nextCode = currentRawCode + ch
            val nextCands = CandidateMerger.mergeCandidates(
                rawCode = nextCode,
                engineCandidates = emptyList(),
                normalizedSnippets = normalizedSnippets,
                lastCommittedText = lastCommittedText,
                nowMillis = nowMillis,
                includeBuiltInQuickSymbols = true,
                clipboardText = safeClipboardText(),
                incognito = isIncognito
            )
            val hasMoreSnippet = CandidateMerger.hasCustomSnippetContinuation(nextCode, normalizedSnippets)
            return when {
                nextCands.size == 1 && !hasMoreSnippet -> {
                    val only = nextCands[0]
                    if (only.directCommand != null) {
                        clear()
                        EngineResult.Command(only.directCommand)
                    } else if (only.directCommitAction != null) {
                        clear()
                        EngineResult.ExecuteCommitAction(only.directCommitAction)
                    } else {
                        val committed = only.text
                        clear()
                        lastCommittedText = committed
                        EngineResult.Commit(committed, remainComposing = false, cursorLeftOffset = only.cursorLeftOffset)
                    }
                }
                nextCands.isEmpty() && !hasMoreSnippet -> {
                    if (currentRawCode == ";") {
                        clear()
                        EngineResult.Consumed
                    } else {
                        val pushed = flush()
                        val follow = onCharInput(ch, nowMillis)
                        mergePushedWithFollowUp(pushed, follow)
                    }
                }
                else -> {
                    currentRawCode = nextCode
                    syncState(nowMillis)
                    EngineResult.Consumed
                }
            }
        }

        // 4. Standard Rime input (`a-z`, syllable separator `'`, and `;` rhyme in MSPY/Sogou/Ziguang Shuangpin)
        if (ch in 'a'..'z' || (ch == '\'' && currentRawCode.isNotEmpty()) || isSemicolonShuangpinRhyme) {
            if (currentRawCode.length >= MAX_RIME_INPUT_LENGTH) {
                return EngineResult.Consumed
            }
            currentRawCode += ch
            rimeBridge.processKey(ch.code, 0)
            val autoCommit = rimeBridge.getCommit()
            if (!autoCommit.isNullOrEmpty()) {
                val afterCtx = rimeBridge.getContext(currentMaxCandidates)
                if (afterCtx.rawInput.isEmpty()) {
                    clear()
                    lastCommittedText = autoCommit
                    return EngineResult.Commit(autoCommit, remainComposing = false)
                }
                syncState(nowMillis, preloadedCtx = afterCtx)
                return EngineResult.Consumed
            }
            syncState(nowMillis)
            return EngineResult.Consumed
        }

        // 5. Other characters: flush active candidate + commit character directly
        val pushed = flush()
        val out = pushed + ch
        if (out.isNotBlank()) {
            lastCommittedText = out
        }
        return EngineResult.Commit(out, remainComposing = false)
    }

    private fun onBackspace(nowMillis: Long, count: Int = 1): EngineResult {
        val steps = count.coerceAtLeast(1)
        if (currentRawCode.isEmpty() && t9PendingCommittedPrefix.isEmpty()) return EngineResult.PassThrough
        if (currentRawCode.startsWith(";") || currentRawCode.startsWith("/")) {
            currentRawCode = currentRawCode.dropLast(steps.coerceAtMost(currentRawCode.length))
            if (currentRawCode.isEmpty()) {
                clear()
            } else {
                syncState(nowMillis)
            }
            return EngineResult.Consumed
        }
        if (isT9Mode) {
            return if (steps > 1) {
                onT9MultiBackspace(steps, nowMillis)
            } else {
                onT9Backspace(nowMillis)
            }
        }

        if (steps > 1) {
            val nextRaw = currentRawCode.dropLast(steps.coerceAtMost(currentRawCode.length))
            if (nextRaw.isEmpty()) {
                clear()
            } else {
                currentRawCode = nextRaw
                rimeBridge.clearComposition()
                rimeBridge.processKeyText(nextRaw)
                syncState(nowMillis)
            }
            return EngineResult.Consumed
        }

        rimeBridge.processKey(RimeBridge.XK_BackSpace, 0)
        val afterCtx = rimeBridge.getContext(currentMaxCandidates)
        val nextRaw = afterCtx.rawInput.ifEmpty { currentRawCode.dropLast(1) }
        if (nextRaw.isEmpty() && afterCtx.preedit.isEmpty()) {
            clear()
        } else {
            currentRawCode = nextRaw
            syncState(nowMillis, preloadedCtx = afterCtx)
        }
        return EngineResult.Consumed
    }

    private fun popAndThawLastT9Checkpoint(): Boolean {
        if (t9AutoFrozenStack.isEmpty()) return false
        val ckpt = t9AutoFrozenStack.removeLast()
        if (t9PendingCommittedPrefix.endsWith(ckpt.frozenText)) {
            t9PendingCommittedPrefix = t9PendingCommittedPrefix.dropLast(ckpt.frozenText.length)
        } else {
            t9PendingCommittedPrefix = t9PendingCommittedPrefix.dropLast(
                ckpt.frozenText.length.coerceAtMost(t9PendingCommittedPrefix.length)
            )
        }
        for (lock in ckpt.consumedLocks.asReversed()) {
            t9LockedSegments.addFirst(lock)
        }
        currentRawCode = if (currentRawCode.isEmpty()) {
            ckpt.frozenRaw
        } else {
            "${ckpt.frozenRaw}'$currentRawCode"
        }
        return true
    }

    private fun replayT9RawCode(nowMillis: Long) {
        rimeBridge.clearComposition()
        if (currentRawCode.isNotEmpty()) {
            rimeBridge.processKeyText(currentRawCode)
        }
        if (currentRawCode.isEmpty() && t9PendingCommittedPrefix.isEmpty()) {
            clear()
        } else {
            syncState(nowMillis)
        }
    }

    private fun onT9Backspace(nowMillis: Long): EngineResult {
        var thawedFromEmpty = false
        if (currentRawCode.isEmpty()) {
            if (popAndThawLastT9Checkpoint()) {
                thawedFromEmpty = true
            } else if (t9PendingCommittedPrefix.isNotEmpty()) {
                t9PendingCommittedPrefix = t9PendingCommittedPrefix.dropLast(1)
                if (t9PendingCommittedPrefix.isEmpty()) {
                    clear()
                } else {
                    syncState(nowMillis)
                }
                return EngineResult.Consumed
            } else {
                return EngineResult.PassThrough
            }
        }

        // 1. If Rime holds a partial Chinese selection inside active preedit (e.g. "今天8426 74"),
        // let Rime natively undo that partial selection first (reuses cached lastRimePreedit with 0 extra JNI call).
        if (!thawedFromEmpty) {
            val (inCompPrefix, _) = T9PinyinHelper.splitRimePreedit(lastRimePreedit)
            if (inCompPrefix.isNotEmpty()) {
                rimeBridge.processKey(RimeBridge.XK_BackSpace, 0)
                val afterCtx = rimeBridge.getContext(currentMaxCandidates)
                currentRawCode = afterCtx.rawInput.ifEmpty { currentRawCode }
                syncState(nowMillis, preloadedCtx = afterCtx)
                return EngineResult.Consumed
            }
        }

        // 2. If the composition ends right on a locked left-rail syllable (no trailing digits after it),
        // unlock that syllable back to its original T9 digits so accidental taps undo cleanly.
        val trimmedCode = currentRawCode.trimEnd('\'')
        if (t9LockedSegments.isNotEmpty() && trimmedCode.isNotEmpty() && trimmedCode.last() in 'a'..'z') {
            val (lockedSyl, origDigits) = t9LockedSegments.last()
            if (trimmedCode.endsWith(lockedSyl)) {
                t9LockedSegments.removeLast()
                val base = trimmedCode.dropLast(lockedSyl.length)
                currentRawCode = base + origDigits
                replayT9RawCode(nowMillis)
                return EngineResult.Consumed
            }
        }

        if (thawedFromEmpty) {
            currentRawCode = trimmedCode.dropLast(1).trimEnd('\'')
            if (currentRawCode.isEmpty() && t9AutoFrozenStack.isNotEmpty()) {
                popAndThawLastT9Checkpoint()
            }
            replayT9RawCode(nowMillis)
            return EngineResult.Consumed
        }

        // 3. Otherwise delete the trailing key from Rime; also prune an orphaned trailing `'` after a locked syllable.
        rimeBridge.processKey(RimeBridge.XK_BackSpace, 0)
        var afterCtx = rimeBridge.getContext(currentMaxCandidates)
        var nextRaw = afterCtx.rawInput.ifEmpty { currentRawCode.dropLast(1) }
        if (nextRaw.endsWith('\'') && t9LockedSegments.isNotEmpty()) {
            rimeBridge.processKey(RimeBridge.XK_BackSpace, 0)
            afterCtx = rimeBridge.getContext(currentMaxCandidates)
            nextRaw = afterCtx.rawInput.ifEmpty { nextRaw.dropLast(1) }
        }
        if (nextRaw.isEmpty() && afterCtx.preedit.isEmpty()) {
            currentRawCode = ""
            if (popAndThawLastT9Checkpoint()) {
                replayT9RawCode(nowMillis)
            } else if (t9PendingCommittedPrefix.isNotEmpty()) {
                syncState(nowMillis)
            } else {
                clear()
            }
        } else {
            currentRawCode = nextRaw
            syncState(nowMillis, preloadedCtx = afterCtx)
        }
        return EngineResult.Consumed
    }

    private fun onT9MultiBackspace(steps: Int, nowMillis: Long): EngineResult {
        var remaining = steps.coerceAtLeast(1)
        val (inCompPrefix, _) = T9PinyinHelper.splitRimePreedit(lastRimePreedit)
        if (inCompPrefix.isNotEmpty() && currentRawCode.isNotEmpty()) {
            // Undo Rime in-composition selection first as 1 logical step, keeping full raw input
            remaining -= 1
        }
        while (remaining > 0) {
            if (currentRawCode.isEmpty()) {
                if (!popAndThawLastT9Checkpoint()) {
                    if (t9PendingCommittedPrefix.isNotEmpty()) {
                        val dropP = minOf(remaining, t9PendingCommittedPrefix.length)
                        t9PendingCommittedPrefix = t9PendingCommittedPrefix.dropLast(dropP)
                        remaining -= dropP
                    }
                    break
                }
            }
            currentRawCode = currentRawCode.trimEnd('\'')
            if (currentRawCode.isEmpty()) continue

            if (t9LockedSegments.isNotEmpty() && currentRawCode.last() in 'a'..'z') {
                val (lockedSyl, origDigits) = t9LockedSegments.last()
                if (currentRawCode.endsWith(lockedSyl)) {
                    t9LockedSegments.removeLast()
                    currentRawCode = currentRawCode.dropLast(lockedSyl.length) + origDigits
                    remaining -= 1
                    continue
                }
            }

            val lastQuote = currentRawCode.lastIndexOf('\'')
            val tailSpan = if (lastQuote >= 0) currentRawCode.length - lastQuote - 1 else currentRawCode.length
            val dropN = minOf(remaining, tailSpan.coerceAtLeast(1))
            currentRawCode = currentRawCode.dropLast(dropN).trimEnd('\'')
            remaining -= dropN

            if (currentRawCode.isEmpty() && t9AutoFrozenStack.isNotEmpty()) {
                popAndThawLastT9Checkpoint()
            }
        }
        replayT9RawCode(nowMillis)
        return EngineResult.Consumed
    }

    /**
     * Bounds the active `librime` T9 syllable graph to `<= ~28` characters (`~9` syllables) during
     * ultra-long 50–100+ digit continuous typing by freezing the leading clause into [t9PendingCommittedPrefix]
     * and pushing a reversible [T9FrozenCheckpoint] onto [t9AutoFrozenStack].
     */
    private fun maybeFreezeLeadingT9Clause() {
        val (inCompPrefix, tailRaw) = T9PinyinHelper.splitRimePreedit(lastRimePreedit)
        if (inCompPrefix.isNotEmpty()) {
            val cleanTail = tailRaw.replace(" ", "").trimStart('\'')
            if (cleanTail.isNotEmpty() && cleanTail.length < currentRawCode.length) {
                t9PendingCommittedPrefix += inCompPrefix
                t9LockedSegments.clear()
                t9AutoFrozenStack.clear()
                currentRawCode = cleanTail
                rimeBridge.clearComposition()
                rimeBridge.processKeyText(cleanTail)
                val refreshed = rimeBridge.getContext(1)
                lastRimePreedit = refreshed.preedit
                lastT9TopText = refreshed.candidates.firstOrNull()?.text.orEmpty()
                lastT9TopComment = refreshed.candidates.firstOrNull()?.comment.orEmpty()
            }
        }
        if (currentRawCode.length < T9_SLIDING_FREEZE_TRIGGER_LEN) return

        val split = computeT9LeadingClauseSplit(
            rawCode = currentRawCode,
            topText = lastT9TopText,
            topComment = lastT9TopComment
        ) ?: return

        val poppedLocks = ArrayList<Pair<String, String>>(split.consumedLockCount)
        repeat(minOf(split.consumedLockCount, t9LockedSegments.size)) {
            poppedLocks.add(t9LockedSegments.removeFirst())
        }
        t9AutoFrozenStack.addLast(
            T9FrozenCheckpoint(
                frozenText = split.frozenText,
                frozenRaw = split.frozenRaw,
                consumedLocks = poppedLocks
            )
        )
        t9PendingCommittedPrefix += split.frozenText
        currentRawCode = split.remainingRaw
        rimeBridge.clearComposition()
        rimeBridge.processKeyText(currentRawCode)
    }

    private fun onSpace(): EngineResult {
        if (currentRawCode.isEmpty() && t9PendingCommittedPrefix.isEmpty()) return EngineResult.PassThrough
        if (currentRawCode == "/") {
            clear()
            lastCommittedText = "/"
            return EngineResult.Commit("/", remainComposing = false)
        }
        val cands = _state.value.candidates
        return if (cands.isNotEmpty()) {
            select(0)
        } else if (t9PendingCommittedPrefix.isNotEmpty()) {
            val text = flush()
            EngineResult.Commit(text, remainComposing = false)
        } else {
            clear()
            EngineResult.Consumed
        }
    }

    private fun onEnter(): EngineResult {
        if (currentRawCode.isEmpty() && t9PendingCommittedPrefix.isEmpty()) return EngineResult.PassThrough
        if (isT9Mode && !currentRawCode.startsWith("/") && !currentRawCode.startsWith(";")) {
            val text = flush()
            return if (text.isNotEmpty()) {
                EngineResult.Commit(text, remainComposing = false)
            } else {
                EngineResult.Consumed
            }
        }
        val raw = currentRawCode
        clear()
        lastCommittedText = raw
        if (!isIncognito && personalEnglishAutoLearnEnabled && raw.length in 3..24 && raw.all { it in 'a'..'z' || it in 'A'..'Z' }) {
            userEnglishLexiconStore?.observeCommittedText(
                rawText = raw,
                fromChineseRawEnter = true
            )
        }
        return EngineResult.Commit(raw, remainComposing = false)
    }

    private fun onCommaOrPeriod(isComma: Boolean, commaPeriodQuickSelect: Boolean): EngineResult {
        val cnPunct = if (isComma) "，" else "。"
        if (currentRawCode.isEmpty()) {
            lastCommittedText = cnPunct
            return EngineResult.Commit(cnPunct, remainComposing = false)
        }

        val cands = _state.value.candidates
        if (cands.isEmpty()) {
            clear()
            return EngineResult.Consumed
        }

        if (commaPeriodQuickSelect) {
            if (isComma && cands.size >= 2) {
                return select(1)
            }
            if (!isComma && cands.size >= 3) {
                return select(2)
            }
        }

        val firstText = flush()
        val topUp = firstText + cnPunct
        lastCommittedText = topUp
        return EngineResult.Commit(topUp, remainComposing = false)
    }

    private fun mergePushedWithFollowUp(pushed: String, follow: EngineResult): EngineResult {
        return when (follow) {
            is EngineResult.Commit -> EngineResult.Commit(
                text = pushed + follow.text,
                remainComposing = follow.remainComposing,
                cursorLeftOffset = follow.cursorLeftOffset
            )
            is EngineResult.Command -> follow
            is EngineResult.ExecuteCommitAction -> follow
            EngineResult.Consumed, EngineResult.PassThrough -> {
                if (pushed.isNotEmpty()) {
                    EngineResult.Commit(text = pushed, remainComposing = isComposing)
                } else {
                    EngineResult.Consumed
                }
            }
        }
    }

    fun syncState(
        nowMillis: Long = System.currentTimeMillis(),
        preloadedCtx: RimeContextSnapshot? = null
    ) {
        if (currentRawCode.isEmpty() && t9PendingCommittedPrefix.isEmpty()) {
            if (currentMaxCandidates != DEFAULT_PAGE_SIZE) {
                currentMaxCandidates = DEFAULT_PAGE_SIZE
                rimeBridge.pageSize = DEFAULT_PAGE_SIZE
            }
            lastRimePreedit = ""
            lastT9TopText = ""
            lastT9TopComment = ""
            _state.value = EngineState()
            return
        }
        if (currentRawCode.startsWith(";") || currentRawCode.startsWith("/")) {
            lastRimePreedit = currentRawCode
            lastT9TopText = ""
            lastT9TopComment = ""
            val merged = CandidateMerger.mergeCandidates(
                rawCode = currentRawCode,
                engineCandidates = emptyList(),
                normalizedSnippets = normalizedSnippets,
                lastCommittedText = lastCommittedText,
                nowMillis = nowMillis,
                includeBuiltInQuickSymbols = currentRawCode.startsWith(";"),
                clipboardText = safeClipboardText(),
                incognito = isIncognito,
                userCommandRegistry = userDirectCommandRegistry,
                activeSchemaId = resolveSchemaId(inputScheme)
            )
            _state.value = EngineState(
                preedit = currentRawCode,
                rawCode = currentRawCode,
                candidates = merged,
                hasMore = false,
                isComposing = true
            )
            return
        }
        if (isT9Mode) {
            val rimeCtx = if (currentRawCode.isNotEmpty()) {
                preloadedCtx ?: rimeBridge.getContext(currentMaxCandidates)
            } else {
                RimeContextSnapshot()
            }
            val topCand = rimeCtx.candidates.firstOrNull()
            val topComment = topCand?.comment.orEmpty()
            lastRimePreedit = rimeCtx.preedit
            lastT9TopText = topCand?.text.orEmpty()
            lastT9TopComment = topComment
            val engineCands = if (rimeCtx.candidates.isNotEmpty()) {
                rimeCtx.candidates.map { rc ->
                    // Keep T9 top candidate chips crisp (spelling hints are rendered in the floating preedit capsule)
                    FlypyCandidate(text = rc.text, codeHint = "")
                }
            } else if (t9PendingCommittedPrefix.isNotEmpty()) {
                listOf(FlypyCandidate(text = t9PendingCommittedPrefix, codeHint = ""))
            } else {
                emptyList()
            }
            val preeditStr = T9PinyinHelper.formatT9Preedit(
                rimePreedit = rimeCtx.preedit.ifEmpty { currentRawCode },
                topCandidateComment = topComment,
                pendingCommittedPrefix = t9PendingCommittedPrefix
            ).ifEmpty { currentRawCode }

            // Derive left-rail Pinyin syllable filter options from the active unlocked digit tail
            val (inCompPrefix, tailCodeRaw) = T9PinyinHelper.splitRimePreedit(
                rimeCtx.preedit.ifEmpty { currentRawCode }
            )
            val tailCode = tailCodeRaw.replace(" ", "")
            val firstDigitIdx = tailCode.indexOfFirst { it in '2'..'9' }
            val unlockedDigits = if (firstDigitIdx >= 0) {
                tailCode.substring(firstDigitIdx).filter { it in '2'..'9' }
            } else {
                ""
            }
            val lockedPrefixCount = if (inCompPrefix.isEmpty() && firstDigitIdx > 0) {
                tailCode.substring(0, firstDigitIdx)
                    .split('\'')
                    .count { part -> part.any { it in 'a'..'z' } }
            } else {
                0
            }
            val commentSyllables = topComment.trim().split(' ').filter { it.isNotBlank() }
            val preferredSyl = commentSyllables.getOrNull(lockedPrefixCount)
            val syllables = if (unlockedDigits.isNotEmpty()) {
                T9PinyinHelper.matchLeadingSyllables(
                    unlockedDigits = unlockedDigits,
                    preferredLeadingSyllable = preferredSyl
                )
            } else {
                emptyList()
            }

            _state.value = EngineState(
                preedit = preeditStr,
                rawCode = currentRawCode.ifEmpty { t9PendingCommittedPrefix },
                candidates = engineCands,
                hasMore = rimeCtx.hasMore && currentMaxCandidates < MAX_CANDIDATE_FETCH_LIMIT,
                isComposing = true,
                t9Syllables = syllables
            )
            return
        }

        val rimeCtx = preloadedCtx ?: rimeBridge.getContext(currentMaxCandidates)
        lastRimePreedit = rimeCtx.preedit
        val engineCands = rimeCtx.candidates.map { rc ->
            FlypyCandidate(text = rc.text, codeHint = rc.comment)
        }
        val merged = CandidateMerger.mergeCandidates(
            rawCode = currentRawCode,
            engineCandidates = engineCands,
            normalizedSnippets = normalizedSnippets,
            lastCommittedText = lastCommittedText,
            nowMillis = nowMillis,
            includeBuiltInQuickSymbols = true,
            clipboardText = safeClipboardText(),
            incognito = isIncognito,
            inlineSnippetCandidatesEnabled = inlineSnippetCandidatesEnabled,
            allowSemanticSnippetCandidates = allowsSemanticSnippetSuggestions()
        )
        val finalCandidates = if (
            !isT9Mode &&
            currentRawCode.length >= 3 &&
            currentRawCode.all { it in 'a'..'z' }
        ) {
            val personalEn = userEnglishLexiconStore
                ?.suggestWords(currentRawCode, limit = 3, minPrefixLen = 3)
                .orEmpty()
            if (personalEn.isEmpty()) {
                merged
            } else {
                val existingTexts = merged.mapTo(HashSet(merged.size + 4)) { it.text }
                val toInject = personalEn.filter { it !in existingTexts }.map { word ->
                    FlypyCandidate(text = word, codeHint = "个人", isPersonalEnglish = true)
                }
                if (toInject.isEmpty()) {
                    merged
                } else {
                    val out = ArrayList<FlypyCandidate>(merged.size + toInject.size)
                    out.addAll(merged)
                    val insertIdx = 1.coerceAtMost(out.size)
                    out.addAll(insertIdx, toInject)
                    out
                }
            }
        } else {
            merged
        }
        val preeditStr = rimeCtx.preedit.ifEmpty { currentRawCode }
        _state.value = EngineState(
            preedit = preeditStr,
            rawCode = currentRawCode,
            candidates = finalCandidates,
            hasMore = rimeCtx.hasMore && currentMaxCandidates < MAX_CANDIDATE_FETCH_LIMIT,
            isComposing = true
        )
    }

    companion object {
        const val DEFAULT_PAGE_SIZE = 24
        const val INITIAL_EXPANDED_CANDIDATES = 80
        const val CANDIDATE_LOAD_STEP = 80
        const val MAX_CANDIDATE_FETCH_LIMIT = 1200
        const val MAX_RIME_INPUT_LENGTH = 64
        const val T9_SLIDING_FREEZE_TRIGGER_LEN = 28
        const val T9_SLIDING_HARD_CAP_LEN = 38

        internal data class T9LeadingClauseSplit(
            val frozenText: String,
            val frozenRaw: String,
            val remainingRaw: String,
            val consumedLockCount: Int
        )

        internal fun tokenizeCandidateTextBySyllableUnits(text: String): List<String> {
            if (text.isEmpty()) return emptyList()
            val out = ArrayList<String>(text.length)
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                val charCount = Character.charCount(cp)
                val isAsciiWord = (cp in 'a'.code..'z'.code) ||
                    (cp in 'A'.code..'Z'.code) ||
                    (cp in '0'.code..'9'.code)
                if (isAsciiWord) {
                    val start = i
                    i += charCount
                    while (i < text.length) {
                        val nextCp = text.codePointAt(i)
                        val nextAscii = (nextCp in 'a'.code..'z'.code) ||
                            (nextCp in 'A'.code..'Z'.code) ||
                            (nextCp in '0'.code..'9'.code)
                        if (!nextAscii) break
                        i += Character.charCount(nextCp)
                    }
                    out.add(text.substring(start, i))
                } else {
                    out.add(text.substring(i, i + charCount))
                    i += charCount
                }
            }
            return out
        }

        private fun matchDigitsSkippingQuotes(rawCode: String, startCursor: Int, targetDigits: String): Int? {
            var cur = startCursor
            var matched = 0
            while (cur < rawCode.length && matched < targetDigits.length) {
                val c = rawCode[cur]
                if (c == '\'') {
                    cur++
                    continue
                }
                if (c != targetDigits[matched]) return null
                matched++
                cur++
            }
            return if (matched == targetDigits.length) cur else null
        }

        internal fun computeT9LeadingClauseSplit(
            rawCode: String,
            topText: String,
            topComment: String
        ): T9LeadingClauseSplit? {
            if (rawCode.length < T9_SLIDING_FREEZE_TRIGGER_LEN) return null
            val tokens = tokenizeCandidateTextBySyllableUnits(topText)
            val syllables = topComment.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

            if (tokens.size >= 6 && tokens.size == syllables.size) {
                val freezeCount = (syllables.size / 2).coerceIn(3, 5)
                var cursor = 0
                var consumedLocks = 0
                var aligned = true
                for (idx in 0 until freezeCount) {
                    while (cursor < rawCode.length && rawCode[cursor] == '\'') cursor++
                    if (cursor >= rawCode.length) {
                        aligned = false
                        break
                    }
                    val minRemainingNonQuote = syllables.size - 1 - idx
                    val availNonQuote = rawCode.substring(cursor).count { it != '\'' }
                    val maxConsume = (availNonQuote - minRemainingNonQuote).coerceAtLeast(1)
                    val ch = rawCode[cursor]
                    if (ch in 'a'..'z') {
                        var end = cursor
                        while (end < rawCode.length && rawCode[end] in 'a'..'z') end++
                        cursor = end
                        if (cursor < rawCode.length && rawCode[cursor] == '\'') cursor++
                        consumedLocks++
                    } else if (ch in '2'..'9') {
                        val syl = syllables[idx].lowercase().filter { it in 'a'..'z' || it == 'ü' }
                            .replace('ü', 'v')
                        val sylDigits = T9PinyinHelper.syllableToDigits(syl)
                        if (sylDigits.isEmpty()) {
                            aligned = false
                            break
                        }
                        val nextCur = when {
                            sylDigits.length <= maxConsume ->
                                matchDigitsSkippingQuotes(rawCode, cursor, sylDigits)
                            else -> null
                        } ?: when {
                            (syl.startsWith("zh") || syl.startsWith("ch") || syl.startsWith("sh")) && 2 <= maxConsume ->
                                matchDigitsSkippingQuotes(rawCode, cursor, sylDigits.take(2))
                            else -> null
                        } ?: when {
                            rawCode[cursor] == sylDigits[0] -> cursor + 1
                            else -> null
                        }
                        if (nextCur == null) {
                            aligned = false
                            break
                        }
                        cursor = nextCur
                        if (cursor < rawCode.length && rawCode[cursor] == '\'') cursor++
                    } else {
                        aligned = false
                        break
                    }
                }
                if (aligned && cursor in 1 until rawCode.length) {
                    val remaining = rawCode.substring(cursor).trimStart('\'')
                    if (remaining.isNotEmpty()) {
                        return T9LeadingClauseSplit(
                            frozenText = tokens.subList(0, freezeCount).joinToString(""),
                            frozenRaw = rawCode.substring(0, cursor).trimEnd('\''),
                            remainingRaw = remaining,
                            consumedLockCount = consumedLocks
                        )
                    }
                }
            }

            // Hard safety fallback when rawCode exceeds 38 chars and 1:1 comment alignment wasn't available
            if (rawCode.length >= T9_SLIDING_HARD_CAP_LEN && tokens.size >= 4) {
                var cut = 14.coerceAtMost(rawCode.length - 8)
                while (cut < rawCode.length - 4 && rawCode[cut] in 'a'..'z') cut++
                val frozenRaw = rawCode.substring(0, cut).trimEnd('\'')
                val remaining = rawCode.substring(cut).trimStart('\'')
                if (frozenRaw.isNotEmpty() && remaining.isNotEmpty()) {
                    val approxTokens = ((tokens.size * frozenRaw.length) / rawCode.length).coerceIn(1, tokens.size - 1)
                    val locksInPrefix = frozenRaw.split('\'').count { seg -> seg.any { it in 'a'..'z' } }
                    return T9LeadingClauseSplit(
                        frozenText = tokens.subList(0, approxTokens).joinToString(""),
                        frozenRaw = frozenRaw,
                        remainingRaw = remaining,
                        consumedLockCount = locksInPrefix
                    )
                }
            }
            return null
        }

        fun resolveNextCandidateLimit(currentMax: Int, requestedMinCount: Int): Int {
            val safeCurrent = currentMax.coerceAtLeast(DEFAULT_PAGE_SIZE)
            val desired = if (requestedMinCount > safeCurrent) {
                requestedMinCount
            } else {
                maxOf(requestedMinCount, safeCurrent + CANDIDATE_LOAD_STEP)
            }
            return desired.coerceAtMost(MAX_CANDIDATE_FETCH_LIMIT)
        }
    }
}
