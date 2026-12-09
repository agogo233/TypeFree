package com.typefree.ime.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.typefree.ime.data.AppRepository
import com.typefree.ime.data.AppSettings
import com.typefree.ime.data.InputScheme
import com.typefree.ime.data.KeycapBadgeMode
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
import com.typefree.ime.ui.theme.TypeFreeEmerald

enum class KeyGestureActionKind(val title: String) {
    COMMIT_TEXT("单符号 / 文本"),
    COMMIT_PAIRED("成对居中符号"),
    UNDO_LAST("撤回上屏"),
    REPEAT_LAST("重复上屏"),
    EDITOR_SHORTCUT("编辑快捷操作"),
    T9_LETTER_STRIP("字母滑选条"),
    SPACE_DEFAULT_HOLD("跟随空格长按设置"),
    NONE("禁用");

    fun titleFor(lang: AppLang): String = when (this) {
        COMMIT_TEXT -> AppStrings.pick(lang, "单符号 / 文本", "Symbol / Text", "單符號 / 文字")
        COMMIT_PAIRED -> AppStrings.pick(lang, "成对居中符号", "Paired Brackets", "成對置中符號")
        UNDO_LAST -> AppStrings.pick(lang, "撤回上屏", "Undo Commit", "復原上屏")
        REPEAT_LAST -> AppStrings.pick(lang, "重复上屏", "Repeat Last", "重複上屏")
        EDITOR_SHORTCUT -> AppStrings.pick(lang, "编辑快捷操作", "Edit Shortcut", "編輯快捷操作")
        T9_LETTER_STRIP -> AppStrings.pick(lang, "字母/数字滑选条", "Letter/Digit Strip", "字母/數字滑選條")
        SPACE_DEFAULT_HOLD -> AppStrings.pick(lang, "跟随空格长按设置", "Follow Space Hold", "跟隨空白鍵長按設定")
        NONE -> AppStrings.pick(lang, "禁用", "Disabled", "停用")
    }

    fun toCoreType(): KeyGestureActionType = when (this) {
        COMMIT_TEXT -> KeyGestureActionType.COMMIT_TEXT
        COMMIT_PAIRED -> KeyGestureActionType.COMMIT_PAIRED
        UNDO_LAST -> KeyGestureActionType.UNDO_LAST
        REPEAT_LAST -> KeyGestureActionType.REPEAT_LAST
        EDITOR_SHORTCUT -> KeyGestureActionType.EDITOR_SHORTCUT
        T9_LETTER_STRIP -> KeyGestureActionType.T9_LETTER_STRIP
        SPACE_DEFAULT_HOLD -> KeyGestureActionType.SPACE_DEFAULT_HOLD
        NONE -> KeyGestureActionType.NONE
    }

