package com.typefree.ime.ime

import java.util.Locale

enum class KeyGestureActionType {
    NONE,
    COMMIT_TEXT,
    COMMIT_PAIRED,
    UNDO_LAST,
    REPEAT_LAST,
    EDITOR_SHORTCUT,
    T9_LETTER_STRIP,
    SPACE_DEFAULT_HOLD,
    HIDE_KEYBOARD,
    DUAL_LOOKUP_OCUL
}

data class KeyGestureBinding(
    val type: KeyGestureActionType,
    val text: String = "",
    val rightText: String = "",
    val label: String = "",
    val editorShortcut: EditorShortcutAction? = null
) {
    val isEnabled: Boolean
        get() = type != KeyGestureActionType.NONE

    fun displayBadge(maxChars: Int = 4): String {
        if (type == KeyGestureActionType.NONE) return ""
        val raw = when {
            label.isNotEmpty() -> label
            type == KeyGestureActionType.COMMIT_PAIRED -> "$text$rightText"
            type == KeyGestureActionType.COMMIT_TEXT -> when (text) {
                "\t" -> "Tab"
                "\u3000" -> "全角"
                else -> text
            }
            type == KeyGestureActionType.UNDO_LAST -> "撤回"
            type == KeyGestureActionType.REPEAT_LAST -> "重复"
            type == KeyGestureActionType.EDITOR_SHORTCUT -> when (editorShortcut) {
                EditorShortcutAction.SELECT_ALL -> "全"
                EditorShortcutAction.CUT -> "剪"
                EditorShortcutAction.COPY -> "复"
                EditorShortcutAction.PASTE -> "粘"
                null -> ""
            }
            type == KeyGestureActionType.T9_LETTER_STRIP -> "滑选"
            type == KeyGestureActionType.SPACE_DEFAULT_HOLD -> "语音"
            type == KeyGestureActionType.HIDE_KEYBOARD -> "收起"
            type == KeyGestureActionType.DUAL_LOOKUP_OCUL -> text.ifEmpty { "双检" }
            else -> ""
        }
        return if (raw.length > maxChars) raw.take(maxChars) else raw
    }

    /**
     * Compact 1~2 char glyph intended specifically for the top slot of a physical keycap
     * without colliding with tall letters (`t`, `i`, `f`, `b`, `h`, `k`, `l`).
     * Does NOT alter committed text or popup preview labels.
     */
    fun compactKeycapBadge(): String {
        if (type == KeyGestureActionType.NONE) return ""
        return when (type) {
            KeyGestureActionType.UNDO_LAST -> "↩"
            KeyGestureActionType.REPEAT_LAST -> "↻"
            KeyGestureActionType.T9_LETTER_STRIP -> "Aa"
            KeyGestureActionType.SPACE_DEFAULT_HOLD -> "🎙"
            KeyGestureActionType.HIDE_KEYBOARD -> "⌄"
            KeyGestureActionType.EDITOR_SHORTCUT -> when (editorShortcut) {
                EditorShortcutAction.SELECT_ALL -> "全"
                EditorShortcutAction.CUT -> "剪"
                EditorShortcutAction.COPY -> "复"
                EditorShortcutAction.PASTE -> "粘"
                null -> ""
            }
            KeyGestureActionType.COMMIT_TEXT -> when (text) {
                "\t" -> "⇥"
                "\u3000" -> "␣"
                "……", "..." -> "…"
                "——" -> "—"
                "：“" -> ":“"
                else -> {
                    val base = label.ifEmpty { text }
                    when (base) {
                        "Tab" -> "⇥"
                        "全角", "全角空格" -> "␣"
                        "……" -> "…"
                        "——" -> "—"
                        else -> if (base.length > 2) base.take(2) else base
                    }
                }
            }
            KeyGestureActionType.COMMIT_PAIRED -> {
                val pair = label.ifEmpty { "$text$rightText" }
                if (pair.length > 2) pair.take(2) else pair
            }
            KeyGestureActionType.DUAL_LOOKUP_OCUL -> {
                val base = label.ifEmpty { text.ifEmpty { "检" } }
                if (base.length > 2) base.take(2) else base
            }
            KeyGestureActionType.NONE -> ""
        }
    }
}

