package com.typefree.core.ime.enhancer

import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader

/**
 * Lightweight parser for open-source Rime frequency dictionaries (`cn_dicts/base.dict.yaml`,
 * `cn_dicts/8105.dict.yaml`). Used ONLY as a fallback frequency ranker for live 26-slot
 * empty-code continuations on precompiled `.table.bin` bundles where cross-code `.dict.yaml`
 * line order no longer exists.
 *
 * Plain-text `.dict.yaml` imports use [BriefPrefixIndex.lookupNaturalContinuations] directly
 * and never invoke this table.
 */
object OpenWordFrequencyTable {
    const val DEFAULT_MAX_ENTRIES = 160_000

    fun loadFromRimeDictFiles(
        files: List<File>,
        maxEntries: Int = DEFAULT_MAX_ENTRIES
    ): Map<String, Int> {
        if (files.isEmpty() || maxEntries <= 0) return emptyMap()
        val freqMap = HashMap<String, Int>(minOf(65_536, maxEntries))
        for (file in files) {
            if (!file.isFile) continue
            runCatching {
                BufferedReader(InputStreamReader(FileInputStream(file), Charsets.UTF_8), 32 * 1024).use { reader ->
                    parseLinesInto(reader.lineSequence(), freqMap, maxEntries)
                }
            }
        }
        if (freqMap.size > maxEntries) {
            pruneToTopByWeight(freqMap, maxEntries)
        }
        return freqMap
    }

    fun parseLines(
        lines: Sequence<String>,
        maxEntries: Int = DEFAULT_MAX_ENTRIES
    ): Map<String, Int> {
        if (maxEntries <= 0) return emptyMap()
        val freqMap = HashMap<String, Int>(minOf(4096, maxEntries))
        parseLinesInto(lines, freqMap, maxEntries)
        if (freqMap.size > maxEntries) {
            pruneToTopByWeight(freqMap, maxEntries)
        }
        return freqMap
    }

    private fun parseLinesInto(
        lines: Sequence<String>,
        out: MutableMap<String, Int>,
        maxEntries: Int
    ) {
        // Never early-break on `out.size >= maxEntries`: Rime's `base.dict.yaml` (~557K lines) is sorted
        // alphabetically by pinyin (`a`..`z`), so early truncation drops all words from `d`..`z` (e.g. `汇总`)
        // and skips subsequent files like `8105.dict.yaml`. Instead scan the full stream and periodically
        // prune low-weight tail entries to retain the top `maxEntries` words across the full alphabet.
        val pruneThreshold = maxOf(maxEntries.toLong() * 2L, 4_096L)
            .coerceAtMost(Int.MAX_VALUE.toLong())
            .toInt()
        var inYamlHeader = false
        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed == "---") {
                inYamlHeader = true
                continue
            }
            if (inYamlHeader) {
                if (trimmed == "...") inYamlHeader = false
                continue
            }
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue

            val tab1 = rawLine.indexOf('\t')
            if (tab1 <= 0 || tab1 >= rawLine.length - 1) continue
            val tab2 = rawLine.indexOf('\t', tab1 + 1)
            if (tab2 <= tab1 + 1 || tab2 >= rawLine.length - 1) continue

            val weightEnd = rawLine.indexOf('\t', tab2 + 1).let { if (it < 0) rawLine.length else it }
            val weight = rawLine.substring(tab2 + 1, weightEnd).trim().toIntOrNull() ?: continue
            if (weight <= 0) continue

            val word = rawLine.substring(0, tab1).trim()
            if (word.isEmpty()) continue
            val existing = out[word]
            if (existing == null || weight > existing) {
                out[word] = weight
                if (existing == null && out.size >= pruneThreshold) {
                    pruneToTopByWeight(out, maxEntries)
                }
            }
        }
    }

    private fun pruneToTopByWeight(out: MutableMap<String, Int>, limit: Int) {
        if (out.size <= limit) return
        val weights = IntArray(out.size)
        var i = 0
        for (w in out.values) {
            weights[i++] = w
        }
        weights.sort()
        val cutoff = weights[weights.size - limit]
        val iter = out.entries.iterator()
        while (iter.hasNext()) {
            if (iter.next().value < cutoff) {
                iter.remove()
            }
        }
        if (out.size > limit) {
            var excess = out.size - limit
            val tieIter = out.entries.iterator()
            while (tieIter.hasNext() && excess > 0) {
                if (tieIter.next().value == cutoff) {
                    tieIter.remove()
                    excess--
                }
            }
        }
    }
}