    companion object {
        val STANDARD_OPTIONS: List<KeyGestureActionKind> = listOf(
            COMMIT_TEXT,
            COMMIT_PAIRED,
            UNDO_LAST,
            REPEAT_LAST,
            EDITOR_SHORTCUT,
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
            KeyGestureActionType.EDITOR_SHORTCUT -> EDITOR_SHORTCUT
            KeyGestureActionType.T9_LETTER_STRIP -> T9_LETTER_STRIP
            KeyGestureActionType.SPACE_DEFAULT_HOLD -> SPACE_DEFAULT_HOLD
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

    val ALL_KEYS: List<Char> = KeyGestureConfig.ALL_QWERTY_KEYS
    val ALL_T9_KEYS: List<Char> = KeyGestureConfig.ALL_T9_KEYS

    private fun coreDefault(): KeyGestureProfile =
        KeyGestureConfig.defaultProfile(isChinese = true, showNumberRow = false)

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

    fun defaultProfile(): KeyGestureProfileSpec = fromCoreProfile(coreDefault())

    fun fromJsonOrDefault(rawJson: String): KeyGestureProfileSpec {
        return fromCoreProfile(KeyGestureConfig.fromJson(rawJson, coreDefault()))
    }

    fun toJson(profile: KeyGestureProfileSpec): String {
        return KeyGestureConfig.toJson(toCoreProfile(profile))
    }

    fun toDeltaJson(profile: KeyGestureProfileSpec): String {
        return KeyGestureConfig.toDeltaJson(toCoreProfile(profile), coreDefault())
    }

    fun isCustomized(profile: KeyGestureProfileSpec): Boolean {
        val def = defaultProfile()
        return profile.swipeUp != def.swipeUp ||
            profile.longPress != def.longPress ||
            profile.swipeDown != def.swipeDown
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

@Composable
fun KeyGestureCustomizerCard(
    repository: AppRepository,
    settings: AppSettings,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appLang = LocalAppLanguage.current
    var keyboardModeTab by rememberSaveable {
        mutableIntStateOf(if (settings.inputScheme == InputScheme.RIME_T9_PINYIN) 1 else 0)
    } // 0 = 26-Key QWERTY, 1 = 9-Key T9

    val qwertyProfile = remember(settings.customKeyGesturesJson) {
        KeyGestureConfigCodec.fromJsonOrDefault(settings.customKeyGesturesJson)
    }
    val qwertyDefaults = remember { KeyGestureConfigCodec.defaultProfile() }
    val hasQwertyChanges = remember(qwertyProfile) {
        KeyGestureConfigCodec.isCustomized(qwertyProfile)
    }

    val t9Profile = remember(settings.customT9KeyGesturesJson) {
        KeyGestureConfigCodec.t9FromJsonOrDefault(settings.customT9KeyGesturesJson)
    }
    val t9Defaults = remember { KeyGestureConfigCodec.defaultT9Profile() }
    val hasT9Changes = remember(t9Profile) {
        KeyGestureConfigCodec.isT9Customized(t9Profile)
    }

    var editingQwertyKey by remember { mutableStateOf<Char?>(null) }
    var editingT9Key by remember { mutableStateOf<Char?>(null) }

    val activeHasCustomChanges = if (keyboardModeTab == 0) hasQwertyChanges else hasT9Changes

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                            text = tr("26 键 / 9 键手势自定义", "26-Key & 9-Key Gestures", "26 鍵 / 9 鍵手勢自訂"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (hasQwertyChanges || hasT9Changes) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = TypeFreeEmerald.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = tr("已自定义", "Custom", "已自訂"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = TypeFreeEmerald,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = if (keyboardModeTab == 0) {
                            tr(
                                "点击任意键帽独立设置「上滑（默认快符）」「下滑（默认禁用）」与「长按（默认数字/编辑）」",
                                "Tap any keycap to configure Swipe-Up, Swipe-Down (disabled by default), and Long-Press actions",
                                "點擊任意鍵帽獨立設定「上滑（預設快符）」「下滑（預設停用）」與「長按（預設數字/編輯）」"
                            )
                        } else {
                            tr(
                                "点击 9 键或底部空格独立设置「上滑（默认 1–9/0）」「下滑（默认禁用）」与「长按（默认字母滑选条）」",
                                "Tap any T9 key or Spacebar to configure Swipe-Up (1–9/0), Swipe-Down (disabled), and Long-Press (letter strip)",
                                "點擊 9 鍵或底部空白鍵獨立設定「上滑（預設 1–9/0）」「下滑（預設停用）」與「長按（預設字母滑選條）」"
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (activeHasCustomChanges) {
                    TextButton(
                        onClick = {
                            if (keyboardModeTab == 0) {
                                repository.updateSettings { it.copy(customKeyGesturesJson = "") }
                                Toast.makeText(
                                    context,
                                    AppStrings.pick(appLang, "已恢复 26 键默认手势", "Restored 26-key defaults", "已恢復 26 鍵預設手勢"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                repository.updateSettings { it.copy(customT9KeyGesturesJson = "") }
                                Toast.makeText(
                                    context,
                                    AppStrings.pick(appLang, "已恢复 9 键默认手势", "Restored 9-key defaults", "已恢復 9 鍵預設手勢"),
                                    Toast.LENGTH_SHORT
                                ).show()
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
                        Text(tr("恢复默认", "Reset", "恢復預設"), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // Segmented switcher: 26-Key QWERTY | 9-Key T9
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
                        title = if (hasQwertyChanges) tr("26 键全键盘 ·", "26-Key ·", "26 鍵全鍵盤 ·") else tr("26 键全键盘", "26-Key QWERTY", "26 鍵全鍵盤"),
                        selected = keyboardModeTab == 0,
                        onClick = { keyboardModeTab = 0 },
                        modifier = Modifier.weight(1f)
                    )
                    StudioSubTabPill(
                        title = if (hasT9Changes) tr("9 键拼音 ·", "9-Key T9 ·", "9 鍵拼音 ·") else tr("9 键拼音", "9-Key T9", "9 鍵拼音"),
                        selected = keyboardModeTab == 1,
                        onClick = { keyboardModeTab = 1 },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Keycap badge display mode selector (Swipe-up / Long-press / Hidden)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = tr("键盘键帽顶部角标", "Keycap Top Badges", "鍵盤鍵帽頂部角標"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    KeycapBadgeMode.entries.forEach { mode ->
                        val selected = settings.keycapBadgeMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = {
                                repository.updateSettings { it.copy(keycapBadgeMode = mode) }
                            },
                            label = {
                                Text(
                                    text = AppStrings.keycapBadgeModeLabel(mode, appLang),
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.weight(1f),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
                Text(
                    text = tr(
                        "选择「隐藏角标」可切换极简纯字母键帽，所有上滑、下滑与长按手势仍正常触发",
                        "Choose \"Hide Badges\" for minimal keycaps while keeping all swipe-up, swipe-down, and long-press gestures active",
                        "選擇「隱藏角標」可切換極簡純字母鍵帽，所有上滑、下滑與長按手勢仍正常觸發"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Legend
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
                    text = tr("⏱ 长按", "⏱ Long Press", "⏱ 長按"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val baseDensity = LocalDensity.current
            val lockedMiniPreviewDensity = remember(baseDensity.density) {
                Density(density = baseDensity.density, fontScale = 1.0f)
            }
            CompositionLocalProvider(LocalDensity provides lockedMiniPreviewDensity) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                ) {
                    if (keyboardModeTab == 0) {
                        // 3-Row 26-Key QWERTY Mini Preview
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
                                        val isKeyModified = swipeUpSpec != qwertyDefaults.swipeUp[ch] ||
                                            swipeDownSpec != qwertyDefaults.swipeDown[ch] ||
                                            longSpec != qwertyDefaults.longPress[ch]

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
                        }
                    } else {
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
                                            longText = "⏱${localizedPreviewKeycapBadge(longSpec, appLang)}",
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
                                longText = "⏱${localizedPreviewKeycapBadge(spLong, appLang)}",
                                isModified = spModified,
                                onClick = { editingT9Key = '0' },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                            )
                        }
                    }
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
                val newJson = if (KeyGestureConfigCodec.isCustomized(updatedProfile)) {
                    KeyGestureConfigCodec.toDeltaJson(updatedProfile)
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

@OptIn(ExperimentalLayoutApi::class)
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
    val appLang = LocalAppLanguage.current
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

    fun buildSpec(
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
                            onClick = { gestureTab = 0 },
                            modifier = Modifier.weight(1f)
                        )
                        StudioSubTabPill(
                            title = tr("↓ 下滑", "↓ Down", "↓ 下滑"),
                            selected = gestureTab == 1,
                            onClick = { gestureTab = 1 },
                            modifier = Modifier.weight(1f)
                        )
                        StudioSubTabPill(
                            title = tr("⏱ 长按", "⏱ Hold", "⏱ 長按"),
                            selected = gestureTab == 2,
                            onClick = { gestureTab = 2 },
                            modifier = Modifier.weight(1f)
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

                fun setKind(k: KeyGestureActionKind) {
                    when (gestureTab) {
                        0 -> upKind = k
                        1 -> downKind = k
                        else -> longKind = k
                    }
                }
                fun setText(v: String) {
                    when (gestureTab) {
                        0 -> upText = v
                        1 -> downText = v
                        else -> longText = v
                    }
                }
                fun setRight(v: String) {
                    when (gestureTab) {
                        0 -> upRightText = v
                        1 -> downRightText = v
                        else -> longRightText = v
                    }
                }
                fun setLabel(v: String) {
                    when (gestureTab) {
                        0 -> upLabel = v
                        1 -> downLabel = v
                        else -> longLabel = v
                    }
                }
                fun setShortcut(v: String) {
                    when (gestureTab) {
                        0 -> upShortcut = v
                        1 -> downShortcut = v
                        else -> longShortcut = v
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

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    availableOptions.forEach { kind ->
                        FilterChip(
                            selected = activeKind == kind,
                            onClick = { setKind(kind) },
                            label = { Text(kind.titleFor(appLang), fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                when (activeKind) {
                    KeyGestureActionKind.COMMIT_TEXT -> {
                        OutlinedTextField(
                            value = activeText,
                            onValueChange = { setText(it) },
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
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            presetChips.forEach { (presetLbl, presetVal, defaultBadge) ->
                                OutlinedButton(
                                    onClick = {
                                        setText(presetVal)
                                        setLabel(defaultBadge.take(4))
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(presetLbl, fontSize = 11.sp)
                                }
                            }
                        }
                        OutlinedTextField(
                            value = activeLabel,
                            onValueChange = { setLabel(it.take(4)) },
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
                                onValueChange = { setText(it) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                label = { Text(tr("左符号", "Left", "左符號")) },
                                placeholder = { Text(tr("如 「", "e.g. [", "如 「")) }
                            )
                            OutlinedTextField(
                                value = activeRight,
                                onValueChange = { setRight(it) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                label = { Text(tr("右符号", "Right", "右符號")) },
                                placeholder = { Text(tr("如 」", "e.g. ]", "如 」")) }
                            )
                        }
                        OutlinedTextField(
                            value = activeLabel,
                            onValueChange = { setLabel(it.take(4)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            label = { Text(tr("键帽角标（选填）", "Keycap Badge (optional)", "鍵帽角標（選填）")) }
                        )
                    }
                    KeyGestureActionKind.EDITOR_SHORTCUT -> {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            EditorShortcutOption.entries.forEach { opt ->
                                FilterChip(
                                    selected = activeShortcut == opt.wireName,
                                    onClick = {
                                        setShortcut(opt.wireName)
                                        setLabel(
                                            when (opt) {
                                                EditorShortcutOption.SELECT_ALL -> AppStrings.pick(appLang, "全", "All", "全")
                                                EditorShortcutOption.CUT -> AppStrings.pick(appLang, "剪", "Cut", "剪")
                                                EditorShortcutOption.COPY -> AppStrings.pick(appLang, "复", "Cpy", "複")
                                                EditorShortcutOption.PASTE -> AppStrings.pick(appLang, "粘", "Pst", "貼")
                                            }
                                        )
                                    },
                                    label = { Text(opt.labelFor(appLang)) }
                                )
                            }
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
                    KeyGestureActionKind.NONE -> {
                        Text(
                            text = tr(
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
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalUp = buildSpec(upKind, upText, upRightText, upLabel, upShortcut)
                    val finalDown = buildSpec(downKind, downText, downRightText, downLabel, downShortcut)
                    val finalLong = buildSpec(longKind, longText, longRightText, longLabel, longShortcut)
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