data class KeyGestureProfile(
    val swipeUpMap: Map<Char, KeyGestureBinding>,
    val longPressMap: Map<Char, KeyGestureBinding>,
    val swipeDownMap: Map<Char, KeyGestureBinding> = emptyMap()
) {
    fun resolveSwipeUp(keyChar: Char): KeyGestureBinding? {
        return swipeUpMap[keyChar.lowercaseChar()]?.takeIf { it.isEnabled }
    }

    fun resolveSwipeDown(keyChar: Char): KeyGestureBinding? {
        return swipeDownMap[keyChar.lowercaseChar()]?.takeIf { it.isEnabled }
    }

    fun resolveLongPress(keyChar: Char): KeyGestureBinding? {
        return longPressMap[keyChar.lowercaseChar()]?.takeIf { it.isEnabled }
    }

    fun hasExplicitSwipeUp(keyChar: Char): Boolean =
        swipeUpMap.containsKey(keyChar.lowercaseChar())

    fun hasExplicitSwipeDown(keyChar: Char): Boolean =
        swipeDownMap.containsKey(keyChar.lowercaseChar())

    fun hasExplicitLongPress(keyChar: Char): Boolean =
        longPressMap.containsKey(keyChar.lowercaseChar())
}

data class T9KeyGestureProfile(
    val swipeUpMap: Map<Char, KeyGestureBinding>,
    val swipeDownMap: Map<Char, KeyGestureBinding>,
    val longPressMap: Map<Char, KeyGestureBinding>
) {
    fun resolveSwipeUp(keyDigit: Char): KeyGestureBinding? {
        return swipeUpMap[keyDigit]?.takeIf { it.isEnabled }
    }

    fun resolveSwipeDown(keyDigit: Char): KeyGestureBinding? {
        return swipeDownMap[keyDigit]?.takeIf { it.isEnabled }
    }

    fun resolveLongPress(keyDigit: Char): KeyGestureBinding? {
        return longPressMap[keyDigit]?.takeIf { it.isEnabled }
    }
}

/**
 * 26-key QWERTY gesture profile (independent Tap / Swipe-Up / Long-Press) with
 * zero-dependency JSON serialization for `AppSettings.customKeyGesturesJson`.
 */
object KeyGestureConfig {

    val ALL_QWERTY_KEYS: List<Char> = listOf(
        'q', 'w', 'e', 'r', 't', 'y', 'u', 'i', 'o', 'p',
        'a', 's', 'd', 'f', 'g', 'h', 'j', 'k', 'l',
        'z', 'x', 'c', 'v', 'b', 'n', 'm'
    )

    val BOTTOM_ROW_GESTURE_KEYS: List<Char> = listOf(',', '.')

    fun isSupportedQwertyKey(ch: Char): Boolean =
        ch in 'a'..'z' || ch in BOTTOM_ROW_GESTURE_KEYS

