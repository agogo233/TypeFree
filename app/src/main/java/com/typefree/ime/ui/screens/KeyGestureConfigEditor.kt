package com.typefree.ime.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.DirectCommandType
import com.typefree.core.ime.coordinator.EditorActionSequence
import com.typefree.core.ime.coordinator.SafeEditorAction
import com.typefree.core.ime.overlay.OverlaySymbolEntry
import com.typefree.core.ime.overlay.SymbolTrie
import com.typefree.ime.TypeFreeApp
import com.typefree.ime.data.AppRepository
import com.typefree.ime.data.AppSettings
import com.typefree.ime.data.InputScheme
import com.typefree.ime.data.KeycapBadgeMode
import com.typefree.ime.data.SpaceLongPressAction
import com.typefree.ime.data.T9LeftRailSymbols
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.i18n.AppStrings
import com.typefree.ime.i18n.LocalAppLanguage
import com.typefree.ime.i18n.tr
import com.typefree.ime.ime.EditorShortcutAction
import com.typefree.ime.ime.KeyGestureActionType
import com.typefree.ime.ime.KeyGestureBinding
import com.typefree.ime.ime.KeyGestureConfig
import com.typefree.ime.ime.KeyGestureProfile
import com.typefree.ime.ime.T9KeyGestureProfile
import com.typefree.ime.ui.components.AlignedOptionTile
import com.typefree.ime.ui.components.AlignedSelectionGrid
import com.typefree.ime.ui.components.ContinuousRoundedCornerShape
import com.typefree.ime.ui.components.MochiGroupedCard
import com.typefree.ime.ui.components.SmoothDisclosure
import com.typefree.ime.ui.components.SpringSegmentedControl
import com.typefree.ime.ui.search.LocalSettingsSearchController
import com.typefree.ime.ui.search.SettingAnchorId
import com.typefree.ime.ui.search.SettingsExpandSectionIds
import com.typefree.ime.ui.search.settingSearchAnchor
import com.typefree.ime.ui.theme.TypeFreeEmerald
import com.typefree.ime.ui.theme.TypeFreeRose
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

enum class KeyGestureActionKind(val title: String) {
    COMMIT_TEXT("单符号 / 文本"),
    COMMIT_PAIRED("成对居中符号"),
    UNDO_LAST("撤回上屏"),
    REPEAT_LAST("重复上屏"),
    DUAL_LOOKUP_OCUL("智能双检 (ocul)"),
    EDITOR_SHORTCUT("编辑快捷操作"),
    T9_LETTER_STRIP("字母滑选条"),
    SPACE_DEFAULT_HOLD("跟随空格长按设置"),
    HIDE_KEYBOARD("收起键盘"),
    NONE("禁用");

    fun titleFor(lang: AppLang): String = when (this) {
        COMMIT_TEXT -> AppStrings.pick(lang, "单符号 / 文本", "Symbol / Text", "單符號 / 文字")
        COMMIT_PAIRED -> AppStrings.pick(lang, "成对居中符号", "Paired Brackets", "成對置中符號")
        UNDO_LAST -> AppStrings.pick(lang, "撤回上屏", "Undo Commit", "復原上屏")
        REPEAT_LAST -> AppStrings.pick(lang, "重复上屏", "Repeat Last", "重複上屏")
        DUAL_LOOKUP_OCUL -> AppStrings.pick(lang, "智能双检 (ocul)", "Smart Dual-Lookup (ocul)", "智慧雙檢 (ocul)")
        EDITOR_SHORTCUT -> AppStrings.pick(lang, "编辑快捷操作", "Edit Shortcut", "編輯快捷操作")
        T9_LETTER_STRIP -> AppStrings.pick(lang, "字母/数字滑选条", "Letter/Digit Strip", "字母/數字滑選條")
        SPACE_DEFAULT_HOLD -> AppStrings.pick(lang, "跟随空格长按设置", "Follow Space Hold", "跟隨空白鍵長按設定")
        HIDE_KEYBOARD -> AppStrings.pick(lang, "收起键盘", "Hide Keyboard", "收起鍵盤")
        NONE -> AppStrings.pick(lang, "禁用", "Disabled", "停用")
    }

    fun toCoreType(): KeyGestureActionType = when (this) {
        COMMIT_TEXT -> KeyGestureActionType.COMMIT_TEXT
        COMMIT_PAIRED -> KeyGestureActionType.COMMIT_PAIRED
        UNDO_LAST -> KeyGestureActionType.UNDO_LAST
        REPEAT_LAST -> KeyGestureActionType.REPEAT_LAST
        DUAL_LOOKUP_OCUL -> KeyGestureActionType.DUAL_LOOKUP_OCUL
        EDITOR_SHORTCUT -> KeyGestureActionType.EDITOR_SHORTCUT
        T9_LETTER_STRIP -> KeyGestureActionType.T9_LETTER_STRIP
        SPACE_DEFAULT_HOLD -> KeyGestureActionType.SPACE_DEFAULT_HOLD
        HIDE_KEYBOARD -> KeyGestureActionType.HIDE_KEYBOARD
        NONE -> KeyGestureActionType.NONE
    }

    companion object {
        val STANDARD_OPTIONS: List<KeyGestureActionKind> = listOf(
            COMMIT_TEXT,
            COMMIT_PAIRED,
            UNDO_LAST,
            REPEAT_LAST,
            DUAL_LOOKUP_OCUL,
            EDITOR_SHORTCUT,
            HIDE_KEYBOARD,
            NONE
        )

        fun optionsFor(isT9: Boolean, keyChar: Char, gestureTab: Int): List<KeyGestureActionKind> {
            if (!isT9 || gestureTab != 2) return STANDARD_OPTIONS
            return when (keyChar) {
                in '2'..'9' -> listOf(T9_LETTER_STRIP) + STANDARD_OPTIONS
                '0' -> listOf(SPACE_DEFAULT_HOLD) + STANDARD_OPTIONS
                else -> STANDARD_OPTIONS
            }
        }

        fun fromCoreType(type: KeyGestureActionType): KeyGestureActionKind = when (type) {
            KeyGestureActionType.COMMIT_TEXT -> COMMIT_TEXT
            KeyGestureActionType.COMMIT_PAIRED -> COMMIT_PAIRED
            KeyGestureActionType.UNDO_LAST -> UNDO_LAST
            KeyGestureActionType.REPEAT_LAST -> REPEAT_LAST
            KeyGestureActionType.DUAL_LOOKUP_OCUL -> DUAL_LOOKUP_OCUL
            KeyGestureActionType.EDITOR_SHORTCUT -> EDITOR_SHORTCUT
            KeyGestureActionType.T9_LETTER_STRIP -> T9_LETTER_STRIP
            KeyGestureActionType.SPACE_DEFAULT_HOLD -> SPACE_DEFAULT_HOLD
            KeyGestureActionType.HIDE_KEYBOARD -> HIDE_KEYBOARD
            KeyGestureActionType.NONE -> NONE
        }
    }
}

enum class EditorShortcutOption(val wireName: String, val label: String) {
    SELECT_ALL("SELECT_ALL", "全选"),
    CUT("CUT", "剪切"),
    COPY("COPY", "复制"),
    PASTE("PASTE", "粘贴");

    fun labelFor(lang: AppLang): String = when (this) {
        SELECT_ALL -> AppStrings.pick(lang, "全选", "Select All", "全選")
        CUT -> AppStrings.pick(lang, "剪切", "Cut", "剪下")
        COPY -> AppStrings.pick(lang, "复制", "Copy", "複製")
        PASTE -> AppStrings.pick(lang, "粘贴", "Paste", "貼上")
    }
}

data class KeyGestureBindingSpec(
    val type: KeyGestureActionKind,
    val text: String = "",
    val rightText: String = "",
    val label: String = "",
    val editorShortcut: String? = null
) {
    fun toCoreBinding(): KeyGestureBinding = KeyGestureBinding(
        type = type.toCoreType(),
        text = text,
        rightText = rightText,
        label = label,
        editorShortcut = editorShortcut?.let { name ->
            EditorShortcutAction.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
        }
    )

    fun displayBadge(): String {
        if (type == KeyGestureActionKind.NONE) return "—"
        return toCoreBinding().displayBadge().ifEmpty { "—" }
    }

    fun compactKeycapBadge(): String {
        if (type == KeyGestureActionKind.NONE) return "—"
        return toCoreBinding().compactKeycapBadge().ifEmpty { "—" }
    }

    companion object {
        fun fromCoreBinding(binding: KeyGestureBinding): KeyGestureBindingSpec = KeyGestureBindingSpec(
            type = KeyGestureActionKind.fromCoreType(binding.type),
            text = binding.text,
            rightText = binding.rightText,
            label = binding.label,
            editorShortcut = binding.editorShortcut?.name
        )
    }
}

data class KeyGestureProfileSpec(
    val swipeUp: Map<Char, KeyGestureBindingSpec>,
    val longPress: Map<Char, KeyGestureBindingSpec>,
    val swipeDown: Map<Char, KeyGestureBindingSpec> = KeyGestureConfig.ALL_QWERTY_KEYS.associateWith {
        KeyGestureBindingSpec(KeyGestureActionKind.NONE)
    }
)

data class T9KeyGestureProfileSpec(
    val swipeUp: Map<Char, KeyGestureBindingSpec>,
    val swipeDown: Map<Char, KeyGestureBindingSpec>,
    val longPress: Map<Char, KeyGestureBindingSpec>
)

/**
 * UI bridge delegating 100% of default profiles and JSON codec directly to [KeyGestureConfig]
 * so settings UI and IME runtime share a single source of truth with zero format drift.
 */
object KeyGestureConfigCodec {

    val QWERTY_ROWS: List<List<Char>> = listOf(
        listOf('q', 'w', 'e', 'r', 't', 'y', 'u', 'i', 'o', 'p'),
        listOf('a', 's', 'd', 'f', 'g', 'h', 'j', 'k', 'l'),
        listOf('z', 'x', 'c', 'v', 'b', 'n', 'm')
    )

    val T9_GRID_ROWS: List<List<Pair<Char, String>>> = listOf(
        listOf('1' to "，@", '2' to "ABC", '3' to "DEF"),
        listOf('4' to "GHI", '5' to "JKL", '6' to "MNO"),
        listOf('7' to "PQRS", '8' to "TUV", '9' to "WXYZ")
    )

    val BOTTOM_ROW_GESTURE_KEYS: List<Char> = KeyGestureConfig.BOTTOM_ROW_GESTURE_KEYS
    val ALL_KEYS: List<Char> = KeyGestureConfig.ALL_QWERTY_KEYS
    val ALL_QWERTY_EDITABLE_KEYS: List<Char> = ALL_KEYS + BOTTOM_ROW_GESTURE_KEYS
    val ALL_T9_KEYS: List<Char> = KeyGestureConfig.ALL_T9_KEYS

    enum class BottomRowGestureSlot {
        SWIPE_UP,
        SWIPE_DOWN,
        LONG_PRESS
    }

    private val NONE_BINDING_SPEC = KeyGestureBindingSpec(KeyGestureActionKind.NONE)

    private fun KeyGestureBindingSpec?.normalizedForDiff(): KeyGestureBindingSpec =
        if (this == null || type == KeyGestureActionKind.NONE) NONE_BINDING_SPEC else this

    /**
     * Built-in runtime defaults for the bottom-row space-adjacent keys (`,`, `.`).
     * Kept separate from [defaultProfile] so the 26-key baseline map contract remains untouched,
     * while settings preview/editor accurately reflect active defaults (`;` / `/` / `'` / `.`)
     * instead of showing "禁用" (`NONE`) when the default gesture is actually active.
     */
    fun defaultBottomRowGesture(
        keyChar: Char,
        slot: BottomRowGestureSlot,
        isChinese: Boolean = true,
        periodHoldTempShuangpin: Boolean = false
    ): KeyGestureBindingSpec = when (keyChar) {
        ',' -> when (slot) {
            BottomRowGestureSlot.SWIPE_UP ->
                if (isChinese) KeyGestureBindingSpec(KeyGestureActionKind.COMMIT_TEXT, text = ";", label = ";")
                else NONE_BINDING_SPEC
            BottomRowGestureSlot.SWIPE_DOWN -> NONE_BINDING_SPEC
            BottomRowGestureSlot.LONG_PRESS ->
                if (isChinese) KeyGestureBindingSpec(KeyGestureActionKind.COMMIT_TEXT, text = ";", label = ";")
                else NONE_BINDING_SPEC
        }
        '.' -> when (slot) {
            BottomRowGestureSlot.SWIPE_UP ->
                KeyGestureBindingSpec(KeyGestureActionKind.COMMIT_TEXT, text = "/", label = "/")
            BottomRowGestureSlot.SWIPE_DOWN -> NONE_BINDING_SPEC
            BottomRowGestureSlot.LONG_PRESS -> when {
                !isChinese -> NONE_BINDING_SPEC
                periodHoldTempShuangpin ->
                    KeyGestureBindingSpec(KeyGestureActionKind.COMMIT_TEXT, text = "'", label = "'")
                else ->
                    KeyGestureBindingSpec(KeyGestureActionKind.COMMIT_TEXT, text = ".", label = ".")
            }
        }
        else -> NONE_BINDING_SPEC
    }

    private fun coreDefault(isChinese: Boolean = true): KeyGestureProfile =
        KeyGestureConfig.defaultProfile(isChinese = isChinese, showNumberRow = false)

    private fun coreT9Default(): T9KeyGestureProfile =
        KeyGestureConfig.defaultT9Profile()

    private fun fromCoreProfile(profile: KeyGestureProfile): KeyGestureProfileSpec = KeyGestureProfileSpec(
        swipeUp = profile.swipeUpMap.mapValues { (_, v) -> KeyGestureBindingSpec.fromCoreBinding(v) },
        longPress = profile.longPressMap.mapValues { (_, v) -> KeyGestureBindingSpec.fromCoreBinding(v) },
        swipeDown = if (profile.swipeDownMap.isNotEmpty()) {
            profile.swipeDownMap.mapValues { (_, v) -> KeyGestureBindingSpec.fromCoreBinding(v) }
        } else {
            ALL_KEYS.associateWith { KeyGestureBindingSpec(KeyGestureActionKind.NONE) }
        }
    )

    private fun toCoreProfile(spec: KeyGestureProfileSpec): KeyGestureProfile = KeyGestureProfile(
        swipeUpMap = spec.swipeUp.mapValues { (_, v) -> v.toCoreBinding() },
        longPressMap = spec.longPress.mapValues { (_, v) -> v.toCoreBinding() },
        swipeDownMap = spec.swipeDown.mapValues { (_, v) -> v.toCoreBinding() }
    )

    private fun fromCoreT9Profile(profile: T9KeyGestureProfile): T9KeyGestureProfileSpec = T9KeyGestureProfileSpec(
        swipeUp = profile.swipeUpMap.mapValues { (_, v) -> KeyGestureBindingSpec.fromCoreBinding(v) },
        swipeDown = profile.swipeDownMap.mapValues { (_, v) -> KeyGestureBindingSpec.fromCoreBinding(v) },
        longPress = profile.longPressMap.mapValues { (_, v) -> KeyGestureBindingSpec.fromCoreBinding(v) }
    )

    private fun toCoreT9Profile(spec: T9KeyGestureProfileSpec): T9KeyGestureProfile = T9KeyGestureProfile(
        swipeUpMap = spec.swipeUp.mapValues { (_, v) -> v.toCoreBinding() },
        swipeDownMap = spec.swipeDown.mapValues { (_, v) -> v.toCoreBinding() },
        longPressMap = spec.longPress.mapValues { (_, v) -> v.toCoreBinding() }
    )

    fun defaultSwipeUpMap(): Map<Char, KeyGestureBindingSpec> = defaultProfile().swipeUp

    fun defaultSwipeDownMap(): Map<Char, KeyGestureBindingSpec> = defaultProfile().swipeDown

    fun defaultLongPressMap(): Map<Char, KeyGestureBindingSpec> = defaultProfile().longPress

    fun defaultProfile(isChinese: Boolean = true): KeyGestureProfileSpec =
        fromCoreProfile(coreDefault(isChinese))

    fun fromJsonOrDefault(rawJson: String, isChinese: Boolean = true): KeyGestureProfileSpec {
        return fromCoreProfile(KeyGestureConfig.fromJson(rawJson, coreDefault(isChinese)))
    }

    fun toJson(profile: KeyGestureProfileSpec): String {
        return KeyGestureConfig.toJson(toCoreProfile(profile))
    }

    fun toDeltaJson(profile: KeyGestureProfileSpec, isChinese: Boolean = true): String {
        val baseline = defaultProfile(isChinese)
        val diffSwipe = LinkedHashMap<Char, KeyGestureBinding>()
        val diffLong = LinkedHashMap<Char, KeyGestureBinding>()
        val diffDown = LinkedHashMap<Char, KeyGestureBinding>()
        for (ch in ALL_QWERTY_EDITABLE_KEYS) {
            val isBottomKey = ch in BOTTOM_ROW_GESTURE_KEYS
            if (isBottomKey) {
                // Presence in profile maps marks an explicit override for `,` / `.`
                // (including explicit NONE to disable built-in `;` / `/` / `'` defaults).
                if (profile.swipeUp.containsKey(ch)) {
                    diffSwipe[ch] = profile.swipeUp[ch].normalizedForDiff().toCoreBinding()
                }
                if (profile.longPress.containsKey(ch)) {
                    diffLong[ch] = profile.longPress[ch].normalizedForDiff().toCoreBinding()
                }
                if (profile.swipeDown.containsKey(ch)) {
                    diffDown[ch] = profile.swipeDown[ch].normalizedForDiff().toCoreBinding()
                }
                continue
            }

            val s = profile.swipeUp[ch]
            val baseS = baseline.swipeUp[ch]
            if (s != null && s != baseS) {
                diffSwipe[ch] = s.toCoreBinding()
            }

            val l = profile.longPress[ch]
            val baseL = baseline.longPress[ch]
            if (l != null && l != baseL) {
                diffLong[ch] = l.toCoreBinding()
            }

            val d = profile.swipeDown[ch]
            val baseD = baseline.swipeDown[ch].normalizedForDiff()
            if (d != null && d.normalizedForDiff() != baseD) {
                diffDown[ch] = d.normalizedForDiff().toCoreBinding()
            }
        }
        if (diffSwipe.isEmpty() && diffLong.isEmpty() && diffDown.isEmpty()) return ""
        return KeyGestureConfig.toJson(
            KeyGestureProfile(
                swipeUpMap = diffSwipe,
                longPressMap = diffLong,
                swipeDownMap = diffDown
            )
        )
    }

