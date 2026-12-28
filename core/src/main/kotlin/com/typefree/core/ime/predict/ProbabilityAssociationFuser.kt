package com.typefree.core.ime.predict

import kotlin.math.max
import kotlin.math.min

/**
 * A static or lexicon-derived next-word continuation normalized onto a `[0, 1]` conditional
 * probability scale `P(text | prevWord)`.
 *
 * @property text Candidate continuation word or phrase.
 * @property probability Calibrated conditional probability in `[0f, 1f]`.
 * @property completesPartialWord True when [text] is a lexical word-completion suffix of a
 *   single-character prefix (e.g. `"莫" -> "名其妙"`, `"诺" -> "曼底"`, `"福" -> "建省"`)
 *   rather than an independent syntactic next word. Suppressed when `afterWholeWord == true`.
 * @property isUserCustomOverride True when explicitly configured by the user in custom `predict.tsv`.
 */
data class ScoredContinuation(
    val text: String,
    val probability: Float,
    val completesPartialWord: Boolean = false,
    val isUserCustomOverride: Boolean = false
)

/**
 * A recency-decayed personal n-gram observation (`prevWord -> text` or `(prevPrevWord, prevWord) -> text`).
 *
 * @property text Observed next word.
 * @property decayedScore Recency-decayed count (`count * 0.5^(ageDays / 30)`).
 * @property rawCount Raw integer observation count (`>= 1`).
 * @property lastUsedMs Timestamp used for deterministic tie-breaking.
 */
data class PersonalObservation(
    val text: String,
    val decayedScore: Double,
    val rawCount: Int,
    val lastUsedMs: Long = 0L
)

/**
 * Final fused candidate emitted by [ProbabilityAssociationFuser].
 */
data class FusedPrediction(
    val text: String,
    val score: Float,
    val baseProbability: Float,
    val personalContribution: Float
)

/**
 * Unified probability-scale + progressive-confidence association fuser shared across platforms.
 *
 * Replaces hard L2-before-L1 list concatenation with a calibrated linear mixture on `[0, 1]`:
 * 1. **Same-Scale Base Prior (`L1`)**: Corpus bigrams and compound suffix continuations carry
 *    normalized conditional probabilities `P_base(w | prev)` weighted by [BASE_PRIOR_WEIGHT].
 * 2. **Progressive Personal Confidence (`L2`)**:
 *    - Single-observation bigrams (`rawCount == 1`) are smoothed with a strong Dirichlet prior
 *      (`K_single = 4.5`) so a one-off typo or rare noise transition never hijacks a strong
 *      baseline `#1` candidate, while a single observation that *resonates* with an existing L1
 *      candidate (e.g. `#2`) smoothly promotes it above `#1`.
 *    - Repeated habits (`rawCount >= 2` with active recency) ramp up weight and tighten smoothing
 *      (`K_habit = 1.5`) so genuine user habits reliably take `#1` after 2–3 commits.
 *    - Higher-order 2-word trigrams (`(prevPrevWord, prevWord) -> w`) receive a contextual
 *      specificity bonus over 1-word static priors.
 * 3. **Whole-Word Partial-Completion Suppression**: When `afterWholeWord == true`, lexical
 *    partial-word suffixes marked `completesPartialWord == true` are masked out.
 * 4. **`explainedByWords` Single-Character Shadow Deduction**: Single-character candidates whose
 *    mass is already represented by higher-ranked multi-character continuations sharing that
 *    leading character are damped so fragments do not crowd out full words.
 */
object ProbabilityAssociationFuser {

    const val BASE_PRIOR_WEIGHT: Float = 0.70f
    const val CUSTOM_OVERRIDE_WEIGHT: Float = 0.96f

    private const val SINGLE_OBS_WEIGHT: Float = 0.36f
    private const val SINGLE_OBS_SMOOTHING_K: Double = 4.5

    private const val HABIT_TWO_OBS_WEIGHT: Float = 0.52f
    private const val HABIT_MULTI_OBS_WEIGHT: Float = 0.66f
    private const val HABIT_SMOOTHING_K: Double = 1.5
    private const val MAX_AGED_BACKGROUND_MASS: Double = 1.0
    private const val ACTIVE_OBSERVATION_FLOOR: Double = 0.50

    private const val TRIGRAM_CONTEXT_WEIGHT: Float = 0.56f
    private const val TRIGRAM_SMOOTHING_K: Double = 0.6
    private const val TRIGRAM_AGED_SINGLE_SMOOTHING_K: Double = 3.2

    private const val EXPLAINED_SINGLE_CHAR_DEDUCTION: Float = 0.60f

    private val RANK_DECAY_CURVE = floatArrayOf(
        0.240f, 0.195f, 0.155f, 0.125f, 0.100f, 0.080f, 0.065f, 0.052f,
        0.042f, 0.034f, 0.028f, 0.022f
    )

