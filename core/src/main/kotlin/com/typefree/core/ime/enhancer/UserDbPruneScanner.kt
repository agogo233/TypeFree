package com.typefree.core.ime.enhancer

import java.io.File
import java.nio.charset.StandardCharsets

data class UserDbPrunePreview(
    val totalFiles: Int = 0,
    val totalActiveEntries: Int = 0,
    val removableCount: Int = 0,
    val estimatedSavedBytes: Long = 0L,
    val preservedUniqueWordsCount: Int = 0,
    val sampleRemovableWords: List<String> = emptyList(),
    val perFileCounts: Map<String, Int> = emptyMap(),
    val matchedBuiltInWords: Set<String> = emptySet(),
    val negativeTombstoneCount: Int = 0,
    val zeroCommitPrefixCount: Int = 0
)

data class PruneResult(
    val prunedText: String,
    val removedCount: Int,
    val keptActiveCount: Int,
    val savedBytes: Long
)

/**
 * Pure local streaming scanner & pruner for Rime `*.userdb.txt` text exports.
 *
 * Uses a two-pass candidate-first streaming intersection against built-in `.dict.yaml` files
 * (e.g. `base.dict.yaml`, `8105.dict.yaml`) so massive dictionaries never have to be loaded
 * wholesale into JVM heap:
 * - Pass 1 streams `*.userdb.txt` rows and collects only low-frequency single-commit candidates
 *   (`commits == 1 && dee < deeThreshold`).
 * - Pass 2 streams the supplied built-in dictionary files line by line and retains only the
 *   intersection with Pass 1 candidates, exiting early once all candidates are resolved.
 *
 * User-unique words (not present in built-in dictionaries), high-frequency entries (`c >= 2`),
 * recently active entries (`dee >= deeThreshold`), and negative tombstones (`c < 0`) are
 * always preserved intact.
 */
object UserDbPruneScanner {

    const val DEFAULT_DEE_THRESHOLD: Double = 1e-3

    internal data class ParsedUserDbRow(
        val code: String,
        val word: String,
        val commits: Int,
        val dee: Double,
        val tick: Long
    )

    private class CandidateWordStats(
        var rowCount: Int = 0,
        var byteSum: Long = 0L
    )

    internal fun parseUserDbRow(rawLine: String): ParsedUserDbRow? {
        val trimmedEnd = rawLine.trimEnd('\r', '\n')
        if (trimmedEnd.isBlank()) return null
        val leading = trimmedEnd.trimStart()
        if (leading.startsWith("#") || leading.startsWith("\u0001")) return null

        val firstTab = trimmedEnd.indexOf('\t')
        val lastTab = trimmedEnd.lastIndexOf('\t')
        if (firstTab <= 0 || lastTab <= firstTab) return null

        val code = trimmedEnd.substring(0, firstTab)
        val word = trimmedEnd.substring(firstTab + 1, lastTab).trim()
        if (word.isEmpty()) return null

        val valSpec = trimmedEnd.substring(lastTab + 1).trim()
        if (valSpec.isEmpty()) return null

        var hasCommits = false
        var commits = 0
        var dee = 0.0
        var tick = 0L
        for (tok in valSpec.split(' ')) {
            when {
                tok.startsWith("c=") -> {
                    val parsed = tok.substring(2).toIntOrNull() ?: continue
                    commits = parsed
                    hasCommits = true
                }
                tok.startsWith("d=") -> {
                    dee = tok.substring(2).toDoubleOrNull() ?: 0.0
                }
                tok.startsWith("t=") -> {
                    tick = tok.substring(2).toLongOrNull() ?: 0L
                }
            }
        }
        if (!hasCommits) return null
        return ParsedUserDbRow(
            code = code,
            word = word,
            commits = commits,
            dee = dee,
            tick = tick
        )
    }

    /**
     * Two-pass streaming scan directly over `*.userdb.txt` files and built-in `.dict.yaml` files.
     */
    fun scanFiles(
        userDbFiles: List<File>,
        builtInDictFiles: List<File>,
        deeThreshold: Double = DEFAULT_DEE_THRESHOLD,
        maxSampleWords: Int = 20
    ): UserDbPrunePreview {
        val existingUserFiles = userDbFiles.filter { it.isFile }
        val pass1 = Pass1Accumulator(deeThreshold)
        for (file in existingUserFiles) {
            runCatching {
                file.useLines(StandardCharsets.UTF_8) { lines ->
                    pass1.consumeFile(file.name, lines)
                }
            }
        }
        val matched = intersectBuiltInDictFiles(pass1.candidateWords, builtInDictFiles)
        return pass1.toPreview(matched, maxSampleWords)
    }

