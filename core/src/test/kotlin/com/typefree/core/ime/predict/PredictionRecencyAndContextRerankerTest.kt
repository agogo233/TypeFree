package com.typefree.core.ime.predict

import com.typefree.core.ime.profile.SchemaArchetype
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files

class PredictionRecencyAndContextRerankerTest {

    private data class StubCand(
        val text: String,
        val comment: String = "",
        val pinned: Boolean = false
    )

    @Test
    fun recencyDecay_enforces30DayHalfLifeAnd1HourJitterFreeWindow() {
        val dayMs = 86_400_000L
        val now = 1_760_000_000_000L

        // Within 1 hour -> exact integer count with zero decay jitter
        assertEquals(3.0, PredictionRecencyDecay.computeDecayedScore(3, now - 1_800_000L, now), 1e-9)

        // Exactly 30 days -> 0.5x half-life
        assertEquals(2.0, PredictionRecencyDecay.computeDecayedScore(4, now - 30L * dayMs, now), 1e-6)

        // 90 days (3 half-lives) -> 0.125x
        assertEquals(0.375, PredictionRecencyDecay.computeDecayedScore(3, now - 90L * dayMs, now), 1e-6)

        // Synthetic test timestamps (< year 2000) preserve deterministic reference time
        assertEquals(15_000L, PredictionRecencyDecay.resolveReferenceNowMs(now, 15_000L))
    }

    @Test
    fun reranker_promotesMatchingHomophoneWithoutFabricatingCandidates() {
        val continuations = ProbabilityAssociationFuser.fuse(
            prevWord = "查询",
            baseContinuations = TypingContextCandidateReranker.collocationContinuationsFor("查询"),
            afterWholeWord = true,
            limit = 16
        )
        val cands = listOf(
            StubCand("借口"),
            StubCand("街口"),
            StubCand("接口"),
            StubCand("接"),
            StubCand("借")
        )
        val res = TypingContextCandidateReranker.rerank(
            candidates = cands,
            textExtractor = { it.text },
            commentExtractor = { it.comment },
            schemaId = "rime_ice",
            rawBuffer = "jiekou",
            preedit = "jie kou",
            continuations = continuations
        )

        assertTrue(res.reranked)
        assertEquals(listOf("接口", "借口", "街口", "接", "借"), res.candidates.map { it.text })
        assertArrayEquals(intArrayOf(2, 0, 1, 3, 4), res.originIndices)
    }

    @Test
    fun reranker_neverLetsShorterPrefixWordHijackLongerFullClauseCandidate() {
        // After "今天", "下午" has a very high continuation probability (0.24),
        // but when typing 4-syllable "xiawukaihui" ("下午开会"), "下午" (len 2) MUST NOT hijack "下午开会" (len 4)!
        val continuations = ProbabilityAssociationFuser.fuse(
            prevWord = "今天",
            baseContinuations = listOf(ScoredContinuation("下午", 0.35f)),
            afterWholeWord = true,
            limit = 8
        )
        val cands = listOf(
            StubCand("下午开会"),
            StubCand("下午"),
            StubCand("下")
        )
        val res = TypingContextCandidateReranker.rerank(
            candidates = cands,
            textExtractor = { it.text },
            schemaId = "rime_ice",
            rawBuffer = "xiawukaihui",
            preedit = "xia wu kai hui",
            continuations = continuations
        )

        assertFalse(res.reranked)
        assertEquals("下午开会", res.candidates.first().text)
    }

