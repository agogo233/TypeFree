package com.typefree.core.ime.predict

import com.typefree.core.ime.enhancer.EnglishWordTrie
import com.typefree.core.ime.enhancer.UserEnglishLexiconStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.math.ceil

class CoreEnglishSuggesterAndFuzzyTrieTest {

    @Test
    fun `built-in lexicon and bigram resources load ~29k weighted words without AA noise and preserve proper casing`() {
        val trie = EnglishWordTrie.defaultBuiltIn()
        assertTrue(
            "Built-in EnglishWordTrie must contain 28,000..30,000 words, got ${trie.wordCount}",
            trie.wordCount in 28_000..30_000
        )
        assertFalse("Noise token 'AA' / 'aa' must not exist in built-in lexicon", trie.containsWord("aa"))
        assertFalse("Noise token 'aaa' must not exist in built-in lexicon", trie.containsWord("aaa"))

        // Inflections (-ing/-ed/-tion/-ly) and modern vocabulary
        for (word in listOf("looking", "improved", "implementation", "definitely", "important", "improve", "implement")) {
            assertTrue("Missing common modern English word '$word'", trie.containsWord(word))
        }

        // Proper-noun native capitalization
        val expectedProper = mapOf(
            "iphone" to "iPhone",
            "github" to "GitHub",
            "typescript" to "TypeScript",
            "macos" to "macOS",
            "windows" to "Windows",
            "android" to "Android",
            "api" to "API",
            "json" to "JSON"
        )
        for ((lower, canonical) in expectedProper) {
            assertEquals("Native proper casing mismatch for '$lower'", canonical, trie.resolveCanonicalWord(lower))
        }

        val bigrams = EnglishBigramTable.defaultBuiltIn()
        assertTrue("Expected >= 4,500 predecessor keys in en_bigrams_compact.tsv, got ${bigrams.predecessorCount}", bigrams.predecessorCount >= 4_500)
        assertEquals("you", bigrams.queryNextWords("thank").firstOrNull()?.canonicalWord)
        assertEquals("forward", bigrams.queryNextWords("looking").firstOrNull()?.canonicalWord)
        assertTrue(bigrams.queryNextWords("looking").any { it.canonicalWord == "for" })
        assertEquals("the", bigrams.queryNextWords("by").firstOrNull()?.canonicalWord)
        assertEquals("free", bigrams.queryNextWords("feel").firstOrNull()?.canonicalWord)
        assertTrue(bigrams.queryNextWords("feel").any { it.canonicalWord == "like" })
    }

    @Test
    fun `frequency ranking removes short-word bias on imp and preserves case adaptation`() {
        val suggester = CoreEnglishSuggester()

        // No context: typing "imp" must rank high-frequency practical words first (important / improve / impact / implement)
        val impLower = suggester.suggestWords("imp", limit = 6)
        assertEquals("important", impLower.first())
        assertTrue("Expected 'improve' in top suggestions for 'imp', got $impLower", "improve" in impLower)
        assertTrue("Expected 'implement' in top suggestions for 'imp', got $impLower", "implement" in impLower)
        assertFalse("Rare short word 'imp' must not hijack top-4 of 'imp', got $impLower", impLower.take(4).contains("imp"))

        // Case adaptation: imp -> important, Imp -> Important, IMP -> IMPORTANT
        assertEquals("Important", suggester.suggestWords("Imp", limit = 4).first())
        assertEquals("IMPORTANT", suggester.suggestWords("IMP", limit = 4).first())

        // Native brand & acronym casing on lowercase prefix, and ALL-CAPS override on uppercase prefix
        assertTrue("iPhone" in suggester.suggestWords("iph", limit = 4))
        assertTrue("GitHub" in suggester.suggestWords("gith", limit = 4))
        assertTrue("TypeScript" in suggester.suggestWords("types", limit = 4))
        assertTrue("macOS" in suggester.suggestWords("maco", limit = 4))
        assertTrue("Android" in suggester.suggestWords("andr", limit = 4))
        assertTrue("JSON" in suggester.suggestWords("jso", limit = 4))
        assertTrue("GITHUB" in suggester.suggestWords("GITH", limit = 4))

        // Common exact matches still retain natural top placement
        assertEquals("the", suggester.suggestWords("the", limit = 4).first())
        assertEquals("work", suggester.suggestWords("work", limit = 4).first())
    }