    /**
     * Two-pass scan over in-memory `*.userdb.txt` text blobs against built-in `.dict.yaml` files on disk.
     */
    fun scanSnapshots(
        userDbTextsByFile: Map<String, String>,
        builtInDictFiles: List<File>,
        deeThreshold: Double = DEFAULT_DEE_THRESHOLD,
        maxSampleWords: Int = 20
    ): UserDbPrunePreview {
        val pass1 = Pass1Accumulator(deeThreshold)
        for ((fileName, text) in userDbTextsByFile) {
            pass1.consumeFile(fileName, text.lineSequence())
        }
        val matched = intersectBuiltInDictFiles(pass1.candidateWords, builtInDictFiles)
        return pass1.toPreview(matched, maxSampleWords)
    }

    /**
     * Pure two-pass scan over in-memory `*.userdb.txt` text blobs and a streamed built-in dictionary line sequence.
     */
    fun scanSnapshots(
        userDbTextsByFile: Map<String, String>,
        builtInDictLines: Sequence<String>,
        deeThreshold: Double = DEFAULT_DEE_THRESHOLD,
        maxSampleWords: Int = 20
    ): UserDbPrunePreview = scanSnapshotsWithBuiltInLines(
        userDbTextsByFile = userDbTextsByFile,
        builtInDictLineSequences = listOf(builtInDictLines),
        deeThreshold = deeThreshold,
        maxSampleWords = maxSampleWords
    )

    /**
     * Pure two-pass scan over in-memory `*.userdb.txt` text blobs and multiple streamed built-in dictionary line sequences.
     */
    fun scanSnapshotsWithBuiltInLines(
        userDbTextsByFile: Map<String, String>,
        builtInDictLineSequences: List<Sequence<String>>,
        deeThreshold: Double = DEFAULT_DEE_THRESHOLD,
        maxSampleWords: Int = 20
    ): UserDbPrunePreview {
        val pass1 = Pass1Accumulator(deeThreshold)
        for ((fileName, text) in userDbTextsByFile) {
            pass1.consumeFile(fileName, text.lineSequence())
        }
        val matched = intersectBuiltInDictSequences(pass1.candidateWords, builtInDictLineSequences)
        return pass1.toPreview(matched, maxSampleWords)
    }

    /**
     * Purely prunes a single `*.userdb.txt` text blob, dropping ONLY rows where
     * `commits == 1 && dee < deeThreshold && word in removableWords`.
     * All headers, comments, user-unique words, `c >= 2` rows, `dee >= deeThreshold` rows,
     * and `c < 0` negative tombstones are preserved verbatim.
     */
    fun pruneUserDbText(
        rawText: String,
        removableWords: Set<String>,
        deeThreshold: Double = DEFAULT_DEE_THRESHOLD
    ): PruneResult {
        if (rawText.isEmpty()) {
            return PruneResult(prunedText = "", removedCount = 0, keptActiveCount = 0, savedBytes = 0L)
        }
        val sb = StringBuilder(rawText.length)
        var removedCount = 0
        var keptActiveCount = 0
        var savedBytes = 0L

        rawText.lineSequence().forEach { rawLine ->
            val row = parseUserDbRow(rawLine)
            if (row != null &&
                row.commits == 1 &&
                row.dee < deeThreshold &&
                row.word in removableWords
            ) {
                removedCount++
                savedBytes += rawLine.toByteArray(StandardCharsets.UTF_8).size.toLong() + 1L
                return@forEach
            }
            if (row != null && row.commits >= 1) {
                keptActiveCount++
            }
            sb.append(rawLine).append('\n')
        }

        val finalText = if (!rawText.endsWith("\n") && sb.isNotEmpty()) {
            sb.setLength(sb.length - 1)
            sb.toString()
        } else {
            sb.toString()
        }
        return PruneResult(
            prunedText = finalText,
            removedCount = removedCount,
            keptActiveCount = keptActiveCount,
            savedBytes = savedBytes
        )
    }

    private fun intersectBuiltInDictFiles(
        candidateWords: Set<String>,
        builtInDictFiles: List<File>
    ): Set<String> {
        if (candidateWords.isEmpty() || builtInDictFiles.isEmpty()) return emptySet()
        val matched = LinkedHashSet<String>()
        for (dictFile in builtInDictFiles) {
            if (!dictFile.isFile) continue
            if (matched.size >= candidateWords.size) break
            runCatching {
                dictFile.useLines(StandardCharsets.UTF_8) { lines ->
                    collectBuiltInIntersection(lines, candidateWords, matched)
                }
            }
        }
        return matched
    }