    @Test
    fun reranker_blocksPartialSegmentSelectionCodetablesSlashAndFuzzyReadingMismatches() {
        val continuations = ProbabilityAssociationFuser.fuse(
            prevWord = "查询",
            baseContinuations = TypingContextCandidateReranker.collocationContinuationsFor("查询") +
                listOf(ScoredContinuation("到", 0.25f), ScoredContinuation("结构", 0.25f)),
            afterWholeWord = true,
            limit = 16
        )
        val cands = listOf(StubCand("借口"), StubCand("接口"))

        // 1. Mid-selection confirmed CJK prefix in preedit -> disabled
        val midSeg = TypingContextCandidateReranker.rerank(
            candidates = cands,
            textExtractor = { it.text },
            schemaId = "rime_ice",
            rawBuffer = "chaxunjiekou",
            preedit = "查询jie kou",
            continuations = continuations
        )
        assertFalse(midSeg.reranked)

        // 2. Codetable schemas (wubi86, flypy, tiger, xkjd6) -> disabled
        for ((sid, arch) in listOf(
            "wubi86" to SchemaArchetype.FIXED_SHAPECODE,
            "flypy" to SchemaArchetype.FIXED_YINXING,
            "tiger" to SchemaArchetype.FIXED_SHAPECODE,
            "xkjd6" to SchemaArchetype.PUSH_TOPUP_CODE
        )) {
            val ctRes = TypingContextCandidateReranker.rerank(
                candidates = cands,
                textExtractor = { it.text },
                schemaId = sid,
                archetype = arch,
                rawBuffer = "jiek",
                preedit = "jiek",
                continuations = continuations
            )
            assertFalse("Codetable $sid must never trigger pinyin context reranker", ctRes.reranked)
        }

        // 3. Reading table blocks fuzzy/completion mismatch ("结构" jie gou must NOT hijack "jie kou"; "到" dao must NOT hijack "da")
        val dictSample = """
            ---
            name: 8105
            ...
            借	jie	100
            接	jie	100
            口	kou	100
            结	jie	100
            构	gou	100
            大	da	100
            到	dao	100
        """.trimIndent()
        val readingTable = PinyinCharReadingTable.loadFromStream(
            ByteArrayInputStream(dictSample.toByteArray(Charsets.UTF_8))
        )

        val fuzzyCands = listOf(StubCand("借口"), StubCand("结构"))
        val fuzzyRes = TypingContextCandidateReranker.rerank(
            candidates = fuzzyCands,
            textExtractor = { it.text },
            schemaId = "rime_ice",
            rawBuffer = "jiekou",
            preedit = "jie kou",
            continuations = continuations,
            charReadingTable = readingTable
        )
        assertFalse(fuzzyRes.reranked)
        assertEquals("借口", fuzzyRes.candidates.first().text)

        val completionSingle = listOf(StubCand("大"), StubCand("到"))
        val singleRes = TypingContextCandidateReranker.rerank(
            candidates = completionSingle,
            textExtractor = { it.text },
            schemaId = "rime_ice",
            rawBuffer = "da",
            preedit = "da",
            continuations = continuations,
            charReadingTable = readingTable
        )
        assertFalse(singleRes.reranked)
        assertEquals("大", singleRes.candidates.first().text)

        // 4. T9 mode ("543568" -> "jie kou") promotes matching T9 candidate
        val t9Cands = listOf(
            StubCand("借口", comment = "jie kou"),
            StubCand("接口", comment = "jie kou")
        )
        val t9Res = TypingContextCandidateReranker.rerank(
            candidates = t9Cands,
            textExtractor = { it.text },
            commentExtractor = { it.comment },
            schemaId = "t9",
            rawBuffer = "543568",
            preedit = "543'568",
            continuations = continuations
        )
        assertTrue(t9Res.reranked)
        assertEquals("接口", t9Res.candidates.first().text)
    }

