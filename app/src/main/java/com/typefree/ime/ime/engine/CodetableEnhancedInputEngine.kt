package com.typefree.ime.ime.engine

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.CoordinatorKeyOutcome
import com.typefree.core.ime.coordinator.DirectCommandType
import com.typefree.core.ime.coordinator.RimeCoreSessionPort
import com.typefree.core.ime.coordinator.RimeDecodeFrame
import com.typefree.core.ime.coordinator.SlashSnippetEntry
import com.typefree.core.ime.coordinator.TypeFreeKeyCoordinator
import com.typefree.core.ime.enhancer.BriefPrefixIndex
import com.typefree.core.ime.enhancer.CodetableAutoPhraseCollisionPolicy
import com.typefree.core.ime.enhancer.CodetableCodeDeriver
import com.typefree.core.ime.enhancer.ContextTriggerDictManager
import com.typefree.core.ime.enhancer.DirectCommandEngine
import com.typefree.core.ime.enhancer.ParsedRimeDictTable
import com.typefree.core.ime.enhancer.PersistentCodetablePhraseLearner
import com.typefree.core.ime.enhancer.PhraseSuggestion
import com.typefree.core.ime.enhancer.PhraseSuggestionTracker
import com.typefree.core.ime.enhancer.ReverseSplitEngine
import com.typefree.core.ime.enhancer.RimeDictTableParser
import com.typefree.core.ime.enhancer.ShadowDictManager
import com.typefree.core.ime.enhancer.ShadowRuleMutationEvent
import com.typefree.core.ime.enhancer.UserDirectCommandRegistry
import com.typefree.core.ime.enhancer.UserEnglishLexiconStore
import com.typefree.core.ime.importer.SubDictToggleManager
import com.typefree.core.ime.overlay.OverlaySymbolController
import com.typefree.core.ime.overlay.SymbolTrie
import com.typefree.core.ime.profile.SchemaArchetype
import com.typefree.core.ime.profile.SchemaProfile
import com.typefree.ime.commit.AndroidCommitExecutor
import com.typefree.ime.data.SnippetEntry
import com.typefree.ime.data.SnippetMatcher
import com.typefree.ime.ui.CandidateBarViewModel
import com.typefree.rime.RimeBridge
import com.typefree.rime.RimeSessionClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Adapter bridging [RimeSessionClient] (`:rime`) to pure Kotlin [RimeCoreSessionPort] (`:core`).
 */
class RimeSessionClientPortAdapter(
    val client: RimeSessionClient
) : RimeCoreSessionPort {

    override fun sendChar(ch: Char): RimeDecodeFrame {
        client.processKey(ch.code, 0)
        val committed = client.getCommit()
        val ctx = client.getContext(client.pageSize)
        return RimeDecodeFrame(
            rawInput = ctx.rawInput,
            preedit = ctx.preedit,
            candidates = ctx.candidates.map { it.text to it.comment },
            autoCommittedText = committed,
            hasMore = ctx.hasMore
        )
    }

    override fun sendBackspace(): RimeDecodeFrame {
        client.processKey(RimeBridge.XK_BackSpace, 0)
        val ctx = client.getContext(client.pageSize)
        return RimeDecodeFrame(
            rawInput = ctx.rawInput,
            preedit = ctx.preedit,
            candidates = ctx.candidates.map { it.text to it.comment },
            hasMore = ctx.hasMore
        )
    }

    override fun selectCandidate(index: Int): Pair<String?, RimeDecodeFrame> {
        val committed = client.selectCandidate(index)
        val ctx = client.getContext(client.pageSize)
        return committed to RimeDecodeFrame(
            rawInput = ctx.rawInput,
            preedit = ctx.preedit,
            candidates = ctx.candidates.map { it.text to it.comment },
            hasMore = ctx.hasMore
        )
    }

    override fun commitCurrentComposition(): String? = client.commitComposition()

    override fun clearComposition() = client.clearComposition()

    override fun currentFrame(maxCandidates: Int): RimeDecodeFrame {
        val ctx = client.getContext(maxCandidates)
        return RimeDecodeFrame(
            rawInput = ctx.rawInput,
            preedit = ctx.preedit,
            candidates = ctx.candidates.map { it.text to it.comment },
            hasMore = ctx.hasMore
        )
    }

    override fun setOption(option: String, value: Boolean) = client.setOption(option, value)

    override fun getOption(option: String): Boolean = client.getOption(option)

    override fun probeBatchCandidates(codes: List<String>, maxCount: Int): List<List<String>> =
        client.probeBatchCandidatesForCodes(codes, maxCount)
}

/**
 * Multi-schema codetable enhanced [InputEngine] backed by `:core` ([TypeFreeKeyCoordinator])
 * and `:rime` ([RimeSessionClient]), supporting Xiaohe Flypy (`FIXED_YINXING`), Keytao 6
 * (`PUSH_TOPUP_CODE`), Wubi/Tiger (`FIXED_SHAPECODE`), and Double-Pinyin/Pinyin (`SENTENCE_PINYIN`).
 */
