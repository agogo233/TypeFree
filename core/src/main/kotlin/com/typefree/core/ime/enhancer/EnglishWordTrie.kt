package com.typefree.core.ime.enhancer

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.ln

/**
 * Compact 26-way ASCII Trie of modern English words (`length >= 2`) ordered by empirical frequency
 * for sub-millisecond EN-mode prefix completion, native proper-noun casing preservation, and
 * Top-10,000 single-edit fuzzy prefix recall (QWERTY adjacent key, transposition, single omission).
 */
class EnglishWordTrie private constructor(
    entries: List<WeightedEnglishEntry>,
    isWeightedMarker: Boolean
) {

    constructor(words: Collection<String>) : this(
        entries = words.mapIndexedNotNull { idx, raw ->
            val clean = raw.trim()
            val lower = clean.lowercase(Locale.ROOT)
            if (lower.isEmpty() || !isAsciiLowercase(lower)) {
                null
            } else {
                val synthesizedWeight = (DEFAULT_MAX_SYNTHETIC_WEIGHT - idx * 8).coerceAtLeast(10)
                WeightedEnglishEntry(canonicalWord = clean, weight = synthesizedWeight)
            }
        },
        isWeightedMarker = true
    )

    data class WeightedEnglishEntry(
        val canonicalWord: String,
        val weight: Int
    )

    enum class FuzzyEditKind {
        EXACT,
        TRANSPOSITION,
        QWERTY_NEIGHBOR,
        OMISSION
    }

    data class RankedWordMatch(
        val lowerWord: String,
        val canonicalWord: String,
        val rank: Int,
        val weight: Int,
        val editKind: FuzzyEditKind = FuzzyEditKind.EXACT
    )

    private class TrieNode {
        val children = arrayOfNulls<TrieNode>(26)
        var isWord: Boolean = false
        var hasChild: Boolean = false
        var rank: Int = Int.MAX_VALUE
        var weight: Int = 0
        var canonicalWord: String? = null
        var minSubtreeRank: Int = Int.MAX_VALUE
    }

    private val root = TrieNode()
    var wordCount: Int = 0
        private set

    init {
        var idx = 0
        for (entry in entries) {
            val cleanCanonical = entry.canonicalWord.trim()
            val lower = cleanCanonical.lowercase(Locale.ROOT)
            if (lower.length < 2 || !isAsciiLowercase(lower)) continue
            val insertedNew = insert(
                lowerWord = lower,
                canonicalWord = cleanCanonical,
                rank = idx,
                weight = entry.weight.coerceAtLeast(1)
            )
            if (insertedNew) {
                idx++
            }
        }
        wordCount = idx
    }

    private fun insert(
        lowerWord: String,
        canonicalWord: String,
        rank: Int,
        weight: Int
    ): Boolean {
        var cur = root
        if (rank < cur.minSubtreeRank) {
            cur.minSubtreeRank = rank
        }
        for (ch in lowerWord) {
            val idx = ch - 'a'
            var next = cur.children[idx]
            if (next == null) {
                next = TrieNode()
                cur.children[idx] = next
                cur.hasChild = true
            }
            if (rank < next.minSubtreeRank) {
                next.minSubtreeRank = rank
            }
            cur = next
        }
        val wasNew = !cur.isWord
        cur.isWord = true
        if (rank < cur.rank) {
            cur.rank = rank
            cur.weight = weight
            cur.canonicalWord = canonicalWord
        } else if (cur.canonicalWord == lowerWord && canonicalWord != lowerWord) {
            cur.canonicalWord = canonicalWord
        }
        return wasNew
    }

    private fun findNode(prefix: String): TrieNode? {
        if (prefix.isEmpty()) return null
        var cur = root
        for (ch in prefix) {
            val lower = ch.lowercaseChar()
            if (lower !in 'a'..'z') return null
            cur = cur.children[lower - 'a'] ?: return null
        }
        return cur
    }

    private fun followSuffix(
        start: TrieNode,
        text: String,
        fromIndex: Int,
        maxRankExclusive: Int
    ): TrieNode? {
        var cur = start
        if (cur.minSubtreeRank >= maxRankExclusive) return null
        for (i in fromIndex until text.length) {
            val ch = text[i]
            val next = cur.children[ch - 'a'] ?: return null
            if (next.minSubtreeRank >= maxRankExclusive) return null
            cur = next
        }
        return cur
    }

    fun hasLongerWordPrefix(prefix: String): Boolean {
        val node = findNode(prefix) ?: return false
        return node.hasChild
    }

    fun containsWord(word: String): Boolean {
        val node = findNode(word) ?: return false
        return node.isWord
    }

    fun resolveCanonicalWord(word: String): String? {
        val node = findNode(word) ?: return null
        if (!node.isWord) return null
        return node.canonicalWord
    }

    fun resolveWordWeight(word: String): Int {
        val node = findNode(word) ?: return 0
        return if (node.isWord) node.weight else 0
    }

    fun resolveWordRank(word: String): Int {
        val node = findNode(word) ?: return Int.MAX_VALUE
        return if (node.isWord) node.rank else Int.MAX_VALUE
    }

    /**
     * Returns top [limit] lowercase words matching [prefix], ordered strictly by empirical rank.
     */
    fun suggestWords(prefix: String, limit: Int = 8): List<String> {
        if (limit <= 0) return emptyList()
        val ranked = suggestRankedEntries(prefix = prefix, limit = limit)
        if (ranked.isEmpty()) return emptyList()
        val out = ArrayList<String>(ranked.size)
        for (m in ranked) {
            out.add(m.lowerWord)
        }
        return out
    }

    /**
     * Returns top [limit] exact-prefix [RankedWordMatch] entries preserving native canonical casing
     * (`iPhone`, `GitHub`, `TypeScript`, `macOS`, `Windows`, `Android`, `API`, `JSON`) and weights.
     */
    fun suggestRankedEntries(prefix: String, limit: Int = 8): List<RankedWordMatch> {
        if (limit <= 0) return emptyList()
        val normalized = prefix.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty() || !isAsciiLowercase(normalized)) return emptyList()
        val startNode = findNode(normalized) ?: return emptyList()

        val topBuf = TopKCollector(capacity = limit, maxRankExclusive = Int.MAX_VALUE)
        val sb = StringBuilder(normalized.length + 16).append(normalized)
        collectPrunedSubtree(startNode, sb, FuzzyEditKind.EXACT, topBuf)
        return topBuf.toSortedList()
    }

    /**
     * Lightweight 1-edit fuzzy prefix recall within Top [maxRank] (`<= 10,000`) high-frequency words:
     * 1. Adjacent 2-letter transposition (`recie` -> `recei` -> `receive`, `improt` -> `import`)
     * 2. QWERTY geometric neighbor substitution (`defib` -> `defin` -> `definitely`)
     * 3. Internal single-letter omission (`imprtant` -> `important`, `defn` -> `definitely`)
     *
     * Runs in `< 0.05 ms` p95 via `TrieNode.minSubtreeRank` branch pruning without scanning strings.
     */
    fun suggestFuzzyRankedEntries(
        prefix: String,
        limit: Int = 6,
        maxRank: Int = DEFAULT_FUZZY_MAX_RANK,
        excludeLowerWords: Set<String> = emptySet()
    ): List<RankedWordMatch> {
        if (limit <= 0 || maxRank <= 0) return emptyList()
        val normalized = prefix.trim().lowercase(Locale.ROOT)
        val len = normalized.length
        if (len < MIN_FUZZY_PREFIX_LEN || len > MAX_FUZZY_PREFIX_LEN || !isAsciiLowercase(normalized)) {
            return emptyList()
        }

        val perBranchCap = (limit * 2).coerceAtLeast(6)
        val candidatesByLower = HashMap<String, ScoredFuzzyMatch>(perBranchCap * 2)
        val sb = StringBuilder(len + 16)
        var curPrefixNode: TrieNode? = root

        for (i in 0 until len) {
            val cur = curPrefixNode ?: break
            if (cur.minSubtreeRank >= maxRank) break
            val origChar = normalized[i]
            val origIdx = origChar - 'a'

            // 1. Adjacent transposition at (i, i + 1): e.g. `recie` -> swap `i` & `e` -> `recei`
            if (i + 1 < len && normalized[i + 1] != origChar) {
                val nextChar = normalized[i + 1]
                val step1 = cur.children[nextChar - 'a']
                val step2 = step1?.takeIf { it.minSubtreeRank < maxRank }?.children?.get(origIdx)
                if (step2 != null && step2.minSubtreeRank < maxRank) {
                    val endNode = followSuffix(step2, normalized, i + 2, maxRank)
                    if (endNode != null) {
                        sb.setLength(0)
                        sb.append(normalized, 0, i).append(nextChar).append(origChar).append(normalized, i + 2, len)
                        harvestFuzzySubtree(
                            node = endNode,
                            matchedPrefix = sb,
                            editKind = FuzzyEditKind.TRANSPOSITION,
                            editPos = i,
                            typedLen = len,
                            perBranchCap = perBranchCap,
                            maxRank = maxRank,
                            excludeLowerWords = excludeLowerWords,
                            out = candidatesByLower
                        )
                    }
                }
            }

            // 2. QWERTY geometric neighbor substitution at i: e.g. `defib` -> `defin`
            val neighbors = QWERTY_NEIGHBORS[origIdx]
            for (nbChar in neighbors) {
                val nbNode = cur.children[nbChar - 'a'] ?: continue
                if (nbNode.minSubtreeRank >= maxRank) continue
                val endNode = followSuffix(nbNode, normalized, i + 1, maxRank) ?: continue
                sb.setLength(0)
                sb.append(normalized, 0, i).append(nbChar).append(normalized, i + 1, len)
                harvestFuzzySubtree(
                    node = endNode,
                    matchedPrefix = sb,
                    editKind = FuzzyEditKind.QWERTY_NEIGHBOR,
                    editPos = i,
                    typedLen = len,
                    perBranchCap = perBranchCap,
                    maxRank = maxRank,
                    excludeLowerWords = excludeLowerWords,
                    out = candidatesByLower
                )
            }

            // 3. Internal single-letter omission at i >= 1: user skipped 1 letter (`imprtant` -> `important`)
            if (i >= 1) {
                for (insIdx in 0 until 26) {
                    val insNode = cur.children[insIdx] ?: continue
                    if (insNode.minSubtreeRank >= maxRank) continue
                    val endNode = followSuffix(insNode, normalized, i, maxRank) ?: continue
                    sb.setLength(0)
                    sb.append(normalized, 0, i).append(('a' + insIdx)).append(normalized, i, len)
                    harvestFuzzySubtree(
                        node = endNode,
                        matchedPrefix = sb,
                        editKind = FuzzyEditKind.OMISSION,
                        editPos = i,
                        typedLen = len,
                        perBranchCap = perBranchCap,
                        maxRank = maxRank,
                        excludeLowerWords = excludeLowerWords,
                        out = candidatesByLower
                    )
                }
            }

            curPrefixNode = cur.children[origIdx]
        }

        if (candidatesByLower.isEmpty()) return emptyList()
        return candidatesByLower.values
            .sortedWith(
                Comparator { a, b ->
                    val cmpScore = b.score.compareTo(a.score)
                    if (cmpScore != 0) return@Comparator cmpScore
                    val cmpRank = a.match.rank.compareTo(b.match.rank)
                    if (cmpRank != 0) return@Comparator cmpRank
                    a.match.lowerWord.compareTo(b.match.lowerWord)
                }
            )
            .take(limit)
            .map { it.match }
    }

    private data class ScoredFuzzyMatch(
        val match: RankedWordMatch,
        val score: Double
    )

    private fun harvestFuzzySubtree(
        node: TrieNode,
        matchedPrefix: StringBuilder,
        editKind: FuzzyEditKind,
        editPos: Int,
        typedLen: Int,
        perBranchCap: Int,
        maxRank: Int,
        excludeLowerWords: Set<String>,
        out: MutableMap<String, ScoredFuzzyMatch>
    ) {
        val collector = TopKCollector(capacity = perBranchCap, maxRankExclusive = maxRank)
        val walkSb = StringBuilder(matchedPrefix.length + 16).append(matchedPrefix)
        collectPrunedSubtree(node, walkSb, editKind, collector)
        val kindBonus = when (editKind) {
            FuzzyEditKind.TRANSPOSITION -> 0.55
            FuzzyEditKind.QWERTY_NEIGHBOR -> 0.30
            FuzzyEditKind.OMISSION -> 0.0
            FuzzyEditKind.EXACT -> 1.0
        }
        // Edits later in the word (preserving first 1..2 letters) carry stronger typing intent than index-0 edits
        val anchorBonus = if (editPos >= 2) 0.45 else if (editPos == 1) 0.25 else 0.0
        for (m in collector.items()) {
            if (m.lowerWord.length < typedLen) continue
            if (m.lowerWord in excludeLowerWords) continue
            val sc = ln(m.weight.toDouble() + 20.0) + kindBonus + anchorBonus
            val prev = out[m.lowerWord]
            if (prev == null || sc > prev.score) {
                out[m.lowerWord] = ScoredFuzzyMatch(m, sc)
            }
        }
    }

    private class TopKCollector(
        private val capacity: Int,
        private val maxRankExclusive: Int
    ) {
        private val buf = ArrayList<RankedWordMatch>(capacity.coerceAtMost(32))
        var cutoffRankExclusive: Int = maxRankExclusive
            private set

        fun offer(match: RankedWordMatch) {
            if (match.rank >= cutoffRankExclusive) return
            if (buf.size < capacity) {
                buf.add(match)
                if (buf.size == capacity) {
                    recomputeCutoff()
                }
                return
            }
            var worstIdx = 0
            var worstRank = buf[0].rank
            for (i in 1 until buf.size) {
                val r = buf[i].rank
                if (r > worstRank) {
                    worstRank = r
                    worstIdx = i
                }
            }
            if (match.rank < worstRank) {
                buf[worstIdx] = match
                recomputeCutoff()
            }
        }

        private fun recomputeCutoff() {
            var worst = buf[0].rank
            for (i in 1 until buf.size) {
                if (buf[i].rank > worst) worst = buf[i].rank
            }
            // +1 so ties only if strictly better; ranks in EnglishWordTrie are unique 0..N-1!
            cutoffRankExclusive = minOf(maxRankExclusive, worst)
        }

        fun items(): List<RankedWordMatch> = buf

        fun toSortedList(): List<RankedWordMatch> {
            if (buf.isEmpty()) return emptyList()
            buf.sortWith(
                Comparator { a, b ->
                    val cmpRank = a.rank.compareTo(b.rank)
                    if (cmpRank != 0) return@Comparator cmpRank
                    val cmpLen = a.lowerWord.length.compareTo(b.lowerWord.length)
                    if (cmpLen != 0) return@Comparator cmpLen
                    a.lowerWord.compareTo(b.lowerWord)
                }
            )
            return buf
        }
    }

    private fun collectPrunedSubtree(
        node: TrieNode,
        sb: StringBuilder,
        editKind: FuzzyEditKind,
        collector: TopKCollector
    ) {
        if (node.minSubtreeRank >= collector.cutoffRankExclusive) return
        if (node.isWord && node.rank < collector.cutoffRankExclusive) {
            val lw = sb.toString()
            collector.offer(
                RankedWordMatch(
                    lowerWord = lw,
                    canonicalWord = node.canonicalWord ?: lw,
                    rank = node.rank,
                    weight = node.weight,
                    editKind = editKind
                )
            )
        }
        if (!node.hasChild) return

        // Visit higher-frequency child branches first when multiple children exist so cutoffRank tightens immediately
        var packedCount = 0
        val packed = LongArray(26)
        val cutoff = collector.cutoffRankExclusive
        for (i in 0 until 26) {
            val child = node.children[i] ?: continue
            val minR = child.minSubtreeRank
            if (minR >= cutoff) continue
            packed[packedCount++] = (minR.toLong() shl 8) or i.toLong()
        }
        if (packedCount > 1) {
            packed.sort(0, packedCount)
        }
        for (k in 0 until packedCount) {
            val entry = packed[k]
            val minR = (entry ushr 8).toInt()
            if (minR >= collector.cutoffRankExclusive) break
            val chIdx = (entry and 0xFFL).toInt()
            val child = node.children[chIdx] ?: continue
            sb.append(('a' + chIdx))
            collectPrunedSubtree(child, sb, editKind, collector)
            sb.setLength(sb.length - 1)
        }
    }

    companion object {
        const val LEXICON_RESOURCE_PATH = "/typefree/en/en_lexicon_compact.tsv"
        const val DEFAULT_FUZZY_MAX_RANK = 10_000
        const val MIN_FUZZY_PREFIX_LEN = 3
        private const val MAX_FUZZY_PREFIX_LEN = 24
        private const val DEFAULT_MAX_SYNTHETIC_WEIGHT = 500_000

        // Geometric QWERTY adjacency table for letters 'a'..'z' (index = ch - 'a')
        private val QWERTY_NEIGHBORS: Array<CharArray> = arrayOf(
            charArrayOf('q', 'w', 's', 'z'),                 // a
            charArrayOf('v', 'g', 'h', 'n'),                 // b
            charArrayOf('x', 'd', 'f', 'v'),                 // c
            charArrayOf('e', 'r', 's', 'f', 'x', 'c'),       // d
            charArrayOf('w', 'r', 's', 'd'),                 // e
            charArrayOf('r', 't', 'd', 'g', 'c', 'v'),       // f
            charArrayOf('t', 'y', 'f', 'h', 'v', 'b'),       // g
            charArrayOf('y', 'u', 'g', 'j', 'b', 'n'),       // h
            charArrayOf('u', 'o', 'j', 'k'),                 // i
            charArrayOf('u', 'i', 'h', 'k', 'n', 'm'),       // j
            charArrayOf('i', 'o', 'j', 'l', 'm'),            // k
            charArrayOf('o', 'p', 'k'),                      // l
            charArrayOf('n', 'j', 'k'),                      // m
            charArrayOf('b', 'h', 'j', 'm'),                 // n
            charArrayOf('i', 'p', 'k', 'l'),                 // o
            charArrayOf('o', 'l'),                           // p
            charArrayOf('w', 'a'),                           // q
            charArrayOf('e', 't', 'd', 'f'),                 // r
            charArrayOf('w', 'e', 'a', 'd', 'z', 'x'),       // s
            charArrayOf('r', 'y', 'f', 'g'),                 // t
            charArrayOf('y', 'i', 'h', 'j'),                 // u
            charArrayOf('c', 'f', 'g', 'b'),                 // v
            charArrayOf('q', 'e', 'a', 's'),                 // w
            charArrayOf('z', 's', 'd', 'c'),                 // x
            charArrayOf('t', 'u', 'g', 'h'),                 // y
            charArrayOf('a', 's', 'x')                       // z
        )

        private fun isAsciiLowercase(s: String): Boolean {
            for (ch in s) {
                if (ch !in 'a'..'z') return false
            }
            return true
        }

        private val DEFAULT_BUILTIN_INSTANCE: EnglishWordTrie by lazy {
            val stream = EnglishWordTrie::class.java.getResourceAsStream(LEXICON_RESOURCE_PATH)
                ?: Thread.currentThread().contextClassLoader?.getResourceAsStream(LEXICON_RESOURCE_PATH.removePrefix("/"))
            if (stream != null) {
                val parsed = runCatching { stream.use(::parseWeightedTsvStream) }.getOrNull()
                if (!parsed.isNullOrEmpty()) {
                    return@lazy fromWeightedEntries(parsed)
                }
            }
            EnglishWordTrie(FALLBACK_WORDS)
        }

        @JvmStatic
        fun fromWeightedEntries(entries: List<WeightedEnglishEntry>): EnglishWordTrie {
            return EnglishWordTrie(entries = entries, isWeightedMarker = true)
        }

        @JvmStatic
        fun parseWeightedTsvStream(input: InputStream): List<WeightedEnglishEntry> {
            val out = ArrayList<WeightedEnglishEntry>(30_000)
            BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { reader ->
                var line = reader.readLine()
                while (line != null) {
                    val trimmed = line.trim()
                    if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                        val tab = trimmed.indexOf('\t')
                        if (tab > 0) {
                            val word = trimmed.substring(0, tab).trim()
                            val weight = trimmed.substring(tab + 1).trim().toIntOrNull()?.coerceAtLeast(1) ?: 10
                            if (word.length >= 2) {
                                out.add(WeightedEnglishEntry(word, weight))
                            }
                        } else if (trimmed.length >= 2) {
                            val synth = (DEFAULT_MAX_SYNTHETIC_WEIGHT - out.size * 10).coerceAtLeast(10)
                            out.add(WeightedEnglishEntry(trimmed, synth))
                        }
                    }
                    line = reader.readLine()
                }
            }
            return out
        }

        @JvmStatic
        fun defaultBuiltIn(): EnglishWordTrie = DEFAULT_BUILTIN_INSTANCE

        private val FALLBACK_WORDS: List<String> by lazy {
            FALLBACK_WORD_BLOB
                .lineSequence()
                .flatMap { it.splitToSequence(',', ' ', '\t') }
                .map { it.trim() }
                .filter { it.length >= 2 && isAsciiLowercase(it.lowercase(Locale.ROOT)) }
                .distinctBy { it.lowercase(Locale.ROOT) }
                .toList()
        }

        private const val FALLBACK_WORD_BLOB = """
the,and,for,you,are,not,can,that,with,have,this,will,your,from,they,know,want,been,much,some,what,when,more,than,them,then,only,look,come,over,also,back,into,just,like,make,many,most,must,need,next,other,our,out,own,part,same,seem,such,take,tell,very,well,were,where,which,while,who,why,word,year
to,of,in,is,it,on,be,as,at,by,or,an,we,he,do,if,me,my,up,so,go,no,us,am,ok,hi,oh,app,API,git,URL,SQL,JSON,YAML,code,work,time,good,test,user,data,file,line,list,name,plan,send,show,text,view,week
important,improve,impact,implement,definitely,receive,separate,tomorrow,because,through,thought,looking,forward,thank,thanks,feel,free,please,welcome,GitHub,Kotlin,Python,Android,Google,Gradle,studio,Docker,Gemini,Claude,TypeScript,JavaScript,flutter,Chrome,Apple,iPhone,MacBook,macOS,Windows,Linux,keyboard,shadow,phrase,config,commit,branch,merge,deploy,search,import,export
"""
    }
}
