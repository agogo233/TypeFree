package com.typefree.core.ime.predict

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProbabilityAssociationFuserTest {

    private fun baselineForToday(): List<ScoredContinuation> =
        listOf("下午", "晚上", "早上", "可以", "已经", "有空").mapIndexed { idx, w ->
            ScoredContinuation(text = w, probability = ProbabilityAssociationFuser.rankDecayProbability(idx))
        }

    @Test
    fun singleUnseenNoiseObservationDoesNotHijackStrongBaselineTop1() {
        val fused = ProbabilityAssociationFuser.fuse(
            prevWord = "今天",
            baseContinuations = baselineForToday(),
            bigramObservations = listOf(
                PersonalObservation(text = "冷门噪声词", decayedScore = 1.0, rawCount = 1, lastUsedMs = 100L)
            ),
            afterWholeWord = true,
            limit = 8
        )

        assertEquals("下午", fused.first().text)
        assertTrue("Noise word should still surface gracefully in lower ranks", fused.any { it.text == "冷门噪声词" })
        assertTrue(fused.indexOfFirst { it.text == "冷门噪声词" } >= 2)
    }

    @Test
    fun repeatedHabitAndResonantSingleObservationMatchExpectedRanking() {
        // Mirrors real user pattern: "发版" typed twice (new habit), "晚上" typed once (resonates with L1 #2)
        val fused = ProbabilityAssociationFuser.fuse(
            prevWord = "今天",
            baseContinuations = baselineForToday(),
            bigramObservations = listOf(
                PersonalObservation(text = "发版", decayedScore = 2.0, rawCount = 2, lastUsedMs = 200L),
                PersonalObservation(text = "晚上", decayedScore = 1.0, rawCount = 1, lastUsedMs = 300L)
            ),
            afterWholeWord = true,
            limit = 8
        ).map { it.text }

        assertEquals("发版", fused[0])
        assertEquals("晚上", fused[1])
        assertEquals("下午", fused[2])
        assertEquals("早上", fused[3])
    }

    @Test
    fun contextualTrigramPromotesSpecificContinuationToTop1() {
        val baseForEvening = listOf("好", "见", "一起", "有空").mapIndexed { idx, w ->
            ScoredContinuation(text = w, probability = ProbabilityAssociationFuser.rankDecayProbability(idx))
        }
        val fused = ProbabilityAssociationFuser.fuse(
            prevWord = "晚上",
            baseContinuations = baseForEvening,
            bigramObservations = listOf(
                PersonalObservation(text = "打球", decayedScore = 1.0, rawCount = 1, lastUsedMs = 500L)
            ),
            trigramObservations = listOf(
                PersonalObservation(text = "打球", decayedScore = 1.0, rawCount = 1, lastUsedMs = 500L)
            ),
            afterWholeWord = true,
            limit = 6
        )

        assertEquals("打球", fused.first().text)
    }

    @Test
    fun afterWholeWordMasksPartialWordLexicalCompletions() {
        val singleCharMoEntries = listOf(
            ScoredContinuation(text = "名其妙", probability = 0.34f, completesPartialWord = true),
            ScoredContinuation(text = "斯科", probability = 0.14f, completesPartialWord = true),
            ScoredContinuation(text = "了", probability = 0.11f, completesPartialWord = false),
            ScoredContinuation(text = "吧", probability = 0.08f, completesPartialWord = false)
        )

        val afterSingleChar = ProbabilityAssociationFuser.fuse(
            prevWord = "莫",
            baseContinuations = singleCharMoEntries,
            afterWholeWord = false,
            limit = 6
        ).map { it.text }
        assertEquals("名其妙", afterSingleChar.first())

        val afterWholeWord = ProbabilityAssociationFuser.fuse(
            prevWord = "吃饭莫",
            baseContinuations = singleCharMoEntries,
            afterWholeWord = true,
            limit = 6
        ).map { it.text }
        assertFalse(afterWholeWord.contains("名其妙"))
        assertFalse(afterWholeWord.contains("斯科"))
        assertEquals(listOf("了", "吧"), afterWholeWord)
    }

    @Test
    fun explainedByWordsDampsRedundantSingleCharPersonalFragment() {
        val fused = ProbabilityAssociationFuser.fuse(
            prevWord = "下午",
            baseContinuations = emptyList(),
            bigramObservations = listOf(
                PersonalObservation(text = "开会", decayedScore = 3.0, rawCount = 3, lastUsedMs = 300L),
                PersonalObservation(text = "开", decayedScore = 2.0, rawCount = 2, lastUsedMs = 200L),
                PersonalObservation(text = "讨论", decayedScore = 2.0, rawCount = 2, lastUsedMs = 250L)
            ),
            afterWholeWord = true,
            limit = 6
        ).map { it.text }

        // "开" is shadowed by "开会", so "讨论" ranks ahead of the redundant single-char fragment "开"
        assertEquals("开会", fused[0])
        assertEquals("讨论", fused[1])
    }

    @Test
    fun agedDustIsPrunedAndDoesNotDrownFreshTwoObservationHabit() {
        val dayMs = 86_400_000L
        val nowMs = 1_760_000_000_000L
        val ancientDust = (1..30).map { idx ->
            val ts = nowMs - 150L * dayMs
            PersonalObservation(
                text = "陈旧噪声$idx",
                decayedScore = PredictionRecencyDecay.computeDecayedScore(1, ts, nowMs),
                rawCount = 1,
                lastUsedMs = ts
            )
        }
        val midAgedDust = (1..12).map { idx ->
            val ts = nowMs - 75L * dayMs // ~0.177 decayed each -> sum ~2.12, capped at 1.0 background mass
            PersonalObservation(
                text = "半旧杂词$idx",
                decayedScore = PredictionRecencyDecay.computeDecayedScore(1, ts, nowMs),
                rawCount = 1,
                lastUsedMs = ts
            )
        }
        val freshHabit = PersonalObservation(
            text = "冲刺发版",
            decayedScore = PredictionRecencyDecay.computeDecayedScore(2, nowMs, nowMs),
            rawCount = 2,
            lastUsedMs = nowMs
        )

        val fused = ProbabilityAssociationFuser.fuse(
            prevWord = "今天",
            baseContinuations = baselineForToday(),
            bigramObservations = ancientDust + midAgedDust + freshHabit,
            afterWholeWord = true,
            limit = 8
        )

        assertEquals("冲刺发版", fused.first().text)
        assertFalse(fused.any { it.text.startsWith("陈旧噪声") })
    }

    @Test
    fun agedSingleObservationTrigramDoesNotHijackStrongBaseline() {
        val dayMs = 86_400_000L
        val nowMs = 1_760_000_000_000L
        val sixtyDaysAgo = nowMs - 65L * dayMs
        val baseForEvening = listOf("好", "见", "一起", "有空").mapIndexed { idx, w ->
            ScoredContinuation(text = w, probability = ProbabilityAssociationFuser.rankDecayProbability(idx))
        }
        val decayed = PredictionRecencyDecay.computeDecayedScore(1, sixtyDaysAgo, nowMs)
        val fused = ProbabilityAssociationFuser.fuse(
            prevWord = "晚上",
            baseContinuations = baseForEvening,
            bigramObservations = listOf(PersonalObservation("偶发旧局", decayed, 1, sixtyDaysAgo)),
            trigramObservations = listOf(PersonalObservation("偶发旧局", decayed, 1, sixtyDaysAgo)),
            afterWholeWord = true,
            limit = 6
        )

        assertEquals("好", fused.first().text)
    }
}
