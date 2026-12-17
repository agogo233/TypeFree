package com.typefree.core.ime.enhancer

/**
 * Automatic spacing between CJK ideographs and Latin letters / Arabic digits ("盘古之白").
 * Skips URLs, email addresses, and punctuation boundaries so formatting stays clean.
 */
object CjkLatinSpacer {

    fun applyAutoSpacing(prevChar: Char?, commitText: String): String {
        if (commitText.isEmpty()) return commitText
        if (looksLikeUrlOrEmail(commitText)) return commitText

        val sb = StringBuilder(commitText.length + 4)

        // 1. Boundary between previous character before cursor and start of commitText
        val firstCp = commitText.codePointAt(0)
        if (prevChar != null && needsSpaceBetween(prevChar.code, firstCp)) {
            sb.append(' ')
        }

        // 2. Internal CJK <-> Latin/digit boundaries inside commitText
        var prevCp = -1
        var offset = 0
        while (offset < commitText.length) {
            val cp = commitText.codePointAt(offset)
            val charCount = Character.charCount(cp)
            if (prevCp != -1 && needsSpaceBetween(prevCp, cp)) {
                sb.append(' ')
            }
            sb.append(commitText, offset, offset + charCount)
            prevCp = cp
            offset += charCount
        }
        return sb.toString()
    }

    private fun needsSpaceBetween(leftCp: Int, rightCp: Int): Boolean {
        val leftCjk = Utf8Safety.isCjkCodePoint(leftCp)
        val rightCjk = Utf8Safety.isCjkCodePoint(rightCp)
        val leftLatinNum = isAsciiAlphaNum(leftCp)
        val rightLatinNum = isAsciiAlphaNum(rightCp)
        return (leftCjk && rightLatinNum) || (leftLatinNum && rightCjk)
    }

    private fun isAsciiAlphaNum(cp: Int): Boolean {
        return cp in 'a'.code..'z'.code || cp in 'A'.code..'Z'.code || cp in '0'.code..'9'.code
    }

    private fun looksLikeUrlOrEmail(text: String): Boolean {
        return text.contains("://") || text.contains("@") || text.startsWith("www.")
    }
}
