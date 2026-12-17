package com.typefree.core.ime.enhancer

import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Pure Kotlin Xiaohe shape auxiliary-code filter for full pinyin (`rime_ice`) and double pinyin
 * (`double_pinyin_*`) compositions.
 *
 * Extracts the 3rd & 4th shape letters (`CD` from 4-letter Xiaohe code `abCD`) directly from
 * `assets/rime/flypydz.dict.yaml` (zero `librime-lua` dependency), allowing users to type
 * `` ` `` + 1..2 shape letters while composing to narrow down homophone candidates instantly.
 */
class XiaoheAuxCodeFilter(
    private val shapeCodesByChar: Map<String, List<String>>
) {
    val charCount: Int get() = shapeCodesByChar.size

    fun shapeCodesForChar(singleChar: String): List<String> = shapeCodesByChar[singleChar].orEmpty()

    /**
     * Returns true when [candidateText] matches [auxCode] (1..2 lowercase shape letters):
     * - Single character: any Xiaohe shape code `CD` starts with [auxCode].
     * - Multi-character word: first char's shape code starts with [auxCode], OR (when `auxCode.length == 2`)
     *   first char's 1st shape letter == `auxCode[0]` AND last char's 1st shape letter == `auxCode[1]`.
     */
    fun matches(candidateText: String, auxCode: String): Boolean {
        val cleanAux = auxCode.trim().lowercase(Locale.ROOT)
        if (cleanAux.isEmpty()) return true
        if (candidateText.isEmpty()) return false

        val chars = Utf8Safety.extractHanziCodePoints(candidateText, limit = 16)
        if (chars.isEmpty()) return false

        val firstShapes = shapeCodesByChar[chars.first()].orEmpty()
        if (firstShapes.any { it.startsWith(cleanAux) }) {
            return true
        }
        if (chars.size >= 2 && cleanAux.length == 2) {
            val lastShapes = shapeCodesByChar[chars.last()].orEmpty()
            val firstLeadMatches = firstShapes.any { it.isNotEmpty() && it[0] == cleanAux[0] }
            val lastLeadMatches = lastShapes.any { it.isNotEmpty() && it[0] == cleanAux[1] }
            if (firstLeadMatches && lastLeadMatches) {
                return true
            }
        }
        return false
    }

    fun <T> filterCandidates(
        candidates: List<T>,
        auxCode: String,
        textSelector: (T) -> String
    ): List<T> {
        val cleanAux = auxCode.trim().lowercase(Locale.ROOT)
        if (cleanAux.isEmpty()) return candidates
        return candidates.filter { matches(textSelector(it), cleanAux) }
    }

    enum class AuxCodeMode(val id: String) {
        OFF("OFF"),
        RADICAL_PINYIN("RADICAL_PINYIN"),
        XIAOHE("XIAOHE"),
        BOTH("BOTH");

        companion object {
            fun fromId(raw: String?): AuxCodeMode {
                val clean = raw?.trim()?.uppercase(Locale.ROOT).orEmpty()
                return entries.firstOrNull { it.id == clean } ?: BOTH
            }
        }
    }

    companion object {
        fun empty(): XiaoheAuxCodeFilter = XiaoheAuxCodeFilter(emptyMap())

        fun hasXiaoheDictInSharedDir(dir: File): Boolean = File(dir, "flypydz.dict.yaml").isFile

        fun fromReverseLookupMap(reverseLookupMap: Map<String, List<String>>): XiaoheAuxCodeFilter {
            val map = HashMap<String, MutableList<String>>(reverseLookupMap.size)
            for ((charText, codes) in reverseLookupMap) {
                if (!Utf8Safety.isSingleCharacter(charText)) continue
                for (raw in codes) {
                    val c = raw.trim().lowercase(Locale.ROOT)
                    if (c.length == 4 && c.all { it in 'a'..'z' }) {
                        val shape = c.substring(2, 4)
                        val list = map.getOrPut(charText) { ArrayList(2) }
                        if (shape !in list) list.add(shape)
                    }
                }
            }
            return XiaoheAuxCodeFilter(map)
        }

        fun loadFromFlypyDictFile(file: File): XiaoheAuxCodeFilter {
            if (!file.isFile) return empty()
            return runCatching {
                file.bufferedReader(StandardCharsets.UTF_8).useLines { seq ->
                    val reverse = DirectCommandEngine.loadReverseLookupFromDictLines(seq)
                    fromReverseLookupMap(reverse)
                }
            }.getOrElse { empty() }
        }

        /**
         * Open-source commercial-safe fallback using `radical_pinyin.dict.yaml` (bundled in both
         * macOS and Windows installers where `flypydz.dict.yaml` is stripped). Extracts first+last
         * and first+second apostrophe-separated component initials (e.g. `好 -> nv'zi -> nz`).
         */
        fun loadFromRadicalPinyinFile(file: File): XiaoheAuxCodeFilter {
            if (!file.isFile) return empty()
            return runCatching {
                val map = HashMap<String, MutableList<String>>(8192)
                var inData = false
                file.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
                    for (rawLine in lines) {
                        val line = rawLine.trim()
                        if (!inData) {
                            if (line == "...") inData = true
                            continue
                        }
                        if (line.isEmpty() || line.startsWith("#")) continue
                        val tabIdx = line.indexOf('\t')
                        if (tabIdx <= 0) continue
                        val charText = line.substring(0, tabIdx).trim()
                        if (!Utf8Safety.isSingleCharacter(charText)) continue
                        val rest = line.substring(tabIdx + 1)
                        val secondTab = rest.indexOf('\t')
                        val codePart = (if (secondTab >= 0) rest.substring(0, secondTab) else rest).trim().lowercase(Locale.ROOT)
                        if (codePart.isEmpty()) continue
                        val parts = codePart.split('\'').filter { it.isNotEmpty() && it[0] in 'a'..'z' }
                        if (parts.isEmpty()) continue
                        val list = map.getOrPut(charText) { ArrayList(3) }
                        if (parts.size == 1) {
                            val single = parts[0][0].toString()
                            if (single !in list) list.add(single)
                        } else {
                            val firstLast = "${parts.first()[0]}${parts.last()[0]}"
                            if (firstLast !in list) list.add(firstLast)
                            if (parts.size > 2) {
                                val firstSecond = "${parts[0][0]}${parts[1][0]}"
                                if (firstSecond !in list) list.add(firstSecond)
                            }
                        }
                    }
                }
                XiaoheAuxCodeFilter(map)
            }.getOrElse { empty() }
        }

        fun loadFromSharedDir(dir: File, mode: AuxCodeMode = AuxCodeMode.BOTH): XiaoheAuxCodeFilter {
            return when (mode) {
                AuxCodeMode.OFF -> empty()
                AuxCodeMode.RADICAL_PINYIN -> loadFromRadicalPinyinFile(File(dir, "radical_pinyin.dict.yaml"))
                AuxCodeMode.XIAOHE -> loadFromFlypyDictFile(File(dir, "flypydz.dict.yaml"))
                AuxCodeMode.BOTH -> {
                    val flypy = loadFromFlypyDictFile(File(dir, "flypydz.dict.yaml"))
                    val radical = loadFromRadicalPinyinFile(File(dir, "radical_pinyin.dict.yaml"))
                    if (flypy.charCount == 0) return radical
                    if (radical.charCount == 0) return flypy
                    val merged = HashMap<String, MutableList<String>>(maxOf(flypy.charCount, radical.charCount))
                    for ((ch, codes) in flypy.shapeCodesByChar) {
                        merged[ch] = ArrayList(codes)
                    }
                    for ((ch, codes) in radical.shapeCodesByChar) {
                        val bucket = merged.getOrPut(ch) { ArrayList(codes.size) }
                        for (c in codes) {
                            if (c !in bucket) bucket.add(c)
                        }
                    }
                    XiaoheAuxCodeFilter(merged)
                }
            }
        }
    }
}