    fun isKeyGestureCustomized(
        profile: KeyGestureProfileSpec,
        defaults: KeyGestureProfileSpec,
        keyChar: Char
    ): Boolean {
        if (keyChar in BOTTOM_ROW_GESTURE_KEYS) {
            return profile.swipeUp.containsKey(keyChar) ||
                profile.swipeDown.containsKey(keyChar) ||
                profile.longPress.containsKey(keyChar)
        }
        return profile.swipeUp[keyChar].normalizedForDiff() != defaults.swipeUp[keyChar].normalizedForDiff() ||
            profile.swipeDown[keyChar].normalizedForDiff() != defaults.swipeDown[keyChar].normalizedForDiff() ||
            profile.longPress[keyChar].normalizedForDiff() != defaults.longPress[keyChar].normalizedForDiff()
    }

    fun isCustomized(profile: KeyGestureProfileSpec, isChinese: Boolean = true): Boolean {
        val def = defaultProfile(isChinese)
        return ALL_QWERTY_EDITABLE_KEYS.any { ch -> isKeyGestureCustomized(profile, def, ch) }
    }

    fun defaultT9Profile(): T9KeyGestureProfileSpec = fromCoreT9Profile(coreT9Default())

    fun t9FromJsonOrDefault(rawJson: String): T9KeyGestureProfileSpec {
        return fromCoreT9Profile(KeyGestureConfig.t9FromJson(rawJson, coreT9Default()))
    }

    fun t9ToJson(profile: T9KeyGestureProfileSpec): String {
        return KeyGestureConfig.t9ToJson(toCoreT9Profile(profile))
    }

    fun t9ToDeltaJson(profile: T9KeyGestureProfileSpec): String {
        return KeyGestureConfig.t9ToDeltaJson(toCoreT9Profile(profile), coreT9Default())
    }

    fun isT9Customized(profile: T9KeyGestureProfileSpec): Boolean {
        val def = defaultT9Profile()
        return profile.swipeUp != def.swipeUp ||
            profile.swipeDown != def.swipeDown ||
            profile.longPress != def.longPress
    }
}

private fun localizedPreviewKeycapBadge(spec: KeyGestureBindingSpec, lang: AppLang): String {
    if (spec.type == KeyGestureActionKind.NONE) return "—"
    if (spec.type == KeyGestureActionKind.T9_LETTER_STRIP) {
        return AppStrings.pick(lang, "滑选", "Strip", "滑選")
    }
    if (spec.type == KeyGestureActionKind.SPACE_DEFAULT_HOLD) {
        return AppStrings.pick(lang, "语音", "Voice", "語音")
    }
    if (spec.type == KeyGestureActionKind.EDITOR_SHORTCUT) {
        return when (spec.editorShortcut?.uppercase()) {
            "SELECT_ALL" -> AppStrings.pick(lang, "全", "All", "全")
            "CUT" -> AppStrings.pick(lang, "剪", "Cut", "剪")
            "COPY" -> AppStrings.pick(lang, "复", "Cpy", "複")
            "PASTE" -> AppStrings.pick(lang, "粘", "Pst", "貼")
            else -> spec.compactKeycapBadge()
        }
    }
    return when (val raw = spec.compactKeycapBadge()) {
        "全" -> AppStrings.pick(lang, "全", "All", "全")
        "剪" -> AppStrings.pick(lang, "剪", "Cut", "剪")
        "复" -> AppStrings.pick(lang, "复", "Cpy", "複")
        "粘" -> AppStrings.pick(lang, "粘", "Pst", "貼")
        "撤回", "↩" -> AppStrings.pick(lang, "↩", "↩", "↩")
        "重复", "↻" -> AppStrings.pick(lang, "↻", "↻", "↻")
        "全角" -> AppStrings.pick(lang, "全角", "FW", "全形")
        else -> raw
    }
}

private fun t9KeyDisplayTitle(keyChar: Char, lang: AppLang): String = when (keyChar) {
    '1' -> AppStrings.pick(lang, "1 键 (，@ / 分词)", "Key 1 (, @ / Seg)", "1 鍵 (，@ / 分詞)")
    '2' -> "2 · ABC"
    '3' -> "3 · DEF"
    '4' -> "4 · GHI"
    '5' -> "5 · JKL"
    '6' -> "6 · MNO"
    '7' -> "7 · PQRS"
    '8' -> "8 · TUV"
    '9' -> "9 · WXYZ"
    '0' -> AppStrings.pick(lang, "空格键 (0)", "Spacebar (0)", "空白鍵 (0)")
    else -> keyChar.uppercaseChar().toString()
}

private enum class QuickSymbolActionKind {
    PLAIN_TEXT,
    PAIRED_TEXT,
    UNDO_LAST,
    REPEAT_LAST,
    EDITOR_ACTION,
    COMMAND;

    fun titleFor(lang: AppLang): String = when (this) {
        PLAIN_TEXT -> AppStrings.pick(lang, "输出符号 / 文本", "Text / Symbol", "輸出符號 / 文字")
        PAIRED_TEXT -> AppStrings.pick(lang, "成对居中符号", "Paired Symbols", "成對置中符號")
        UNDO_LAST -> AppStrings.pick(lang, "撤回上屏", "Undo Commit", "復原上屏")
        REPEAT_LAST -> AppStrings.pick(lang, "重复上屏", "Repeat Commit", "重複上屏")
        EDITOR_ACTION -> AppStrings.pick(lang, "编辑快捷键", "Editor Action", "編輯快捷鍵")
        COMMAND -> AppStrings.pick(lang, "内置指令", "Built-in Command", "內建指令")
    }
}

private val QUICK_SYMBOL_EDITOR_ACTION_PRESETS: List<SafeEditorAction> = listOf(
    SafeEditorAction.MOD_A,
    SafeEditorAction.MOD_C,
    SafeEditorAction.MOD_X,
    SafeEditorAction.MOD_V,
    SafeEditorAction.MOD_Z,
    SafeEditorAction.LEFT,
    SafeEditorAction.RIGHT,
    SafeEditorAction.TAB,
    SafeEditorAction.ENTER
)

private val QUICK_SYMBOL_PAIRED_PRESETS: List<Pair<String, String>> = listOf(
    "「" to "」",
    "『" to "』",
    "《" to "》",
    "（" to "）",
    "“" to "”",
    "[" to "]"
)

private fun quickSymbolEditorPresetLabel(action: SafeEditorAction, lang: AppLang): String = when (action) {
    SafeEditorAction.MOD_A -> AppStrings.pick(lang, "全选", "Select All", "全選")
    SafeEditorAction.MOD_C -> AppStrings.pick(lang, "复制", "Copy", "複製")
    SafeEditorAction.MOD_X -> AppStrings.pick(lang, "剪切", "Cut", "剪下")
    SafeEditorAction.MOD_V -> AppStrings.pick(lang, "粘贴", "Paste", "貼上")
    SafeEditorAction.MOD_Z -> AppStrings.pick(lang, "撤销", "Undo", "復原")
    SafeEditorAction.LEFT -> AppStrings.pick(lang, "左移", "Left", "左移")
    SafeEditorAction.RIGHT -> AppStrings.pick(lang, "右移", "Right", "右移")
    SafeEditorAction.TAB -> "Tab"
    SafeEditorAction.ENTER -> AppStrings.pick(lang, "回车", "Enter", "換行")
    else -> SymbolTrie.formatEditorActionLabel(action)
}

private fun quickSymbolEditorKeycapLabel(action: SafeEditorAction, lang: AppLang): String = when (action) {
    SafeEditorAction.MOD_A -> AppStrings.pick(lang, "全选", "All", "全選")
    SafeEditorAction.MOD_C -> AppStrings.pick(lang, "复制", "Cpy", "複製")
    SafeEditorAction.MOD_X -> AppStrings.pick(lang, "剪切", "Cut", "剪下")
    SafeEditorAction.MOD_V -> AppStrings.pick(lang, "粘贴", "Pst", "貼上")
    SafeEditorAction.MOD_Z -> AppStrings.pick(lang, "撤销", "Undo", "復原")
    SafeEditorAction.LEFT -> "←"
    SafeEditorAction.RIGHT -> "→"
    SafeEditorAction.TAB -> "Tab"
    SafeEditorAction.ENTER -> AppStrings.pick(lang, "回车", "Ret", "換行")
    else -> AppStrings.pick(
        lang,
        EditorActionSequence.shortChineseStepLabel(action).take(2),
        EditorActionSequence.canonicalToken(action).take(3),
        EditorActionSequence.shortChineseStepLabel(action).take(2)
    )
}

private data class QuickSymbolDraftState(
    val kind: QuickSymbolActionKind = QuickSymbolActionKind.PLAIN_TEXT,
    val plainText: String = "",
    val leftText: String = "",
    val rightText: String = "",
    val editorAction: SafeEditorAction = SafeEditorAction.MOD_A,
    val preservedEditorSequence: EditorActionSequence? = null,
    val commandType: DirectCommandType = DirectCommandType.TRIGGER_DUAL_LOOKUP,
    val commandPayload: String = "ocul",
    val fallbackDisplayText: String = "",
    val fallbackLabel: String = ""
) {
    val isValid: Boolean
        get() = when (kind) {
            QuickSymbolActionKind.PLAIN_TEXT -> plainText.isNotEmpty()
            QuickSymbolActionKind.PAIRED_TEXT -> leftText.isNotEmpty() && rightText.isNotEmpty()
            QuickSymbolActionKind.UNDO_LAST,
            QuickSymbolActionKind.REPEAT_LAST,
            QuickSymbolActionKind.EDITOR_ACTION,
            QuickSymbolActionKind.COMMAND -> true
        }

    fun toEntry(key: String): OverlaySymbolEntry = when (kind) {
        QuickSymbolActionKind.PLAIN_TEXT -> OverlaySymbolEntry(
            key = key,
            displayText = plainText,
            label = when (plainText) {
                "\t" -> "Tab"
                "\u3000" -> "全角空格"
                else -> ""
            },
            action = CommitAction.PlainText(plainText)
        )
        QuickSymbolActionKind.PAIRED_TEXT -> OverlaySymbolEntry(
            key = key,
            displayText = "$leftText$rightText",
            label = "",
            action = CommitAction.PairedText(leftText, rightText)
        )
        QuickSymbolActionKind.UNDO_LAST -> OverlaySymbolEntry(
            key = key,
            displayText = "↶撤回",
            label = "撤回上屏",
            action = CommitAction.UndoLastCommit
        )
        QuickSymbolActionKind.REPEAT_LAST -> OverlaySymbolEntry(
            key = key,
            displayText = "↻重复",
            label = "重复上屏",
            action = CommitAction.RepeatLastCommit
        )
        QuickSymbolActionKind.EDITOR_ACTION -> {
            val seq = preservedEditorSequence
            if (seq != null) {
                OverlaySymbolEntry(
                    key = key,
                    displayText = SymbolTrie.formatEditorSequenceDisplay(seq),
                    label = seq.formatCompactLabel(),
                    action = CommitAction.EditorSequence(seq)
                )
            } else {
                OverlaySymbolEntry(
                    key = key,
                    displayText = SymbolTrie.formatEditorActionDisplay(editorAction),
                    label = SymbolTrie.formatEditorActionLabel(editorAction),
                    action = CommitAction.EditorAction(editorAction)
                )
            }
        }
        QuickSymbolActionKind.COMMAND -> when (commandType) {
            DirectCommandType.TRIGGER_DUAL_LOOKUP -> {
                val payload = commandPayload.trim().ifEmpty { "ocul" }
                OverlaySymbolEntry(
                    key = key,
                    displayText = "⚡双检",
                    label = "双检",
                    action = CommitAction.Command(DirectCommandType.TRIGGER_DUAL_LOOKUP, payload)
                )
            }
            DirectCommandType.OPEN_ASK_AI -> OverlaySymbolEntry(
                key = key,
                displayText = "💡问AI",
                label = "问AI",
                action = CommitAction.Command(DirectCommandType.OPEN_ASK_AI)
            )
            else -> OverlaySymbolEntry(
                key = key,
                displayText = fallbackDisplayText.ifBlank { commandType.name },
                label = fallbackLabel,
                action = CommitAction.Command(commandType, commandPayload)
            )
        }
    }

    companion object {
        fun fromEntry(entry: OverlaySymbolEntry?): QuickSymbolDraftState {
            if (entry == null) return QuickSymbolDraftState()
            return when (val act = entry.action) {
                is CommitAction.PlainText -> QuickSymbolDraftState(
                    kind = QuickSymbolActionKind.PLAIN_TEXT,
                    plainText = act.text
                )
                is CommitAction.PairedText -> QuickSymbolDraftState(
                    kind = QuickSymbolActionKind.PAIRED_TEXT,
                    leftText = act.left,
                    rightText = act.right
                )
                CommitAction.UndoLastCommit -> QuickSymbolDraftState(
                    kind = QuickSymbolActionKind.UNDO_LAST
                )
                CommitAction.RepeatLastCommit -> QuickSymbolDraftState(
                    kind = QuickSymbolActionKind.REPEAT_LAST
                )
                is CommitAction.EditorAction -> QuickSymbolDraftState(
                    kind = QuickSymbolActionKind.EDITOR_ACTION,
                    editorAction = act.editorAction,
                    preservedEditorSequence = null
                )
                is CommitAction.EditorSequence -> QuickSymbolDraftState(
                    kind = QuickSymbolActionKind.EDITOR_ACTION,
                    editorAction = act.sequence.matchKnownPreset() ?: SafeEditorAction.MOD_A,
                    preservedEditorSequence = act.sequence
                )
                is CommitAction.Command -> QuickSymbolDraftState(
                    kind = QuickSymbolActionKind.COMMAND,
                    commandType = act.commandType,
                    commandPayload = act.payload.ifBlank {
                        if (act.commandType == DirectCommandType.TRIGGER_DUAL_LOOKUP) "ocul" else ""
                    },
                    fallbackDisplayText = entry.displayText,
                    fallbackLabel = entry.label
                )
                else -> QuickSymbolDraftState(
                    kind = QuickSymbolActionKind.PLAIN_TEXT,
                    plainText = entry.displayText
                )
            }
        }
    }
}

private data class QuickSymbolKeycapDisplay(
    val text: String,
    val fontSizeSp: Float,
    val isAccent: Boolean,
    val fontWeight: FontWeight
)