    fun defaultProfile(
        isChinese: Boolean,
        @Suppress("UNUSED_PARAMETER") showNumberRow: Boolean = false
    ): KeyGestureProfile {
        val swipeUp = if (isChinese) {
            linkedMapOf(
                'q' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "：“", label = "：“"),
                'w' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "？", label = "？"),
                'e' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "（", label = "（"),
                'r' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "）", label = "）"),
                't' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "\t", label = "Tab"),
                'y' to KeyGestureBinding(KeyGestureActionType.COMMIT_PAIRED, text = "《", rightText = "》", label = "《》"),
                'u' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "『", label = "『"),
                'i' to KeyGestureBinding(KeyGestureActionType.UNDO_LAST, label = "撤回"),
                'o' to KeyGestureBinding(KeyGestureActionType.COMMIT_PAIRED, text = "「", rightText = "」", label = "「」"),
                'p' to KeyGestureBinding(KeyGestureActionType.COMMIT_PAIRED, text = "『", rightText = "』", label = "『』"),
                'a' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "！", label = "！"),
                's' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "……", label = "……"),
                'd' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "、", label = "、"),
                'f' to KeyGestureBinding(KeyGestureActionType.REPEAT_LAST, label = "重复"),
                'g' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "·", label = "·"),
                'h' to KeyGestureBinding(KeyGestureActionType.COMMIT_PAIRED, text = "[", rightText = "]", label = "[]"),
                'j' to KeyGestureBinding(KeyGestureActionType.COMMIT_PAIRED, text = "“", rightText = "”", label = "“”"),
                'k' to KeyGestureBinding(KeyGestureActionType.COMMIT_PAIRED, text = "（", rightText = "）", label = "（）"),
                'l' to KeyGestureBinding(KeyGestureActionType.COMMIT_PAIRED, text = "〔", rightText = "〕", label = "〔〕"),
                'z' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "”", label = "”"),
                'x' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "→", label = "→"),
                'c' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "’", label = "’"),
                'v' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "——", label = "——"),
                'b' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "\u3000", label = "全角"),
                'n' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "=", label = "="),
                'm' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "@", label = "@")
            )
        } else {
            // Issue #56 / #36: Dedicated half-width ASCII swipe-up defaults for English QWERTY mode
            linkedMapOf(
                'q' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = ":", label = ":"),
                'w' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "?", label = "?"),
                'e' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "(", label = "("),
                'r' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = ")", label = ")"),
                't' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "\t", label = "Tab"),
                'y' to KeyGestureBinding(KeyGestureActionType.COMMIT_PAIRED, text = "<", rightText = ">", label = "<>"),
                'u' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "{", label = "{"),
                'i' to KeyGestureBinding(KeyGestureActionType.UNDO_LAST, label = "撤回"),
                'o' to KeyGestureBinding(KeyGestureActionType.COMMIT_PAIRED, text = "{", rightText = "}", label = "{}"),
                'p' to KeyGestureBinding(KeyGestureActionType.COMMIT_PAIRED, text = "'", rightText = "'", label = "''"),
                'a' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "!", label = "!"),
                's' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "...", label = "..."),
                'd' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "/", label = "/"),
                'f' to KeyGestureBinding(KeyGestureActionType.REPEAT_LAST, label = "重复"),
                'g' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = ".", label = "."),
                'h' to KeyGestureBinding(KeyGestureActionType.COMMIT_PAIRED, text = "[", rightText = "]", label = "[]"),
                'j' to KeyGestureBinding(KeyGestureActionType.COMMIT_PAIRED, text = "\"", rightText = "\"", label = "\"\""),
                'k' to KeyGestureBinding(KeyGestureActionType.COMMIT_PAIRED, text = "(", rightText = ")", label = "()"),
                'l' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = ";", label = ";"),
                'z' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "\"", label = "\""),
                'x' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "_", label = "_"),
                'c' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "'", label = "'"),
                'v' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "-", label = "-"),
                'b' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "\\", label = "\\"),
                'n' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "=", label = "="),
                'm' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "@", label = "@")
            )
        }

        val longPress = linkedMapOf(
            'q' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "1", label = "1"),
            'w' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "2", label = "2"),
            'e' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "3", label = "3"),
            'r' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "4", label = "4"),
            't' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "5", label = "5"),
            'y' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "6", label = "6"),
            'u' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "7", label = "7"),
            'i' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "8", label = "8"),
            'o' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "9", label = "9"),
            'p' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "0", label = "0"),
            'a' to KeyGestureBinding(
                KeyGestureActionType.EDITOR_SHORTCUT,
                label = "全",
                editorShortcut = EditorShortcutAction.SELECT_ALL
            ),
            's' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "@", label = "@"),
            'd' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "#", label = "#"),
            'f' to KeyGestureBinding(
                KeyGestureActionType.COMMIT_TEXT,
                text = if (isChinese) "¥" else "$",
                label = if (isChinese) "¥" else "$"
            ),
            'g' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "~", label = "~"),
            'h' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "-", label = "-"),
            'j' to KeyGestureBinding(
                KeyGestureActionType.COMMIT_PAIRED,
                text = if (isChinese) "“" else "\"",
                rightText = if (isChinese) "”" else "\"",
                label = if (isChinese) "“”" else "\"\""
            ),
            'k' to KeyGestureBinding(
                KeyGestureActionType.COMMIT_PAIRED,
                text = if (isChinese) "（" else "(",
                rightText = if (isChinese) "）" else ")",
                label = if (isChinese) "（）" else "()"
            ),
            'l' to KeyGestureBinding(
                KeyGestureActionType.COMMIT_TEXT,
                text = if (isChinese) "：" else ":",
                label = if (isChinese) "：" else ":"
            ),
            'z' to KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "`", label = "`"),
            'x' to KeyGestureBinding(
                KeyGestureActionType.EDITOR_SHORTCUT,
                label = "剪",
                editorShortcut = EditorShortcutAction.CUT
            ),
            'c' to KeyGestureBinding(
                KeyGestureActionType.EDITOR_SHORTCUT,
                label = "复",
                editorShortcut = EditorShortcutAction.COPY
            ),
            'v' to KeyGestureBinding(
                KeyGestureActionType.EDITOR_SHORTCUT,
                label = "粘",
                editorShortcut = EditorShortcutAction.PASTE
            ),
            'b' to KeyGestureBinding(
                KeyGestureActionType.COMMIT_TEXT,
                text = if (isChinese) "、" else "/",
                label = if (isChinese) "、" else "/"
            ),
            'n' to KeyGestureBinding(
                KeyGestureActionType.COMMIT_TEXT,
                text = if (isChinese) "！" else "!",
                label = if (isChinese) "！" else "!"
            ),
            'm' to KeyGestureBinding(
                KeyGestureActionType.COMMIT_TEXT,
                text = if (isChinese) "？" else "?",
                label = if (isChinese) "？" else "?"
            )
        )

        val swipeDown = LinkedHashMap<Char, KeyGestureBinding>(ALL_QWERTY_KEYS.size).apply {
            for (ch in ALL_QWERTY_KEYS) {
                put(ch, KeyGestureBinding(KeyGestureActionType.NONE))
            }
        }

        return KeyGestureProfile(swipeUpMap = swipeUp, longPressMap = longPress, swipeDownMap = swipeDown)
    }

    fun toJson(profile: KeyGestureProfile): String {
        val sb = StringBuilder(1400)
        sb.append("{\"swipeUp\":")
        appendBindingMapJson(sb, profile.swipeUpMap)
        sb.append(",\"longPress\":")
        appendBindingMapJson(sb, profile.longPressMap)
        if (profile.swipeDownMap.isNotEmpty()) {
            sb.append(",\"swipeDown\":")
            appendBindingMapJson(sb, profile.swipeDownMap)
        }
        sb.append('}')
        return sb.toString()
    }

    /**
     * Serializes only the key bindings that differ from [baseline] (or returns `""` when identical),
     * so untouched keys keep adapting dynamically to Chinese/English default punctuation.
     */
    fun toDeltaJson(
        profile: KeyGestureProfile,
        baseline: KeyGestureProfile = defaultProfile(isChinese = true, showNumberRow = false)
    ): String {
        val diffSwipe = LinkedHashMap<Char, KeyGestureBinding>()
        val diffLong = LinkedHashMap<Char, KeyGestureBinding>()
        val diffDown = LinkedHashMap<Char, KeyGestureBinding>()
        for (ch in ALL_QWERTY_KEYS) {
            val s = profile.swipeUpMap[ch]
            if (s != null && s != baseline.swipeUpMap[ch]) {
                diffSwipe[ch] = s
            }
            val l = profile.longPressMap[ch]
            if (l != null && l != baseline.longPressMap[ch]) {
                diffLong[ch] = l
            }
            val d = profile.swipeDownMap[ch]
            val baseDown = baseline.swipeDownMap[ch] ?: KeyGestureBinding(KeyGestureActionType.NONE)
            if (d != null && d != baseDown) {
                diffDown[ch] = d
            }
        }
        for (ch in BOTTOM_ROW_GESTURE_KEYS) {
            profile.swipeUpMap[ch]?.let { diffSwipe[ch] = it }
            profile.longPressMap[ch]?.let { diffLong[ch] = it }
            profile.swipeDownMap[ch]?.let { diffDown[ch] = it }
        }
        if (diffSwipe.isEmpty() && diffLong.isEmpty() && diffDown.isEmpty()) return ""
        return toJson(KeyGestureProfile(swipeUpMap = diffSwipe, longPressMap = diffLong, swipeDownMap = diffDown))
    }

    /**
     * Parses `customKeyGesturesJson` into a [KeyGestureProfile], overlaying parsed entries
     * onto [fallback] so both full-map JSON and partial-override JSON work safely.
     */
    fun fromJson(
        json: String,
        fallback: KeyGestureProfile = defaultProfile(isChinese = true, showNumberRow = false)
    ): KeyGestureProfile {
        if (json.isBlank()) return fallback
        val root = runCatching { MiniJsonParser(json).parseObject() }.getOrNull() ?: return fallback

        val swipeUp = LinkedHashMap(fallback.swipeUpMap)
        val longPress = LinkedHashMap(fallback.longPressMap)
        val swipeDown = LinkedHashMap(
            if (fallback.swipeDownMap.isNotEmpty()) {
                fallback.swipeDownMap
            } else {
                ALL_QWERTY_KEYS.associateWith { KeyGestureBinding(KeyGestureActionType.NONE) }
            }
        )

        (root["swipeUp"] as? Map<*, *>)?.let { rawMap ->
            applyParsedMap(rawMap, swipeUp) { isSupportedQwertyKey(it) }
        }
        (root["longPress"] as? Map<*, *>)?.let { rawMap ->
            applyParsedMap(rawMap, longPress) { isSupportedQwertyKey(it) }
        }
        (root["swipeDown"] as? Map<*, *>)?.let { rawMap ->
            applyParsedMap(rawMap, swipeDown) { isSupportedQwertyKey(it) }
        }

        return KeyGestureProfile(
            swipeUpMap = swipeUp,
            longPressMap = longPress,
            swipeDownMap = swipeDown
        )
    }

    val ALL_T9_KEYS: List<Char> = listOf('1', '2', '3', '4', '5', '6', '7', '8', '9', '0')

    fun defaultT9Profile(): T9KeyGestureProfile {
        val swipeUp = LinkedHashMap<Char, KeyGestureBinding>(ALL_T9_KEYS.size)
        val swipeDown = LinkedHashMap<Char, KeyGestureBinding>(ALL_T9_KEYS.size)
        val longPress = LinkedHashMap<Char, KeyGestureBinding>(ALL_T9_KEYS.size)
        for (k in ALL_T9_KEYS) {
            val dStr = k.toString()
            swipeUp[k] = KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = dStr, label = dStr)
            swipeDown[k] = KeyGestureBinding(KeyGestureActionType.NONE)
            longPress[k] = when (k) {
                '1' -> KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "1", label = "1")
                '0' -> KeyGestureBinding(KeyGestureActionType.SPACE_DEFAULT_HOLD, label = "语音")
                else -> KeyGestureBinding(KeyGestureActionType.T9_LETTER_STRIP, label = "滑选")
            }
        }
        return T9KeyGestureProfile(
            swipeUpMap = swipeUp,
            swipeDownMap = swipeDown,
            longPressMap = longPress
        )
    }

    fun t9ToJson(profile: T9KeyGestureProfile): String {
        val sb = StringBuilder(768)
        sb.append("{\"swipeUp\":")
        appendBindingMapJson(sb, profile.swipeUpMap)
        sb.append(",\"swipeDown\":")
        appendBindingMapJson(sb, profile.swipeDownMap)
        sb.append(",\"longPress\":")
        appendBindingMapJson(sb, profile.longPressMap)
        sb.append('}')
        return sb.toString()
    }

    fun t9ToDeltaJson(
        profile: T9KeyGestureProfile,
        baseline: T9KeyGestureProfile = defaultT9Profile()
    ): String {
        val diffUp = LinkedHashMap<Char, KeyGestureBinding>()
        val diffDown = LinkedHashMap<Char, KeyGestureBinding>()
        val diffLong = LinkedHashMap<Char, KeyGestureBinding>()
        for (k in ALL_T9_KEYS) {
            val u = profile.swipeUpMap[k]
            if (u != null && u != baseline.swipeUpMap[k]) diffUp[k] = u
            val d = profile.swipeDownMap[k]
            if (d != null && d != baseline.swipeDownMap[k]) diffDown[k] = d
            val l = profile.longPressMap[k]
            if (l != null && l != baseline.longPressMap[k]) diffLong[k] = l
        }
        if (diffUp.isEmpty() && diffDown.isEmpty() && diffLong.isEmpty()) return ""
        return t9ToJson(
            T9KeyGestureProfile(
                swipeUpMap = diffUp,
                swipeDownMap = diffDown,
                longPressMap = diffLong
            )
        )
    }

    fun t9FromJson(
        json: String,
        fallback: T9KeyGestureProfile = defaultT9Profile()
    ): T9KeyGestureProfile {
        if (json.isBlank()) return fallback
        val root = runCatching { MiniJsonParser(json).parseObject() }.getOrNull() ?: return fallback
        val swipeUp = LinkedHashMap(fallback.swipeUpMap)
        val swipeDown = LinkedHashMap(fallback.swipeDownMap)
        val longPress = LinkedHashMap(fallback.longPressMap)

        (root["swipeUp"] as? Map<*, *>)?.let { rawMap ->
            applyParsedMap(rawMap, swipeUp) { it in '0'..'9' }
        }
        (root["swipeDown"] as? Map<*, *>)?.let { rawMap ->
            applyParsedMap(rawMap, swipeDown) { it in '0'..'9' }
        }
        (root["longPress"] as? Map<*, *>)?.let { rawMap ->
            applyParsedMap(rawMap, longPress) { it in '0'..'9' }
        }
        return T9KeyGestureProfile(
            swipeUpMap = swipeUp,
            swipeDownMap = swipeDown,
            longPressMap = longPress
        )
    }

    private fun applyParsedMap(
        rawMap: Map<*, *>,
        target: MutableMap<Char, KeyGestureBinding>,
        isAllowedKey: (Char) -> Boolean
    ) {
        for ((k, v) in rawMap) {
            val keyStr = (k as? String)?.trim()?.lowercase(Locale.ROOT) ?: continue
            if (keyStr.length != 1) continue
            val ch = keyStr[0]
            if (!isAllowedKey(ch)) continue
            val obj = v as? Map<*, *> ?: continue
            val binding = parseBindingObject(obj) ?: continue
            target[ch] = binding
        }
    }

    private fun parseBindingObject(obj: Map<*, *>): KeyGestureBinding? {
        val typeName = (obj["type"] as? String)?.trim()?.uppercase(Locale.ROOT) ?: return null
        val type = KeyGestureActionType.entries.firstOrNull { it.name == typeName } ?: return null
        val text = (obj["text"] as? String).orEmpty()
        val rightText = (obj["rightText"] as? String).orEmpty()
        val label = (obj["label"] as? String).orEmpty()
        val shortcutName = (obj["editorShortcut"] as? String)?.trim()?.uppercase(Locale.ROOT)
        val shortcut = shortcutName?.let { name ->
            EditorShortcutAction.entries.firstOrNull { it.name == name }
        }
        return KeyGestureBinding(
            type = type,
            text = text,
            rightText = rightText,
            label = label,
            editorShortcut = shortcut
        )
    }

    private fun appendBindingMapJson(sb: StringBuilder, map: Map<Char, KeyGestureBinding>) {
        sb.append('{')
        var first = true
        for ((ch, binding) in map) {
            if (!first) sb.append(',')
            first = false
            appendJsonString(sb, ch.lowercaseChar().toString())
            sb.append(':')
            appendBindingJson(sb, binding)
        }
        sb.append('}')
    }

    private fun appendBindingJson(sb: StringBuilder, b: KeyGestureBinding) {
        sb.append("{\"type\":")
        appendJsonString(sb, b.type.name)
        sb.append(",\"text\":")
        appendJsonString(sb, b.text)
        sb.append(",\"rightText\":")
        appendJsonString(sb, b.rightText)
        sb.append(",\"label\":")
        appendJsonString(sb, b.label)
        if (b.editorShortcut != null) {
            sb.append(",\"editorShortcut\":")
            appendJsonString(sb, b.editorShortcut.name)
        }
        sb.append('}')
    }

    private fun appendJsonString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append(String.format(Locale.ROOT, "\\u%04x", ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    private class MiniJsonParser(private val src: String) {
        private var pos = 0

        fun parseObject(): Map<String, Any?> {
            skipWs()
            expect('{')
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (peek() == '}') {
                pos++
                return map
            }
            while (pos < src.length) {
                skipWs()
                val key = parseString()
                skipWs()
                expect(':')
                skipWs()
                val value = parseValue()
                map[key] = value
                skipWs()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
            throw IllegalArgumentException("Unterminated JSON object")
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val list = ArrayList<Any?>()
            skipWs()
            if (peek() == ']') {
                pos++
                return list
            }
            while (pos < src.length) {
                skipWs()
                list.add(parseValue())
                skipWs()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
            throw IllegalArgumentException("Unterminated JSON array")
        }

        private fun parseValue(): Any? {
            skipWs()
            return when (val c = peek()) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected char '$c' at $pos")
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw IllegalArgumentException("Invalid unicode escape")
                                val hex = src.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseLiteral(expected: String, result: Any?): Any? {
            if (!src.startsWith(expected, pos)) {
                throw IllegalArgumentException("Invalid literal at $pos")
            }
            pos += expected.length
            return result
        }

        private fun parseNumber(): String {
            val start = pos
            while (pos < src.length && src[pos] in "0123456789+-.eE") {
                pos++
            }
            if (start == pos) throw IllegalArgumentException("Invalid number at $pos")
            return src.substring(start, pos)
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) {
                pos++
            }
        }

        private fun peek(): Char {
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
            return src[pos]
        }

        private fun expect(expected: Char) {
            if (pos >= src.length || src[pos] != expected) {
                throw IllegalArgumentException("Expected '$expected' at $pos")
            }
            pos++
        }
    }
}
