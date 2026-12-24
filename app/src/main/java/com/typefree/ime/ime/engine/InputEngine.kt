package com.typefree.ime.ime.engine

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.DirectCommandType
import com.typefree.ime.data.SnippetEntry
import com.typefree.ime.ime.flypy.FlypyCandidate
import kotlinx.coroutines.flow.StateFlow

data class EngineState(
    val preedit: String = "",
    val rawCode: String = "",
    val candidates: List<FlypyCandidate> = emptyList(),
    val hasMore: Boolean = false,
    val isComposing: Boolean = false,
    val isOrqDateActive: Boolean = false,
    val orqDateOffsetDays: Int = 0,
    val t9Syllables: List<String> = emptyList()
)

sealed interface KeyInput {
    data class CharKey(
        val char: Char,
        val nowMillis: Long = System.currentTimeMillis()
    ) : KeyInput

    data class Backspace(
        val nowMillis: Long = System.currentTimeMillis(),
        val count: Int = 1
    ) : KeyInput

    data object Space : KeyInput
    data object Enter : KeyInput

    data class CommaOrPeriod(
        val isComma: Boolean,
        val commaPeriodQuickSelect: Boolean = false
    ) : KeyInput
}

sealed interface EngineResult {
    data class Commit(
        val text: String,
        val remainComposing: Boolean = false,
        val cursorLeftOffset: Int = 0
    ) : EngineResult

    data class Command(
        val commandType: DirectCommandType
    ) : EngineResult

    data class ExecuteCommitAction(
        val action: CommitAction
    ) : EngineResult

    data object Consumed : EngineResult
    data object PassThrough : EngineResult
}

/**
 * Unified typing engine contract for TypeFree v2.7, implemented by both
 * [FlypyInputEngine] (in-memory 4-code Xiaohe Yinxing / custom TSV) and
 * `RimeInputEngine` (native librime JNI for Pinyin, Double Pinyin, and custom Rime schemas).
 */
interface InputEngine {
    val state: StateFlow<EngineState>
    fun onKey(key: KeyInput): EngineResult
    fun select(index: Int): EngineResult
    fun clear()
    fun flush(): String

    fun updateSnippets(snippets: List<SnippetEntry>, nowMillis: Long = System.currentTimeMillis()) {}
    fun recordExternalCommit(text: String) {}
    fun requestMoreCandidates(minCount: Int = 0) {}
    fun resetCandidateWindowToCompact() {}
    fun setIncognitoMode(incognito: Boolean) {}
    fun setFixedCandidateOrder(fixedOrder: Boolean?) {}
}