private fun resolveQuickSymbolKeycapDisplay(entry: OverlaySymbolEntry, lang: AppLang): QuickSymbolKeycapDisplay {
    return when (val act = entry.action) {
        CommitAction.UndoLastCommit -> QuickSymbolKeycapDisplay(
            text = AppStrings.pick(lang, "撤回", "Undo", "復原"),
            fontSizeSp = 10f,
            isAccent = true,
            fontWeight = FontWeight.SemiBold
        )
        CommitAction.RepeatLastCommit -> QuickSymbolKeycapDisplay(
            text = AppStrings.pick(lang, "重复", "Rpt", "重複"),
            fontSizeSp = 10f,
            isAccent = true,
            fontWeight = FontWeight.SemiBold
        )
        is CommitAction.PairedText -> QuickSymbolKeycapDisplay(
            text = "${act.left}${act.right}",
            fontSizeSp = 11f,
            isAccent = false,
            fontWeight = FontWeight.Bold
        )
        is CommitAction.PlainText -> when (act.text) {
            "\t" -> QuickSymbolKeycapDisplay(
                text = "Tab",
                fontSizeSp = 10f,
                isAccent = false,
                fontWeight = FontWeight.SemiBold
            )
            "\u3000" -> QuickSymbolKeycapDisplay(
                text = AppStrings.pick(lang, "全角", "FW", "全形"),
                fontSizeSp = 10f,
                isAccent = false,
                fontWeight = FontWeight.SemiBold
            )
            else -> {
                val shown = act.text.ifBlank { entry.displayText }.take(3)
                QuickSymbolKeycapDisplay(
                    text = shown,
                    fontSizeSp = when {
                        shown.length >= 3 -> 9.5f
                        shown.length == 2 -> 10.5f
                        else -> 12f
                    },
                    isAccent = false,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        is CommitAction.Command -> when (act.commandType) {
            DirectCommandType.TRIGGER_DUAL_LOOKUP -> QuickSymbolKeycapDisplay(
                text = AppStrings.pick(lang, "双检", "Dual", "雙檢"),
                fontSizeSp = 10f,
                isAccent = true,
                fontWeight = FontWeight.SemiBold
            )
            DirectCommandType.OPEN_ASK_AI -> QuickSymbolKeycapDisplay(
                text = AppStrings.pick(lang, "问AI", "AI", "問AI"),
                fontSizeSp = 10f,
                isAccent = true,
                fontWeight = FontWeight.SemiBold
            )
            else -> QuickSymbolKeycapDisplay(
                text = entry.displayText.take(3),
                fontSizeSp = 10f,
                isAccent = true,
                fontWeight = FontWeight.SemiBold
            )
        }
        is CommitAction.EditorAction -> QuickSymbolKeycapDisplay(
            text = quickSymbolEditorKeycapLabel(act.editorAction, lang),
            fontSizeSp = 9.5f,
            isAccent = true,
            fontWeight = FontWeight.SemiBold
        )
        is CommitAction.EditorSequence -> QuickSymbolKeycapDisplay(
            text = act.sequence.matchKnownPreset()?.let { quickSymbolEditorKeycapLabel(it, lang) }
                ?: AppStrings.pick(lang, "宏", "Seq", "巨集"),
            fontSizeSp = 9.5f,
            isAccent = true,
            fontWeight = FontWeight.SemiBold
        )
        else -> QuickSymbolKeycapDisplay(
            text = entry.displayText.take(3),
            fontSizeSp = 10f,
            isAccent = false,
            fontWeight = FontWeight.Bold
        )
    }
}

private fun formatQuickSymbolKeycapText(entry: OverlaySymbolEntry, lang: AppLang): String =
    resolveQuickSymbolKeycapDisplay(entry, lang).text

private fun formatQuickSymbolPreview(entry: OverlaySymbolEntry, lang: AppLang): String {
    return when (val act = entry.action) {
        is CommitAction.PairedText -> "${act.left}${act.right} (${AppStrings.pick(lang, "成对", "Paired", "成對")})"
        is CommitAction.PlainText -> when (act.text) {
            "\u3000" -> AppStrings.pick(lang, "全角空格", "Full-Width Space", "全形空白")
            "\t" -> "Tab"
            else -> act.text
        }
        CommitAction.UndoLastCommit -> AppStrings.pick(lang, "↶ 撤回上屏", "↶ Undo Commit", "↶ 復原上屏")
        CommitAction.RepeatLastCommit -> AppStrings.pick(lang, "↻ 重复上屏", "↻ Repeat Last", "↻ 重複上屏")
        is CommitAction.Command -> when (act.commandType) {
            DirectCommandType.OPEN_ASK_AI -> AppStrings.pick(lang, "💡 随手问 AI", "💡 Ask AI", "💡 隨手問 AI")
            DirectCommandType.TRIGGER_DUAL_LOOKUP -> AppStrings.pick(lang, "⚡ 双检 (${act.payload.ifBlank { "ocul" }})", "⚡ Dual-Lookup (${act.payload.ifBlank { "ocul" }})", "⚡ 雙檢 (${act.payload.ifBlank { "ocul" }})")
            else -> entry.displayText
        }
        is CommitAction.EditorAction -> SymbolTrie.formatEditorActionDisplay(act.editorAction)
        is CommitAction.EditorSequence -> SymbolTrie.formatEditorSequenceDisplay(act.sequence)
        else -> entry.displayText
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeyGestureCustomizerCard(
    repository: AppRepository,
    settings: AppSettings,
    modifier: Modifier = Modifier,
    initialModeTab: Int = 0,
    schemaId: String = ""
) {
    val context = LocalContext.current
    val appLang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    val searchController = LocalSettingsSearchController.current
    var keyboardModeTab by rememberSaveable {
        mutableIntStateOf(
            when {
                initialModeTab in 1..2 -> initialModeTab
                settings.inputScheme == InputScheme.RIME_T9_PINYIN -> 1
                else -> 0
            }
        )
    } // 0 = 26-Key QWERTY, 1 = 9-Key T9, 2 = ; Quick Symbols
    LaunchedEffect(searchController?.expandRequestToken) {
        when {
            searchController?.isExpandRequestActive(SettingsExpandSectionIds.KB_GESTURE_26) == true -> {
                keyboardModeTab = 0
            }
            searchController?.isExpandRequestActive(SettingsExpandSectionIds.KB_GESTURE_T9) == true -> {
                keyboardModeTab = 1
            }
            searchController?.isExpandRequestActive(SettingsExpandSectionIds.KB_GESTURE_QUICK_SYMBOLS) == true -> {
                keyboardModeTab = 2
            }
        }
    }
    var lastAppliedInitialTab by remember { mutableIntStateOf(initialModeTab) }
    LaunchedEffect(initialModeTab) {
        if (initialModeTab != lastAppliedInitialTab && initialModeTab in 0..2) {
            keyboardModeTab = initialModeTab
            lastAppliedInitialTab = initialModeTab
        } else if (initialModeTab in 1..2) {
            keyboardModeTab = initialModeTab
        }
    }

    var previewChineseDefaults by rememberSaveable(settings.lastQwertyIsChinese) {
        mutableStateOf(settings.lastQwertyIsChinese)
    }

    val qwertyProfile = remember(settings.customKeyGesturesJson, previewChineseDefaults) {
        KeyGestureConfigCodec.fromJsonOrDefault(settings.customKeyGesturesJson, isChinese = previewChineseDefaults)
    }
    val qwertyDefaults = remember(previewChineseDefaults) {
        KeyGestureConfigCodec.defaultProfile(isChinese = previewChineseDefaults)
    }
    val hasQwertyChanges = remember(qwertyProfile, previewChineseDefaults) {
        KeyGestureConfigCodec.isCustomized(qwertyProfile, isChinese = previewChineseDefaults)
    }
    val hasSpaceAdjacentChanges = settings.hasCustomSpaceAdjacentSymbols()
    val hasQwertyTabChanges = hasQwertyChanges || hasSpaceAdjacentChanges

    val t9Profile = remember(settings.customT9KeyGesturesJson) {
        KeyGestureConfigCodec.t9FromJsonOrDefault(settings.customT9KeyGesturesJson)
    }
    val t9Defaults = remember { KeyGestureConfigCodec.defaultT9Profile() }
    val hasT9GestureChanges = remember(t9Profile) {
        KeyGestureConfigCodec.isT9Customized(t9Profile)
    }
    val hasT9RailChanges = settings.hasCustomT9LeftRailSymbols() || settings.hasCustomNineGridLeftRailSymbols()
    val hasT9Changes = hasT9GestureChanges || hasT9RailChanges

    val rimeDataManager = remember { TypeFreeApp.instance.rimeDataManager }
    val deployState by rimeDataManager.deploymentState.collectAsState()
    val metadataVersion by rimeDataManager.metadataVersion.collectAsState()
    val resolvedSchemaId = remember(schemaId, deployState, metadataVersion) {
        schemaId.ifBlank { rimeDataManager.activeSchemaProfile.schemaId }.ifBlank { "rime_ice" }
    }
    var currentTrie by remember(resolvedSchemaId, deployState, metadataVersion) {
        mutableStateOf(rimeDataManager.activeSymbolTrie)
    }
    val quickEntries = currentTrie.entriesList()
    val guideKey = currentTrie.guideKey
    val defaultQuickEntries = remember { SymbolTrie.defaultXiaoheEntries() }
    val hasQuickSymbolChanges = remember(quickEntries, defaultQuickEntries) {
        quickEntries != defaultQuickEntries
    }
    val multiAndDigitEntries = remember(quickEntries) {
        quickEntries.filter { entry ->
            entry.key.isNotEmpty() && (entry.key.length > 1 || !entry.key.first().isLetter())
        }
    }

    var editingQwertyKey by remember { mutableStateOf<Char?>(null) }
    var editingSpaceAdjacentKey by remember { mutableStateOf<Char?>(null) }
    var showSpaceLongPressSheet by remember { mutableStateOf(false) }
    var editingT9Key by remember { mutableStateOf<Char?>(null) }
    var editingQuickKeyChar by remember { mutableStateOf<Char?>(null) }
    var editingMultiQuickEntry by remember { mutableStateOf<OverlaySymbolEntry?>(null) }
    var showAddMultiQuickDialog by remember { mutableStateOf(false) }

    fun saveQuickEntries(newEntries: List<OverlaySymbolEntry>, toastText: String) {
        val updatedTrie = SymbolTrie(
            guideKey = currentTrie.guideKey,
            doubleTapCommit = currentTrie.doubleTapCommit,
            doubleTapAsciiCommit = currentTrie.doubleTapAsciiCommit,
            showAllOnEnter = currentTrie.showAllOnEnter,
            entries = newEntries
        )
        currentTrie = updatedTrie
        scope.launch {
            withContext(Dispatchers.IO) {
                rimeDataManager.saveQuickSymbolsTrie(updatedTrie, resolvedSchemaId)
            }
            Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
        }
    }

    val activeHasCustomChanges = when (keyboardModeTab) {
        0 -> hasQwertyTabChanges
        1 -> hasT9Changes
        else -> hasQuickSymbolChanges
    }

    MochiGroupedCard(
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = tr("按键与手势定制", "Keys & Gestures", "按鍵與手勢自訂"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (hasQwertyTabChanges || hasT9Changes || hasQuickSymbolChanges) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = TypeFreeEmerald.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = tr("已自定义", "Custom", "已自訂"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = TypeFreeEmerald,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = when (keyboardModeTab) {
                        0 -> tr(
                            "点按字母、底排符号或空格键，定制单击符号与手势",
                            "Tap any letter, bottom-row symbol, or Spacebar to edit tap & gestures",
                            "點按字母、底排符號或空白鍵，自訂單擊符號與手勢"
                        )
                        1 -> tr(
                            "点按九键或空格定制手势，下方可自定义左侧符号栏顺序",
                            "Tap any T9 key or Space for gestures; reorder left symbol rail below",
                            "點按九鍵或空白鍵自訂手勢，下方可自訂左側符號欄順序"
                        )
                        else -> tr(
                            "点按字母键编辑单码与同首字母多码快符",
                            "Tap any letter key to edit single & multi-code symbols",
                            "點按字母鍵編輯單碼與同首字母多碼快符"
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (activeHasCustomChanges) {
                TextButton(
                    onClick = {
                        when (keyboardModeTab) {
                            0 -> {
                                repository.updateSettings {
                                    it.copy(
                                        customKeyGesturesJson = "",
                                        qwertySpaceLeftCnSymbol = "",
                                        qwertySpaceLeftEnSymbol = "",
                                        qwertySpaceRightCnSymbol = "",
                                        qwertySpaceRightEnSymbol = ""
                                    )
                                }
                                Toast.makeText(
                                    context,
                                    AppStrings.pick(
                                        appLang,
                                        "已恢复 26 键默认按键与手势",
                                        "Restored 26-key defaults",
                                        "已恢復 26 鍵預設按鍵與手勢"
                                    ),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            1 -> {
                                repository.updateSettings {
                                    it.copy(
                                        customT9KeyGesturesJson = "",
                                        t9LeftRailSymbols = null,
                                        nineGridLeftRailSymbols = null
                                    )
                                }
                                Toast.makeText(
                                    context,
                                    AppStrings.pick(
                                        appLang,
                                        "已恢复 9 键默认手势与左侧符号顺序",
                                        "Restored 9-key gestures & left symbols",
                                        "已恢復 9 鍵預設手勢與左側符號順序"
                                    ),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            else -> {
                                scope.launch {
                                    val resetTrie = withContext(Dispatchers.IO) {
                                        rimeDataManager.resetQuickSymbolsToDefault(resolvedSchemaId)
                                    }
                                    currentTrie = resetTrie
                                    Toast.makeText(
                                        context,
                                        AppStrings.pick(
                                            appLang,
                                            "✓ 快符映射已恢复默认 (${resetTrie.size} 项)",
                                            "✓ Restored default quick symbols (${resetTrie.size} items)",
                                            "✓ 快符映射已恢復預設 (${resetTrie.size} 項)"
                                        ),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = tr("恢复默认", "Reset", "恢復預設"),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // 3-way Segmented Switcher: 26-Key | 9-Key | ; Quick Symbols
        SpringSegmentedControl(
            options = listOf(
                if (hasQwertyTabChanges) {
                    tr("26 键 ·", "26-Key ·", "26 鍵 ·")
                } else {
                    tr("26 键", "26-Key", "26 鍵")
                },
                if (hasT9Changes) {
                    tr("9 键 ·", "9-Key ·", "9 鍵 ·")
                } else {
                    tr("9 键", "9-Key", "9 鍵")
                },
                if (hasQuickSymbolChanges) {
                    tr("; 快符 ·", "; Symbols ·", "; 快符 ·")
                } else {
                    tr("; 快符", "; Symbols", "; 快符")
                }
            ),
            selectedIndex = keyboardModeTab,
            onSelect = { keyboardModeTab = it },
            modifier = Modifier.fillMaxWidth()
        )

        if (keyboardModeTab != 2) {
            // Keycap badge display mode selector (Swipe-up / Long-press / Hidden) — sole owner
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .settingSearchAnchor(SettingAnchorId.KB_KEYCAP_BADGE_MODE, cornerRadius = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = tr("键帽顶部角标显示", "Keycap Top Badges", "鍵帽頂部角標顯示"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val badgeModes = KeycapBadgeMode.entries
                SpringSegmentedControl(
                    options = badgeModes.map { mode -> AppStrings.keycapBadgeModeLabel(mode, appLang) },
                    selectedIndex = badgeModes.indexOf(settings.keycapBadgeMode).coerceAtLeast(0),
                    onSelect = { idx ->
                        val mode = badgeModes.getOrElse(idx) { KeycapBadgeMode.SWIPE_UP }
                        repository.updateSettings { it.copy(keycapBadgeMode = mode) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    compact = true
                )
                Text(
                    text = tr(
                        "隐藏角标后纯字母居中，所有手势仍照常触发",
                        "Hide badges for clean centered letters; gestures stay active",
                        "隱藏角標後純字母置中，所有手勢仍照常觸發"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (keyboardModeTab == 0) {
                SpringSegmentedControl(
                    options = listOf(
                        tr("中文态默认标点", "Chinese Defaults", "中文態預設標點"),
                        tr("英文态半角标点", "English ASCII Defaults", "英文態半形標點")
                    ),
                    selectedIndex = if (previewChineseDefaults) 0 else 1,
                    onSelect = { idx -> previewChineseDefaults = (idx == 0) },
                    modifier = Modifier.fillMaxWidth(),
                    compact = true
                )
            }

            // Gesture Legend
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("↑ 上滑", "↑ Swipe Up", "↑ 上滑"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = tr("↓ 下滑(默认禁用)", "↓ Swipe Down (Off)", "↓ 下滑(預設停用)"),
                    style = MaterialTheme.typography.labelSmall,
                    color = TypeFreeEmerald,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = tr("◎ 长按", "◎ Long Press", "◎ 長按"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            // Crisp 1-line ; Quick Symbols Legend
            Text(
                text = tr(
                    "分号引导快速上屏 · 点击任意字母键编辑 ${guideKey}x 与同首字母多码快符 · 共 ${quickEntries.size} 项",
                    "Semicolon quick symbols · Tap any letter key to edit ${guideKey}x & multi-code · ${quickEntries.size} total",
                    "分號引導快速上屏 · 點擊任意字母鍵編輯 ${guideKey}x 與同首字母多碼快符 · 共 ${quickEntries.size} 項"
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        val baseDensity = LocalDensity.current
        val lockedMiniPreviewDensity = remember(baseDensity.density) {
            Density(density = baseDensity.density, fontScale = 1.0f)
        }
        CompositionLocalProvider(LocalDensity provides lockedMiniPreviewDensity) {
            val activePreviewAnchor = when (keyboardModeTab) {
                0 -> SettingAnchorId.KB_GESTURE_26KEY
                1 -> SettingAnchorId.KB_GESTURE_T9
                else -> SettingAnchorId.KB_QUICK_SYMBOLS
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .settingSearchAnchor(activePreviewAnchor, cornerRadius = 14.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
            ) {
                when (keyboardModeTab) {
                    0 -> {
                        // 4-Row 26-Key QWERTY Mini Preview (3 letter rows + bottom functional/symbol row)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            KeyGestureConfigCodec.QWERTY_ROWS.forEachIndexed { rowIdx, rowKeys ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            horizontal = when (rowIdx) {
                                                1 -> 10.dp
                                                2 -> 24.dp
                                                else -> 0.dp
                                            }
                                        ),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    rowKeys.forEach { ch ->
                                        val swipeUpSpec = qwertyProfile.swipeUp[ch] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
                                        val swipeDownSpec = qwertyProfile.swipeDown[ch] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
                                        val longSpec = qwertyProfile.longPress[ch] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
                                        val isKeyModified = KeyGestureConfigCodec.isKeyGestureCustomized(qwertyProfile, qwertyDefaults, ch)

                                        Surface(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(54.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { editingQwertyKey = ch },
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isKeyModified) {
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                                            } else {
                                                MaterialTheme.colorScheme.surface
                                            },
                                            border = BorderStroke(
                                                width = if (isKeyModified) 1.2.dp else 0.8.dp,
                                                color = if (isKeyModified) {
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                                } else {
                                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                                }
                                            )
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 2.dp, vertical = 3.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = localizedPreviewKeycapBadge(swipeUpSpec, appLang),
                                                    fontSize = 7.5.sp,
                                                    lineHeight = 9.sp,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Clip
                                                )
                                                Text(
                                                    text = ch.uppercaseChar().toString(),
                                                    fontSize = 13.sp,
                                                    lineHeight = 14.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                val bottomSummary = if (swipeDownSpec.type != KeyGestureActionKind.NONE) {
                                                    "↓${localizedPreviewKeycapBadge(swipeDownSpec, appLang)}"
                                                } else {
                                                    localizedPreviewKeycapBadge(longSpec, appLang)
                                                }
                                                Text(
                                                    text = bottomSummary,
                                                    fontSize = 7.5.sp,
                                                    lineHeight = 9.sp,
                                                    color = if (swipeDownSpec.type != KeyGestureActionKind.NONE) {
                                                        TypeFreeEmerald
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                    fontWeight = if (swipeDownSpec.type != KeyGestureActionKind.NONE) FontWeight.Bold else FontWeight.Normal,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Clip
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Row 4: [123]  [,]  [ 空格 ]  [.]  [回车]
                            val commaDefaultUp = KeyGestureConfigCodec.defaultBottomRowGesture(
                                ',', KeyGestureConfigCodec.BottomRowGestureSlot.SWIPE_UP,
                                isChinese = previewChineseDefaults,
                                periodHoldTempShuangpin = settings.flypyPeriodHoldTempShuangpin
                            )
                            val commaDefaultDown = KeyGestureConfigCodec.defaultBottomRowGesture(
                                ',', KeyGestureConfigCodec.BottomRowGestureSlot.SWIPE_DOWN,
                                isChinese = previewChineseDefaults,
                                periodHoldTempShuangpin = settings.flypyPeriodHoldTempShuangpin
                            )
                            val commaDefaultLong = KeyGestureConfigCodec.defaultBottomRowGesture(
                                ',', KeyGestureConfigCodec.BottomRowGestureSlot.LONG_PRESS,
                                isChinese = previewChineseDefaults,
                                periodHoldTempShuangpin = settings.flypyPeriodHoldTempShuangpin
                            )
                            val commaHasExplicitUp = qwertyProfile.swipeUp.containsKey(',')
                            val commaHasExplicitDown = qwertyProfile.swipeDown.containsKey(',')
                            val commaHasExplicitLong = qwertyProfile.longPress.containsKey(',')
                            val commaUp = qwertyProfile.swipeUp[','] ?: commaDefaultUp
                            val commaDown = qwertyProfile.swipeDown[','] ?: commaDefaultDown
                            val commaLong = qwertyProfile.longPress[','] ?: commaDefaultLong
                            val commaTapCustomized = !settings.qwertySpaceLeftCnSymbol.isNullOrBlank() ||
                                !settings.qwertySpaceLeftEnSymbol.isNullOrBlank()
                            val commaGestureCustomized = KeyGestureConfigCodec.isKeyGestureCustomized(qwertyProfile, qwertyDefaults, ',')
                            val isCommaCustomized = commaTapCustomized || commaGestureCustomized
                            val commaSymbol = settings.resolvedSpaceLeftSymbol(previewChineseDefaults)

                            val periodDefaultUp = KeyGestureConfigCodec.defaultBottomRowGesture(
                                '.', KeyGestureConfigCodec.BottomRowGestureSlot.SWIPE_UP,
                                isChinese = previewChineseDefaults,
                                periodHoldTempShuangpin = settings.flypyPeriodHoldTempShuangpin
                            )
                            val periodDefaultDown = KeyGestureConfigCodec.defaultBottomRowGesture(
                                '.', KeyGestureConfigCodec.BottomRowGestureSlot.SWIPE_DOWN,
                                isChinese = previewChineseDefaults,
                                periodHoldTempShuangpin = settings.flypyPeriodHoldTempShuangpin
                            )
                            val periodDefaultLong = KeyGestureConfigCodec.defaultBottomRowGesture(
                                '.', KeyGestureConfigCodec.BottomRowGestureSlot.LONG_PRESS,
                                isChinese = previewChineseDefaults,
                                periodHoldTempShuangpin = settings.flypyPeriodHoldTempShuangpin
                            )
                            val periodHasExplicitUp = qwertyProfile.swipeUp.containsKey('.')
                            val periodHasExplicitDown = qwertyProfile.swipeDown.containsKey('.')
                            val periodHasExplicitLong = qwertyProfile.longPress.containsKey('.')
                            val periodUp = qwertyProfile.swipeUp['.'] ?: periodDefaultUp
                            val periodDown = qwertyProfile.swipeDown['.'] ?: periodDefaultDown
                            val periodLong = qwertyProfile.longPress['.'] ?: periodDefaultLong
                            val periodTapCustomized = !settings.qwertySpaceRightCnSymbol.isNullOrBlank() ||
                                !settings.qwertySpaceRightEnSymbol.isNullOrBlank()
                            val periodGestureCustomized = KeyGestureConfigCodec.isKeyGestureCustomized(qwertyProfile, qwertyDefaults, '.')
                            val isPeriodCustomized = periodTapCustomized || periodGestureCustomized
                            val periodSymbol = settings.resolvedSpaceRightSymbol(previewChineseDefaults)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                // [123] muted reference key
                                Surface(
                                    modifier = Modifier
                                        .weight(1.3f)
                                        .height(54.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "123",
                                            fontSize = 11.sp,
                                            lineHeight = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Clip
                                        )
                                    }
                                }

                                // [,] clickable space-left key
                                Surface(
                                    modifier = Modifier
                                        .weight(1.15f)
                                        .height(54.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { editingSpaceAdjacentKey = ',' },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isCommaCustomized) {
                                        TypeFreeEmerald.copy(alpha = 0.14f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                    border = BorderStroke(
                                        width = if (isCommaCustomized) 1.3.dp else 0.8.dp,
                                        color = if (isCommaCustomized) {
                                            TypeFreeEmerald.copy(alpha = 0.82f)
                                        } else {
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                        }
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 2.dp, vertical = 3.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        val commaTopText = if (commaUp.type != KeyGestureActionKind.NONE) {
                                            "↑${localizedPreviewKeycapBadge(commaUp, appLang)}"
                                        } else {
                                            "—"
                                        }
                                        Text(
                                            text = commaTopText,
                                            fontSize = 7.5.sp,
                                            lineHeight = 9.sp,
                                            color = if (commaHasExplicitUp && commaUp.type != KeyGestureActionKind.NONE) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)
                                            },
                                            fontWeight = if (commaHasExplicitUp) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Clip
                                        )
                                        Text(
                                            text = commaSymbol,
                                            fontSize = when {
                                                commaSymbol.length <= 1 -> 15.sp
                                                commaSymbol.length == 2 -> 12.sp
                                                else -> 10.sp
                                            },
                                            lineHeight = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (commaTapCustomized) TypeFreeEmerald else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val commaBottomText = when {
                                            commaDown.type != KeyGestureActionKind.NONE -> "↓${localizedPreviewKeycapBadge(commaDown, appLang)}"
                                            commaLong.type != KeyGestureActionKind.NONE -> "◎${localizedPreviewKeycapBadge(commaLong, appLang)}"
                                            else -> "—"
                                        }
                                        Text(
                                            text = commaBottomText,
                                            fontSize = 7.5.sp,
                                            lineHeight = 9.sp,
                                            color = when {
                                                commaHasExplicitDown && commaDown.type != KeyGestureActionKind.NONE -> TypeFreeEmerald
                                                commaHasExplicitLong && commaLong.type != KeyGestureActionKind.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.52f)
                                            },
                                            fontWeight = if (commaHasExplicitDown && commaDown.type != KeyGestureActionKind.NONE) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Clip
                                        )
                                    }
                                }

                                // [ 空格 ] clickable spacebar key
                                Surface(
                                    modifier = Modifier
                                        .weight(3.6f)
                                        .height(54.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { showSpaceLongPressSheet = true },
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        width = 0.9.dp,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 6.dp, vertical = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = tr("空格", "Space", "空白鍵"),
                                            fontSize = 12.5.sp,
                                            lineHeight = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Clip
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = spaceLongPressShortBadge(settings.spaceLongPressAction, appLang),
                                            fontSize = 9.sp,
                                            lineHeight = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                // [.] clickable space-right key
                                Surface(
                                    modifier = Modifier
                                        .weight(1.15f)
                                        .height(54.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { editingSpaceAdjacentKey = '.' },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isPeriodCustomized) {
                                        TypeFreeEmerald.copy(alpha = 0.14f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                    border = BorderStroke(
                                        width = if (isPeriodCustomized) 1.3.dp else 0.8.dp,
                                        color = if (isPeriodCustomized) {
                                            TypeFreeEmerald.copy(alpha = 0.82f)
                                        } else {
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                        }
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 2.dp, vertical = 3.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        val periodTopText = if (periodUp.type != KeyGestureActionKind.NONE) {
                                            "↑${localizedPreviewKeycapBadge(periodUp, appLang)}"
                                        } else {
                                            "—"
                                        }
                                        Text(
                                            text = periodTopText,
                                            fontSize = 7.5.sp,
                                            lineHeight = 9.sp,
                                            color = if (periodHasExplicitUp && periodUp.type != KeyGestureActionKind.NONE) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)
                                            },
                                            fontWeight = if (periodHasExplicitUp) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Clip
                                        )
                                        Text(
                                            text = periodSymbol,
                                            fontSize = when {
                                                periodSymbol.length <= 1 -> 15.sp
                                                periodSymbol.length == 2 -> 12.sp
                                                else -> 10.sp
                                            },
                                            lineHeight = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (periodTapCustomized) TypeFreeEmerald else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val periodBottomText = when {
                                            periodDown.type != KeyGestureActionKind.NONE -> "↓${localizedPreviewKeycapBadge(periodDown, appLang)}"
                                            periodLong.type != KeyGestureActionKind.NONE -> "◎${localizedPreviewKeycapBadge(periodLong, appLang)}"
                                            else -> "—"
                                        }
                                        Text(
                                            text = periodBottomText,
                                            fontSize = 7.5.sp,
                                            lineHeight = 9.sp,
                                            color = when {
                                                periodHasExplicitDown && periodDown.type != KeyGestureActionKind.NONE -> TypeFreeEmerald
                                                periodHasExplicitLong && periodLong.type != KeyGestureActionKind.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.52f)
                                            },
                                            fontWeight = if (periodHasExplicitDown && periodDown.type != KeyGestureActionKind.NONE) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Clip
                                        )
                                    }
                                }

                                // [回车] muted reference key
                                Surface(
                                    modifier = Modifier
                                        .weight(1.5f)
                                        .height(54.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = tr("回车", "Enter", "換行"),
                                            fontSize = 11.sp,
                                            lineHeight = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Clip
                                        )
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        // 3x3 + Spacebar 9-Key T9 Mini Preview
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            KeyGestureConfigCodec.T9_GRID_ROWS.forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    rowItems.forEach { (digitChar, subLetters) ->
                                        val upSpec = t9Profile.swipeUp[digitChar] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
                                        val downSpec = t9Profile.swipeDown[digitChar] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
                                        val longSpec = t9Profile.longPress[digitChar] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
                                        val isModified = upSpec != t9Defaults.swipeUp[digitChar] ||
                                            downSpec != t9Defaults.swipeDown[digitChar] ||
                                            longSpec != t9Defaults.longPress[digitChar]

                                        T9PreviewKeyCell(
                                            mainLabel = subLetters,
                                            upText = "↑${localizedPreviewKeycapBadge(upSpec, appLang)}",
                                            downText = "↓${localizedPreviewKeycapBadge(downSpec, appLang)}",
                                            downActive = downSpec.type != KeyGestureActionKind.NONE,
                                            longText = "◎${localizedPreviewKeycapBadge(longSpec, appLang)}",
                                            isModified = isModified,
                                            onClick = { editingT9Key = digitChar },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(58.dp)
                                        )
                                    }
                                }
                            }

                            // Row 4: T9 Spacebar ('0')
                            val spUp = t9Profile.swipeUp['0'] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
                            val spDown = t9Profile.swipeDown['0'] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
                            val spLong = t9Profile.longPress['0'] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
                            val spModified = spUp != t9Defaults.swipeUp['0'] ||
                                spDown != t9Defaults.swipeDown['0'] ||
                                spLong != t9Defaults.longPress['0']

                            T9PreviewKeyCell(
                                mainLabel = AppStrings.pick(appLang, "␣ 空格", "␣ Space", "␣ 空白鍵"),
                                upText = "↑${localizedPreviewKeycapBadge(spUp, appLang)}",
                                downText = "↓${localizedPreviewKeycapBadge(spDown, appLang)}",
                                downActive = spDown.type != KeyGestureActionKind.NONE,
                                longText = "◎${localizedPreviewKeycapBadge(spLong, appLang)}",
                                isModified = spModified,
                                onClick = { editingT9Key = '0' },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                            )
                        }
                    }

                    else -> {
                        // 3-Row 26-Key QWERTY ; Quick Symbols Visual Keyboard
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            KeyGestureConfigCodec.QWERTY_ROWS.forEachIndexed { rowIdx, rowKeys ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            horizontal = when (rowIdx) {
                                                1 -> 10.dp
                                                2 -> 24.dp
                                                else -> 0.dp
                                            }
                                        ),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    rowKeys.forEach { ch ->
                                        val primaryEntry = quickEntries.firstOrNull {
                                            it.key.equals(ch.toString(), ignoreCase = true)
                                        }
                                        val multiEntries = quickEntries.filter {
                                            it.key.length > 1 && it.key.startsWith(ch, ignoreCase = true)
                                        }
                                        val isMapped = primaryEntry != null || multiEntries.isNotEmpty()
                                        val primaryDisplay = primaryEntry?.let {
                                            resolveQuickSymbolKeycapDisplay(it, appLang)
                                        }

                                        Surface(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(54.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { editingQuickKeyChar = ch },
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isMapped) {
                                                TypeFreeEmerald.copy(alpha = 0.08f)
                                            } else {
                                                MaterialTheme.colorScheme.surface
                                            },
                                            border = BorderStroke(
                                                width = if (isMapped) 1.dp else 0.8.dp,
                                                color = if (isMapped) {
                                                    TypeFreeEmerald.copy(alpha = 0.38f)
                                                } else {
                                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                                }
                                            )
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(horizontal = 2.dp, vertical = 3.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = "$guideKey${ch.lowercaseChar()}",
                                                    fontSize = 8.5.sp,
                                                    lineHeight = 10.sp,
                                                    fontWeight = if (isMapped) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = if (isMapped) {
                                                        TypeFreeEmerald
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                                    },
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Clip
                                                )
                                                if (primaryDisplay != null) {
                                                    Text(
                                                        text = primaryDisplay.text,
                                                        fontSize = primaryDisplay.fontSizeSp.sp,
                                                        lineHeight = (primaryDisplay.fontSizeSp + 2f).sp,
                                                        fontWeight = primaryDisplay.fontWeight,
                                                        color = if (primaryDisplay.isAccent) {
                                                            TypeFreeEmerald
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurface
                                                        },
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        overflow = TextOverflow.Clip
                                                    )
                                                } else {
                                                    Text(
                                                        text = ch.uppercaseChar().toString(),
                                                        fontSize = 12.sp,
                                                        lineHeight = 14.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                                if (multiEntries.isNotEmpty()) {
                                                    Text(
                                                        text = "+${multiEntries.size}",
                                                        fontSize = 8.sp,
                                                        lineHeight = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = TypeFreeEmerald,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        overflow = TextOverflow.Clip
                                                    )
                                                } else {
                                                    Spacer(modifier = Modifier.height(10.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (keyboardModeTab == 1) {
            T9LeftRailSymbolCustomizerSection(
                repository = repository,
                settings = settings
            )
        }

        if (keyboardModeTab == 2) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = tr(
                        "多码与数字快符 (${multiAndDigitEntries.size})",
                        "Multi-Code & Digit Symbols (${multiAndDigitEntries.size})",
                        "多碼與數字快符 (${multiAndDigitEntries.size})"
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (multiAndDigitEntries.isNotEmpty()) {
                    AlignedSelectionGrid(
                        items = multiAndDigitEntries,
                        columns = 3,
                        horizontalSpacing = 6.dp,
                        verticalSpacing = 6.dp
                    ) { entry, itemModifier ->
                        Surface(
                            onClick = { editingMultiQuickEntry = entry },
                            modifier = itemModifier.heightIn(min = 36.dp),
                            shape = ContinuousRoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.34f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                            ) {
                                Text(
                                    text = "$guideKey${entry.key}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    fontWeight = FontWeight.Bold,
                                    color = TypeFreeEmerald,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Text(
                                    text = formatQuickSymbolKeycapText(entry, appLang),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = tr(
                            "暂无多码或数字快符，可点击下方新增",
                            "No multi-code or digit symbols yet",
                            "暫無多碼或數字快符，可點擊下方新增"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedButton(
                    onClick = { showAddMultiQuickDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = ContinuousRoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tr("新增多码 / 数字快符", "Add Multi-Code / Digit Symbol", "新增多碼 / 數字快符"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }

    editingQwertyKey?.let { keyChar ->
        val currentUp = qwertyProfile.swipeUp[keyChar] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
        val currentDown = qwertyProfile.swipeDown[keyChar] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
        val currentLong = qwertyProfile.longPress[keyChar] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
        val defaultUp = qwertyDefaults.swipeUp[keyChar] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
        val defaultDown = qwertyDefaults.swipeDown[keyChar] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
        val defaultLong = qwertyDefaults.longPress[keyChar] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)

        KeyGestureBindingDialog(
            isT9 = false,
            keyChar = keyChar,
            dialogTitle = AppStrings.pick(
                appLang,
                "自定义 ${keyChar.uppercaseChar()} 键手势",
                "Key ${keyChar.uppercaseChar()} Gestures",
                "自訂 ${keyChar.uppercaseChar()} 鍵手勢"
            ),
            initialSwipeUp = currentUp,
            initialSwipeDown = currentDown,
            initialLong = currentLong,
            defaultSwipeUp = defaultUp,
            defaultSwipeDown = defaultDown,
            defaultLong = defaultLong,
            onDismiss = { editingQwertyKey = null },
            onSave = { newUp, newDown, newLong ->
                val updatedUp = qwertyProfile.swipeUp.toMutableMap().apply { put(keyChar, newUp) }
                val updatedDown = qwertyProfile.swipeDown.toMutableMap().apply { put(keyChar, newDown) }
                val updatedLong = qwertyProfile.longPress.toMutableMap().apply { put(keyChar, newLong) }
                val updatedProfile = KeyGestureProfileSpec(
                    swipeUp = updatedUp,
                    longPress = updatedLong,
                    swipeDown = updatedDown
                )
                val newJson = if (KeyGestureConfigCodec.isCustomized(updatedProfile, isChinese = previewChineseDefaults)) {
                    KeyGestureConfigCodec.toDeltaJson(updatedProfile, isChinese = previewChineseDefaults)
                } else {
                    ""
                }
                repository.updateSettings { it.copy(customKeyGesturesJson = newJson) }
                editingQwertyKey = null
                Toast.makeText(
                    context,
                    AppStrings.pick(
                        appLang,
                        "已保存 ${keyChar.uppercaseChar()} 键手势设置",
                        "Saved gestures for key ${keyChar.uppercaseChar()}",
                        "已儲存 ${keyChar.uppercaseChar()} 鍵手勢設定"
                    ),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    editingSpaceAdjacentKey?.let { keyChar ->
        val isLeftKey = keyChar == ','
        val defaultUp = KeyGestureConfigCodec.defaultBottomRowGesture(
            keyChar = keyChar,
            slot = KeyGestureConfigCodec.BottomRowGestureSlot.SWIPE_UP,
            isChinese = previewChineseDefaults,
            periodHoldTempShuangpin = settings.flypyPeriodHoldTempShuangpin
        )
        val defaultDown = KeyGestureConfigCodec.defaultBottomRowGesture(
            keyChar = keyChar,
            slot = KeyGestureConfigCodec.BottomRowGestureSlot.SWIPE_DOWN,
            isChinese = previewChineseDefaults,
            periodHoldTempShuangpin = settings.flypyPeriodHoldTempShuangpin
        )
        val defaultLong = KeyGestureConfigCodec.defaultBottomRowGesture(
            keyChar = keyChar,
            slot = KeyGestureConfigCodec.BottomRowGestureSlot.LONG_PRESS,
            isChinese = previewChineseDefaults,
            periodHoldTempShuangpin = settings.flypyPeriodHoldTempShuangpin
        )
        val currentUp = qwertyProfile.swipeUp[keyChar] ?: defaultUp
        val currentDown = qwertyProfile.swipeDown[keyChar] ?: defaultDown
        val currentLong = qwertyProfile.longPress[keyChar] ?: defaultLong
        val hasInitialGestureOverride = KeyGestureConfigCodec.isKeyGestureCustomized(qwertyProfile, qwertyDefaults, keyChar)

        SpaceAdjacentKeyEditorSheet(
            keyChar = keyChar,
            initialChineseMode = previewChineseDefaults,
            periodHoldTempShuangpin = settings.flypyPeriodHoldTempShuangpin,
            hasInitialGestureOverride = hasInitialGestureOverride,
            initialCnSymbol = (if (isLeftKey) settings.qwertySpaceLeftCnSymbol else settings.qwertySpaceRightCnSymbol).orEmpty(),
            initialEnSymbol = (if (isLeftKey) settings.qwertySpaceLeftEnSymbol else settings.qwertySpaceRightEnSymbol).orEmpty(),
            initialSwipeUp = currentUp,
            initialSwipeDown = currentDown,
            initialLong = currentLong,
            defaultSwipeUp = defaultUp,
            defaultSwipeDown = defaultDown,
            defaultLong = defaultLong,
            onDismiss = { editingSpaceAdjacentKey = null },
            onSave = { newCnSymbol, newEnSymbol, newUp, newDown, newLong, resetAllGestures ->
                fun applySlot(
                    target: MutableMap<Char, KeyGestureBindingSpec>,
                    initialSpec: KeyGestureBindingSpec,
                    defaultSpec: KeyGestureBindingSpec,
                    newSpec: KeyGestureBindingSpec
                ) {
                    when {
                        resetAllGestures -> target.remove(keyChar)
                        newSpec == initialSpec -> Unit
                        newSpec == defaultSpec -> target.remove(keyChar)
                        else -> target[keyChar] = newSpec
                    }
                }
                val updatedUp = qwertyProfile.swipeUp.toMutableMap().apply {
                    applySlot(this, currentUp, defaultUp, newUp)
                }
                val updatedDown = qwertyProfile.swipeDown.toMutableMap().apply {
                    applySlot(this, currentDown, defaultDown, newDown)
                }
                val updatedLong = qwertyProfile.longPress.toMutableMap().apply {
                    applySlot(this, currentLong, defaultLong, newLong)
                }
                val updatedProfile = KeyGestureProfileSpec(
                    swipeUp = updatedUp,
                    longPress = updatedLong,
                    swipeDown = updatedDown
                )
                val newJson = if (KeyGestureConfigCodec.isCustomized(updatedProfile, isChinese = previewChineseDefaults)) {
                    KeyGestureConfigCodec.toDeltaJson(updatedProfile, isChinese = previewChineseDefaults)
                } else {
                    ""
                }
                repository.updateSettings { curr ->
                    if (isLeftKey) {
                        curr.copy(
                            customKeyGesturesJson = newJson,
                            qwertySpaceLeftCnSymbol = newCnSymbol,
                            qwertySpaceLeftEnSymbol = newEnSymbol
                        )
                    } else {
                        curr.copy(
                            customKeyGesturesJson = newJson,
                            qwertySpaceRightCnSymbol = newCnSymbol,
                            qwertySpaceRightEnSymbol = newEnSymbol
                        )
                    }
                }
                editingSpaceAdjacentKey = null
                val keyName = if (isLeftKey) {
                    AppStrings.pick(appLang, "空格左侧「,」键", "Space-left (,) key", "空白鍵左側「,」鍵")
                } else {
                    AppStrings.pick(appLang, "空格右侧「.」键", "Space-right (.) key", "空白鍵右側「.」鍵")
                }
                Toast.makeText(
                    context,
                    AppStrings.pick(
                        appLang,
                        "已保存${keyName}设置",
                        "Saved $keyName",
                        "已儲存${keyName}設定"
                    ),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    if (showSpaceLongPressSheet) {
        SpaceLongPressActionSheet(
            currentAction = settings.spaceLongPressAction,
            onSelect = { picked ->
                repository.updateSettings { it.copy(spaceLongPressAction = picked) }
                showSpaceLongPressSheet = false
                Toast.makeText(
                    context,
                    AppStrings.pick(
                        appLang,
                        "已切换长按空格：${KeyboardStudioV391Helper.spaceLongPressOptionLabel(picked, appLang)}",
                        "Spacebar long-press: ${KeyboardStudioV391Helper.spaceLongPressOptionLabel(picked, appLang)}",
                        "已切換長按空白鍵：${KeyboardStudioV391Helper.spaceLongPressOptionLabel(picked, appLang)}"
                    ),
                    Toast.LENGTH_SHORT
                ).show()
            },
            onDismiss = { showSpaceLongPressSheet = false }
        )
    }

    editingT9Key?.let { digitChar ->
        val currentUp = t9Profile.swipeUp[digitChar] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
        val currentDown = t9Profile.swipeDown[digitChar] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
        val currentLong = t9Profile.longPress[digitChar] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
        val defaultUp = t9Defaults.swipeUp[digitChar] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
        val defaultDown = t9Defaults.swipeDown[digitChar] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
        val defaultLong = t9Defaults.longPress[digitChar] ?: KeyGestureBindingSpec(KeyGestureActionKind.NONE)
        val keyTitle = t9KeyDisplayTitle(digitChar, appLang)

        KeyGestureBindingDialog(
            isT9 = true,
            keyChar = digitChar,
            dialogTitle = AppStrings.pick(
                appLang,
                "自定义九键「$keyTitle」",
                "T9 $keyTitle Gestures",
                "自訂九鍵「$keyTitle」"
            ),
            initialSwipeUp = currentUp,
            initialSwipeDown = currentDown,
            initialLong = currentLong,
            defaultSwipeUp = defaultUp,
            defaultSwipeDown = defaultDown,
            defaultLong = defaultLong,
            onDismiss = { editingT9Key = null },
            onSave = { newUp, newDown, newLong ->
                val updatedUp = t9Profile.swipeUp.toMutableMap().apply { put(digitChar, newUp) }
                val updatedDown = t9Profile.swipeDown.toMutableMap().apply { put(digitChar, newDown) }
                val updatedLong = t9Profile.longPress.toMutableMap().apply { put(digitChar, newLong) }
                val updatedProfile = T9KeyGestureProfileSpec(
                    swipeUp = updatedUp,
                    swipeDown = updatedDown,
                    longPress = updatedLong
                )
                val newJson = if (KeyGestureConfigCodec.isT9Customized(updatedProfile)) {
                    KeyGestureConfigCodec.t9ToDeltaJson(updatedProfile)
                } else {
                    ""
                }
                repository.updateSettings { it.copy(customT9KeyGesturesJson = newJson) }
                editingT9Key = null
                Toast.makeText(
                    context,
                    AppStrings.pick(
                        appLang,
                        "已保存九键「$keyTitle」手势设置",
                        "Saved T9 gestures for $keyTitle",
                        "已儲存九鍵「$keyTitle」手勢設定"
                    ),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    editingQuickKeyChar?.let { keyChar ->
        val primaryEntry = quickEntries.firstOrNull {
            it.key.equals(keyChar.toString(), ignoreCase = true)
        }
        val multiEntries = quickEntries.filter {
            it.key.length > 1 && it.key.startsWith(keyChar, ignoreCase = true)
        }
        QuickSymbolKeyEditorSheet(
            keyChar = keyChar,
            guideKey = guideKey,
            primaryEntry = primaryEntry,
            multiEntries = multiEntries,
            onSaveEntry = { newItem ->
                val cleanKey = newItem.key.trim()
                if (cleanKey.isEmpty()) return@QuickSymbolKeyEditorSheet
                val normalized = if (cleanKey == newItem.key) newItem else newItem.copy(key = cleanKey)
                val updated = quickEntries.toMutableList()
                val idx = updated.indexOfFirst { it.key.equals(cleanKey, ignoreCase = true) }
                if (idx >= 0) {
                    updated[idx] = normalized
                } else {
                    updated.add(normalized)
                }
                saveQuickEntries(
                    updated,
                    AppStrings.pick(
                        appLang,
                        "✓ 已保存快符 $guideKey$cleanKey",
                        "✓ Saved quick symbol $guideKey$cleanKey",
                        "✓ 已儲存快符 $guideKey$cleanKey"
                    )
                )
            },
            onEditMultiEntry = { item ->
                editingMultiQuickEntry = item
            },
            onDeleteEntry = { targetKey ->
                val remaining = quickEntries.filterNot { it.key.equals(targetKey, ignoreCase = true) }
                saveQuickEntries(
                    remaining,
                    AppStrings.pick(
                        appLang,
                        "已移除快符 $guideKey$targetKey",
                        "Removed quick symbol $guideKey$targetKey",
                        "已移除快符 $guideKey$targetKey"
                    )
                )
            },
            onDismiss = { editingQuickKeyChar = null }
        )
    }

    if (showAddMultiQuickDialog || editingMultiQuickEntry != null) {
        val editingEntry = editingMultiQuickEntry
        QuickSymbolEntryDialog(
            guideKey = guideKey,
            existingEntry = editingEntry,
            onDismiss = {
                showAddMultiQuickDialog = false
                editingMultiQuickEntry = null
            },
            onSave = { newItem ->
                val cleanKey = newItem.key.trim()
                if (cleanKey.isEmpty()) return@QuickSymbolEntryDialog
                val normalized = if (cleanKey == newItem.key) newItem else newItem.copy(key = cleanKey)
                val updated = quickEntries.toMutableList()
                if (editingEntry != null && !editingEntry.key.equals(cleanKey, ignoreCase = true)) {
                    updated.removeAll { it.key.equals(editingEntry.key, ignoreCase = true) }
                }
                val idx = updated.indexOfFirst { it.key.equals(cleanKey, ignoreCase = true) }
                if (idx >= 0) {
                    updated[idx] = normalized
                } else {
                    updated.add(normalized)
                }
                showAddMultiQuickDialog = false
                editingMultiQuickEntry = null
                saveQuickEntries(
                    updated,
                    AppStrings.pick(
                        appLang,
                        "✓ 已保存快符 $guideKey$cleanKey",
                        "✓ Saved quick symbol $guideKey$cleanKey",
                        "✓ 已儲存快符 $guideKey$cleanKey"
                    )
                )
            },
            onDelete = editingEntry?.let { entryToRemove ->
                {
                    val remaining = quickEntries.filterNot { it.key.equals(entryToRemove.key, ignoreCase = true) }
                    editingMultiQuickEntry = null
                    saveQuickEntries(
                        remaining,
                        AppStrings.pick(
                            appLang,
                            "已移除快符 $guideKey${entryToRemove.key}",
                            "Removed quick symbol $guideKey${entryToRemove.key}",
                            "已移除快符 $guideKey${entryToRemove.key}"
                        )
                    )
                }
            }
        )
    }
}

@Composable
private fun QuickSymbolActionEditorSection(
    triggerPreview: String,
    draft: QuickSymbolDraftState,
    onDraftChange: (QuickSymbolDraftState) -> Unit,
    appLang: AppLang
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = tr("动作类型", "Action Type", "動作類型"),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        AlignedSelectionGrid(
            items = QuickSymbolActionKind.entries,
            columns = 2,
            horizontalSpacing = 6.dp,
            verticalSpacing = 6.dp
        ) { kind, itemModifier ->
            AlignedOptionTile(
                label = kind.titleFor(appLang),
                selected = draft.kind == kind,
                onClick = { onDraftChange(draft.copy(kind = kind)) },
                modifier = itemModifier,
                minHeight = 36.dp
            )
        }

        when (draft.kind) {
            QuickSymbolActionKind.PLAIN_TEXT -> {
                val specialCharNote = when (draft.plainText) {
                    "\t" -> tr("当前已填入：制表符 (Tab)", "Current value: Tab character", "目前已填入：定位字元 (Tab)")
                    "\u3000" -> tr("当前已填入：全角空格 (\\u3000)", "Current value: Full-width space (\\u3000)", "目前已填入：全形空白 (\\u3000)")
                    else -> null
                }
                OutlinedTextField(
                    value = draft.plainText,
                    onValueChange = { onDraftChange(draft.copy(plainText = it)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = ContinuousRoundedCornerShape(12.dp),
                    label = { Text(tr("输出符号或文本", "Output Symbol / Text", "輸出符號或文字")) },
                    placeholder = { Text(tr("如 ：“、→、①", "e.g. →, ……, ①", "如 ：“、→、①")) },
                    supportingText = specialCharNote?.let { note ->
                        {
                            Text(
                                text = note,
                                style = MaterialTheme.typography.labelSmall,
                                color = TypeFreeEmerald
                            )
                        }
                    }
                )
                val plainPresets = listOf(
                    "Tab" to "\t",
                    tr("全角空格", "Full-Width Space", "全形空白") to "\u3000",
                    "……" to "……",
                    "——" to "——",
                    "→" to "→",
                    "：“" to "：“"
                )
                AlignedSelectionGrid(
                    items = plainPresets,
                    columns = 3,
                    horizontalSpacing = 6.dp,
                    verticalSpacing = 6.dp
                ) { (presetLabel, presetVal), itemModifier ->
                    AlignedOptionTile(
                        label = presetLabel,
                        selected = draft.plainText == presetVal,
                        onClick = { onDraftChange(draft.copy(plainText = presetVal)) },
                        modifier = itemModifier,
                        minHeight = 34.dp
                    )
                }
            }

            QuickSymbolActionKind.PAIRED_TEXT -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = draft.leftText,
                        onValueChange = { onDraftChange(draft.copy(leftText = it)) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = ContinuousRoundedCornerShape(12.dp),
                        label = { Text(tr("左符号", "Left", "左符號")) },
                        placeholder = { Text(tr("如 「", "e.g. 「", "如 「")) }
                    )
                    OutlinedTextField(
                        value = draft.rightText,
                        onValueChange = { onDraftChange(draft.copy(rightText = it)) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = ContinuousRoundedCornerShape(12.dp),
                        label = { Text(tr("右符号", "Right", "右符號")) },
                        placeholder = { Text(tr("如 」", "e.g. 」", "如 」")) }
                    )
                }
                Text(
                    text = tr(
                        "上屏后光标自动移至符号中间",
                        "Cursor moves automatically between the paired symbols",
                        "上屏後游標自動移至符號中間"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AlignedSelectionGrid(
                    items = QUICK_SYMBOL_PAIRED_PRESETS,
                    columns = 3,
                    horizontalSpacing = 6.dp,
                    verticalSpacing = 6.dp
                ) { (left, right), itemModifier ->
                    AlignedOptionTile(
                        label = "$left$right",
                        selected = draft.leftText == left && draft.rightText == right,
                        onClick = { onDraftChange(draft.copy(leftText = left, rightText = right)) },
                        modifier = itemModifier,
                        minHeight = 34.dp
                    )
                }
            }

            QuickSymbolActionKind.UNDO_LAST -> {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = ContinuousRoundedCornerShape(12.dp),
                    color = TypeFreeEmerald.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, TypeFreeEmerald.copy(alpha = 0.28f))
                ) {
                    Text(
                        text = tr(
                            "触发 $triggerPreview 后立即撤回最近一次上屏内容，无需填写文本",
                            "Triggering $triggerPreview immediately undoes the most recently committed text. No text needed.",
                            "觸發 $triggerPreview 後立即復原最近一次上屏內容，無需填寫文字"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }

            QuickSymbolActionKind.REPEAT_LAST -> {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = ContinuousRoundedCornerShape(12.dp),
                    color = TypeFreeEmerald.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, TypeFreeEmerald.copy(alpha = 0.28f))
                ) {
                    Text(
                        text = tr(
                            "触发 $triggerPreview 后重复输入最近一次已上屏内容，无需填写文本",
                            "Triggering $triggerPreview repeats the most recently committed text. No text needed.",
                            "觸發 $triggerPreview 後重複輸入最近一次已上屏內容，無需填寫文字"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }

            QuickSymbolActionKind.EDITOR_ACTION -> {
                val preservedSeq = draft.preservedEditorSequence
                val isCustomAction = preservedSeq == null && draft.editorAction !in QUICK_SYMBOL_EDITOR_ACTION_PRESETS
                if (preservedSeq != null || isCustomAction) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = ContinuousRoundedCornerShape(10.dp),
                        color = TypeFreeEmerald.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, TypeFreeEmerald.copy(alpha = 0.32f))
                    ) {
                        val badgeText = if (preservedSeq != null) {
                            val seqDisplay = SymbolTrie.formatEditorSequenceDisplay(preservedSeq)
                            val seqLabel = preservedSeq.formatCompactLabel()
                            tr(
                                "当前动作序列：$seqDisplay（$seqLabel），直接保存将保留原配置",
                                "Current sequence: $seqDisplay ($seqLabel). Save to keep it, or pick a preset below.",
                                "目前動作序列：$seqDisplay（$seqLabel），直接儲存將保留原設定"
                            )
                        } else {
                            val actDisplay = SymbolTrie.formatEditorActionDisplay(draft.editorAction)
                            val actLabel = SymbolTrie.formatEditorActionLabel(draft.editorAction)
                            tr(
                                "当前动作：$actDisplay（$actLabel），直接保存将保留原配置",
                                "Current action: $actDisplay ($actLabel). Save to keep it, or pick a preset below.",
                                "目前動作：$actDisplay（$actLabel），直接儲存將保留原設定"
                            )
                        }
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TypeFreeEmerald,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
                AlignedSelectionGrid(
                    items = QUICK_SYMBOL_EDITOR_ACTION_PRESETS,
                    columns = 3,
                    horizontalSpacing = 6.dp,
                    verticalSpacing = 6.dp
                ) { action, itemModifier ->
                    AlignedOptionTile(
                        label = quickSymbolEditorPresetLabel(action, appLang),
                        selected = draft.preservedEditorSequence == null && draft.editorAction == action,
                        onClick = {
                            onDraftChange(
                                draft.copy(
                                    editorAction = action,
                                    preservedEditorSequence = null
                                )
                            )
                        },
                        modifier = itemModifier,
                        minHeight = 36.dp
                    )
                }
            }

            QuickSymbolActionKind.COMMAND -> {
                val isCustomCommand = draft.commandType != DirectCommandType.TRIGGER_DUAL_LOOKUP &&
                    draft.commandType != DirectCommandType.OPEN_ASK_AI
                if (isCustomCommand) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = ContinuousRoundedCornerShape(10.dp),
                        color = TypeFreeEmerald.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, TypeFreeEmerald.copy(alpha = 0.32f))
                    ) {
                        val cmdName = draft.fallbackDisplayText.ifBlank { draft.commandType.name }
                        Text(
                            text = tr(
                                "当前内置指令：$cmdName，直接保存将保留原配置",
                                "Current command: $cmdName. Save to keep it, or pick an option below.",
                                "目前內建指令：$cmdName，直接儲存將保留原設定"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TypeFreeEmerald,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
                val dualTarget = draft.commandPayload.trim().ifEmpty { "ocul" }
                val commandOptions = listOf(
                    DirectCommandType.TRIGGER_DUAL_LOOKUP to tr(
                        "触发双检 ($dualTarget)",
                        "Dual-Lookup ($dualTarget)",
                        "觸發雙檢 ($dualTarget)"
                    ),
                    DirectCommandType.OPEN_ASK_AI to tr(
                        "唤起随手问 AI",
                        "Open Ask AI",
                        "喚起隨手問 AI"
                    )
                )
                AlignedSelectionGrid(
                    items = commandOptions,
                    columns = 2,
                    horizontalSpacing = 6.dp,
                    verticalSpacing = 6.dp
                ) { (cmdType, cmdLabel), itemModifier ->
                    AlignedOptionTile(
                        label = cmdLabel,
                        selected = draft.commandType == cmdType,
                        onClick = {
                            onDraftChange(
                                draft.copy(
                                    commandType = cmdType,
                                    commandPayload = if (cmdType == DirectCommandType.TRIGGER_DUAL_LOOKUP) {
                                        draft.commandPayload.ifBlank { "ocul" }
                                    } else {
                                        draft.commandPayload
                                    }
                                )
                            )
                        },
                        modifier = itemModifier,
                        minHeight = 38.dp
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickSymbolKeyEditorSheet(
    keyChar: Char,
    guideKey: Char,
    primaryEntry: OverlaySymbolEntry?,
    multiEntries: List<OverlaySymbolEntry>,
    onSaveEntry: (OverlaySymbolEntry) -> Unit,
    onEditMultiEntry: (OverlaySymbolEntry) -> Unit,
    onDeleteEntry: (key: String) -> Unit,
    onDismiss: () -> Unit
) {
    val appLang = LocalAppLanguage.current
    val lowerKey = keyChar.lowercaseChar()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var primaryDraft by remember(keyChar, primaryEntry) {
        mutableStateOf(QuickSymbolDraftState.fromEntry(primaryEntry))
    }
    var multiSuffix by remember(keyChar) { mutableStateOf("") }
    var multiValue by remember(keyChar) { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tr(
                        "$guideKey$lowerKey 快符设置",
                        "$guideKey$lowerKey Quick Symbol",
                        "$guideKey$lowerKey 快符設定"
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = tr("关闭", "Close", "關閉"),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Primary single-key ;x editor
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = tr(
                            "单键快符 $guideKey$lowerKey",
                            "Single-Key $guideKey$lowerKey",
                            "單鍵快符 $guideKey$lowerKey"
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (primaryEntry != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = TypeFreeEmerald.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = formatQuickSymbolPreview(primaryEntry, appLang),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = TypeFreeEmerald,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                QuickSymbolActionEditorSection(
                    triggerPreview = "$guideKey$lowerKey",
                    draft = primaryDraft,
                    onDraftChange = { primaryDraft = it },
                    appLang = appLang
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (primaryDraft.isValid) {
                                onSaveEntry(primaryDraft.toEntry(lowerKey.toString()))
                            }
                        },
                        enabled = primaryDraft.isValid,
                        modifier = Modifier.weight(1f),
                        shape = ContinuousRoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TypeFreeEmerald,
                            contentColor = Color.White
                        )
                    ) {
                        Text(tr("保存", "Save", "儲存"), fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            onDeleteEntry(lowerKey.toString())
                            primaryDraft = QuickSymbolDraftState()
                        },
                        enabled = primaryEntry != null,
                        shape = ContinuousRoundedCornerShape(12.dp)
                    ) {
                        Text(tr("清空", "Clear", "清空"))
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

            // Multi-code entries starting with ;x
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = tr(
                        "以 $guideKey$lowerKey 开头的多码快符 (${multiEntries.size})",
                        "Multi-Code Entries Starting with $guideKey$lowerKey (${multiEntries.size})",
                        "以 $guideKey$lowerKey 開頭的多碼快符 (${multiEntries.size})"
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (multiEntries.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        multiEntries.forEach { item ->
                            Surface(
                                onClick = { onEditMultiEntry(item) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = ContinuousRoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = TypeFreeEmerald.copy(alpha = 0.14f)
                                        ) {
                                            Text(
                                                text = "$guideKey${item.key}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                fontWeight = FontWeight.Bold,
                                                color = TypeFreeEmerald,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                        Text(
                                            text = formatQuickSymbolPreview(item, appLang),
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteEntry(item.key) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = tr("删除快符", "Delete symbol", "刪除快符"),
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = tr(
                            "暂无以 $guideKey$lowerKey 开头的多码快符，下方可直接添加",
                            "No multi-code entries starting with $guideKey$lowerKey yet",
                            "暫無以 $guideKey$lowerKey 開頭的多碼快符，下方可直接新增"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Inline add row: suffix + output symbol + Add
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = multiSuffix,
                        onValueChange = { raw ->
                            multiSuffix = raw.filter { it.isLetterOrDigit() }.take(3)
                        },
                        modifier = Modifier.weight(0.95f),
                        singleLine = true,
                        shape = ContinuousRoundedCornerShape(10.dp),
                        prefix = {
                            Text(
                                text = "$guideKey$lowerKey",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                fontWeight = FontWeight.Bold,
                                color = TypeFreeEmerald
                            )
                        },
                        label = { Text(tr("补全后缀", "Suffix", "補全後綴")) }
                    )
                    OutlinedTextField(
                        value = multiValue,
                        onValueChange = { multiValue = it },
                        modifier = Modifier.weight(1.25f),
                        singleLine = true,
                        shape = ContinuousRoundedCornerShape(10.dp),
                        label = { Text(tr("输出符号", "Symbol", "輸出符號")) }
                    )
                    Button(
                        onClick = {
                            val cleanSuffix = multiSuffix.trim()
                            if (cleanSuffix.isNotEmpty() && multiValue.isNotEmpty()) {
                                onSaveEntry(
                                    QuickSymbolDraftState(
                                        kind = QuickSymbolActionKind.PLAIN_TEXT,
                                        plainText = multiValue
                                    ).toEntry("$lowerKey$cleanSuffix")
                                )
                                multiSuffix = ""
                                multiValue = ""
                            }
                        },
                        enabled = multiSuffix.isNotBlank() && multiValue.isNotEmpty(),
                        shape = ContinuousRoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TypeFreeEmerald,
                            contentColor = Color.White
                        )
                    ) {
                        Text(tr("添加", "Add", "新增"), fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun QuickSymbolEntryDialog(
    guideKey: Char,
    existingEntry: OverlaySymbolEntry?,
    onDismiss: () -> Unit,
    onSave: (OverlaySymbolEntry) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val appLang = LocalAppLanguage.current
    var keyInput by remember(existingEntry) { mutableStateOf(existingEntry?.key.orEmpty()) }
    var draft by remember(existingEntry) { mutableStateOf(QuickSymbolDraftState.fromEntry(existingEntry)) }
    val triggerPreview = if (keyInput.isNotBlank()) "$guideKey${keyInput.trim()}" else "${guideKey}x"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (existingEntry != null) {
                        tr(
                            "编辑快符 $guideKey${existingEntry.key}",
                            "Edit $guideKey${existingEntry.key}",
                            "編輯快符 $guideKey${existingEntry.key}"
                        )
                    } else {
                        tr("新增多码 / 数字快符", "Add Multi-Code / Digit Symbol", "新增多碼 / 數字快符")
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = tr("删除", "Delete", "刪除"),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = keyInput,
                    onValueChange = { raw ->
                        keyInput = raw.filter { it.isLetterOrDigit() }.take(4)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = ContinuousRoundedCornerShape(10.dp),
                    prefix = {
                        Text(
                            text = guideKey.toString(),
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            fontWeight = FontWeight.Bold,
                            color = TypeFreeEmerald
                        )
                    },
                    label = { Text(tr("键码（1~4 位字母/数字）", "Key (1–4 chars)", "鍵碼（1~4 位字母/數字）")) },
                    placeholder = { Text(tr("如 mq 或 1", "e.g. mq or 1", "如 mq 或 1")) }
                )

                QuickSymbolActionEditorSection(
                    triggerPreview = triggerPreview,
                    draft = draft,
                    onDraftChange = { draft = it },
                    appLang = appLang
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanKey = keyInput.trim()
                    if (cleanKey.isNotEmpty() && draft.isValid) {
                        onSave(draft.toEntry(cleanKey))
                    }
                },
                enabled = keyInput.isNotBlank() && draft.isValid,
                colors = ButtonDefaults.buttonColors(
                    containerColor = TypeFreeEmerald,
                    contentColor = Color.White
                )
            ) {
                Text(tr("保存", "Save", "儲存"), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("取消", "Cancel", "取消"))
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun T9LeftRailSymbolCustomizerSection(
    repository: AppRepository,
    settings: AppSettings
) {
    val context = LocalContext.current
    val appLang = LocalAppLanguage.current
    var railTabIdx by rememberSaveable { mutableIntStateOf(0) } // 0 = 九键主盘左侧, 1 = 九宫数字盘左侧
    var selectedSlotIdx by rememberSaveable(railTabIdx) { mutableStateOf<Int?>(null) }
    var lastSelectedIdx by remember { mutableIntStateOf(0) }
    var customInput by rememberSaveable(railTabIdx) { mutableStateOf("") }
    var showPresetPalette by rememberSaveable { mutableStateOf(false) }

    val isNineGridRail = railTabIdx == 1
    val defaultList = if (isNineGridRail) {
        T9LeftRailSymbols.DEFAULT_NINE_GRID_SYMBOLS
    } else {
        T9LeftRailSymbols.DEFAULT_T9_SYMBOLS
    }
    val activeSymbols = remember(isNineGridRail, settings.t9LeftRailSymbols, settings.nineGridLeftRailSymbols) {
        if (isNineGridRail) settings.resolvedNineGridLeftRailSymbols() else settings.resolvedT9LeftRailSymbols()
    }
    val isCurrentRailCustom = if (isNineGridRail) {
        settings.hasCustomNineGridLeftRailSymbols()
    } else {
        settings.hasCustomT9LeftRailSymbols()
    }

    val validSelectedIdx = selectedSlotIdx?.takeIf { it in activeSymbols.indices }
    if (validSelectedIdx != null) {
        lastSelectedIdx = validSelectedIdx
    }

    fun commitRailSymbols(newList: List<String>) {
        val sanitized = T9LeftRailSymbols.sanitizeList(newList, defaultList)
        val stored = if (sanitized == defaultList) null else sanitized
        repository.updateSettings { cur ->
            if (isNineGridRail) cur.copy(nineGridLeftRailSymbols = stored)
            else cur.copy(t9LeftRailSymbols = stored)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = tr("左侧纵向符号栏排序", "Left Symbol Rail Order", "左側縱向符號欄排序"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = CircleShape,
                    color = TypeFreeEmerald.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = "${activeSymbols.size}/${T9LeftRailSymbols.MAX_SYMBOLS}",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = TypeFreeEmerald,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            if (isCurrentRailCustom) {
                TextButton(
                    onClick = {
                        selectedSlotIdx = null
                        repository.updateSettings { cur ->
                            if (isNineGridRail) cur.copy(nineGridLeftRailSymbols = null)
                            else cur.copy(t9LeftRailSymbols = null)
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = tr("重置符号栏", "Reset Rail", "重置符號欄"),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        SpringSegmentedControl(
            options = listOf(
                if (settings.hasCustomT9LeftRailSymbols()) {
                    tr("九键主盘左侧 ·", "9-Key Main Rail ·", "九鍵主盤左側 ·")
                } else {
                    tr("九键主盘左侧", "9-Key Main Rail", "九鍵主盤左側")
                },
                if (settings.hasCustomNineGridLeftRailSymbols()) {
                    tr("九宫数字左侧 ·", "9-Grid Number Rail ·", "九宮數字左側 ·")
                } else {
                    tr("九宫数字左侧", "9-Grid Number Rail", "九宮數字左側")
                }
            ),
            selectedIndex = railTabIdx,
            onSelect = {
                railTabIdx = it
                selectedSlotIdx = null
            },
            compact = true,
            modifier = Modifier.fillMaxWidth()
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = ContinuousRoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    activeSymbols.forEachIndexed { idx, sym ->
                        val isSelected = validSelectedIdx == idx
                        Surface(
                            onClick = {
                                selectedSlotIdx = if (isSelected) null else idx
                            },
                            modifier = Modifier.height(34.dp),
                            shape = ContinuousRoundedCornerShape(9.dp),
                            color = if (isSelected) {
                                TypeFreeEmerald.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                width = if (isSelected) 1.4.dp else 0.9.dp,
                                color = if (isSelected) {
                                    TypeFreeEmerald
                                } else {
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (isSelected) {
                                        TypeFreeEmerald
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                    }
                                )
                                Text(
                                    text = sym,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (isSelected) {
                                        TypeFreeEmerald
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                SmoothDisclosure(expanded = validSelectedIdx != null) {
                    val safeIdx = lastSelectedIdx.coerceIn(0, (activeSymbols.size - 1).coerceAtLeast(0))
                    val safeSym = activeSymbols.getOrNull(safeIdx).orEmpty()
                    val canMoveUp = validSelectedIdx != null && safeIdx > 0
                    val canMoveDown = validSelectedIdx != null && safeIdx < activeSymbols.lastIndex
                    val canRemove = validSelectedIdx != null && activeSymbols.size > 1

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = ContinuousRoundedCornerShape(10.dp),
                        color = TypeFreeEmerald.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, TypeFreeEmerald.copy(alpha = 0.28f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "#${safeIdx + 1} $safeSym",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = TypeFreeEmerald,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RailActionPill(
                                    label = tr("⇈ 置顶", "⇈ Top", "⇈ 置頂"),
                                    enabled = canMoveUp,
                                    onClick = {
                                        if (safeIdx > 0) {
                                            val updated = activeSymbols.toMutableList()
                                            val item = updated.removeAt(safeIdx)
                                            updated.add(0, item)
                                            selectedSlotIdx = 0
                                            commitRailSymbols(updated)
                                        }
                                    }
                                )
                                RailActionPill(
                                    label = tr("↑ 前移", "↑ Up", "↑ 前移"),
                                    enabled = canMoveUp,
                                    onClick = {
                                        if (safeIdx > 0) {
                                            val updated = activeSymbols.toMutableList()
                                            val tmp = updated[safeIdx - 1]
                                            updated[safeIdx - 1] = updated[safeIdx]
                                            updated[safeIdx] = tmp
                                            selectedSlotIdx = safeIdx - 1
                                            commitRailSymbols(updated)
                                        }
                                    }
                                )
                                RailActionPill(
                                    label = tr("↓ 后移", "↓ Down", "↓ 後移"),
                                    enabled = canMoveDown,
                                    onClick = {
                                        if (safeIdx < activeSymbols.lastIndex) {
                                            val updated = activeSymbols.toMutableList()
                                            val tmp = updated[safeIdx + 1]
                                            updated[safeIdx + 1] = updated[safeIdx]
                                            updated[safeIdx] = tmp
                                            selectedSlotIdx = safeIdx + 1
                                            commitRailSymbols(updated)
                                        }
                                    }
                                )
                                RailActionPill(
                                    label = tr("✕ 删除", "✕ Remove", "✕ 刪除"),
                                    enabled = canRemove,
                                    isDanger = true,
                                    onClick = {
                                        if (activeSymbols.size > 1) {
                                            val updated = activeSymbols.toMutableList()
                                            updated.removeAt(safeIdx)
                                            selectedSlotIdx = null
                                            commitRailSymbols(updated)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = tr(
                            "序号 #1~#4 首屏直出，其余上下滑动可见；“” （） 【】 等成对符号自动光标居中",
                            "#1–#4 visible immediately, scroll for more; paired brackets auto-center cursor",
                            "序號 #1~#4 首屏直出，其餘上下滑動可見；“” （） 【】 等成對符號自動游標置中"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.88f),
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    Surface(
                        onClick = { showPresetPalette = !showPresetPalette },
                        shape = ContinuousRoundedCornerShape(8.dp),
                        color = if (showPresetPalette) {
                            TypeFreeEmerald.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            0.9.dp,
                            if (showPresetPalette) TypeFreeEmerald else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        )
                    ) {
                        Text(
                            text = if (showPresetPalette) {
                                tr("收起增补 ▴", "Done ▴", "收起增補 ▴")
                            } else {
                                tr("+ 添加符号", "+ Add Symbol", "+ 新增符號")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (showPresetPalette) TypeFreeEmerald else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }

                SmoothDisclosure(expanded = showPresetPalette) {
                    val palette = if (isNineGridRail) {
                        T9LeftRailSymbols.NINE_GRID_PRESET_PALETTE
                    } else {
                        T9LeftRailSymbols.T9_PRESET_PALETTE
                    }
                    val activeSet = remember(activeSymbols) { activeSymbols.toSet() }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            var inputFocused by remember { mutableStateOf(false) }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(ContinuousRoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surface)
                                    .border(
                                        width = if (inputFocused) 1.3.dp else 0.9.dp,
                                        color = if (inputFocused) TypeFreeEmerald else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                        shape = ContinuousRoundedCornerShape(10.dp)
                                    )
                                    .onFocusChanged { inputFocused = it.isFocused }
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (customInput.isEmpty()) {
                                    Text(
                                        text = tr("输入自定义符号（如 【】、->、¥）", "Custom symbol (e.g. [], ->, ¥)", "輸入自訂符號（如 【】、->、¥）"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = customInput,
                                    onValueChange = { if (it.length <= T9LeftRailSymbols.MAX_TOKEN_LENGTH) customInput = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    cursorBrush = SolidColor(TypeFreeEmerald),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            val cleanCustom = customInput.trim()
                            Surface(
                                onClick = {
                                    if (cleanCustom.isNotEmpty()) {
                                        if (cleanCustom in activeSet) {
                                            selectedSlotIdx = activeSymbols.indexOf(cleanCustom).takeIf { it >= 0 }
                                            customInput = ""
                                        } else if (activeSymbols.size >= T9LeftRailSymbols.MAX_SYMBOLS) {
                                            Toast.makeText(
                                                context,
                                                AppStrings.pick(
                                                    appLang,
                                                    "最多保留 ${T9LeftRailSymbols.MAX_SYMBOLS} 个符号，请先删除不常用项",
                                                    "Max ${T9LeftRailSymbols.MAX_SYMBOLS} symbols reached",
                                                    "最多保留 ${T9LeftRailSymbols.MAX_SYMBOLS} 個符號"
                                                ),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        } else {
                                            val updated = activeSymbols.toMutableList()
                                            val insertPos = if (validSelectedIdx != null) validSelectedIdx + 1 else updated.size
                                            updated.add(insertPos, cleanCustom)
                                            commitRailSymbols(updated)
                                            selectedSlotIdx = insertPos
                                            customInput = ""
                                        }
                                    }
                                },
                                enabled = cleanCustom.isNotEmpty(),
                                shape = ContinuousRoundedCornerShape(10.dp),
                                color = if (cleanCustom.isNotEmpty()) TypeFreeEmerald else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.height(38.dp)
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = tr("添加", "Add", "新增"),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (cleanCustom.isNotEmpty()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        AlignedSelectionGrid(
                            items = palette,
                            columns = 6,
                            horizontalSpacing = 6.dp,
                            verticalSpacing = 6.dp
                        ) { sym, tileMod ->
                            val isActive = sym in activeSet
                            AlignedOptionTile(
                                label = sym,
                                selected = isActive,
                                minHeight = 34.dp,
                                onClick = {
                                    if (isActive) {
                                        if (activeSymbols.size <= 1) {
                                            Toast.makeText(
                                                context,
                                                AppStrings.pick(appLang, "至少保留 1 个符号", "Keep at least 1 symbol", "至少保留 1 個符號"),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        } else {
                                            selectedSlotIdx = null
                                            commitRailSymbols(activeSymbols.filterNot { it == sym })
                                        }
                                    } else if (activeSymbols.size >= T9LeftRailSymbols.MAX_SYMBOLS) {
                                        Toast.makeText(
                                            context,
                                            AppStrings.pick(
                                                appLang,
                                                "最多保留 ${T9LeftRailSymbols.MAX_SYMBOLS} 个符号",
                                                "Max ${T9LeftRailSymbols.MAX_SYMBOLS} symbols",
                                                "最多保留 ${T9LeftRailSymbols.MAX_SYMBOLS} 個符號"
                                            ),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        val updated = activeSymbols + sym
                                        commitRailSymbols(updated)
                                        selectedSlotIdx = updated.lastIndex
                                    }
                                },
                                modifier = tileMod
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RailActionPill(
    label: String,
    enabled: Boolean,
    isDanger: Boolean = false,
    onClick: () -> Unit
) {
    val fg = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
        isDanger -> TypeFreeRose
        else -> MaterialTheme.colorScheme.onSurface
    }
    val bg = when {
        !enabled -> MaterialTheme.colorScheme.surface.copy(alpha = 0.45f)
        isDanger -> TypeFreeRose.copy(alpha = 0.14f)
        else -> MaterialTheme.colorScheme.surface
    }
    val border = when {
        !enabled -> MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
        isDanger -> TypeFreeRose.copy(alpha = 0.42f)
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = ContinuousRoundedCornerShape(8.dp),
        color = bg,
        border = BorderStroke(0.9.dp, border)
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun T9PreviewKeyCell(
    mainLabel: String,
    upText: String,
    downText: String,
    downActive: Boolean,
    longText: String,
    isModified: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (isModified) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (isModified) 1.2.dp else 0.8.dp,
            color = if (isModified) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 7.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = upText,
                    fontSize = 8.5.sp,
                    lineHeight = 10.sp,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Clip
                )
                Text(
                    text = downText,
                    fontSize = 8.5.sp,
                    lineHeight = 10.sp,
                    color = if (downActive) TypeFreeEmerald else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    fontWeight = if (downActive) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Clip
                )
            }
            Text(
                text = mainLabel,
                fontSize = 13.5.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = longText,
                fontSize = 8.5.sp,
                lineHeight = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Clip
            )
        }
    }
}

private val SPACE_ADJACENT_CN_PRESETS: List<String> = listOf(
    "，", "。", "、", "？", "！", "：", "；", "/", "@", "—"
)

private val SPACE_ADJACENT_EN_PRESETS: List<String> = listOf(
    ",", ".", "/", "?", "!", ":", ";", "@", "-", "_"
)

private fun spaceLongPressShortBadge(action: SpaceLongPressAction, lang: AppLang): String = when (action) {
    SpaceLongPressAction.VOICE_HOLD -> AppStrings.pick(lang, "◎ 长按语音", "◎ Hold: Voice", "◎ 長按語音")
    SpaceLongPressAction.TOGGLE_LANGUAGE -> AppStrings.pick(lang, "◎ 长按切中英", "◎ Hold: CN/EN", "◎ 長按切中英")
}

private fun buildKeyGestureBindingSpec(
    kind: KeyGestureActionKind,
    text: String,
    rightText: String,
    label: String,
    shortcut: String
): KeyGestureBindingSpec {
    return when (kind) {
        KeyGestureActionKind.NONE -> KeyGestureBindingSpec(KeyGestureActionKind.NONE, label = "")
        KeyGestureActionKind.T9_LETTER_STRIP -> KeyGestureBindingSpec(KeyGestureActionKind.T9_LETTER_STRIP, label = "滑选")
        KeyGestureActionKind.SPACE_DEFAULT_HOLD -> KeyGestureBindingSpec(KeyGestureActionKind.SPACE_DEFAULT_HOLD, label = "语音")
        KeyGestureActionKind.COMMIT_TEXT -> KeyGestureBindingSpec(
            type = KeyGestureActionKind.COMMIT_TEXT,
            text = text,
            rightText = "",
            label = label.trim().ifEmpty {
                when (text) {
                    "\t" -> "Tab"
                    "\u3000" -> "全角"
                    else -> text.take(4)
                }
            }
        )
        KeyGestureActionKind.COMMIT_PAIRED -> KeyGestureBindingSpec(
            type = KeyGestureActionKind.COMMIT_PAIRED,
            text = text,
            rightText = rightText,
            label = label.trim().ifEmpty { "${text}${rightText}".take(4) }
        )
        KeyGestureActionKind.UNDO_LAST -> KeyGestureBindingSpec(
            type = KeyGestureActionKind.UNDO_LAST,
            label = label.trim().ifEmpty { "撤回" }
        )
        KeyGestureActionKind.REPEAT_LAST -> KeyGestureBindingSpec(
            type = KeyGestureActionKind.REPEAT_LAST,
            label = label.trim().ifEmpty { "重复" }
        )
        KeyGestureActionKind.DUAL_LOOKUP_OCUL -> KeyGestureBindingSpec(
            type = KeyGestureActionKind.DUAL_LOOKUP_OCUL,
            text = text,
            rightText = "",
            label = label.trim().ifEmpty { text.take(4).ifEmpty { "双检" } }
        )
        KeyGestureActionKind.HIDE_KEYBOARD -> KeyGestureBindingSpec(
            type = KeyGestureActionKind.HIDE_KEYBOARD,
            label = "收起"
        )
        KeyGestureActionKind.EDITOR_SHORTCUT -> {
            val opt = EditorShortcutOption.entries.firstOrNull { it.wireName == shortcut }
                ?: EditorShortcutOption.SELECT_ALL
            KeyGestureBindingSpec(
                type = KeyGestureActionKind.EDITOR_SHORTCUT,
                label = label.trim().ifEmpty { opt.label.take(1) },
                editorShortcut = opt.wireName
            )
        }
    }
}

@Composable
private fun KeyGestureBindingEditorBody(
    isT9: Boolean,
    keyChar: Char,
    gestureTab: Int,
    onGestureTabChange: (Int) -> Unit,
    activeKind: KeyGestureActionKind,
    activeText: String,
    activeRight: String,
    activeLabel: String,
    activeShortcut: String,
    onKindChange: (KeyGestureActionKind) -> Unit,
    onTextChange: (String) -> Unit,
    onRightChange: (String) -> Unit,
    onLabelChange: (String) -> Unit,
    onShortcutChange: (String) -> Unit,
    noneHintText: String? = null
) {
    val appLang = LocalAppLanguage.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            StudioSubTabPill(
                title = tr("↑ 上滑", "↑ Up", "↑ 上滑"),
                selected = gestureTab == 0,
                onClick = { onGestureTabChange(0) },
                modifier = Modifier.weight(1f)
            )
            StudioSubTabPill(
                title = tr("↓ 下滑", "↓ Down", "↓ 下滑"),
                selected = gestureTab == 1,
                onClick = { onGestureTabChange(1) },
                modifier = Modifier.weight(1f)
            )
            StudioSubTabPill(
                title = tr("◎ 长按", "◎ Hold", "◎ 長按"),
                selected = gestureTab == 2,
                onClick = { onGestureTabChange(2) },
                modifier = Modifier.weight(1f)
            )
        }
    }

    val availableOptions = remember(isT9, keyChar, gestureTab) {
        KeyGestureActionKind.optionsFor(isT9 = isT9, keyChar = keyChar, gestureTab = gestureTab)
    }

    Text(
        text = tr("动作类型", "Action Type", "動作類型"),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    AlignedSelectionGrid(
        items = availableOptions,
        columns = 2,
        horizontalSpacing = 6.dp,
        verticalSpacing = 6.dp
    ) { kind, itemModifier ->
        AlignedOptionTile(
            label = kind.titleFor(appLang),
            selected = activeKind == kind,
            onClick = { onKindChange(kind) },
            modifier = itemModifier,
            minHeight = 36.dp
        )
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

    when (activeKind) {
        KeyGestureActionKind.COMMIT_TEXT -> {
            OutlinedTextField(
                value = activeText,
                onValueChange = { onTextChange(it) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                label = { Text(tr("输出符号或文本", "Symbol or Text", "輸出符號或文字")) },
                placeholder = { Text(tr("如：：“、→、#、@", "e.g. ->, #, @, “…", "如：：“、→、#、@")) }
            )
            val presetChips = listOf(
                Triple("Tab", "\t", "Tab"),
                Triple(
                    tr("全角空格", "Full-Width Space", "全形空白"),
                    "\u3000",
                    tr("全角", "FW", "全形")
                ),
                Triple("……", "……", "……"),
                Triple("——", "——", "——"),
                Triple("→", "→", "→")
            )
            AlignedSelectionGrid(
                items = presetChips,
                columns = 3,
                horizontalSpacing = 6.dp,
                verticalSpacing = 6.dp
            ) { (presetLbl, presetVal, defaultBadge), itemModifier ->
                AlignedOptionTile(
                    label = presetLbl,
                    selected = activeText == presetVal,
                    onClick = {
                        onTextChange(presetVal)
                        onLabelChange(defaultBadge.take(4))
                    },
                    modifier = itemModifier,
                    minHeight = 34.dp
                )
            }
            OutlinedTextField(
                value = activeLabel,
                onValueChange = { onLabelChange(it.take(4)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                label = {
                    Text(
                        tr(
                            "键帽角标（选填，最多 4 字）",
                            "Keycap Badge (optional, max 4 chars)",
                            "鍵帽角標（選填，最多 4 字）"
                        )
                    )
                }
            )
        }
        KeyGestureActionKind.COMMIT_PAIRED -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = activeText,
                    onValueChange = { onTextChange(it) },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    label = { Text(tr("左符号", "Left", "左符號")) },
                    placeholder = { Text(tr("如 「", "e.g. [", "如 「")) }
                )
                OutlinedTextField(
                    value = activeRight,
                    onValueChange = { onRightChange(it) },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    label = { Text(tr("右符号", "Right", "右符號")) },
                    placeholder = { Text(tr("如 」", "e.g. ]", "如 」")) }
                )
            }
            OutlinedTextField(
                value = activeLabel,
                onValueChange = { onLabelChange(it.take(4)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                label = { Text(tr("键帽角标（选填）", "Keycap Badge (optional)", "鍵帽角標（選填）")) }
            )
        }
        KeyGestureActionKind.EDITOR_SHORTCUT -> {
            AlignedSelectionGrid(
                items = EditorShortcutOption.entries,
                columns = 2,
                horizontalSpacing = 6.dp,
                verticalSpacing = 6.dp
            ) { opt, itemModifier ->
                AlignedOptionTile(
                    label = opt.labelFor(appLang),
                    selected = activeShortcut == opt.wireName,
                    onClick = {
                        onShortcutChange(opt.wireName)
                        onLabelChange(
                            when (opt) {
                                EditorShortcutOption.SELECT_ALL -> AppStrings.pick(appLang, "全", "All", "全")
                                EditorShortcutOption.CUT -> AppStrings.pick(appLang, "剪", "Cut", "剪")
                                EditorShortcutOption.COPY -> AppStrings.pick(appLang, "复", "Cpy", "複")
                                EditorShortcutOption.PASTE -> AppStrings.pick(appLang, "粘", "Pst", "貼")
                            }
                        )
                    },
                    modifier = itemModifier,
                    minHeight = 36.dp
                )
            }
        }
        KeyGestureActionKind.T9_LETTER_STRIP -> {
            Text(
                text = tr(
                    "九键默认长按行为：弹出对称大小写字母与中心数字滑动选择条（如 A B C 2 a b c），左右滑动松手直接上屏。",
                    "Default T9 long-press: pops up the symmetric uppercase + digit + lowercase slide strip (e.g. A B C 2 a b c).",
                    "九鍵預設長按行為：彈出對稱大小寫字母與中心數字滑動選擇條（如 A B C 2 a b c），左右滑動放開直接上屏。"
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        KeyGestureActionKind.SPACE_DEFAULT_HOLD -> {
            Text(
                text = tr(
                    "跟随全局「长按空格动作」设置（默认按住开启语音输入，也可改绑为固定字符或编辑快捷键）。",
                    "Follows the global Spacebar Long-Press setting (Hold-to-Voice by default).",
                    "跟隨全域「長按空白鍵動作」設定（預設按住開啟語音輸入，也可改綁為固定字元或編輯快捷鍵）。"
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        KeyGestureActionKind.UNDO_LAST -> {
            Text(
                text = tr(
                    "触发后撤回最近一次上屏内容。",
                    "Reverts the most recently committed text when triggered.",
                    "觸發後復原最近一次上屏內容。"
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        KeyGestureActionKind.REPEAT_LAST -> {
            Text(
                text = tr(
                    "触发后重复输入上一次已上屏的文字。",
                    "Commits the previously entered text again when triggered.",
                    "觸發後重複輸入上一次已上屏的文字。"
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        KeyGestureActionKind.DUAL_LOOKUP_OCUL -> {
            Text(
                text = tr(
                    "光标前命中双检词条（如药品前缀）时自动触发 ocul 双检；未命中时回退输出下方符号（留空则仅触发双检）。",
                    "Triggers ocul dual-lookup when context before cursor matches; otherwise commits the fallback symbol below.",
                    "游標前命中雙檢詞條時自動觸發 ocul 雙檢；未命中時回退輸出下方符號（留空則僅觸發雙檢）。"
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = activeText,
                onValueChange = { onTextChange(it) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                label = {
                    Text(
                        tr(
                            "未命中时回退输出符号（选填，如 @）",
                            "Fallback Symbol When Unmatched (optional, e.g. @)",
                            "未命中時回退輸出符號（選填，如 @）"
                        )
                    )
                },
                placeholder = { Text("@") }
            )
            OutlinedTextField(
                value = activeLabel,
                onValueChange = { onLabelChange(it.take(4)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                label = {
                    Text(
                        tr(
                            "键帽角标（选填，留空跟随回退符号或显示“检”）",
                            "Keycap Badge (optional)",
                            "鍵帽角標（選填）"
                        )
                    )
                }
            )
        }
        KeyGestureActionKind.HIDE_KEYBOARD -> {
            Text(
                text = tr(
                    "触发后立即收起当前键盘。",
                    "Dismisses the keyboard immediately when triggered.",
                    "觸發後立即收起目前鍵盤。"
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        KeyGestureActionKind.NONE -> {
            Text(
                text = noneHintText ?: tr(
                    "已禁用该按键的此手势触发。",
                    "This gesture is disabled for this key.",
                    "已停用該按鍵的此手勢觸發。"
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpaceAdjacentKeyEditorSheet(
    keyChar: Char,
    initialChineseMode: Boolean,
    periodHoldTempShuangpin: Boolean,
    hasInitialGestureOverride: Boolean,
    initialCnSymbol: String,
    initialEnSymbol: String,
    initialSwipeUp: KeyGestureBindingSpec,
    initialSwipeDown: KeyGestureBindingSpec,
    initialLong: KeyGestureBindingSpec,
    defaultSwipeUp: KeyGestureBindingSpec,
    defaultSwipeDown: KeyGestureBindingSpec,
    defaultLong: KeyGestureBindingSpec,
    onDismiss: () -> Unit,
    onSave: (
        cnSymbol: String,
        enSymbol: String,
        swipeUp: KeyGestureBindingSpec,
        swipeDown: KeyGestureBindingSpec,
        longPress: KeyGestureBindingSpec,
        resetAllGestures: Boolean
    ) -> Unit
) {
    val isLeftKey = keyChar == ','
    val defaultCn = if (isLeftKey) "，" else "。"
    val defaultEn = if (isLeftKey) "," else "."
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var cnInput by remember(keyChar, initialCnSymbol) { mutableStateOf(initialCnSymbol) }
    var enInput by remember(keyChar, initialEnSymbol) { mutableStateOf(initialEnSymbol) }
    var activePresetTarget by remember(keyChar, initialChineseMode) {
        mutableIntStateOf(if (initialChineseMode) 0 else 1)
    }

    var gestureTab by remember(keyChar) { mutableIntStateOf(0) } // 0 = Swipe-Up, 1 = Swipe-Down, 2 = Long-Press
    var didResetGestures by remember(keyChar) { mutableStateOf(false) }

    var upKind by remember(keyChar, initialSwipeUp) { mutableStateOf(initialSwipeUp.type) }
    var upText by remember(keyChar, initialSwipeUp) { mutableStateOf(initialSwipeUp.text) }
    var upRightText by remember(keyChar, initialSwipeUp) { mutableStateOf(initialSwipeUp.rightText) }
    var upLabel by remember(keyChar, initialSwipeUp) { mutableStateOf(initialSwipeUp.label) }
    var upShortcut by remember(keyChar, initialSwipeUp) {
        mutableStateOf(initialSwipeUp.editorShortcut ?: EditorShortcutOption.SELECT_ALL.wireName)
    }

    var downKind by remember(keyChar, initialSwipeDown) { mutableStateOf(initialSwipeDown.type) }
    var downText by remember(keyChar, initialSwipeDown) { mutableStateOf(initialSwipeDown.text) }
    var downRightText by remember(keyChar, initialSwipeDown) { mutableStateOf(initialSwipeDown.rightText) }
    var downLabel by remember(keyChar, initialSwipeDown) { mutableStateOf(initialSwipeDown.label) }
    var downShortcut by remember(keyChar, initialSwipeDown) {
        mutableStateOf(initialSwipeDown.editorShortcut ?: EditorShortcutOption.SELECT_ALL.wireName)
    }

    var longKind by remember(keyChar, initialLong) { mutableStateOf(initialLong.type) }
    var longText by remember(keyChar, initialLong) { mutableStateOf(initialLong.text) }
    var longRightText by remember(keyChar, initialLong) { mutableStateOf(initialLong.rightText) }
    var longLabel by remember(keyChar, initialLong) { mutableStateOf(initialLong.label) }
    var longShortcut by remember(keyChar, initialLong) {
        mutableStateOf(initialLong.editorShortcut ?: EditorShortcutOption.SELECT_ALL.wireName)
    }

    val currentUpDraft = buildKeyGestureBindingSpec(upKind, upText, upRightText, upLabel, upShortcut)
    val currentDownDraft = buildKeyGestureBindingSpec(downKind, downText, downRightText, downLabel, downShortcut)
    val currentLongDraft = buildKeyGestureBindingSpec(longKind, longText, longRightText, longLabel, longShortcut)

    val effectiveCn = cnInput.trim().take(4).ifEmpty { defaultCn }
    val effectiveEn = enInput.trim().take(4).ifEmpty { defaultEn }
    val hasTapSymbolOverride = cnInput.trim().let { it.isNotEmpty() && it != defaultCn } ||
        enInput.trim().let { it.isNotEmpty() && it != defaultEn }
    val hasGestureOverride = (hasInitialGestureOverride && !didResetGestures) ||
        currentUpDraft != defaultSwipeUp ||
        currentDownDraft != defaultSwipeDown ||
        currentLongDraft != defaultLong

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Sheet Title Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isLeftKey) {
                        tr("空格左侧「,」键定制", "Space-Left (,) Key", "空白鍵左側「,」鍵自訂")
                    } else {
                        tr("空格右侧「.」键定制", "Space-Right (.) Key", "空白鍵右側「.」鍵自訂")
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = tr("关闭", "Close", "關閉"),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Section 1: 单击输出符号
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = tr("单击输出符号", "Tap Output Symbol", "單擊輸出符號"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (hasTapSymbolOverride) {
                                TypeFreeEmerald.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        ) {
                            Text(
                                text = "$effectiveCn / $effectiveEn",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (hasTapSymbolOverride) {
                                    TypeFreeEmerald
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    TextButton(
                        onClick = {
                            cnInput = ""
                            enInput = ""
                        },
                        enabled = cnInput.isNotEmpty() || enInput.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = tr("恢复默认符号", "Reset Symbols", "恢復預設符號"),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Text(
                    text = tr(
                        "设置 26 键底排该键单击上屏的主符号（留空默认「$defaultCn / $defaultEn」）。若当前自定义布局移除了 COMMA_SMART / PERIOD_SMART，则由该布局控制。",
                        "Sets the primary tap output on the 26-key bottom row (blank = '$defaultCn / $defaultEn'). Custom layouts removing COMMA_SMART / PERIOD_SMART take precedence.",
                        "設定 26 鍵底排該鍵單擊上屏的主符號（留空預設「$defaultCn / $defaultEn」）。若目前自訂佈局移除了 COMMA_SMART / PERIOD_SMART，則由該佈局控制。"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = cnInput,
                        onValueChange = {
                            cnInput = it.take(4)
                            activePresetTarget = 0
                        },
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { if (it.isFocused) activePresetTarget = 0 },
                        singleLine = true,
                        shape = ContinuousRoundedCornerShape(10.dp),
                        label = {
                            Text(
                                text = tr("中文态单击", "Chinese Tap", "中文態單擊"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        placeholder = { Text(defaultCn) }
                    )
                    OutlinedTextField(
                        value = enInput,
                        onValueChange = {
                            enInput = it.take(4)
                            activePresetTarget = 1
                        },
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { if (it.isFocused) activePresetTarget = 1 },
                        singleLine = true,
                        shape = ContinuousRoundedCornerShape(10.dp),
                        label = {
                            Text(
                                text = tr("英文态单击", "English Tap", "英文態單擊"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        placeholder = { Text(defaultEn) }
                    )
                }

                SpringSegmentedControl(
                    options = listOf(
                        tr("快捷填入 → 中文态", "Quick Fill → CN", "快捷填入 → 中文態"),
                        tr("快捷填入 → 英文态", "Quick Fill → EN", "快捷填入 → 英文態")
                    ),
                    selectedIndex = activePresetTarget,
                    onSelect = { activePresetTarget = it },
                    modifier = Modifier.fillMaxWidth(),
                    compact = true
                )

                val presets = if (activePresetTarget == 0) {
                    SPACE_ADJACENT_CN_PRESETS
                } else {
                    SPACE_ADJACENT_EN_PRESETS
                }
                val activeEffectiveSymbol = if (activePresetTarget == 0) effectiveCn else effectiveEn

                AlignedSelectionGrid(
                    items = presets,
                    columns = 5,
                    horizontalSpacing = 6.dp,
                    verticalSpacing = 6.dp
                ) { preset, itemModifier ->
                    AlignedOptionTile(
                        label = preset,
                        selected = activeEffectiveSymbol == preset,
                        onClick = {
                            if (activePresetTarget == 0) {
                                cnInput = if (preset == defaultCn) "" else preset
                            } else {
                                enInput = if (preset == defaultEn) "" else preset
                            }
                        },
                        modifier = itemModifier,
                        minHeight = 36.dp
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

            // Section 2: 手势动作（上滑 / 下滑 / 长按）
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = tr(
                            "手势动作（上滑 / 下滑 / 长按）",
                            "Gestures (Swipe Up / Down / Hold)",
                            "手勢動作（上滑 / 下滑 / 長按）"
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    TextButton(
                        onClick = {
                            didResetGestures = true
                            upKind = defaultSwipeUp.type
                            upText = defaultSwipeUp.text
                            upRightText = defaultSwipeUp.rightText
                            upLabel = defaultSwipeUp.label
                            upShortcut = defaultSwipeUp.editorShortcut ?: EditorShortcutOption.SELECT_ALL.wireName

                            downKind = defaultSwipeDown.type
                            downText = defaultSwipeDown.text
                            downRightText = defaultSwipeDown.rightText
                            downLabel = defaultSwipeDown.label
                            downShortcut = defaultSwipeDown.editorShortcut ?: EditorShortcutOption.SELECT_ALL.wireName

                            longKind = defaultLong.type
                            longText = defaultLong.text
                            longRightText = defaultLong.rightText
                            longLabel = defaultLong.label
                            longShortcut = defaultLong.editorShortcut ?: EditorShortcutOption.SELECT_ALL.wireName
                        },
                        enabled = hasGestureOverride,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = tr("重置手势", "Reset Gestures", "重設手勢"),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                val activeKind = when (gestureTab) {
                    0 -> upKind
                    1 -> downKind
                    else -> longKind
                }
                val activeText = when (gestureTab) {
                    0 -> upText
                    1 -> downText
                    else -> longText
                }
                val activeRight = when (gestureTab) {
                    0 -> upRightText
                    1 -> downRightText
                    else -> longRightText
                }
                val activeLabel = when (gestureTab) {
                    0 -> upLabel
                    1 -> downLabel
                    else -> longLabel
                }
                val activeShortcut = when (gestureTab) {
                    0 -> upShortcut
                    1 -> downShortcut
                    else -> longShortcut
                }
                val activeDraft = when (gestureTab) {
                    0 -> currentUpDraft
                    1 -> currentDownDraft
                    else -> currentLongDraft
                }
                val activeDefault = when (gestureTab) {
                    0 -> defaultSwipeUp
                    1 -> defaultSwipeDown
                    else -> defaultLong
                }

                val activeBuiltInNote = if (activeDefault.type != KeyGestureActionKind.NONE && activeDraft == activeDefault) {
                    when {
                        isLeftKey && gestureTab == 0 -> tr(
                            "当前为内置默认：中文空闲态上滑触发「;」分号快符引导；可改为其他动作，或选「禁用」关闭。",
                            "Built-in default: idle Chinese swipe-up triggers ';' quick symbols. Change above or pick Disabled to turn off.",
                            "目前為內建預設：中文空閒態上滑觸發「;」分號快符引導；可改為其他動作，或選「停用」關閉。"
                        )
                        isLeftKey && gestureTab == 2 -> tr(
                            "当前为内置默认：中文空闲态长按触发「;」分号快符引导；可改为其他动作，或选「禁用」关闭。",
                            "Built-in default: idle Chinese long-press triggers ';' quick symbols. Change above or pick Disabled to turn off.",
                            "目前為內建預設：中文空閒態長按觸發「;」分號快符引導；可改為其他動作，或選「停用」關閉。"
                        )
                        !isLeftKey && gestureTab == 0 -> tr(
                            "当前为内置默认：空闲态上滑触发「/」常用语与直通车引导；可改为其他动作，或选「禁用」关闭。",
                            "Built-in default: idle swipe-up triggers the '/' snippet shortcut. Change above or pick Disabled to turn off.",
                            "目前為內建預設：空閒態上滑觸發「/」常用語與直通車引導；可改為其他動作，或選「停用」關閉。"
                        )
                        !isLeftKey && gestureTab == 2 && periodHoldTempShuangpin -> tr(
                            "当前为内置默认：中文空闲态长按跟随「长按句号临时双拼」触发「'」引导；可改为其他动作，或选「禁用」关闭。",
                            "Built-in default: idle Chinese long-press follows temp Shuangpin ('). Change above or pick Disabled to turn off.",
                            "目前為內建預設：中文空閒態長按跟隨「長按句號臨時雙拼」觸發「'」引導；可改為其他動作，或選「停用」關閉。"
                        )
                        !isLeftKey && gestureTab == 2 -> tr(
                            "当前为内置默认：中文空闲态长按输出半角「.」；可改为其他动作，或选「禁用」关闭。",
                            "Built-in default: idle Chinese long-press inserts half-width '.'. Change above or pick Disabled to turn off.",
                            "目前為內建預設：中文空閒態長按輸出半形「.」；可改為其他動作，或選「停用」關閉。"
                        )
                        else -> null
                    }
                } else {
                    null
                }

                val noneHint = if (activeDefault.type != KeyGestureActionKind.NONE) {
                    tr(
                        "已显式禁用此手势，将不再触发内置默认功能；点右上角「重置手势」可恢复默认。",
                        "Explicitly disabled (overrides the built-in default). Tap 'Reset Gestures' above to restore.",
                        "已明確停用此手勢，將不再觸發內建預設功能；點右上角「重設手勢」可恢復預設。"
                    )
                } else {
                    tr(
                        "当前未启用此手势；如需启用，可在上方选择任意动作。",
                        "This gesture is currently disabled. Pick any action above to enable it.",
                        "目前未啟用此手勢；如需啟用，可在上方選擇任意動作。"
                    )
                }

                KeyGestureBindingEditorBody(
                    isT9 = false,
                    keyChar = keyChar,
                    gestureTab = gestureTab,
                    onGestureTabChange = { gestureTab = it },
                    activeKind = activeKind,
                    activeText = activeText,
                    activeRight = activeRight,
                    activeLabel = activeLabel,
                    activeShortcut = activeShortcut,
                    onKindChange = { k ->
                        didResetGestures = false
                        when (gestureTab) {
                            0 -> upKind = k
                            1 -> downKind = k
                            else -> longKind = k
                        }
                    },
                    onTextChange = { v ->
                        didResetGestures = false
                        when (gestureTab) {
                            0 -> upText = v
                            1 -> downText = v
                            else -> longText = v
                        }
                    },
                    onRightChange = { v ->
                        didResetGestures = false
                        when (gestureTab) {
                            0 -> upRightText = v
                            1 -> downRightText = v
                            else -> longRightText = v
                        }
                    },
                    onLabelChange = { v ->
                        didResetGestures = false
                        when (gestureTab) {
                            0 -> upLabel = v
                            1 -> downLabel = v
                            else -> longLabel = v
                        }
                    },
                    onShortcutChange = { v ->
                        didResetGestures = false
                        when (gestureTab) {
                            0 -> upShortcut = v
                            1 -> downShortcut = v
                            else -> longShortcut = v
                        }
                    },
                    noneHintText = noneHint
                )

                if (activeBuiltInNote != null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = TypeFreeEmerald.copy(alpha = 0.08f),
                        border = BorderStroke(0.8.dp, TypeFreeEmerald.copy(alpha = 0.25f))
                    ) {
                        Text(
                            text = activeBuiltInNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = ContinuousRoundedCornerShape(12.dp)
                ) {
                    Text(tr("取消", "Cancel", "取消"))
                }
                Button(
                    onClick = {
                        val normalizedCn = cnInput.trim().take(4).let { if (it == defaultCn) "" else it }
                        val normalizedEn = enInput.trim().take(4).let { if (it == defaultEn) "" else it }
                        onSave(
                            normalizedCn,
                            normalizedEn,
                            currentUpDraft,
                            currentDownDraft,
                            currentLongDraft,
                            didResetGestures
                        )
                    },
                    modifier = Modifier.weight(1.4f),
                    shape = ContinuousRoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TypeFreeEmerald,
                        contentColor = Color.White
                    )
                ) {
                    Text(tr("保存设置", "Save", "儲存設定"), fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpaceLongPressActionSheet(
    currentAction: SpaceLongPressAction,
    onSelect: (SpaceLongPressAction) -> Unit,
    onDismiss: () -> Unit
) {
    val appLang = LocalAppLanguage.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tr("长按空格键动作", "Spacebar Long-Press", "長按空白鍵動作"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = tr("关闭", "Close", "關閉"),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Text(
                text = tr(
                    "上滑空格或空闲点 Shift 随时切换中英；长按并左右滑动空格可精确移动光标。",
                    "Swipe up Space or tap Shift anytime for CN/EN; hold and slide horizontally on Space to move the cursor.",
                    "上滑空白鍵或空閒點 Shift 隨時切換中英；長按並左右滑動空白鍵可精確移動游標。"
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SpaceLongPressAction.entries.forEach { action ->
                    val subtitle = when (action) {
                        SpaceLongPressAction.VOICE_HOLD -> tr(
                            "按住空格即可原位开启语音输入，松手立即上屏",
                            "Hold Space to dictate in-place and release to commit",
                            "按住空白鍵即可原位開啟語音輸入，放開立即上屏"
                        )
                        SpaceLongPressAction.TOGGLE_LANGUAGE -> tr(
                            "长按空格在中文输入与英文直出模式之间快速切换",
                            "Hold Space to quickly switch between Chinese and English",
                            "長按空白鍵在中文輸入與英文直出模式之間快速切換"
                        )
                    }
                    AlignedOptionTile(
                        label = KeyboardStudioV391Helper.spaceLongPressOptionLabel(action, appLang),
                        subtitle = subtitle,
                        selected = currentAction == action,
                        onClick = { onSelect(action) },
                        modifier = Modifier.fillMaxWidth(),
                        minHeight = 52.dp
                    )
                }
            }

            Text(
                text = tr(
                    "提示：长按底排「中/EN」键可随时唤起系统输入法切换菜单",
                    "Tip: Long-press the bottom '中/EN' key anytime to open the system IME switcher",
                    "提示：長按底排「中/EN」鍵可隨時喚起系統輸入法切換選單"
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun KeyGestureBindingDialog(
    isT9: Boolean,
    keyChar: Char,
    dialogTitle: String,
    initialSwipeUp: KeyGestureBindingSpec,
    initialSwipeDown: KeyGestureBindingSpec,
    initialLong: KeyGestureBindingSpec,
    defaultSwipeUp: KeyGestureBindingSpec,
    defaultSwipeDown: KeyGestureBindingSpec,
    defaultLong: KeyGestureBindingSpec,
    onDismiss: () -> Unit,
    onSave: (KeyGestureBindingSpec, KeyGestureBindingSpec, KeyGestureBindingSpec) -> Unit
) {
    val stateKey = "${if (isT9) "t9" else "qw"}_$keyChar"
    var gestureTab by rememberSaveable(stateKey) { mutableIntStateOf(0) } // 0 = Swipe-Up, 1 = Swipe-Down, 2 = Long-Press

    var upKind by rememberSaveable(stateKey) { mutableStateOf(initialSwipeUp.type) }
    var upText by rememberSaveable(stateKey) { mutableStateOf(initialSwipeUp.text) }
    var upRightText by rememberSaveable(stateKey) { mutableStateOf(initialSwipeUp.rightText) }
    var upLabel by rememberSaveable(stateKey) { mutableStateOf(initialSwipeUp.label) }
    var upShortcut by rememberSaveable(stateKey) { mutableStateOf(initialSwipeUp.editorShortcut ?: EditorShortcutOption.SELECT_ALL.wireName) }

    var downKind by rememberSaveable(stateKey) { mutableStateOf(initialSwipeDown.type) }
    var downText by rememberSaveable(stateKey) { mutableStateOf(initialSwipeDown.text) }
    var downRightText by rememberSaveable(stateKey) { mutableStateOf(initialSwipeDown.rightText) }
    var downLabel by rememberSaveable(stateKey) { mutableStateOf(initialSwipeDown.label) }
    var downShortcut by rememberSaveable(stateKey) { mutableStateOf(initialSwipeDown.editorShortcut ?: EditorShortcutOption.SELECT_ALL.wireName) }

    var longKind by rememberSaveable(stateKey) { mutableStateOf(initialLong.type) }
    var longText by rememberSaveable(stateKey) { mutableStateOf(initialLong.text) }
    var longRightText by rememberSaveable(stateKey) { mutableStateOf(initialLong.rightText) }
    var longLabel by rememberSaveable(stateKey) { mutableStateOf(initialLong.label) }
    var longShortcut by rememberSaveable(stateKey) { mutableStateOf(initialLong.editorShortcut ?: EditorShortcutOption.SELECT_ALL.wireName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = dialogTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f, fill = false)
                )
                TextButton(
                    onClick = {
                        upKind = defaultSwipeUp.type
                        upText = defaultSwipeUp.text
                        upRightText = defaultSwipeUp.rightText
                        upLabel = defaultSwipeUp.label
                        upShortcut = defaultSwipeUp.editorShortcut ?: EditorShortcutOption.SELECT_ALL.wireName

                        downKind = defaultSwipeDown.type
                        downText = defaultSwipeDown.text
                        downRightText = defaultSwipeDown.rightText
                        downLabel = defaultSwipeDown.label
                        downShortcut = defaultSwipeDown.editorShortcut ?: EditorShortcutOption.SELECT_ALL.wireName

                        longKind = defaultLong.type
                        longText = defaultLong.text
                        longRightText = defaultLong.rightText
                        longLabel = defaultLong.label
                        longShortcut = defaultLong.editorShortcut ?: EditorShortcutOption.SELECT_ALL.wireName
                    }
                ) {
                    Text(
                        tr("恢复该键默认", "Reset Key", "恢復該鍵預設"),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val activeKind = when (gestureTab) {
                    0 -> upKind
                    1 -> downKind
                    else -> longKind
                }
                val activeText = when (gestureTab) {
                    0 -> upText
                    1 -> downText
                    else -> longText
                }
                val activeRight = when (gestureTab) {
                    0 -> upRightText
                    1 -> downRightText
                    else -> longRightText
                }
                val activeLabel = when (gestureTab) {
                    0 -> upLabel
                    1 -> downLabel
                    else -> longLabel
                }
                val activeShortcut = when (gestureTab) {
                    0 -> upShortcut
                    1 -> downShortcut
                    else -> longShortcut
                }

                KeyGestureBindingEditorBody(
                    isT9 = isT9,
                    keyChar = keyChar,
                    gestureTab = gestureTab,
                    onGestureTabChange = { gestureTab = it },
                    activeKind = activeKind,
                    activeText = activeText,
                    activeRight = activeRight,
                    activeLabel = activeLabel,
                    activeShortcut = activeShortcut,
                    onKindChange = { k ->
                        when (gestureTab) {
                            0 -> upKind = k
                            1 -> downKind = k
                            else -> longKind = k
                        }
                    },
                    onTextChange = { v ->
                        when (gestureTab) {
                            0 -> upText = v
                            1 -> downText = v
                            else -> longText = v
                        }
                    },
                    onRightChange = { v ->
                        when (gestureTab) {
                            0 -> upRightText = v
                            1 -> downRightText = v
                            else -> longRightText = v
                        }
                    },
                    onLabelChange = { v ->
                        when (gestureTab) {
                            0 -> upLabel = v
                            1 -> downLabel = v
                            else -> longLabel = v
                        }
                    },
                    onShortcutChange = { v ->
                        when (gestureTab) {
                            0 -> upShortcut = v
                            1 -> downShortcut = v
                            else -> longShortcut = v
                        }
                    }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalUp = buildKeyGestureBindingSpec(upKind, upText, upRightText, upLabel, upShortcut)
                    val finalDown = buildKeyGestureBindingSpec(downKind, downText, downRightText, downLabel, downShortcut)
                    val finalLong = buildKeyGestureBindingSpec(longKind, longText, longRightText, longLabel, longShortcut)
                    onSave(finalUp, finalDown, finalLong)
                }
            ) {
                Text(tr("保存", "Save", "儲存"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("取消", "Cancel", "取消"))
            }
        }
    )
}