    private fun intersectBuiltInDictSequences(
        candidateWords: Set<String>,
        builtInDictLineSequences: List<Sequence<String>>
    ): Set<String> {
        if (candidateWords.isEmpty() || builtInDictLineSequences.isEmpty()) return emptySet()
        val matched = LinkedHashSet<String>()
        for (seq in builtInDictLineSequences) {
            if (matched.size >= candidateWords.size) break
            collectBuiltInIntersection(seq, candidateWords, matched)
        }
        return matched
    }

    private fun collectBuiltInIntersection(
        lines: Sequence<String>,
        candidateWords: Set<String>,
        matchedOut: MutableSet<String>
    ) {
        var inYamlHeader = false
        var sawHeaderEnd = false
        for (rawLine in lines) {
            val clean = rawLine.removePrefix("\uFEFF")
            val trimmed = clean.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            if (!sawHeaderEnd && trimmed == "---") {
                inYamlHeader = true
                continue
            }
            if (trimmed == "...") {
                inYamlHeader = false
                sawHeaderEnd = true
                continue
            }
            if (inYamlHeader) continue

            val tabIdx = clean.indexOf('\t')
            val word = when {
                tabIdx > 0 -> clean.substring(0, tabIdx).trim()
                sawHeaderEnd -> trimmed
                else -> continue
            }
            if (word.isNotEmpty() && word in candidateWords) {
                matchedOut.add(word)
                if (matchedOut.size >= candidateWords.size) return
            }
        }
    }

    private class Pass1Accumulator(
        private val deeThreshold: Double
    ) {
        var totalFiles: Int = 0
        var totalActiveEntries: Int = 0
        var negativeTombstoneCount: Int = 0
        var zeroCommitPrefixCount: Int = 0
        val candidateWords = LinkedHashSet<String>()
        val perFileCandidates = LinkedHashMap<String, LinkedHashMap<String, CandidateWordStats>>()

        fun consumeFile(fileName: String, lines: Sequence<String>) {
            totalFiles++
            val fileMap = perFileCandidates.getOrPut(fileName) { LinkedHashMap() }
            for (rawLine in lines) {
                val row = parseUserDbRow(rawLine) ?: continue
                when {
                    row.commits >= 1 -> {
                        totalActiveEntries++
                        if (row.commits == 1 && row.dee < deeThreshold) {
                            candidateWords.add(row.word)
                            val stats = fileMap.getOrPut(row.word) { CandidateWordStats() }
                            stats.rowCount++
                            stats.byteSum += rawLine.toByteArray(StandardCharsets.UTF_8).size.toLong() + 1L
                        }
                    }
                    row.commits < 0 -> negativeTombstoneCount++
                    else -> zeroCommitPrefixCount++
                }
            }
        }

        fun toPreview(matchedBuiltInWords: Set<String>, maxSampleWords: Int): UserDbPrunePreview {
            var removableCount = 0
            var estimatedSavedBytes = 0L
            val perFileCounts = LinkedHashMap<String, Int>(perFileCandidates.size)
            val samples = LinkedHashSet<String>()
            val sampleLimit = maxSampleWords.coerceAtLeast(0)

            for ((fileName, wordMap) in perFileCandidates) {
                var fileRemovable = 0
                for ((word, stats) in wordMap) {
                    if (word in matchedBuiltInWords) {
                        fileRemovable += stats.rowCount
                        removableCount += stats.rowCount
                        estimatedSavedBytes += stats.byteSum
                        if (samples.size < sampleLimit) {
                            samples.add(word)
                        }
                    }
                }
                if (fileRemovable > 0) {
                    perFileCounts[fileName] = fileRemovable
                }
            }

            val preservedUniqueWordsCount = (candidateWords.size - matchedBuiltInWords.size).coerceAtLeast(0)
            return UserDbPrunePreview(
                totalFiles = totalFiles,
                totalActiveEntries = totalActiveEntries,
                removableCount = removableCount,
                estimatedSavedBytes = estimatedSavedBytes,
                preservedUniqueWordsCount = preservedUniqueWordsCount,
                sampleRemovableWords = samples.toList(),
                perFileCounts = perFileCounts,
                matchedBuiltInWords = matchedBuiltInWords,
                negativeTombstoneCount = negativeTombstoneCount,
                zeroCommitPrefixCount = zeroCommitPrefixCount
            )
        }
    }
}