    @Test
    fun reranker_ignoresSingleAccidentalPersonalObservationWithoutBasePrior() {
        val singleAccident = ProbabilityAssociationFuser.fuse(
            prevWord = "查询",
            baseContinuations = emptyList(),
            bigramObservations = listOf(PersonalObservation("街口", decayedScore = 1.0, rawCount = 1, lastUsedMs = 100L)),
            afterWholeWord = true,
            limit = 8
        )
        val cands = listOf(StubCand("借口"), StubCand("街口"))
        val res1 = TypingContextCandidateReranker.rerank(
            candidates = cands,
            textExtractor = { it.text },
            schemaId = "rime_ice",
            rawBuffer = "jiekou",
            preedit = "jie kou",
            continuations = singleAccident
        )
        assertFalse("1-observation uncorroborated personal bigram must not flip Top-1", res1.reranked)

        val repeatedHabit = ProbabilityAssociationFuser.fuse(
            prevWord = "查询",
            baseContinuations = emptyList(),
            bigramObservations = listOf(PersonalObservation("街口", decayedScore = 2.0, rawCount = 2, lastUsedMs = 200L)),
            afterWholeWord = true,
            limit = 8
        )
        val res2 = TypingContextCandidateReranker.rerank(
            candidates = cands,
            textExtractor = { it.text },
            schemaId = "rime_ice",
            rawBuffer = "jiekou",
            preedit = "jie kou",
            continuations = repeatedHabit
        )
        assertTrue("2-observation deliberate habit should promote candidate in context", res2.reranked)
        assertEquals("街口", res2.candidates.first().text)
    }

    @Test
    fun coreLexiconPrefixIndex_and_charReadingTable_shortCircuitUnmodifiedSharedDir_andInvalidateOnFileEdit() {
        val tempRoot = Files.createTempDirectory("tf_prefix_stamp_test").toFile()
        try {
            val cnDicts = File(tempRoot, "cn_dicts").apply { mkdirs() }
            val baseFile = File(cnDicts, "base.dict.yaml")
            val charFile = File(cnDicts, "8105.dict.yaml")
            baseFile.writeText(
                """
                ---
                name: base
                version: "1.0"
                ...
                人工智能	ren gong zhi neng	5000
                人工成本	ren gong cheng ben	1800
                机器学习	ji qi xue xi	3200
                """.trimIndent(),
                Charsets.UTF_8
            )
            charFile.writeText(
                """
                ---
                name: 8105
                version: "1.0"
                ...
                行	xing	1000
                行	hang	800
                好	hao	2000
                """.trimIndent(),
                Charsets.UTF_8
            )

            val index = CoreLexiconPrefixIndex()
            assertEquals(3, index.rebuildFromRimeSharedDir(tempRoot))
            assertEquals(1, index.diskRebuildCount)
            assertEquals(listOf("智能", "成本"), index.querySuffixes("人工", limit = 4))

            val reading1 = PinyinCharReadingTable.loadFromRimeSharedDir(tempRoot)
            assertFalse(reading1.isEmpty)

            // Repeated reloads during rapid input-schema switching must 100% short-circuit without re-parsing
            repeat(15) {
                assertEquals(3, index.rebuildFromRimeSharedDir(tempRoot))
                val readingAgain = PinyinCharReadingTable.loadFromRimeSharedDir(tempRoot)
                assertSame("Unmodified 8105.dict.yaml must reuse cached PinyinCharReadingTable", reading1, readingAgain)
            }
            assertEquals("Unmodified cn_dicts must not trigger redundant rebuilds", 1, index.diskRebuildCount)

            // Same-byte-length replacement within the same millisecond must still invalidate via small-file CRC32
            baseFile.writeText(
                """
                ---
                name: base
                version: "1.0"
                ...
                人工智能	ren gong zhi neng	5000
                人工审核	ren gong cheng ben	1800
                机器学习	ji qi xue xi	3200
                """.trimIndent(),
                Charsets.UTF_8
            )
            assertEquals(3, index.rebuildFromRimeSharedDir(tempRoot))
            assertEquals("Modified base.dict.yaml must invalidate stamp cache and rebuild once", 2, index.diskRebuildCount)
            assertEquals(listOf("智能", "审核"), index.querySuffixes("人工", limit = 4))
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