class CodetableEnhancedInputEngine(
    val rimeClient: RimeSessionClient,
    initialProfile: SchemaProfile = SchemaProfile.defaultXiaoheFlypy(),
    symbolTrie: SymbolTrie = SymbolTrie.defaultXiaohe(),
    briefIndex: BriefPrefixIndex = BriefPrefixIndex.empty(),
    reverseLookupMap: Map<String, List<String>> = emptyMap(),
    private val schemaDir: File? = null,
    private val userDir: File? = null,
    private val clipboardReader: () -> String = { "" },
    private val commitExecutor: AndroidCommitExecutor? = null,
    private val onToast: (String) -> Unit = {},
    private val onOpenHelpMeWrite: () -> Unit = {},
    private val onOpenAskAi: () -> Unit = {},
    private val onOpenQuickAddWord: () -> Unit = {},
    private val onAsyncReloadSchema: ((String) -> Unit)? = null,
    private val userDirectCommandRegistryOverride: UserDirectCommandRegistry? = null,
    var isActiveEnginePredicate: () -> Boolean = { true },
    var isIncognitoPredicate: () -> Boolean = { false },
    var onSingleCharModeChanged: ((Boolean) -> Unit)? = null,
    var onPhraseSuggestion: ((PhraseSuggestion?) -> Unit)? = null,
    var onUiStateSynced: ((EngineState, Boolean, Set<String>) -> Unit)? = null,
    naturalContinuationLimit: Int = DEFAULT_NATURAL_CONTINUATION_LIMIT,
    liveContinuationWordFrequencyLookup: ((String) -> Int)? = null,
    private val onShadowRuleMutated: ((ShadowRuleMutationEvent) -> Unit)? = null,
    private val silentAutoPromotePhrases: Boolean = false,
    private val userEnglishLexiconStore: UserEnglishLexiconStore? = null,
    private val onPhraseMutated: ((fileName: String, code: String, word: String, added: Boolean) -> Unit)? = null
) : InputEngine {

    private val portAdapter = RimeSessionClientPortAdapter(rimeClient)
    private var currentMaxCandidates: Int = RimeInputEngine.DEFAULT_PAGE_SIZE
    private var baseProfile: SchemaProfile = initialProfile
    private var currentSymbolTrie: SymbolTrie = symbolTrie
    private var currentBriefIndex: BriefPrefixIndex = briefIndex
    private var currentReverseLookupMap: Map<String, List<String>> = reverseLookupMap
    private var xiaoheDirectCommandsOverride: Boolean? = null
    private var xiaoheReverseSplitOverride: Boolean? = null
    private var naturalContinuationEnabled: Boolean = true
    private var naturalContinuationLimit: Int =
        naturalContinuationLimit.coerceIn(1, BriefPrefixIndex.MAX_NATURAL_CONTINUATIONS)
    private var liveContinuationWordFrequencyLookup: ((String) -> Int)? = liveContinuationWordFrequencyLookup
    var phraseSuggestionL2Enabled: Boolean = false
        private set
    var personalEnglishAutoLearnEnabled: Boolean = false
    private var leadingUppercaseTempEnglishEnabled: Boolean = true
    private var inlineSnippetCandidatesEnabled: Boolean = false
    private var currentSlashSnippets: List<SlashSnippetEntry> = emptyList()
    private val userWordsLock = Any()
    private val knownUserWords: MutableSet<String> = HashSet()
    private val runtimeUserWordsByCode: MutableMap<String, MutableList<String>> = LinkedHashMap()
    private val knownDictExistenceCache = object : LinkedHashMap<String, Boolean>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean {
            return size > 512
        }
    }
    private var uniqueSingleChar4Codes: Set<String> = buildUniqueSingleChar4Codes(reverseLookupMap)

    val phraseSuggestionTracker: PhraseSuggestionTracker = PhraseSuggestionTracker()
    var persistentPhraseLearner: PersistentCodetablePhraseLearner? =
        if (silentAutoPromotePhrases && schemaDir != null) {
            PersistentCodetablePhraseLearner(
                schemaDir = schemaDir,
                schemaId = initialProfile.schemaId,
                onPhraseMutated = onPhraseMutated
            )
        } else {
            null
        }
        private set
    private var activeCodetableDictMeta: ParsedRimeDictTable? = null

    val subDictToggleManager: SubDictToggleManager? = schemaDir?.let { dir ->
        SubDictToggleManager(dir, userDir) { schemaId ->
            if (onAsyncReloadSchema != null) {
                onAsyncReloadSchema.invoke(schemaId)
            } else {
                rimeClient.deploy(schemaId)
                reloadUserDictWordsCache(schemaId)
                coordinator.updateProfile(resolveEffectiveProfile(baseProfile))
                applyPreferenceOverrides()
            }
        }
    }

    var shadowDictManager: ShadowDictManager? = schemaDir?.let { dir ->
        ShadowDictManager(dir, initialProfile.schemaId, onShadowRuleMutated)
    }
        private set

    var contextTriggerManager: ContextTriggerDictManager? = schemaDir?.let { dir ->
        ContextTriggerDictManager(dir, initialProfile.schemaId)
    }
        private set

    val userDirectCommandRegistry: UserDirectCommandRegistry? =
        userDirectCommandRegistryOverride ?: schemaDir?.let { dir ->
            UserDirectCommandRegistry(dir)
        }

    var coordinator: TypeFreeKeyCoordinator = buildCoordinator(
        profile = resolveEffectiveProfile(initialProfile),
        symbolTrie = currentSymbolTrie,
        briefIndex = currentBriefIndex,
        reverseLookupMap = currentReverseLookupMap,
        applyIsolation = isActiveEnginePredicate()
    )
        private set

    init {
        reloadUserDictWordsCache(initialProfile.schemaId)
    }

    private val _state = MutableStateFlow(EngineState())
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    val activeProfile: SchemaProfile
        get() = coordinator.profile

    val singleCharModeEnabled: Boolean
        get() = coordinator.singleCharMode

    private fun resolveEffectiveProfile(base: SchemaProfile): SchemaProfile {
        val effectiveDirect = if (base.schemaId == "flypy") {
            xiaoheDirectCommandsOverride ?: base.directCommandsEnabled
        } else {
            false
        }
        val effectiveReverse = if (base.schemaId == "flypy") {
            xiaoheReverseSplitOverride ?: base.reverseSplitEnabled
        } else {
            base.reverseSplitEnabled
        }
        return base.copy(
            directCommandsEnabled = effectiveDirect,
            reverseSplitEnabled = effectiveReverse
        )
    }

    private fun buildCoordinator(
        profile: SchemaProfile,
        symbolTrie: SymbolTrie,
        briefIndex: BriefPrefixIndex,
        reverseLookupMap: Map<String, List<String>>,
        applyIsolation: Boolean
    ): TypeFreeKeyCoordinator {
        val created = TypeFreeKeyCoordinator(
            profile = profile,
            rimePort = portAdapter,
            overlayController = OverlaySymbolController(symbolTrie),
            reverseSplitEngine = ReverseSplitEngine(briefIndex),
            directCommandEngine = DirectCommandEngine(
                reverseLookupMap = reverseLookupMap,
                clipboardReader = clipboardReader,
                fullCodeEnabledStateProvider = {
                    subDictToggleManager?.isSubDictEnabled(
                        subDictName = "flypy_full",
                        defaultEnabled = true,
                        schemaId = activeProfile.schemaId
                    ) ?: true
                },
                asciiPunctStateProvider = { rimeClient.getOption("ascii_punct") },
                simplificationStateProvider = { rimeClient.getOption("simplification") },
                activeSchemaIdProvider = { activeProfile.schemaId },
                singleCharModeStateProvider = { coordinator.singleCharMode },
                userCommandRegistry = userDirectCommandRegistry,
                userCommandFilter = AndroidDirectCommandPolicy::isMobileExecutable
            ),
            applyInitialIsolationOptions = applyIsolation,
            shadowDictManager = shadowDictManager,
            naturalContinuationEnabled = naturalContinuationEnabled,
            naturalContinuationLimit = naturalContinuationLimit,
            liveContinuationWordFrequencyLookup = liveContinuationWordFrequencyLookup,
            contextTriggerManager = contextTriggerManager
        )
        created.setSnippetContextProviders(
            clipboardReader = clipboardReader,
            incognitoProvider = { isIncognitoPredicate() }
        )
        if (currentSlashSnippets.isNotEmpty()) {
            created.updateSlashSnippets(currentSlashSnippets)
        }
        if (runtimeUserWordsByCode.isNotEmpty()) {
            created.updateExtraUserWordsByCode(snapshotRuntimeUserWords())
        }
        created.setUserEnglishLexiconStore(userEnglishLexiconStore)
        created.leadingUppercaseTempEnglishEnabled = leadingUppercaseTempEnglishEnabled
        created.setInlineSnippetCandidatesEnabled(inlineSnippetCandidatesEnabled)
        persistentPhraseLearner?.let { learner ->
            created.updateTempUserWordsByCode(learner.snapshotTempWordsByCode())
        }
        return created
    }

    private fun snapshotRuntimeUserWords(): Map<String, List<String>> = synchronized(userWordsLock) {
        val copy = LinkedHashMap<String, List<String>>(runtimeUserWordsByCode.size)
        for ((k, v) in runtimeUserWordsByCode) {
            if (v.isNotEmpty()) copy[k] = v.toList()
        }
        copy
    }

    private fun applyPreferenceOverrides() {
        coordinator.profile = resolveEffectiveProfile(baseProfile)
        coordinator.setNaturalContinuationEnabled(naturalContinuationEnabled)
        coordinator.setNaturalContinuationLimit(naturalContinuationLimit)
        coordinator.setLiveContinuationWordFrequencyLookup(liveContinuationWordFrequencyLookup)
        coordinator.setSnippetContextProviders(
            clipboardReader = clipboardReader,
            incognitoProvider = { isIncognitoPredicate() }
        )
        coordinator.updateSlashSnippets(currentSlashSnippets)
        coordinator.updateExtraUserWordsByCode(snapshotRuntimeUserWords())
        coordinator.setUserEnglishLexiconStore(userEnglishLexiconStore)
        coordinator.leadingUppercaseTempEnglishEnabled = leadingUppercaseTempEnglishEnabled
        coordinator.setInlineSnippetCandidatesEnabled(inlineSnippetCandidatesEnabled)
        coordinator.updateTempUserWordsByCode(persistentPhraseLearner?.snapshotTempWordsByCode().orEmpty())
    }

    private fun loadActiveCodetableDictMeta(schemaId: String) {
        val dir = schemaDir
        if (dir == null || baseProfile.archetype == SchemaArchetype.SENTENCE_PINYIN) {
            activeCodetableDictMeta = null
            return
        }
        activeCodetableDictMeta = runCatching {
            RimeDictTableParser.loadSchemaDictMetadataFromDir(dir, schemaId)
        }.getOrNull()
    }

    fun refreshFromMetadata(
        profile: SchemaProfile,
        symbolTrie: SymbolTrie,
        briefIndex: BriefPrefixIndex,
        reverseLookupMap: Map<String, List<String>>,
        liveContinuationWordFrequencyLookup: ((String) -> Int)? = this.liveContinuationWordFrequencyLookup
    ) {
        currentMaxCandidates = RimeInputEngine.DEFAULT_PAGE_SIZE
        baseProfile = profile
        currentSymbolTrie = symbolTrie
        currentBriefIndex = briefIndex
        currentReverseLookupMap = reverseLookupMap
        this.liveContinuationWordFrequencyLookup = liveContinuationWordFrequencyLookup
        uniqueSingleChar4Codes = buildUniqueSingleChar4Codes(reverseLookupMap)
        knownDictExistenceCache.clear()
        reloadUserDictWordsCache(profile.schemaId)
        userDirectCommandRegistry?.loadFromDisk()

        val effectiveProfile = resolveEffectiveProfile(profile)
        val schemaChanged = profile.schemaId != coordinator.profile.schemaId
        if (schemaChanged && schemaDir != null) {
            val prevSingleChar = coordinator.singleCharMode
            shadowDictManager = ShadowDictManager(schemaDir, profile.schemaId, onShadowRuleMutated)
            contextTriggerManager = ContextTriggerDictManager(schemaDir, profile.schemaId)
            if (silentAutoPromotePhrases) {
                persistentPhraseLearner = PersistentCodetablePhraseLearner(
                    schemaDir = schemaDir,
                    schemaId = profile.schemaId,
                    onPhraseMutated = onPhraseMutated
                )
            }
            loadActiveCodetableDictMeta(profile.schemaId)
            phraseSuggestionTracker.resetWindow()
            if (isActiveEnginePredicate()) {
                rimeClient.pageSize = currentMaxCandidates
                rimeClient.selectSchema(profile.schemaId)
            }
            coordinator = buildCoordinator(
                profile = effectiveProfile,
                symbolTrie = symbolTrie,
                briefIndex = briefIndex,
                reverseLookupMap = reverseLookupMap,
                applyIsolation = isActiveEnginePredicate()
            )
            coordinator.setSingleCharModeEnabled(prevSingleChar)
        } else {
            coordinator.overlayController.updateTrie(symbolTrie)
            coordinator.reverseSplitEngine = ReverseSplitEngine(briefIndex)
            coordinator.directCommandEngine.updateReverseLookupMap(reverseLookupMap)
            contextTriggerManager?.loadFromDisk()
            coordinator.contextTriggerManager = contextTriggerManager
            if (isActiveEnginePredicate()) {
                rimeClient.pageSize = currentMaxCandidates
                rimeClient.selectSchema(profile.schemaId)
                coordinator.updateProfile(effectiveProfile)
            } else {
                coordinator.profile = effectiveProfile
                coordinator.reset()
            }
            applyPreferenceOverrides()
        }
        syncUiState()
    }

    fun reloadUserDictWordsCache(schemaId: String = activeProfile.schemaId) {
        val dir = schemaDir
        val loadedKnown = HashSet<String>()
        val loadedByCode = LinkedHashMap<String, MutableList<String>>()
        if (dir != null) {
            // Load pinned `_top.txt` and personal `_user.txt` first so user entries precede `ext/`
            for (suffix in listOf("_top.txt", "_user.txt")) {
                val file = File(dir, "$schemaId$suffix")
                if (!file.isFile) continue
                runCatching {
                    file.forEachLine(StandardCharsets.UTF_8) { raw ->
                        val trimmed = raw.trim()
                        if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEachLine
                        val parts = raw.split('\t')
                        val word = parts.getOrNull(0)?.trim().orEmpty()
                        val code = parts.getOrNull(1)?.trim()?.lowercase().orEmpty()
                        if (word.isNotEmpty()) {
                            loadedKnown.add(word)
                            if (code.isNotEmpty()) {
                                val list = loadedByCode.getOrPut(code) { ArrayList(2) }
                                if (word !in list) list.add(word)
                            }
                        }
                    }
                }
            }
            // Merge enabled `ext/*.dict.yaml` sub-dictionaries into runtime user words
            runCatching {
                val extCodeMap = SubDictToggleManager(dir, userDir).loadEnabledExtCodeToWords(schemaId)
                for ((code, words) in extCodeMap) {
                    if (code.isEmpty()) continue
                    val list = loadedByCode.getOrPut(code) { ArrayList(words.size) }
                    for (word in words) {
                        if (word.isEmpty()) continue
                        loadedKnown.add(word)
                        if (word !in list) list.add(word)
                    }
                }
            }
        }
        val snapshot = synchronized(userWordsLock) {
            knownUserWords.clear()
            knownUserWords.addAll(loadedKnown)
            runtimeUserWordsByCode.clear()
            runtimeUserWordsByCode.putAll(loadedByCode)
            knownDictExistenceCache.clear()
            val copy = LinkedHashMap<String, List<String>>(runtimeUserWordsByCode.size)
            for ((k, v) in runtimeUserWordsByCode) {
                if (v.isNotEmpty()) copy[k] = v.toList()
            }
            copy
        }
        coordinator.updateExtraUserWordsByCode(snapshot)
        loadActiveCodetableDictMeta(schemaId)
        persistentPhraseLearner?.reloadFromDisk()
        coordinator.updateTempUserWordsByCode(persistentPhraseLearner?.snapshotTempWordsByCode().orEmpty())
        userEnglishLexiconStore?.reloadFromDisk()
        coordinator.setUserEnglishLexiconStore(userEnglishLexiconStore)
        userDirectCommandRegistry?.loadFromDisk()
    }

    fun addRuntimeUserPhrase(word: String, code: String) {
        val cleanWord = word.trim()
        val cleanCode = code.trim().lowercase()
        if (cleanWord.isEmpty() || cleanCode.isEmpty()) return
        val snapshot = synchronized(userWordsLock) {
            knownUserWords.add(cleanWord)
            knownDictExistenceCache.clear()
            val list = runtimeUserWordsByCode.getOrPut(cleanCode) { ArrayList(2) }
            if (cleanWord !in list) {
                list.add(cleanWord)
            }
            val copy = LinkedHashMap<String, List<String>>(runtimeUserWordsByCode.size)
            for ((k, v) in runtimeUserWordsByCode) {
                if (v.isNotEmpty()) copy[k] = v.toList()
            }
            copy
        }
        coordinator.updateExtraUserWordsByCode(snapshot)
        userDirectCommandRegistry?.loadFromDisk()
    }

    fun setXiaoheDirectCommandsEnabled(enabled: Boolean) {
        xiaoheDirectCommandsOverride = enabled
        coordinator.profile = resolveEffectiveProfile(baseProfile)
        if (coordinator.isComposing) syncUiState()
    }

    fun setXiaoheReverseSplitEnabled(enabled: Boolean) {
        xiaoheReverseSplitOverride = enabled
        coordinator.profile = resolveEffectiveProfile(baseProfile)
        if (coordinator.isComposing) syncUiState()
    }

    fun setXiaoheNaturalContinuationEnabled(enabled: Boolean) {
        naturalContinuationEnabled = enabled
        coordinator.setNaturalContinuationEnabled(enabled)
        if (coordinator.isComposing) syncUiState()
    }

    fun setXiaoheNaturalContinuationLimit(limit: Int) {
        val clamped = limit.coerceIn(1, BriefPrefixIndex.MAX_NATURAL_CONTINUATIONS)
        naturalContinuationLimit = clamped
        coordinator.setNaturalContinuationLimit(clamped)
        if (coordinator.isComposing) syncUiState()
    }

    fun setLiveContinuationWordFrequencyLookup(lookup: ((String) -> Int)?) {
        liveContinuationWordFrequencyLookup = lookup
        coordinator.setLiveContinuationWordFrequencyLookup(lookup)
        if (coordinator.isComposing) syncUiState()
    }

    fun setPhraseSuggestionL2Enabled(enabled: Boolean) {
        phraseSuggestionL2Enabled = enabled
        if (!enabled) {
            phraseSuggestionTracker.resetWindow()
            persistentPhraseLearner?.resetWindow()
            onPhraseSuggestion?.invoke(null)
        }
    }

    fun setLeadingUppercaseTempEnglishEnabled(enabled: Boolean) {
        leadingUppercaseTempEnglishEnabled = enabled
        coordinator.leadingUppercaseTempEnglishEnabled = enabled
    }

    fun setInlineSnippetCandidatesEnabled(enabled: Boolean) {
        inlineSnippetCandidatesEnabled = enabled
        coordinator.setInlineSnippetCandidatesEnabled(enabled)
        if (coordinator.isComposing) syncUiState()
    }

    fun markPhraseSuggestionAccepted(word: String) {
        phraseSuggestionTracker.markAccepted(word)
        if (word.isNotBlank()) {
            synchronized(userWordsLock) {
                knownUserWords.add(word.trim())
            }
        }
    }

    fun markPhraseSuggestionDismissed(word: String) {
        phraseSuggestionTracker.markDismissed(word)
    }

    fun resetPhraseSuggestionWindow() {
        phraseSuggestionTracker.resetWindow()
        persistentPhraseLearner?.resetWindow()
    }

    fun deriveXiaohe4Code(phrase: String): String? {
        val meta = activeCodetableDictMeta
        val fullDictReverse = meta?.reverseLookupMap.orEmpty()
        return CodetableCodeDeriver.derivePhraseCode(
            phrase = phrase,
            reverseLookupMap = currentReverseLookupMap.ifEmpty { fullDictReverse },
            stemByChar = meta?.stemByChar.orEmpty(),
            encoderRules = meta?.encoderRules.orEmpty(),
            excludeCodePrefixes = meta?.excludeCodePrefixes.orEmpty(),
            fallbackReverseLookupMap = fullDictReverse
        )
    }

    fun adjustOrqDateOffset(deltaDays: Int, nowMillis: Long = System.currentTimeMillis()) {
        coordinator.adjustOrqDateOffset(deltaDays, nowMillis)
        syncUiState()
    }

    fun setSingleCharModeEnabled(enabled: Boolean) {
        coordinator.setSingleCharModeEnabled(enabled)
        onSingleCharModeChanged?.invoke(enabled)
        syncUiState()
    }

    fun toggleSingleCharMode(): Boolean {
        val next = !coordinator.singleCharMode
        setSingleCharModeEnabled(next)
        return next
    }

    fun reloadShadowRules() {
        coordinator.reloadShadowRules()
        syncUiState()
    }

    fun currentPinnedWordsForBuffer(): Set<String> {
        return coordinator.currentPinnedWordsForBuffer().toSet()
    }

    fun pinCandidate(word: String) {
        val code = coordinator.snapshotUi().rawCode
        if (code.isBlank() || word.isBlank()) return
        shadowDictManager?.pinWord(code, word)
        coordinator.reloadShadowRules()
        syncUiState()
    }

    fun unpinCandidate(word: String) {
        val code = coordinator.snapshotUi().rawCode
        if (code.isBlank() || word.isBlank()) return
        shadowDictManager?.unpinWord(code, word)
        coordinator.reloadShadowRules()
        syncUiState()
    }

    fun blockCandidate(word: String) {
        if (word.isBlank()) return
        val clean = word.trim()
        userEnglishLexiconStore?.removeAndTombstoneWord(clean)
        if (persistentPhraseLearner?.removeOrDismissPhrase(clean) == true) {
            coordinator.updateTempUserWordsByCode(persistentPhraseLearner?.snapshotTempWordsByCode().orEmpty())
        }
        shadowDictManager?.blockWord(clean)
        coordinator.reloadShadowRules()
        syncUiState()
    }

    fun ensureRimeSessionAligned(forceReapplyIsolation: Boolean = false) {
        val expectedSchema = coordinator.profile.schemaId
        if (expectedSchema.isBlank()) return
        val mismatched = rimeClient.activeSchemaId != expectedSchema
        if (mismatched || forceReapplyIsolation) {
            rimeClient.pageSize = currentMaxCandidates
            if (mismatched) {
                rimeClient.selectSchema(expectedSchema)
            }
            coordinator.updateProfile(coordinator.profile)
        }
    }

    override fun onKey(key: KeyInput): EngineResult {
        ensureRimeSessionAligned()
        return when (key) {
            is KeyInput.CharKey -> {
                val snapBefore = coordinator.snapshotUi()
                val rawBefore = snapBefore.rawCode
                val candidateCode = if (
                    !coordinator.overlayController.isActive &&
                    !rawBefore.startsWith("/") &&
                    !rawBefore.startsWith(";")
                ) {
                    when {
                        key.char in 'a'..'z' -> {
                            if (rawBefore.length >= coordinator.profile.maxCodeLength &&
                                coordinator.profile.maxCodeLength > 0
                            ) {
                                rawBefore
                            } else {
                                rawBefore + key.char
                            }
                        }
                        key.char == ';' &&
                            coordinator.profile.semicolonSelectsSecond &&
                            rawBefore.isNotEmpty() &&
                            rawBefore.all { it in 'a'..'z' } -> rawBefore
                        else -> ""
                    }
                } else {
                    ""
                }
                dispatchOutcome(coordinator.onCharKey(key.char, key.nowMillis), candidateCode)
            }
            is KeyInput.Backspace -> {
                var lastRes: EngineResult = EngineResult.PassThrough
                val steps = key.count.coerceAtLeast(1)
                for (i in 0 until steps) {
                    val stepRes = dispatchOutcome(coordinator.onBackspace(key.nowMillis))
                    if (stepRes == EngineResult.PassThrough) {
                        if (i == 0) lastRes = EngineResult.PassThrough
                        break
                    }
                    lastRes = stepRes
                    if (!coordinator.isComposing) break
                }
                lastRes
            }
            KeyInput.Space -> {
                val rawBefore = coordinator.snapshotUi().rawCode
                val code = if (rawBefore.isNotEmpty() && rawBefore.all { it in 'a'..'z' }) rawBefore else ""
                dispatchOutcome(coordinator.onSpace(), code)
            }
            KeyInput.Enter -> {
                val fromChineseRawEnter = !coordinator.isQuoteGuideActive
                dispatchOutcome(coordinator.onEnter(), fromChineseRawEnter = fromChineseRawEnter)
            }
            is KeyInput.CommaOrPeriod -> {
                val ch = if (key.isComma) ',' else '.'
                if (coordinator.isComposing && key.commaPeriodQuickSelect) {
                    val snapBefore = coordinator.snapshotUi()
                    val cands = snapBefore.candidates
                    val code = if (snapBefore.rawCode.all { it in 'a'..'z' }) snapBefore.rawCode else ""
                    if (key.isComma && cands.size >= 2) {
                        return dispatchOutcome(coordinator.selectCandidate(1), code)
                    }
                    if (!key.isComma && cands.size >= 3) {
                        return dispatchOutcome(coordinator.selectCandidate(2), code)
                    }
                }
                dispatchOutcome(coordinator.onCharKey(ch))
            }
        }
    }

    override fun select(index: Int): EngineResult {
        val snapBefore = coordinator.snapshotUi()
        val code = if (
            !snapBefore.isReverseSplitActive &&
            snapBefore.rawCode.isNotEmpty() &&
            snapBefore.rawCode.all { it in 'a'..'z' }
        ) {
            snapBefore.rawCode
        } else {
            ""
        }
        return dispatchOutcome(coordinator.selectCandidate(index), code)
    }

    override fun clear() {
        currentMaxCandidates = RimeInputEngine.DEFAULT_PAGE_SIZE
        rimeClient.pageSize = currentMaxCandidates
        coordinator.reset()
        syncUiState()
    }

    override fun flush(): String {
        val snap = coordinator.snapshotUi(maxCandidates = currentMaxCandidates)
        if (!snap.isComposing) return ""
        val first = snap.candidates.firstOrNull()?.commitText ?: snap.rawCode
        currentMaxCandidates = RimeInputEngine.DEFAULT_PAGE_SIZE
        rimeClient.pageSize = currentMaxCandidates
        coordinator.reset()
        syncUiState()
        return first
    }

    override fun recordExternalCommit(text: String) {
        if (commitExecutor?.isInternalCommitInProgress == true) return
        coordinator.recordCommittedPreview(text)
        commitExecutor?.recordExternalCommit(text)
    }

    override fun requestMoreCandidates(minCount: Int) {
        val target = RimeInputEngine.resolveNextCandidateLimit(currentMaxCandidates, minCount)
        if (target == currentMaxCandidates && rimeClient.pageSize == target) return
        currentMaxCandidates = target
        rimeClient.pageSize = target
        if (coordinator.isComposing) {
            syncUiState()
        }
    }

    override fun resetCandidateWindowToCompact() {
        if (currentMaxCandidates > RimeInputEngine.DEFAULT_PAGE_SIZE) {
            currentMaxCandidates = RimeInputEngine.DEFAULT_PAGE_SIZE
            rimeClient.pageSize = RimeInputEngine.DEFAULT_PAGE_SIZE
        }
    }

    override fun setIncognitoMode(incognito: Boolean) {
        if (incognito) {
            phraseSuggestionTracker.resetWindow()
            persistentPhraseLearner?.resetWindow()
        }
        if (!isActiveEnginePredicate()) return
        if (coordinator.profile.lockNaturalOrder) {
            rimeClient.setOption("_incognito", true)
            rimeClient.setOption("enable_user_dict", false)
        } else {
            rimeClient.setOption("_incognito", incognito)
            rimeClient.setOption("enable_user_dict", !incognito)
        }
    }

    override fun setFixedCandidateOrder(fixedOrder: Boolean?) {
        if (!isActiveEnginePredicate()) return
        val lock = fixedOrder ?: coordinator.profile.lockNaturalOrder
        rimeClient.setOption("fixed_candidate_order", lock)
    }

    override fun updateSnippets(snippets: List<SnippetEntry>, nowMillis: Long) {
        currentSlashSnippets = snippets.mapNotNull { entry ->
            if (!entry.enabled || entry.content.isBlank()) return@mapNotNull null
            if (SnippetMatcher.isDesktopOnlySnippetContent(entry.content)) return@mapNotNull null
            val cleanCode = SnippetMatcher.extractSlashSnippetCode(entry.flypyCode)
            SlashSnippetEntry(
                code = cleanCode,
                title = entry.title.trim(),
                content = entry.content,
                allowAiSlot = entry.isAiSlotAllowed
            )
        }
        coordinator.updateSlashSnippets(currentSlashSnippets)
        if (coordinator.isComposing) {
            syncUiState()
        }
    }

    private fun dispatchOutcome(
        outcome: CoordinatorKeyOutcome,
        commitSourceCode: String = "",
        fromChineseRawEnter: Boolean = false
    ): EngineResult {
        return when (outcome) {
            CoordinatorKeyOutcome.PassThrough -> {
                syncUiState()
                EngineResult.PassThrough
            }
            is CoordinatorKeyOutcome.Consumed -> {
                syncUiState()
                EngineResult.Consumed
            }
            is CoordinatorKeyOutcome.Commit -> {
                syncUiState()
                observeAsciiEnglishCommitIfEligible(outcome.action, fromChineseRawEnter)
                trackPhraseSuggestionIfEligible(outcome.action, commitSourceCode)
                handleCommitAction(outcome.action, outcome.feedToAutoLearn, outcome.ui.isComposing)
            }
        }
    }

    private fun observeAsciiEnglishCommitIfEligible(action: CommitAction, fromChineseRawEnter: Boolean) {
        if (!personalEnglishAutoLearnEnabled) return
        val store = userEnglishLexiconStore ?: return
        if (isIncognitoPredicate()) return
        val plain = action as? CommitAction.PlainText ?: return
        val token = plain.text.trim()
        if (token.length in 3..24 && token.all { it in 'a'..'z' || it in 'A'..'Z' }) {
            store.observeCommittedText(
                rawText = token,
                fromChineseRawEnter = fromChineseRawEnter
            )
        }
    }

    private fun trackPhraseSuggestionIfEligible(action: CommitAction, commitSourceCode: String) {
        if (!phraseSuggestionL2Enabled ||
            isIncognitoPredicate() ||
            coordinator.profile.archetype == SchemaArchetype.SENTENCE_PINYIN
        ) {
            phraseSuggestionTracker.resetWindow()
            persistentPhraseLearner?.resetWindow()
            return
        }
        val plain = action as? CommitAction.PlainText
        if (plain == null || commitSourceCode.isEmpty() || !commitSourceCode.all { it in 'a'..'z' }) {
            phraseSuggestionTracker.resetWindow()
            persistentPhraseLearner?.resetWindow()
            return
        }

        val learner = persistentPhraseLearner
        if (silentAutoPromotePhrases && learner != null) {
            val promotedFromTemp = learner.recordTempCandidateCommitted(
                word = plain.text,
                code = commitSourceCode
            )
            if (promotedFromTemp != null) {
                addRuntimeUserPhrase(promotedFromTemp.word, promotedFromTemp.code)
            }
            val dictMeta = activeCodetableDictMeta
            val fullDictReverse = dictMeta?.reverseLookupMap.orEmpty()
            val step = learner.recordCommittedUnit(
                text = plain.text,
                code = commitSourceCode,
                autoCommitUniqueFull = coordinator.profile.autoCommitUniqueFull,
                collisionPolicy = CodetableAutoPhraseCollisionPolicy.PROTECT_UNIQUE_FULL,
                reverseLookupMap = currentReverseLookupMap.ifEmpty { fullDictReverse },
                stemByChar = dictMeta?.stemByChar.orEmpty(),
                encoderRules = dictMeta?.encoderRules.orEmpty(),
                excludeCodePrefixes = dictMeta?.excludeCodePrefixes.orEmpty(),
                fallbackReverseLookupMap = fullDictReverse,
                existsInPermanentDict = { candidateWord, phraseCode ->
                    wordExistsInKnownDict(candidateWord, phraseCode)
                },
                existingMainCandidateCount = { targetCode ->
                    val baseCount = dictMeta?.existingCodeCounts?.get(targetCode) ?: 0
                    when {
                        baseCount > 0 -> baseCount
                        targetCode in uniqueSingleChar4Codes -> 1
                        else -> runCatching {
                            rimeClient.probeBatchCandidatesForCodes(listOf(targetCode), maxCount = 6)
                                .firstOrNull()?.size ?: 0
                        }.getOrDefault(0)
                    }
                }
            )
            for (p in step.promoted) {
                addRuntimeUserPhrase(p.word, p.code)
            }
            if (step.tempSnapshotChanged || promotedFromTemp != null) {
                coordinator.updateTempUserWordsByCode(learner.snapshotTempWordsByCode())
            }
            return
        }

        val suggestion = phraseSuggestionTracker.recordCommittedUnitWithCodeCheck(
            text = plain.text,
            code = commitSourceCode,
            existsInDict = ::wordExistsInKnownDict,
            isUniqueSingleCharCode = { code -> code in uniqueSingleChar4Codes },
            singleCharCodeLookup = ::bestSingleCharCodeForAutoEncode
        )
        if (suggestion != null) {
            onPhraseSuggestion?.invoke(suggestion)
        }
    }

    private fun bestSingleCharCodeForAutoEncode(ch: String): String? {
        val meta = activeCodetableDictMeta
        val stem = meta?.stemByChar?.get(ch)?.trim()?.lowercase()
        if (!stem.isNullOrEmpty() && stem.length >= 2 && stem.all { it in 'a'..'z' }) {
            return stem
        }
        val codes = currentReverseLookupMap[ch].orEmpty() + meta?.reverseLookupMap?.get(ch).orEmpty()
        if (codes.isEmpty()) return null
        var best: String? = null
        for (raw in codes) {
            val clean = raw.trim().lowercase()
            if (clean.length < 2 || !clean.all { it in 'a'..'z' }) continue
            if (best == null || clean.length > best.length) {
                best = clean
            }
        }
        return best
    }

    private fun wordExistsInKnownDict(word: String, suggestedCode: String? = null): Boolean {
        val cleanSuggested = suggestedCode?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val cacheKey = if (cleanSuggested != null) "$word|$cleanSuggested" else word
        synchronized(userWordsLock) {
            if (word in knownUserWords) return true
            if (word in currentReverseLookupMap) return true
            knownDictExistenceCache[cacheKey]?.let { return it }
        }

        val candidateFullCodes = LinkedHashSet<String>(2)
        if (cleanSuggested != null && cleanSuggested.all { it in 'a'..'z' }) {
            candidateFullCodes.add(cleanSuggested)
        }
        deriveXiaohe4Code(word)
            ?.takeIf { it.length == 4 }
            ?.let { candidateFullCodes.add(it) }

        val codesToProbe = LinkedHashSet<String>(8)
        val isTwoCharWord = word.codePointCount(0, word.length) == 2
        for (fullCode in candidateFullCodes) {
            if (fullCode.length >= 2) {
                if (word in currentBriefIndex.lookup2(fullCode[0], fullCode[1])) {
                    synchronized(userWordsLock) { knownDictExistenceCache[cacheKey] = true }
                    return true
                }
            }
            if (isTwoCharWord && fullCode.length >= 4) {
                if (word in currentBriefIndex.lookup2(fullCode[0], fullCode[2])) {
                    synchronized(userWordsLock) { knownDictExistenceCache[cacheKey] = true }
                    return true
                }
            }
            if (fullCode.length == 4) {
                if (currentBriefIndex.lookupNaturalContinuations(
                        prefix = fullCode.substring(0, 3),
                        limit = BriefPrefixIndex.MAX_NATURAL_CONTINUATIONS
                    ).any { it.word == word && it.fullCode == fullCode }
                ) {
                    synchronized(userWordsLock) { knownDictExistenceCache[cacheKey] = true }
                    return true
                }
            }
            // Probe exact 4-code, 3-code brief, and 2-code brief slots (including AaBa initials for
            // 2-char phrases) directly against librime so precompiled `.table.bin` and 2/3-code
            // phrases (e.g. `功能`) are never falsely re-suggested.
            if (fullCode.length >= 4) codesToProbe.add(fullCode.substring(0, 4))
            if (fullCode.length >= 3) codesToProbe.add(fullCode.substring(0, 3))
            if (fullCode.length >= 2) codesToProbe.add(fullCode.substring(0, 2))
            if (isTwoCharWord && fullCode.length >= 4) {
                codesToProbe.add("${fullCode[0]}${fullCode[2]}")
            }
        }

        val existsInLiveRime = if (codesToProbe.isNotEmpty()) {
            val probeList = codesToProbe.toList()
            val batches = runCatching {
                rimeClient.probeBatchCandidatesForCodes(probeList, maxCount = 16)
            }.getOrDefault(emptyList())
            batches.any { candidates -> word in candidates }
        } else {
            false
        }
        synchronized(userWordsLock) { knownDictExistenceCache[cacheKey] = existsInLiveRime }
        return existsInLiveRime
    }

    private fun handleCommitAction(
        action: CommitAction,
        feedToAutoLearn: Boolean,
        remainComposing: Boolean
    ): EngineResult {
        // Execute builtin DirectCommand side effects (`oqm`, `ovy`, `ojf`, `oai`) directly when needed
        if (action is CommitAction.Command) {
            executeBuiltinCommand(action.commandType)
            return EngineResult.Consumed
        }

        // When host AndroidCommitExecutor is wired, delegate rich batch actions (`PairedText`, `UndoLastCommit`, etc.)
        if (commitExecutor != null) {
            commitExecutor.execute(
                action = action,
                profile = coordinator.profile,
                feedToAutoLearn = feedToAutoLearn
            )
            return EngineResult.Consumed
        }

        // Pure string fallback when running through standard EngineResult.Commit
        return when (action) {
            is CommitAction.PlainText -> EngineResult.Commit(action.text, remainComposing)
            is CommitAction.PairedText -> EngineResult.Commit(
                text = action.left + action.right,
                remainComposing = remainComposing,
                cursorLeftOffset = action.right.length
            )
            CommitAction.RepeatLastCommit -> EngineResult.Commit(coordinator.lastCommittedPreview, remainComposing)
            CommitAction.UndoLastCommit -> EngineResult.Consumed
            is CommitAction.CopyToClipboard -> {
                onToast(action.toastMessage)
                EngineResult.Consumed
            }
            is CommitAction.Command -> {
                executeBuiltinCommand(action.commandType)
                EngineResult.Consumed
            }
            is CommitAction.OpenUrl,
            is CommitAction.OpenLocalPath,
            is CommitAction.OpenSystemTool,
            is CommitAction.LaunchApp,
            is CommitAction.EditorAction,
            is CommitAction.EditorSequence -> EngineResult.Consumed
            is CommitAction.ReplacePrefix -> handleCommitAction(action.replacement, feedToAutoLearn = false, remainComposing = remainComposing)
            is CommitAction.Composite -> {
                val sb = StringBuilder()
                for (step in action.steps) {
                    when (step) {
                        is CommitAction.PlainText -> sb.append(step.text)
                        is CommitAction.PairedText -> sb.append(step.left).append(step.right)
                        CommitAction.RepeatLastCommit -> sb.append(coordinator.lastCommittedPreview)
                        is CommitAction.Command -> executeBuiltinCommand(step.commandType)
                        else -> {}
                    }
                }
                if (sb.isNotEmpty()) {
                    EngineResult.Commit(sb.toString(), remainComposing)
                } else {
                    EngineResult.Consumed
                }
            }
        }
    }

    private fun executeBuiltinCommand(cmd: DirectCommandType) {
        when (cmd) {
            DirectCommandType.TOGGLE_FULL_CODE_DICT -> {
                val enabled = subDictToggleManager?.toggleFullCodeDict(coordinator.profile.schemaId) ?: false
                onToast(if (enabled) "✓ 全码字词库已开启 (oqm)" else "✓ 全码字词库已关闭 (oqm)")
            }
            DirectCommandType.TOGGLE_ASCII_PUNCT -> {
                val next = !rimeClient.getOption("ascii_punct")
                rimeClient.setOption("ascii_punct", next)
                onToast(if (next) "英文标点 (.)" else "中文标点 (。)")
            }
            DirectCommandType.TOGGLE_SIMPLIFICATION -> {
                val next = !rimeClient.getOption("simplification")
                rimeClient.setOption("simplification", next)
                onToast(if (next) "繁體中文模式" else "简体中文模式")
            }
            DirectCommandType.OPEN_HELP_ME_WRITE -> {
                onOpenHelpMeWrite()
            }
            DirectCommandType.OPEN_ASK_AI -> {
                onOpenAskAi()
            }
            DirectCommandType.TOGGLE_SINGLE_CHAR_MODE -> {
                val enabled = coordinator.singleCharMode
                onSingleCharModeChanged?.invoke(enabled)
                onToast(if (enabled) "✓ 单字模式已开启 (odz)" else "✓ 单字模式已关闭 (odz)")
            }
            DirectCommandType.OPEN_QUICK_ADD_WORD -> {
                onOpenQuickAddWord()
            }
            DirectCommandType.TRIGGER_DUAL_LOOKUP -> {
                triggerDualLookup()
            }
        }
    }

    fun reloadDirectCommands() {
        userDirectCommandRegistry?.loadFromDisk()
    }

    fun reloadContextTriggersIfModified() {
        val (reloaded, _) = contextTriggerManager?.reloadIfModifiedExternally(force = false) ?: (false to null)
        if (reloaded) {
            coordinator.contextTriggerManager = contextTriggerManager
            syncUiState()
        }
    }

    fun reloadContextTriggers() {
        contextTriggerManager?.loadFromDisk(force = true)
        coordinator.contextTriggerManager = contextTriggerManager
        coordinator.reloadShadowRules()
        userDirectCommandRegistry?.loadFromDisk()
        reloadUserDictWordsCache(activeProfile.schemaId)
    }

    fun triggerDualLookup(targetCode: String = ContextTriggerDictManager.DEFAULT_DUAL_LOOKUP_CODE): EngineResult {
        return dispatchOutcome(
            outcome = coordinator.triggerDualLookup(targetCode),
            commitSourceCode = targetCode
        )
    }

    private fun syncUiState() {
        if (!coordinator.isComposing && currentMaxCandidates != RimeInputEngine.DEFAULT_PAGE_SIZE) {
            currentMaxCandidates = RimeInputEngine.DEFAULT_PAGE_SIZE
            rimeClient.pageSize = RimeInputEngine.DEFAULT_PAGE_SIZE
        }
        val barState = CandidateBarViewModel.mapSnapshot(
            coordinator.snapshotUi(maxCandidates = currentMaxCandidates)
        )
        val hasMore = barState.hasMore && currentMaxCandidates < RimeInputEngine.MAX_CANDIDATE_FETCH_LIMIT
        val next = EngineState(
            preedit = barState.preeditText,
            rawCode = barState.rawCode,
            candidates = barState.candidates,
            hasMore = hasMore,
            isComposing = barState.isComposing,
            isOrqDateActive = barState.isOrqDateActive,
            orqDateOffsetDays = barState.orqDateOffsetDays
        )
        _state.value = next
        onUiStateSynced?.invoke(next, coordinator.singleCharMode, currentPinnedWordsForBuffer())
    }

    companion object {
        const val DEFAULT_NATURAL_CONTINUATION_LIMIT = 3

        private fun buildUniqueSingleChar4Codes(reverseLookupMap: Map<String, List<String>>): Set<String> {
            if (reverseLookupMap.isEmpty()) return emptySet()
            val counts = HashMap<String, Int>(reverseLookupMap.size)
            for ((word, codes) in reverseLookupMap) {
                if (word.codePointCount(0, word.length) != 1) continue
                for (raw in codes) {
                    val c = raw.trim().lowercase(Locale.ROOT)
                    if (c.length == 4 && c.all { it in 'a'..'z' }) {
                        counts[c] = (counts[c] ?: 0) + 1
                    }
                }
            }
            return counts.filterValues { it == 1 }.keys
        }
    }
}