    /**
     * Maps a 0-based rank from an unweighted ordered candidate list onto the calibrated `[0, 1]`
     * conditional probability scale.
     */
    fun rankDecayProbability(rankIndex: Int): Float {
        if (rankIndex < 0) return 0f
        if (rankIndex < RANK_DECAY_CURVE.size) return RANK_DECAY_CURVE[rankIndex]
        val extra = rankIndex - RANK_DECAY_CURVE.size + 1
        return (0.020f / (1f + 0.35f * extra)).coerceAtLeast(0.002f)
    }

    /**
     * Fuses static/lexicon [baseContinuations] with personal [bigramObservations] and optional
     * 2-word [trigramObservations] on a unified probability scale.
     */
    fun fuse(
        prevWord: String,
        baseContinuations: List<ScoredContinuation>,
        bigramObservations: List<PersonalObservation> = emptyList(),
        trigramObservations: List<PersonalObservation> = emptyList(),
        afterWholeWord: Boolean = prevWord.trim().length >= 2,
        limit: Int = 8,
        candidateValidator: (String) -> Boolean = { it.isNotBlank() }
    ): List<FusedPrediction> {
        if (limit <= 0) return emptyList()
        val cleanPrev = prevWord.trim()
        if (cleanPrev.isEmpty()) return emptyList()

        data class Accumulator(
            val text: String,
            var baseProb: Float = 0f,
            var isCustomOverride: Boolean = false,
            var personalBonus: Float = 0f,
            var maxLastUsedMs: Long = 0L,
            var firstSeenOrder: Int = Int.MAX_VALUE
        )

        val accMap = LinkedHashMap<String, Accumulator>(
            baseContinuations.size + bigramObservations.size + trigramObservations.size + 4
        )
        var orderSeq = 0

        fun getOrCreate(word: String): Accumulator {
            return accMap.getOrPut(word) {
                Accumulator(text = word, firstSeenOrder = orderSeq++)
            }
        }

        // 1. Ingest L1 base continuations (masking partial-word completions after whole words)
        for (item in baseContinuations) {
            if (afterWholeWord && item.completesPartialWord) continue
            val w = item.text.trim()
            if (w.isEmpty() || w == cleanPrev || !candidateValidator(w)) continue
            val clampedProb = item.probability.coerceIn(0f, 1f)
            if (clampedProb <= 0f) continue
            val acc = getOrCreate(w)
            if (clampedProb > acc.baseProb) {
                acc.baseProb = clampedProb
            }
            if (item.isUserCustomOverride) {
                acc.isCustomOverride = true
            }
        }

        // 2. Ingest L2 personal 1-word bigrams with progressive confidence & aged-dust pruning
        val validBigrams = bigramObservations.filter {
            val w = it.text.trim()
            w.isNotEmpty() &&
                w != cleanPrev &&
                it.decayedScore >= PredictionRecencyDecay.MIN_EFFECTIVE_DECAYED_SCORE &&
                it.rawCount > 0 &&
                candidateValidator(w)
        }
        val totalBigramDecayed = validBigrams.sumOf { it.decayedScore }
        if (totalBigramDecayed > 0.0) {
            val activeBigramMass = validBigrams
                .filter { it.decayedScore >= ACTIVE_OBSERVATION_FLOOR }
                .sumOf { it.decayedScore }
            val agedBigramMass = (totalBigramDecayed - activeBigramMass).coerceAtLeast(0.0)
            val habitEffectiveTotal = activeBigramMass + min(agedBigramMass, MAX_AGED_BACKGROUND_MASS)

            for (obs in validBigrams) {
                val w = obs.text.trim()
                val c = obs.decayedScore
                val contrib: Float = if (obs.rawCount <= 1 || c < 1.20) {
                    // Single observation or heavily decayed old habit -> strong Dirichlet damping
                    (SINGLE_OBS_WEIGHT * (c / (totalBigramDecayed + SINGLE_OBS_SMOOTHING_K))).toFloat()
                } else {
                    // Repeated active habit -> progressive ramp from 2 observations to 3+ observations;
                    // aged dust mass (< 0.50) is capped so hundreds of stale entries never drown out fresh habits
                    val ramp = min(1.0, max(0.0, (c - 2.0) / 1.0))
                    val effectiveWeight = HABIT_TWO_OBS_WEIGHT +
                        (HABIT_MULTI_OBS_WEIGHT - HABIT_TWO_OBS_WEIGHT) * ramp.toFloat()
                    (effectiveWeight * (c / (max(c, habitEffectiveTotal) + HABIT_SMOOTHING_K))).toFloat()
                }
                val acc = getOrCreate(w)
                acc.personalBonus += contrib
                if (obs.lastUsedMs > acc.maxLastUsedMs) {
                    acc.maxLastUsedMs = obs.lastUsedMs
                }
            }
        }

        // 3. Ingest L2 personal 2-word trigrams (higher-order contextual specificity with aged single-obs damping)
        val validTrigrams = trigramObservations.filter {
            val w = it.text.trim()
            w.isNotEmpty() &&
                w != cleanPrev &&
                it.decayedScore >= PredictionRecencyDecay.MIN_EFFECTIVE_DECAYED_SCORE &&
                it.rawCount > 0 &&
                candidateValidator(w)
        }
        val totalTrigramDecayed = validTrigrams.sumOf { it.decayedScore }
        if (totalTrigramDecayed > 0.0) {
            val activeTrigramMass = validTrigrams
                .filter { it.decayedScore >= ACTIVE_OBSERVATION_FLOOR }
                .sumOf { it.decayedScore }
            val agedTrigramMass = (totalTrigramDecayed - activeTrigramMass).coerceAtLeast(0.0)
            val habitTrigramTotal = activeTrigramMass + min(agedTrigramMass, MAX_AGED_BACKGROUND_MASS)

            for (obs in validTrigrams) {
                val w = obs.text.trim()
                val c = obs.decayedScore
                val smoothingK = if (obs.rawCount <= 1 && c < ACTIVE_OBSERVATION_FLOOR) {
                    TRIGRAM_AGED_SINGLE_SMOOTHING_K
                } else {
                    TRIGRAM_SMOOTHING_K
                }
                val denomTotal = if (c >= ACTIVE_OBSERVATION_FLOOR) max(c, habitTrigramTotal) else totalTrigramDecayed
                val triBonus = (TRIGRAM_CONTEXT_WEIGHT * (c / (denomTotal + smoothingK))).toFloat()
                val acc = getOrCreate(w)
                acc.personalBonus += triBonus
                if (obs.lastUsedMs > acc.maxLastUsedMs) {
                    acc.maxLastUsedMs = obs.lastUsedMs
                }
            }
        }

        if (accMap.isEmpty()) return emptyList()

        // 4. Compute raw linear-mixture scores and accumulate multi-char prefix mass for explainedByWords
        val multiCharLeadMass = HashMap<Char, Float>()
        val rawScores = HashMap<String, Float>(accMap.size * 4 / 3 + 4)

        for ((w, acc) in accMap) {
            val baseWeight = if (acc.isCustomOverride) CUSTOM_OVERRIDE_WEIGHT else BASE_PRIOR_WEIGHT
            val rawScore = baseWeight * acc.baseProb + acc.personalBonus
            rawScores[w] = rawScore
            // Only deduct personal multi-char habit mass from redundant single-char personal noise
            if (w.length >= 2 && acc.personalBonus > 0f) {
                val lead = w[0]
                multiCharLeadMass[lead] = (multiCharLeadMass[lead] ?: 0f) + acc.personalBonus
            }
        }

        // 5. Apply explainedByWords deduction to single-char personal fragments shadowed by multi-char habits
        val scoredList = ArrayList<Pair<Accumulator, Float>>(accMap.size)
        for ((w, acc) in accMap) {
            var finalScore = rawScores[w] ?: 0f
            if (w.length == 1 && acc.personalBonus > 0f && !acc.isCustomOverride) {
                val explained = multiCharLeadMass[w[0]] ?: 0f
                if (explained > 0f) {
                    val deductedPersonal = max(0f, acc.personalBonus - EXPLAINED_SINGLE_CHAR_DEDUCTION * explained)
                    val baseWeight = BASE_PRIOR_WEIGHT
                    finalScore = baseWeight * acc.baseProb + deductedPersonal
                }
            }
            scoredList.add(acc to finalScore)
        }

        scoredList.sortWith { a, b ->
            val cmpScore = b.second.compareTo(a.second)
            if (cmpScore != 0) return@sortWith cmpScore
            val cmpTs = b.first.maxLastUsedMs.compareTo(a.first.maxLastUsedMs)
            if (cmpTs != 0) return@sortWith cmpTs
            val cmpOrder = a.first.firstSeenOrder.compareTo(b.first.firstSeenOrder)
            if (cmpOrder != 0) return@sortWith cmpOrder
            a.first.text.compareTo(b.first.text)
        }

        val out = ArrayList<FusedPrediction>(min(limit, scoredList.size))
        for ((acc, finalScore) in scoredList) {
            if (finalScore <= 0f) continue
            out.add(
                FusedPrediction(
                    text = acc.text,
                    score = finalScore,
                    baseProbability = acc.baseProb,
                    personalContribution = acc.personalBonus
                )
            )
            if (out.size >= limit) break
        }
        return out
    }
}
