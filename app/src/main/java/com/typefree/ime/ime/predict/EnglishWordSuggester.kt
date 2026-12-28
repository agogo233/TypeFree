package com.typefree.ime.ime.predict

import com.typefree.core.ime.enhancer.EnglishWordTrie
import com.typefree.core.ime.enhancer.UserEnglishLexiconStore
import com.typefree.core.ime.predict.CoreEnglishSuggester
import com.typefree.core.spi.SystemClockProvider

data class EnglishSuggestionResult(
    val prefix: String,
    val replaceLength: Int,
    val suggestions: List<String>,
    val prevWord: String? = null
)

/**
 * Android thin wrapper over `:core-oss` [CoreEnglishSuggester] providing frequency-ranked
 * English prefix completions, post-space next-word Bigram predictions, 1-letter contextual
 * continuations, and Top-10,000 single-edit fuzzy prefix recall.
 */
class EnglishWordSuggester @JvmOverloads constructor(
    customTrie: EnglishWordTrie? = null,
    userEnglishStore: UserEnglishLexiconStore? = null
) {
    private val delegate = CoreEnglishSuggester(
        customTrie = customTrie,
        userEnglishStore = userEnglishStore
    )

    fun setUserEnglishLexiconStore(store: UserEnglishLexiconStore?) {
        delegate.setUserEnglishLexiconStore(store)
    }

    fun suggestForBeforeCursor(
        textBeforeCursor: String,
        limit: Int = 6,
        nowMs: Long = SystemClockProvider.nowMs()
    ): EnglishSuggestionResult? {
        val hit = delegate.suggestForBeforeCursor(
            textBeforeCursor = textBeforeCursor,
            limit = limit,
            nowMs = nowMs
        ) ?: return null
        return EnglishSuggestionResult(
            prefix = hit.prefix,
            replaceLength = hit.replaceLength,
            suggestions = hit.suggestions,
            prevWord = hit.prevWord
        )
    }

    fun suggestNextWords(
        prevWord: String,
        limit: Int = CoreEnglishSuggester.DEFAULT_NEXT_WORD_LIMIT,
        nowMs: Long = SystemClockProvider.nowMs()
    ): List<String> = delegate.suggestNextWords(prevWord = prevWord, limit = limit, nowMs = nowMs)

    @JvmOverloads
    fun suggestWords(
        prefix: String,
        limit: Int = 6,
        prevWord: String? = null,
        allowSingleCharWithContext: Boolean = !prevWord.isNullOrBlank(),
        nowMs: Long = SystemClockProvider.nowMs()
    ): List<String> = delegate.suggestWords(
        prefix = prefix,
        limit = limit,
        prevWord = prevWord,
        allowSingleCharWithContext = allowSingleCharWithContext,
        nowMs = nowMs
    )

    companion object {
        const val MIN_PREFIX_LEN = CoreEnglishSuggester.MIN_PREFIX_LEN
        const val MAX_PREFIX_LEN = CoreEnglishSuggester.MAX_PREFIX_LEN

        fun extractTrailingEnglishPrefix(textBeforeCursor: String): String? =
            CoreEnglishSuggester.extractTrailingEnglishPrefix(textBeforeCursor)

        fun adaptCase(word: String, prefix: String): String =
            CoreEnglishSuggester.adaptCase(word = word, prefix = prefix)
    }
}