    @Test
    fun `post-space next-word bigram and 1-letter contextual prefix filtering work seamlessly while guarding URLs and standalone 1-char`() {
        val suggester = CoreEnglishSuggester()

        // 1. Post-space next-word suggestions (replaceLength = 0)
        val afterThank = suggester.suggestForBeforeCursor("thank ", limit = 5)
        assertNotNull(afterThank)
        assertEquals(0, afterThank!!.replaceLength)
        assertEquals("you", afterThank.suggestions.first())

        val afterLooking = suggester.suggestForBeforeCursor("I am looking ", limit = 5)
        assertNotNull(afterLooking)
        assertEquals(0, afterLooking!!.replaceLength)
        assertEquals("forward", afterLooking.suggestions.first())
        assertTrue("for" in afterLooking.suggestions)

        // 2. 1-letter contextual prefix filtering immediately after space (replaceLength = 1)
        val thankY = suggester.suggestForBeforeCursor("thank y", limit = 6)
        assertNotNull(thankY)
        assertEquals("y", thankY!!.prefix)
        assertEquals(1, thankY.replaceLength)
        assertEquals("you", thankY.suggestions.first())

        val lookingF = suggester.suggestForBeforeCursor("looking f", limit = 6)
        assertNotNull(lookingF)
        assertEquals("f", lookingF!!.prefix)
        assertEquals(1, lookingF.replaceLength)
        assertEquals("forward", lookingF.suggestions.first())
        assertEquals("for", lookingF.suggestions[1])

        // TitleCase 1-letter continuation
        val thankYUpper = suggester.suggestForBeforeCursor("Thank Y", limit = 4)
        assertNotNull(thankYUpper)
        assertEquals("You", thankYUpper!!.suggestions.first())

        // 3. Standalone 1-letter without preceding prose word & URL/email/code prefixes stay suppressed
        assertNull("Standalone 1-char at start of text must not pop suggestions", suggester.suggestForBeforeCursor("y"))
        assertNull("Sentence boundary resets previous word context for 1-char", suggester.suggestForBeforeCursor("Thank. y"))
        assertNull("URL path must not trigger prose suggestions", suggester.suggestForBeforeCursor("https://thank "))
        assertNull("URL host must not trigger prose suggestions", suggester.suggestForBeforeCursor("https://gith"))
        assertNull("Email domain must not trigger prose suggestions", suggester.suggestForBeforeCursor("dev@gma"))
        assertNull("Dotted identifier must not trigger prose suggestions", suggester.suggestForBeforeCursor("window.loc"))
        assertNull("Snake_case identifier must not trigger prose suggestions", suggester.suggestForBeforeCursor("my_thank y"))
    }

    @Test
    fun `personal English bigram learning persists with 30-day decay and strictly isolates incognito mode`() {
        val tempDir = Files.createTempDirectory("tf-en-bigram-store-").toFile()
        try {
            val baseTime = 1_760_000_000_000L
            val dayMs = 86_400_000L
            val store = UserEnglishLexiconStore(sharedDir = tempDir)
            val suggester = CoreEnglishSuggester(userEnglishStore = store)

            // 1. Incognito mode blocks both personal word staging and personal bigram persistence
            store.isIncognitoMode = true
            assertFalse(store.recordEnglishBigram("project", "falcon", nowMs = baseTime))
            assertTrue(store.observeCommittedText("project falcon", nowMs = baseTime).isEmpty())
            assertEquals(0, store.getPersonalBigramCount("project", "falcon"))
            assertFalse("Incognito must never write en_personal_bigrams.tsv", File(tempDir, UserEnglishLexiconStore.PERSONAL_BIGRAMS_FILENAME).exists())

            // 2. Normal mode learns personal bigrams, survives disk reload, and applies 30-day half-life decay
            store.isIncognitoMode = false
            val ninetyDaysAgo = baseTime - 90L * dayMs
            repeat(3) { step ->
                assertTrue(store.recordEnglishBigram("project", "legacy", nowMs = ninetyDaysAgo + step * 1_000L))
            }
            repeat(2) { step ->
                assertTrue(store.recordEnglishBigram("project", "aurora", nowMs = baseTime - (2 - step) * 1_000L))
            }
            assertTrue(File(tempDir, UserEnglishLexiconStore.PERSONAL_BIGRAMS_FILENAME).isFile)

            val reloaded = UserEnglishLexiconStore(sharedDir = tempDir)
            assertEquals(
                listOf("aurora", "legacy"),
                reloaded.queryNextWords("project", limit = 4, nowMs = baseTime).map { it.canonicalWord }
            )
            val reloadedSuggester = CoreEnglishSuggester(userEnglishStore = reloaded)
            // 3x 90 days ago (decayed = 3 * 0.125 = 0.375) loses to 2x today (decayed = 2.0)
            val afterProject = reloadedSuggester.suggestForBeforeCursor("project ", limit = 5, nowMs = baseTime)
            assertNotNull(afterProject)
            assertEquals("aurora", afterProject!!.suggestions.first())

            // 1-letter contextual filter promotes personal bigram
            val projectA = reloadedSuggester.suggestForBeforeCursor("project a", limit = 5, nowMs = baseTime)
            assertNotNull(projectA)
            assertEquals("aurora", projectA!!.suggestions.first())

            // Tombstoning a word purges it from personal bigram predictions immediately
            reloaded.removeAndTombstoneWord("aurora")
            val afterTombstone = reloadedSuggester.suggestForBeforeCursor("project ", limit = 5, nowMs = baseTime)
            assertFalse(afterTombstone?.suggestions.orEmpty().contains("aurora"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `1-edit QWERTY neighbor transposition and omission fuzzy recall ranks after exact and personal words with p95 under 0_5ms`() {
        val tempDir = Files.createTempDirectory("tf-en-fuzzy-perf-").toFile()
        try {
            val store = UserEnglishLexiconStore(sharedDir = tempDir)
            store.upsertPromotedWord("DefibPro", nowMs = 1_760_000_000_000L)
            val suggester = CoreEnglishSuggester(userEnglishStore = store)
            val trie = EnglishWordTrie.defaultBuiltIn()

            // 1. QWERTY adjacent key substitution (`defib` -> 'b' adjacent to 'n' -> `definitely`)
            //    AND personal exact prefix `DefibPro` MUST rank ahead of fuzzy `definitely`!
            val defibHits = suggester.suggestWords("defib", limit = 6)
            assertEquals("Personal exact match must precede fuzzy recall", "DefibPro", defibHits.first())
            assertTrue("Expected fuzzy QWERTY recall 'definitely' for 'defib', got $defibHits", "definitely" in defibHits)

            // 2. Adjacent 2-letter transposition (`recie` -> `recei` -> `receive` / `received`)
            val recieHits = suggester.suggestWords("recie", limit = 6)
            assertTrue(
                "Expected transposed recall 'receive' or 'received' for 'recie', got $recieHits",
                recieHits.any { it == "receive" || it == "received" }
            )

            // 3. Internal single-letter omission (`imprtant` -> `important`)
            val omitHits = suggester.suggestWords("imprtant", limit = 6)
            assertEquals("important", omitHits.first())

            // 4. Case adaptation on fuzzy recall (`Defib` -> `Definitely` when no personal override)
            val cleanSuggester = CoreEnglishSuggester()
            assertEquals("Definitely", cleanSuggester.suggestWords("Defib", limit = 4).first())

            // 5. Latency benchmark: 2,000 queries across exact + fuzzy prefixes -> p95 MUST be < 0.5 ms (500,000 ns)
            val queries = listOf(
                "imp", "defib", "recie", "imprtant", "githun", "typescrpt",
                "abnd", "envirn", "performnce", "thank", "looking", "maco",
                "scheud", "availble", "quesit", "developm", "architct", "knwo"
            )
            // Warmup JIT
            repeat(300) { idx ->
                val q = queries[idx % queries.size]
                trie.suggestRankedEntries(q, limit = 6)
                trie.suggestFuzzyRankedEntries(q, limit = 6)
                cleanSuggester.suggestWords(q, limit = 6)
            }

            val samplesNs = LongArray(2_000)
            for (i in samplesNs.indices) {
                val q = queries[i % queries.size]
                val t0 = System.nanoTime()
                val res = cleanSuggester.suggestWords(q, limit = 6)
                val elapsed = System.nanoTime() - t0
                check(res.isNotEmpty()) { "Expected non-empty result for benchmark query '$q'" }
                samplesNs[i] = elapsed
            }
            samplesNs.sort()
            val p95Index = (ceil(samplesNs.size * 0.95).toInt() - 1).coerceIn(0, samplesNs.lastIndex)
            val p95Ms = samplesNs[p95Index] / 1_000_000.0
            assertTrue(
                "Single-query p95 latency must be < 0.50 ms, got ${"%.4f".format(p95Ms)} ms",
                p95Ms < 0.50
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `English suggestions and next-word bigrams work seamlessly right after Chinese text and CJK punctuation`() {
        val suggester = CoreEnglishSuggester()

        // 1. Direct Chinese -> English transition without intervening space ("你好imp", "我们使用andr")
        val afterChinese = suggester.suggestForBeforeCursor("你好imp", limit = 6)
        assertNotNull("Typing English directly after Chinese characters must yield suggestions", afterChinese)
        assertEquals("imp", afterChinese!!.prefix)
        assertEquals(3, afterChinese.replaceLength)
        assertEquals("important", afterChinese.suggestions.first())

        val afterChineseBrand = suggester.suggestForBeforeCursor("安卓手机使用andr", limit = 6)
        assertNotNull(afterChineseBrand)
        assertEquals("andr", afterChineseBrand!!.prefix)
        assertEquals(4, afterChineseBrand.replaceLength)
        assertTrue("Android" in afterChineseBrand.suggestions)

        // 2. Chinese + CJK / fullwidth punctuation -> English ("你好，imp", "好的。imp", "注意：imp", "测试（imp", "测试(imp")
        for (before in listOf("你好，imp", "好的。imp", "请问？imp", "太棒了！imp", "注意：imp", "第一；imp", "苹果、imp", "测试（imp", "测试(imp", "破折号—imp", "省略号…imp")) {
            val hit = suggester.suggestForBeforeCursor(before, limit = 4)
            assertNotNull("Expected English suggestions for '$before'", hit)
            assertEquals("imp", hit!!.prefix)
            assertEquals(3, hit.replaceLength)
            assertEquals("important", hit.suggestions.first())
        }

        // 3. Zero-width sentinel between committed Chinese and typed English ("你好\u200Bimp")
        val afterZwsp = suggester.suggestForBeforeCursor("你好\u200Bimp", limit = 4)
        assertNotNull(afterZwsp)
        assertEquals("imp", afterZwsp!!.prefix)
        assertEquals(3, afterZwsp.replaceLength)
        assertEquals("important", afterZwsp.suggestions.first())

        // 4. Post-space next-word bigram and 1-letter contextual filter when English word started right after Chinese
        val chineseThenThankSpace = suggester.suggestForBeforeCursor("非常thank ", limit = 5)
        assertNotNull("Expected next-word bigram after '非常thank '", chineseThenThankSpace)
        assertEquals(0, chineseThenThankSpace!!.replaceLength)
        assertEquals("you", chineseThenThankSpace.suggestions.first())

        val chineseThenThankY = suggester.suggestForBeforeCursor("非常thank y", limit = 5)
        assertNotNull("Expected 1-letter contextual suggestion after '非常thank y'", chineseThenThankY)
        assertEquals("y", chineseThenThankY!!.prefix)
        assertEquals(1, chineseThenThankY.replaceLength)
        assertEquals("you", chineseThenThankY.suggestions.first())

        // 5. Previous URL followed by Chinese clause must allow subsequent prose English, while active URLs stay blocked
        assertTrue(CoreEnglishSuggester.isProseCursorPrefixAllowed("链接https://example.com，现在输入"))
        val afterUrlClause = suggester.suggestForBeforeCursor("链接https://example.com，现在输入imp", limit = 4)
        assertNotNull(afterUrlClause)
        assertEquals("important", afterUrlClause!!.suggestions.first())

        assertFalse(CoreEnglishSuggester.isProseCursorPrefixAllowed("链接https://gith"))
        assertNull(suggester.suggestForBeforeCursor("你好https://gith"))
        assertNull(suggester.suggestForBeforeCursor("邮箱dev@gma"))
        assertNull("ASCII code call foo(imp must remain blocked", suggester.suggestForBeforeCursor("foo(imp"))
    }
}
