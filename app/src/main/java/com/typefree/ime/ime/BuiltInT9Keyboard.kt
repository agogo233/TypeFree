package com.typefree.ime.ime

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import android.view.HapticFeedbackConstants
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.typefree.ime.data.ExpressionTab
import com.typefree.ime.data.KeycapBadgeMode
import com.typefree.ime.data.SpaceLongPressAction
import com.typefree.ime.i18n.tr
import com.typefree.ime.ui.components.TypeFreeIcons
import com.typefree.ime.ui.theme.LocalTypeFreeKeyboardPalette
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class T9KeyboardLayer {
    MAIN,
    NUMBER,
    HORIZONTAL_NUM_SYM,
    SYMBOL
}

private data class T9KeySpec(
    val digit: String,
    val letters: String,
    val isDelimiterKey: Boolean = false
)

private data class T9PopupPreview(
    val token: Long,
    val label: String,
    val centerXInRootPx: Float,
    val keyTopInRootPx: Float
)

internal data class T9LongPressStripState(
    val keyDigit: String,
    val options: List<String>,
    val defaultIndex: Int,
    val selectedIndex: Int,
    val anchorCenterXInRootPx: Float,
    val keyTopInRootPx: Float
)

internal object T9LongPressStripHelper {
    /**
     * Builds symmetric `[UPPER..., digit, lower...]` options for T9 letter keys `2..9`:
     * e.g. `2 / ABC` -> `(["A", "B", "C", "2", "a", "b", "c"], defaultIndex = 3)`.
     * Releasing without horizontal slide selects the center digit; sliding left selects
     * uppercase letters; sliding right selects lowercase letters.
     */
    fun buildLetterStripOptions(digit: String, letters: String): Pair<List<String>, Int> {
        val cleanLetters = letters.trim()
        val upper = cleanLetters.uppercase().map { it.toString() }
        val lower = cleanLetters.lowercase().map { it.toString() }
        val options = ArrayList<String>(upper.size + 1 + lower.size)
        options.addAll(upper)
        options.add(digit)
        options.addAll(lower)
        return options to upper.size
    }

    /**
     * Maps horizontal finger displacement [dxPx] from touch-down to the strip item index,
     * keeping a natural `±0.5 * stepPx` center deadzone on [defaultIndex].
     */
    fun computeSelectedIndex(
        dxPx: Float,
        stepPx: Float,
        defaultIndex: Int,
        optionCount: Int
    ): Int {
        if (optionCount <= 0) return 0
        val safeDefault = defaultIndex.coerceIn(0, optionCount - 1)
        if (stepPx <= 0f) return safeDefault
        val stepOffset = (dxPx / stepPx).roundToInt()
        return (safeDefault + stepOffset).coerceIn(0, optionCount - 1)
    }

    /**
     * Positions the strip horizontally so the [defaultIndex] pivot cell centers over
     * [anchorCenterXInRootPx], clamped within `[marginPx, rootWidthPx - stripWidthPx - marginPx]`.
     */
    fun computeStripLeftPx(
        anchorCenterXInRootPx: Float,
        defaultIndex: Int,
        cellWidthPx: Float,
        horizPadPx: Float,
        stripWidthPx: Float,
        rootWidthPx: Float,
        marginPx: Float
    ): Float {
        val pivotCenterInStrip = horizPadPx + (defaultIndex + 0.5f) * cellWidthPx
        val rawLeft = anchorCenterXInRootPx - pivotCenterInStrip
        val maxLeft = (rootWidthPx - stripWidthPx - marginPx).coerceAtLeast(marginPx)
        return rawLeft.coerceIn(marginPx, maxLeft)
    }
}

internal fun computeOpticalHorizontalCenterOffsetPx(
    label: String,
    fontSizePx: Float
): Float {
    if (label.isEmpty() || fontSizePx <= 0f) return 0f
    val measuredOffset = runCatching {
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSizePx
        }
        val advance = paint.measureText(label)
        val bounds = android.graphics.Rect()
        paint.getTextBounds(label, 0, label.length, bounds)
        if (advance > 0f && bounds.width() > 0) {
            val advanceCenter = advance * 0.5f
            val inkCenter = (bounds.left + bounds.right) * 0.5f
            (advanceCenter - inkCenter).coerceIn(-fontSizePx * 0.42f, fontSizePx * 0.42f)
        } else {
            null
        }
    }.getOrNull()
    if (measuredOffset != null) return measuredOffset

    // Fallback for JVM unit tests where android.graphics.Paint returns 0
    return when (label) {
        "，", "。", "、", "：", "；" -> fontSizePx * 0.24f
        else -> 0f
    }
}

@Composable
internal fun T93dRailKeycapItem(
    label: String,
    keyId: String,
    fontSize: androidx.compose.ui.unit.TextUnit,
    isHighlighted: Boolean,
    applyOpticalSymbolCenter: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val density = LocalDensity.current
    val hostView = LocalView.current
    val keyFeedback = LocalKeyFeedbackTrigger.current
    val interactionSource = remember(keyId) { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { ev ->
            if (ev is PressInteraction.Press) {
                keyFeedback.onTouchFeedback(HapticTier.ALPHA_KEY, hostView, KeySoundType.STANDARD, true)
            }
        }
    }

    val fontSizePx = with(density) { fontSize.toPx() }
    val opticalDxPx = remember(label, fontSizePx, applyOpticalSymbolCenter) {
        if (applyOpticalSymbolCenter) computeOpticalHorizontalCenterOffsetPx(label, fontSizePx) else 0f
    }

    val faceColor = when {
        pressed -> palette.capsuleSelectedBg
        isHighlighted -> palette.primaryMicSolid.copy(alpha = if (palette.isDark) 0.28f else 0.18f)
        else -> palette.keyCapSecondaryBg
    }
    val borderColor = when {
        isHighlighted -> palette.primaryMicSolid.copy(alpha = 0.65f)
        else -> palette.keyBorder.copy(alpha = 0.7f)
    }
    val labelColor = if (isHighlighted) palette.primaryMicSolid else palette.keyTextPrimary

    Box(
        modifier = modifier
            .padding(horizontal = T9_CELL_PAD, vertical = LocalKeyboardMetrics.current.keyRowVerticalPad)
            .graphicsLayer {
                val s = if (pressed) 0.965f else 1f
                scaleX = s
                scaleY = s
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(T9_KEY_CORNER))
                .background(palette.keyShadow)
                .padding(bottom = T9_KEY_RIM)
                .clip(RoundedCornerShape(T9_KEY_CORNER))
                .background(faceColor)
                .border(0.6.dp, borderColor, RoundedCornerShape(T9_KEY_CORNER))
        ) {
            Text(
                text = label,
                fontSize = fontSize,
                fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .graphicsLayer { translationX = opticalDxPx }
            )
        }
    }
}

private val T9_GRID_ROWS: List<List<T9KeySpec>> = listOf(
    listOf(
        T9KeySpec(digit = "1", letters = "分词", isDelimiterKey = true),
        T9KeySpec(digit = "2", letters = "ABC"),
        T9KeySpec(digit = "3", letters = "DEF")
    ),
    listOf(
        T9KeySpec(digit = "4", letters = "GHI"),
        T9KeySpec(digit = "5", letters = "JKL"),
        T9KeySpec(digit = "6", letters = "MNO")
    ),
    listOf(
        T9KeySpec(digit = "7", letters = "PQRS"),
        T9KeySpec(digit = "8", letters = "TUV"),
        T9KeySpec(digit = "9", letters = "WXYZ")
    )
)

internal val T9_IDLE_PUNCTUATIONS: List<Pair<String, String?>> = listOf(
    "，" to null,
    "。" to null,
    "@" to null,
    "/" to null,
    "？" to null,
    "！" to null,
    "、" to null,
    "：" to null,
    "；" to null,
    "……" to null,
    "“”" to "“|”",
    "（）" to "（|）",
    "—" to null
)

private val T9_HORIZ_NUM_ROW_1 = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
private val T9_HORIZ_NUM_ROW_2 = listOf("@", "#", "$", "%", "*", "-", "+", "(", ")", "/")
private val T9_HORIZ_NUM_ROW_3 = listOf(";", "=", "？", "！", ":", "\"", "'")

private val T9_SYMBOL_PAGE_1: List<List<String>> = listOf(
    listOf("，", "。", "？", "！", "、", "：", "；"),
    listOf("“", "”", "（", "）", "《", "》", "【"),
    listOf("】", "……", "——", "~", "@", "#", "¥")
)

private val T9_SYMBOL_PAGE_2: List<List<String>> = listOf(
    listOf(",", ".", "?", "!", "/", ":", ";"),
    listOf("\"", "'", "(", ")", "[", "]", "{"),
    listOf("}", "+", "-", "*", "=", "%", "$")
)

private val T9_CELL_PAD = 1.8.dp
private val T9_KEY_CORNER = 7.5.dp
private val T9_KEY_RIM = 1.25.dp

/**
 * TypeFree v3.8 Built-in 9-Key Chinese Pinyin (T9) Keyboard + 3x4 Telephone Number Pad + Symbol Pad.
 *
 * Fits inside the exact [LocalKeyboardMetrics] height frame (`0px` WindowInsets shift):
 * - Left rail (Row 1–3): scrollable quick punctuation when idle; live Pinyin syllable filter when composing.
 * - Center 3×3 (Row 1–3): `1 分词` + `2 ABC`..`9 WXYZ` (tap for T9 pinyin, swipe-up or long-press for digit `1..9`).
 * - Right rail: Row 1 Backspace (repeat + swipe-up undo), Row 2 Reset (`重输`) when composing or Voice (`语音`) when idle,
 *   Row 3–4 double-height Send / Enter key.
 * - Bottom row (Left + Center): `符号`, `123`, `空格` (with horizontal cursor slide), `中/英` (switches to 26-key English).
 */
@Composable
fun BuiltInT9Keyboard(
    enterActionInfo: EnterActionInfo,
    isComposing: Boolean,
    composingCode: String,
    t9Syllables: List<String>,
    onCommitChar: (String) -> Unit,
    onCommitSecondarySymbol: (String) -> Unit,
    onInsertPairedSymbol: (String, String) -> Unit,
    onSelectT9Syllable: (String) -> Unit,
    onMoveCursorByStep: (Int) -> Unit,
    onInsertSpace: () -> Unit,
    onToggleLanguageMode: () -> Unit,
    onClearComposing: () -> Unit,
    onFlushComposingBeforeLayerSwitch: () -> Unit,
    onBackspace: () -> Unit,
    onBackspaceRepeat: (Int) -> Unit = { onBackspace() },
    onSwipeUpBackspaceUndo: () -> Unit,
    onSwipeDownBackspaceUndo: () -> Unit = onSwipeUpBackspaceUndo,
    swipeUpBackspaceBadge: String = "",
    swipeDownBackspaceBadge: String = "",
    onEnterOrNewline: () -> Unit,
    onSwitchToVoice: () -> Unit,
    onHideKeyboard: () -> Unit = {},
    onTapKey1IdlePunctuation: () -> Unit = { onCommitSecondarySymbol("，") },
    spaceLongPressAction: SpaceLongPressAction = SpaceLongPressAction.VOICE_HOLD,
    isInPlaceVoiceActive: Boolean = false,
    onHoldStartInPlaceVoice: () -> Unit = {},
    onHoldReleaseInPlaceVoice: () -> Unit = {},
    onOpenExpressionPanel: ((ExpressionTab) -> Unit)? = null,
    inputSessionToken: Int = 0,
    showKeyPopupPreview: Boolean = true,
    showNumberRow: Boolean = false,
    t9KeyGestureProfile: T9KeyGestureProfile? = null,
    keycapBadgeMode: KeycapBadgeMode = KeycapBadgeMode.SWIPE_UP,
    onTriggerKeyGesture: ((KeyGestureBinding) -> Unit)? = null,
    modifier: Modifier = Modifier,
    languageKeyAlignment: LanguageKeyAlignment = LanguageKeyAlignment.LEFT_ALIGNED,
    onNumberLayerStateChanged: (isNumberLayer: Boolean, isNineGrid: Boolean) -> Unit = { _, _ -> },
    autoPopNineGridNumberPad: Boolean = false,
    externalNineGridOverride: Boolean? = null,
    leftRailSymbols: List<String> = com.typefree.ime.data.T9LeftRailSymbols.DEFAULT_T9_SYMBOLS,
    nineGridSideSymbols: List<String> = com.typefree.ime.data.T9LeftRailSymbols.DEFAULT_NINE_GRID_SYMBOLS
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    var activeLayer by remember {
        mutableStateOf(if (autoPopNineGridNumberPad) T9KeyboardLayer.NUMBER else T9KeyboardLayer.MAIN)
    }
    var isMoreSymbols by remember { mutableStateOf(false) }
    var preferNineGridInT9 by remember { mutableStateOf(true) }
    val currentOnNumberLayerStateChanged by rememberUpdatedState(onNumberLayerStateChanged)

    var rootOriginInWindow by remember { mutableStateOf(Offset.Zero) }
    var rootSizePx by remember { mutableStateOf(IntSize.Zero) }
    var previewSeq by remember { mutableLongStateOf(0L) }
    var activePopup by remember { mutableStateOf<T9PopupPreview?>(null) }
    var activeLongPressStrip by remember { mutableStateOf<T9LongPressStripState?>(null) }

    LaunchedEffect(inputSessionToken, autoPopNineGridNumberPad) {
        activeLayer = if (autoPopNineGridNumberPad) T9KeyboardLayer.NUMBER else T9KeyboardLayer.MAIN
        isMoreSymbols = false
        activePopup = null
        activeLongPressStrip = null
    }

    LaunchedEffect(externalNineGridOverride) {
        if (externalNineGridOverride != null &&
            (activeLayer == T9KeyboardLayer.NUMBER || activeLayer == T9KeyboardLayer.HORIZONTAL_NUM_SYM)
        ) {
            isMoreSymbols = false
            preferNineGridInT9 = externalNineGridOverride
            activeLayer = if (externalNineGridOverride) {
                T9KeyboardLayer.NUMBER
            } else {
                T9KeyboardLayer.HORIZONTAL_NUM_SYM
            }
        }
    }

    LaunchedEffect(activeLayer) {
        val isNumLayer = activeLayer == T9KeyboardLayer.NUMBER ||
            activeLayer == T9KeyboardLayer.HORIZONTAL_NUM_SYM
        currentOnNumberLayerStateChanged(isNumLayer, activeLayer == T9KeyboardLayer.NUMBER)
    }

    val showPreview: (String, Float, Float) -> Long = { label, cx, top ->
        val token = ++previewSeq
        if (showKeyPopupPreview && label.isNotBlank()) {
            activePopup = T9PopupPreview(token, label, cx, top)
        }
        token
    }
    val hidePreview: (Long) -> Unit = { token ->
        if (activePopup?.token == token) {
            activePopup = null
        }
    }
    val effectiveT9Profile = t9KeyGestureProfile ?: remember { KeyGestureConfig.defaultT9Profile() }
    fun executeT9Gesture(binding: KeyGestureBinding) {
        if (!binding.isEnabled) return
        if (onTriggerKeyGesture != null) {
            onTriggerKeyGesture(binding)
            return
        }
        when (binding.type) {
            KeyGestureActionType.NONE,
            KeyGestureActionType.T9_LETTER_STRIP,
            KeyGestureActionType.SPACE_DEFAULT_HOLD,
            KeyGestureActionType.REPEAT_LAST,
            KeyGestureActionType.EDITOR_SHORTCUT -> Unit
            KeyGestureActionType.HIDE_KEYBOARD -> onHideKeyboard()
            KeyGestureActionType.COMMIT_TEXT,
            KeyGestureActionType.DUAL_LOOKUP_OCUL -> if (binding.text.isNotEmpty()) {
                onCommitSecondarySymbol(binding.text)
            }
            KeyGestureActionType.COMMIT_PAIRED -> onInsertPairedSymbol(binding.text, binding.rightText)
            KeyGestureActionType.UNDO_LAST -> onSwipeDownBackspaceUndo()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                rootOriginInWindow = coords.positionInWindow()
                rootSizePx = coords.size
            }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (showNumberRow && activeLayer != T9KeyboardLayer.NUMBER && activeLayer != T9KeyboardLayer.HORIZONTAL_NUM_SYM) {
                T9TopNumberRow(
                    rootOriginInWindow = rootOriginInWindow,
                    onShowPreview = showPreview,
                    onHidePreview = hidePreview,
                    onCommitDigit = onCommitSecondarySymbol,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.80f)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(4.00f)
            ) {
        when (activeLayer) {
            T9KeyboardLayer.MAIN -> {
                T9MainPad(
                    enterActionInfo = enterActionInfo,
                    isComposing = isComposing,
                    composingCode = composingCode,
                    t9Syllables = t9Syllables,
                    rootOriginInWindow = rootOriginInWindow,
                    onShowPreview = showPreview,
                    onHidePreview = hidePreview,
                    onUpdateLongPressStrip = { activeLongPressStrip = it },
                    onCommitChar = onCommitChar,
                    onCommitSecondarySymbol = onCommitSecondarySymbol,
                    onInsertPairedSymbol = onInsertPairedSymbol,
                    onSelectT9Syllable = onSelectT9Syllable,
                    onMoveCursorByStep = onMoveCursorByStep,
                    onInsertSpace = onInsertSpace,
                    onToggleLanguageMode = onToggleLanguageMode,
                    onClearComposing = onClearComposing,
                    onOpenNumberLayer = {
                        if (isComposing) onFlushComposingBeforeLayerSwitch()
                        activeLayer = if (preferNineGridInT9) {
                            T9KeyboardLayer.NUMBER
                        } else {
                            T9KeyboardLayer.HORIZONTAL_NUM_SYM
                        }
                    },
                    onOpenSymbolLayer = {
                        if (isComposing) onFlushComposingBeforeLayerSwitch()
                        if (onOpenExpressionPanel != null) {
                            onOpenExpressionPanel(ExpressionTab.SYMBOL)
                        } else {
                            isMoreSymbols = false
                            activeLayer = T9KeyboardLayer.SYMBOL
                        }
                    },
                    onOpenEmojiPanel = {
                        if (isComposing) onFlushComposingBeforeLayerSwitch()
                        if (onOpenExpressionPanel != null) {
                            onOpenExpressionPanel(ExpressionTab.EMOJI)
                        } else {
                            isMoreSymbols = false
                            activeLayer = T9KeyboardLayer.SYMBOL
                        }
                    },
                    onBackspace = onBackspace,
                    onBackspaceRepeat = onBackspaceRepeat,
                    onSwipeUpBackspaceUndo = onSwipeUpBackspaceUndo,
                    onSwipeDownBackspaceUndo = onSwipeDownBackspaceUndo,
                    swipeUpBackspaceBadge = swipeUpBackspaceBadge,
                    swipeDownBackspaceBadge = swipeDownBackspaceBadge,
                    onEnterOrNewline = onEnterOrNewline,
                    onSwitchToVoice = onSwitchToVoice,
                    onTapKey1IdlePunctuation = onTapKey1IdlePunctuation,
                    spaceLongPressAction = spaceLongPressAction,
                    isInPlaceVoiceActive = isInPlaceVoiceActive,
                    onHoldStartInPlaceVoice = onHoldStartInPlaceVoice,
                    onHoldReleaseInPlaceVoice = onHoldReleaseInPlaceVoice,
                    t9GestureProfile = effectiveT9Profile,
                    keycapBadgeMode = keycapBadgeMode,
                    onExecuteKeyGesture = ::executeT9Gesture,
                    languageKeyAlignment = languageKeyAlignment,
                    leftRailSymbols = leftRailSymbols
                )
            }

            T9KeyboardLayer.NUMBER -> {
                SharedNineGridNumberPad(
                    enterActionInfo = enterActionInfo,
                    onCommitDigitOrSymbol = onCommitSecondarySymbol,
                    onInsertSpace = onInsertSpace,
                    onMoveCursorByStep = onMoveCursorByStep,
                    onBackspace = onBackspace,
                    onSwipeUpBackspaceUndo = onSwipeUpBackspaceUndo,
                    onSwipeDownBackspaceUndo = onSwipeDownBackspaceUndo,
                    swipeUpBackspaceBadge = swipeUpBackspaceBadge.ifEmpty { null },
                    swipeDownBackspaceBadge = swipeDownBackspaceBadge.ifEmpty { null },
                    sideSymbols = nineGridSideSymbols,
                    onInsertPairedSymbol = onInsertPairedSymbol,
                    onEnterOrNewline = onEnterOrNewline,
                    onReturnToMain = {
                        activeLayer = T9KeyboardLayer.MAIN
                    },
                    onSwitchToHorizontalSymbols = {
                        isMoreSymbols = false
                        preferNineGridInT9 = false
                        activeLayer = T9KeyboardLayer.HORIZONTAL_NUM_SYM
                    },
                    onOpenEmojiPanel = {
                        activeLayer = T9KeyboardLayer.MAIN
                        onOpenExpressionPanel?.invoke(ExpressionTab.EMOJI)
                    },
                    onOpenSymbolPanel = {
                        activeLayer = T9KeyboardLayer.MAIN
                        if (onOpenExpressionPanel != null) {
                            onOpenExpressionPanel(ExpressionTab.SYMBOL)
                        } else {
                            isMoreSymbols = false
                            activeLayer = T9KeyboardLayer.SYMBOL
                        }
                    }
                )
            }

            T9KeyboardLayer.HORIZONTAL_NUM_SYM -> {
                T9HorizontalNumSymPad(
                    enterActionInfo = enterActionInfo,
                    rootOriginInWindow = rootOriginInWindow,
                    onShowPreview = showPreview,
                    onHidePreview = hidePreview,
                    onCommitSymbol = onCommitSecondarySymbol,
                    onInsertSpace = onInsertSpace,
                    onMoveCursorByStep = onMoveCursorByStep,
                    onBackspace = onBackspace,
                    onBackspaceRepeat = onBackspaceRepeat,
                    onSwipeUpBackspaceAction = onSwipeUpBackspaceUndo,
                    onSwipeDownBackspaceAction = onSwipeDownBackspaceUndo,
                    swipeUpBackspaceBadge = swipeUpBackspaceBadge,
                    swipeDownBackspaceBadge = swipeDownBackspaceBadge,
                    spaceLongPressAction = spaceLongPressAction,
                    isInPlaceVoiceActive = isInPlaceVoiceActive,
                    onHoldStartInPlaceVoice = onHoldStartInPlaceVoice,
                    onHoldReleaseInPlaceVoice = onHoldReleaseInPlaceVoice,
                    onEnterOrNewline = onEnterOrNewline,
                    onReturnToMain = {
                        activeLayer = T9KeyboardLayer.MAIN
                    },
                    onOpenEmojiPanel = {
                        activeLayer = T9KeyboardLayer.MAIN
                        if (onOpenExpressionPanel != null) {
                            onOpenExpressionPanel(ExpressionTab.EMOJI)
                        } else {
                            isMoreSymbols = false
                            activeLayer = T9KeyboardLayer.SYMBOL
                        }
                    },
                    onOpenSymbolPanel = {
                        activeLayer = T9KeyboardLayer.MAIN
                        if (onOpenExpressionPanel != null) {
                            onOpenExpressionPanel(ExpressionTab.SYMBOL)
                        } else {
                            isMoreSymbols = false
                            activeLayer = T9KeyboardLayer.SYMBOL
                        }
                    }
                )
            }

            T9KeyboardLayer.SYMBOL -> {
                T9SymbolPad(
                    enterActionInfo = enterActionInfo,
                    isMoreSymbols = isMoreSymbols,
                    onToggleMoreSymbols = { isMoreSymbols = !isMoreSymbols },
                    onCommitSymbol = { sym ->
                        onCommitSecondarySymbol(sym)
                    },
                    onInsertSpace = onInsertSpace,
                    onBackspace = onBackspace,
                    onSwipeUpBackspaceAction = onSwipeUpBackspaceUndo,
                    onSwipeDownBackspaceAction = onSwipeDownBackspaceUndo,
                    swipeUpBackspaceBadge = swipeUpBackspaceBadge,
                    swipeDownBackspaceBadge = swipeDownBackspaceBadge,
                    onEnterOrNewline = onEnterOrNewline,
                    onReturnToMain = {
                        activeLayer = T9KeyboardLayer.MAIN
                    }
                )
            }
        }
            }
        }

        val strip = activeLongPressStrip
        val popup = activePopup
        if (strip != null && rootSizePx.width > 0) {
            val density = LocalDensity.current
            val cellWidthDp = if (strip.options.size >= 9) 30.dp else 33.dp
            val horizPadDp = 5.dp
            val stripHeightDp = 48.dp
            val cellWidthPx = with(density) { cellWidthDp.toPx() }
            val horizPadPx = with(density) { horizPadDp.toPx() }
            val stripWidthDp = horizPadDp * 2 + cellWidthDp * strip.options.size
            val stripWidthPx = with(density) { stripWidthDp.toPx() }
            val stripHeightPx = with(density) { stripHeightDp.toPx() }
            val liftPx = with(density) { 8.dp.toPx() }
            val marginPx = with(density) { 6.dp.toPx() }
            val minOverhangYPx = -with(density) { 42.dp.toPx() }
            val xPx = T9LongPressStripHelper.computeStripLeftPx(
                anchorCenterXInRootPx = strip.anchorCenterXInRootPx,
                defaultIndex = strip.defaultIndex,
                cellWidthPx = cellWidthPx,
                horizPadPx = horizPadPx,
                stripWidthPx = stripWidthPx,
                rootWidthPx = rootSizePx.width.toFloat(),
                marginPx = marginPx
            )
            val yPx = (strip.keyTopInRootPx - stripHeightPx - liftPx).coerceAtLeast(minOverhangYPx)

            Row(
                modifier = Modifier
                    .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
                    .size(width = stripWidthDp, height = stripHeightDp)
                    .zIndex(25f)
                    .shadow(8.dp, RoundedCornerShape(12.dp))
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.keyPopupBg)
                    .border(1.dp, palette.keyBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = horizPadDp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                strip.options.forEachIndexed { idx, opt ->
                    val isSelected = idx == strip.selectedIndex
                    val isCenterDigit = idx == strip.defaultIndex
                    val cellBg = when {
                        isSelected -> palette.primaryMicSolid
                        isCenterDigit -> palette.keyCapSecondaryBg.copy(alpha = 0.72f)
                        else -> Color.Transparent
                    }
                    val cellFg = when {
                        isSelected -> palette.onPrimaryMic
                        isCenterDigit -> palette.primaryMicSolid
                        else -> palette.keyTextPrimary
                    }
                    Box(
                        modifier = Modifier
                            .width(cellWidthDp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .background(cellBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = opt,
                            fontSize = if (isSelected) 21.sp else 19.sp,
                            fontWeight = when {
                                isSelected -> FontWeight.Bold
                                isCenterDigit -> FontWeight.SemiBold
                                else -> FontWeight.Medium
                            },
                            color = cellFg,
                            maxLines = 1,
                            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                        )
                    }
                }
            }
        } else if (popup != null && rootSizePx.width > 0) {
            val density = LocalDensity.current
            val popupW = with(density) { 46.dp.toPx() }
            val popupH = with(density) { 48.dp.toPx() }
            val liftPx = with(density) { 10.dp.toPx() }
            val minOverhangYPx = -with(density) { 42.dp.toPx() }
            val xPx = (popup.centerXInRootPx - popupW / 2f)
                .coerceIn(4f, (rootSizePx.width - popupW - 4f).coerceAtLeast(4f))
            val yPx = (popup.keyTopInRootPx - popupH - liftPx).coerceAtLeast(minOverhangYPx)

            Box(
                modifier = Modifier
                    .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
                    .size(width = 46.dp, height = 48.dp)
                    .zIndex(20f)
                    .shadow(6.dp, RoundedCornerShape(10.dp))
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.keyPopupBg)
                    .border(1.dp, palette.keyBorder, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = popup.label,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.keyTextPrimary,
                    maxLines = 1,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                )
            }
        }
    }
}

@Composable
private fun T9MainPad(
    enterActionInfo: EnterActionInfo,
    isComposing: Boolean,
    composingCode: String,
    t9Syllables: List<String>,
    rootOriginInWindow: Offset,
    onShowPreview: (String, Float, Float) -> Long,
    onHidePreview: (Long) -> Unit,
    onUpdateLongPressStrip: (T9LongPressStripState?) -> Unit = {},
    onCommitChar: (String) -> Unit,
    onCommitSecondarySymbol: (String) -> Unit,
    onInsertPairedSymbol: (String, String) -> Unit,
    onSelectT9Syllable: (String) -> Unit,
    onMoveCursorByStep: (Int) -> Unit,
    onInsertSpace: () -> Unit,
    onToggleLanguageMode: () -> Unit,
    onClearComposing: () -> Unit,
    onOpenNumberLayer: () -> Unit,
    onOpenSymbolLayer: () -> Unit,
    onOpenEmojiPanel: () -> Unit,
    onBackspace: () -> Unit,
    onBackspaceRepeat: (Int) -> Unit = { onBackspace() },
    onSwipeUpBackspaceUndo: () -> Unit,
    onSwipeDownBackspaceUndo: () -> Unit = onSwipeUpBackspaceUndo,
    swipeUpBackspaceBadge: String = "",
    swipeDownBackspaceBadge: String = "",
    onEnterOrNewline: () -> Unit,
    onSwitchToVoice: () -> Unit,
    onTapKey1IdlePunctuation: () -> Unit,
    spaceLongPressAction: SpaceLongPressAction,
    isInPlaceVoiceActive: Boolean,
    onHoldStartInPlaceVoice: () -> Unit,
    onHoldReleaseInPlaceVoice: () -> Unit,
    t9GestureProfile: T9KeyGestureProfile = KeyGestureConfig.defaultT9Profile(),
    keycapBadgeMode: KeycapBadgeMode = KeycapBadgeMode.SWIPE_UP,
    onExecuteKeyGesture: (KeyGestureBinding) -> Unit = {},
    languageKeyAlignment: LanguageKeyAlignment = LanguageKeyAlignment.LEFT_ALIGNED,
    leftRailSymbols: List<String> = com.typefree.ime.data.T9LeftRailSymbols.DEFAULT_T9_SYMBOLS
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val metrics = LocalKeyboardMetrics.current
    val railFontSize = (16.5f * metrics.keyFontScale).sp

    Row(modifier = Modifier.fillMaxSize()) {
        // Left Column: Row 1-3 Scrollable 3D Keycap Rail (Syllables when composing, Punctuation when idle) + Row 4 Symbol key
        Column(
            modifier = Modifier
                .weight(0.92f)
                .fillMaxHeight()
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(3f)
                    .fillMaxWidth()
            ) {
                val itemCellHeight = maxHeight / 4f
                if (isComposing && t9Syllables.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        itemsIndexed(
                            items = t9Syllables,
                            key = { idx, syl -> "syl_${idx}_$syl" }
                        ) { index, syl ->
                            val isPrimary = index == 0
                            T93dRailKeycapItem(
                                label = syl,
                                keyId = "t9_syl_$index",
                                fontSize = (14.5f * metrics.keyFontScale).sp,
                                isHighlighted = isPrimary,
                                applyOpticalSymbolCenter = false,
                                onClick = { onSelectT9Syllable(syl) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(itemCellHeight)
                            )
                        }
                    }
                } else {
                    val resolvedLeftSymbols = leftRailSymbols.ifEmpty {
                        com.typefree.ime.data.T9LeftRailSymbols.DEFAULT_T9_SYMBOLS
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        itemsIndexed(
                            items = resolvedLeftSymbols,
                            key = { idx, label -> "punct_${idx}_$label" }
                        ) { index, label ->
                            val paired = com.typefree.ime.data.T9LeftRailSymbols.resolvePairedParts(label)
                            T93dRailKeycapItem(
                                label = label,
                                keyId = "t9_punct_$index",
                                fontSize = railFontSize,
                                isHighlighted = false,
                                applyOpticalSymbolCenter = true,
                                onClick = {
                                    if (paired != null) {
                                        onInsertPairedSymbol(paired.first, paired.second)
                                    } else if (label == "/") {
                                        onCommitChar("/")
                                    } else {
                                        onCommitSecondarySymbol(label)
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(itemCellHeight)
                            )
                        }
                    }
                }
            }

            if (languageKeyAlignment == LanguageKeyAlignment.LEFT_ALIGNED) {
                T9SymbolEmojiKey(
                    label = "123",
                    topBadge = "↑☺",
                    containerColor = palette.keyCapSecondaryBg,
                    contentColor = palette.keyTextPrimary,
                    onTap = onOpenNumberLayer,
                    onOpenEmoji = onOpenEmojiPanel,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            } else {
                T9SymbolEmojiKey(
                    label = tr("符号", "Sym", "符號"),
                    topBadge = "",
                    containerColor = palette.keyCapSecondaryBg,
                    contentColor = palette.keyTextPrimary,
                    onTap = onOpenSymbolLayer,
                    onOpenEmoji = onOpenEmojiPanel,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }
        }

        // Center Column: 3×3 T9 Grid + Bottom Row (`123`, `空格`, `中/英`)
        Column(
            modifier = Modifier
                .weight(3.15f)
                .fillMaxHeight()
        ) {
            T9_GRID_ROWS.forEach { rowKeys ->
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    rowKeys.forEach { spec ->
                        val digitChar = spec.digit.first()
                        T9DigitCharKey(
                            spec = spec,
                            isComposing = isComposing,
                            rootOriginInWindow = rootOriginInWindow,
                            onShowPreview = onShowPreview,
                            onHidePreview = onHidePreview,
                            onUpdateLongPressStrip = onUpdateLongPressStrip,
                            swipeUpBinding = t9GestureProfile.resolveSwipeUp(digitChar),
                            swipeDownBinding = t9GestureProfile.resolveSwipeDown(digitChar),
                            longPressBinding = t9GestureProfile.resolveLongPress(digitChar),
                            keycapBadgeMode = keycapBadgeMode,
                            onExecuteGesture = onExecuteKeyGesture,
                            onTap = {
                                if (spec.isDelimiterKey) {
                                    if (isComposing) {
                                        onCommitChar("'")
                                    } else {
                                        onTapKey1IdlePunctuation()
                                    }
                                } else {
                                    onCommitChar(spec.digit)
                                }
                            },
                            onSecondaryCommit = { sym ->
                                onCommitSecondarySymbol(sym)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }

            // Bottom Row:
            // - LEFT_ALIGNED (default): `[中/英]` (Slot 2 aligned with 26-key!) + `空格` + `[符号]` (swipe-up Emoji)
            // - RIGHT_ALIGNED: `123` + `空格` + `[中/英]` (right-aligned with 26-key!)
            val spaceSwipeUp = t9GestureProfile.resolveSwipeUp('0')
            val spaceSwipeDown = t9GestureProfile.resolveSwipeDown('0')
            val spaceLongPress = t9GestureProfile.resolveLongPress('0')
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (languageKeyAlignment == LanguageKeyAlignment.LEFT_ALIGNED) {
                    T9ActionKey(
                        label = "中/英",
                        containerColor = palette.keyCapSecondaryBg,
                        contentColor = palette.keyTextPrimary,
                        onClick = onToggleLanguageMode,
                        modifier = Modifier
                            .weight(0.92f)
                            .fillMaxHeight()
                    )
                    T9SpaceKey(
                        label = if (isComposing) "选词" else "九键",
                        isComposing = isComposing,
                        spaceLongPressAction = spaceLongPressAction,
                        isInPlaceVoiceActive = isInPlaceVoiceActive,
                        rootOriginInWindow = rootOriginInWindow,
                        onShowPreview = onShowPreview,
                        onHidePreview = onHidePreview,
                        onTapSpace = onInsertSpace,
                        swipeUpBinding = spaceSwipeUp,
                        swipeDownBinding = spaceSwipeDown,
                        longPressBinding = spaceLongPress,
                        keycapBadgeMode = keycapBadgeMode,
                        onExecuteGesture = onExecuteKeyGesture,
                        onMoveCursorByStep = onMoveCursorByStep,
                        onHoldStartInPlaceVoice = onHoldStartInPlaceVoice,
                        onHoldReleaseInPlaceVoice = onHoldReleaseInPlaceVoice,
                        modifier = Modifier
                            .weight(1.42f)
                            .fillMaxHeight()
                    )
                    T9SymbolEmojiKey(
                        label = tr("符号", "Sym", "符號"),
                        topBadge = "",
                        containerColor = palette.keyCapSecondaryBg,
                        contentColor = palette.keyTextPrimary,
                        onTap = onOpenSymbolLayer,
                        onOpenEmoji = onOpenEmojiPanel,
                        modifier = Modifier
                            .weight(0.86f)
                            .fillMaxHeight()
                    )
                } else {
                    T9ActionKey(
                        label = "123",
                        containerColor = palette.keyCapSecondaryBg,
                        contentColor = palette.keyTextPrimary,
                        consumeUpAck = isComposing,
                        onClick = onOpenNumberLayer,
                        modifier = Modifier
                            .weight(0.92f)
                            .fillMaxHeight()
                    )
                    T9SpaceKey(
                        label = if (isComposing) "选词" else "九键",
                        isComposing = isComposing,
                        spaceLongPressAction = spaceLongPressAction,
                        isInPlaceVoiceActive = isInPlaceVoiceActive,
                        rootOriginInWindow = rootOriginInWindow,
                        onShowPreview = onShowPreview,
                        onHidePreview = onHidePreview,
                        onTapSpace = onInsertSpace,
                        swipeUpBinding = spaceSwipeUp,
                        swipeDownBinding = spaceSwipeDown,
                        longPressBinding = spaceLongPress,
                        keycapBadgeMode = keycapBadgeMode,
                        onExecuteGesture = onExecuteKeyGesture,
                        onMoveCursorByStep = onMoveCursorByStep,
                        onHoldStartInPlaceVoice = onHoldStartInPlaceVoice,
                        onHoldReleaseInPlaceVoice = onHoldReleaseInPlaceVoice,
                        modifier = Modifier
                            .weight(1.42f)
                            .fillMaxHeight()
                    )
                    T9ActionKey(
                        label = "中/英",
                        containerColor = palette.keyCapSecondaryBg,
                        contentColor = palette.keyTextPrimary,
                        onClick = onToggleLanguageMode,
                        modifier = Modifier
                            .weight(0.86f)
                            .fillMaxHeight()
                    )
                }
            }
        }

        // Right Column: Row 1 Backspace + Row 2 Reset (composing) / Emoji (idle, Scheme B) + Row 3-4 Double-Height Enter/Send
        Column(
            modifier = Modifier
                .weight(0.95f)
                .fillMaxHeight()
        ) {
            T9BackspaceKey(
                onBackspace = onBackspace,
                onBackspaceRepeat = onBackspaceRepeat,
                onSwipeUpUndo = onSwipeUpBackspaceUndo,
                onSwipeDownUndo = onSwipeDownBackspaceUndo,
                swipeUpBadge = swipeUpBackspaceBadge,
                swipeDownBadge = swipeDownBackspaceBadge,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )

            if (isComposing && composingCode.isNotEmpty()) {
                T9ActionKey(
                    label = "重输",
                    containerColor = palette.keyCapSecondaryBg,
                    contentColor = palette.keyTextPrimary,
                    onClick = onClearComposing,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            } else {
                T9ActionKey(
                    label = tr("☺ 表情", "☺ Emoji", "☺ 表情"),
                    containerColor = palette.keyCapSecondaryBg,
                    contentColor = palette.keyTextPrimary,
                    fontSizeSp = 13.5f,
                    onClick = onOpenEmojiPanel,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }

            T9ActionKey(
                label = enterActionInfo.label,
                containerColor = palette.primaryMicSolid,
                contentColor = palette.onPrimaryMic,
                fontWeight = FontWeight.Bold,
                onClick = onEnterOrNewline,
                modifier = Modifier
                    .weight(2f)
                    .fillMaxWidth()
            )
        }
    }
}

@Composable
private fun T9HorizontalNumSymPad(
    enterActionInfo: EnterActionInfo,
    rootOriginInWindow: Offset,
    onShowPreview: (String, Float, Float) -> Long,
    onHidePreview: (Long) -> Unit,
    onCommitSymbol: (String) -> Unit,
    onInsertSpace: () -> Unit,
    onMoveCursorByStep: (Int) -> Unit,
    onBackspace: () -> Unit,
    onBackspaceRepeat: (Int) -> Unit = { onBackspace() },
    onSwipeUpBackspaceAction: () -> Unit = {},
    onSwipeDownBackspaceAction: () -> Unit = {},
    swipeUpBackspaceBadge: String = "",
    swipeDownBackspaceBadge: String = "",
    spaceLongPressAction: SpaceLongPressAction = SpaceLongPressAction.VOICE_HOLD,
    isInPlaceVoiceActive: Boolean = false,
    onHoldStartInPlaceVoice: () -> Unit = {},
    onHoldReleaseInPlaceVoice: () -> Unit = {},
    onEnterOrNewline: () -> Unit,
    onReturnToMain: () -> Unit,
    onOpenEmojiPanel: () -> Unit,
    onOpenSymbolPanel: () -> Unit
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val metrics = LocalKeyboardMetrics.current
    val keyFeedback = LocalKeyFeedbackTrigger.current
    val hostView = LocalView.current
    val latestRootOrigin by rememberUpdatedState(rootOriginInWindow)
    val latestShowPreview by rememberUpdatedState(onShowPreview)
    val latestHidePreview by rememberUpdatedState(onHidePreview)

    @Composable
    fun HorizCharKey(
        label: String,
        fontSizeSp: Float = 17.0f,
        modifier: Modifier = Modifier
    ) {
        var pressed by remember { mutableStateOf(false) }
        var keyOriginInWindow by remember { mutableStateOf(Offset.Zero) }
        var keySizePx by remember { mutableStateOf(IntSize.Zero) }
        val latestCommit by rememberUpdatedState(onCommitSymbol)

        Box(
            modifier = modifier
                .onGloballyPositioned { coords ->
                    keyOriginInWindow = coords.positionInWindow()
                    keySizePx = coords.size
                }
                .pointerInput(label) {
                    coroutineScope {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            pressed = true
                            keyFeedback.onTouchFeedback(HapticTier.ALPHA_KEY, hostView, KeySoundType.STANDARD, true)
                            val centerX = (keyOriginInWindow.x - latestRootOrigin.x) + (keySizePx.width / 2f)
                            val topY = keyOriginInWindow.y - latestRootOrigin.y
                            val previewToken = latestShowPreview(label, centerX, topY)
                            var releasedInside = true
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                val pos = change.position
                                releasedInside = pos.x >= -size.width * 0.35f &&
                                    pos.x <= size.width * 1.35f &&
                                    pos.y >= -size.height * 0.45f &&
                                    pos.y <= size.height * 1.45f
                                change.consume()
                            }
                            pressed = false
                            if (releasedInside) {
                                latestCommit(label)
                            }
                            launch {
                                delay(65L)
                                latestHidePreview(previewToken)
                            }
                        }
                    }
                }
                .padding(horizontal = 2.0.dp, vertical = metrics.keyRowVerticalPad)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(T9_KEY_CORNER))
                    .background(palette.keyShadow)
                    .padding(bottom = T9_KEY_RIM)
                    .clip(RoundedCornerShape(T9_KEY_CORNER))
                    .background(if (pressed) palette.capsuleSelectedBg else palette.keyCapBg)
                    .border(0.6.dp, palette.keyBorder.copy(alpha = 0.7f), RoundedCornerShape(T9_KEY_CORNER))
            ) {
                Text(
                    text = label,
                    fontSize = (fontSizeSp * metrics.keyFontScale).sp,
                    fontWeight = FontWeight.Normal,
                    color = palette.keyTextPrimary,
                    maxLines = 1,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Row 1: 1 2 3 4 5 6 7 8 9 0 (10 × 1.0f)
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            T9_HORIZ_NUM_ROW_1.forEach { digit ->
                HorizCharKey(
                    label = digit,
                    fontSizeSp = 17.5f,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }

        // Row 2: @ # $ % * - + ( ) / (10 × 1.0f)
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            T9_HORIZ_NUM_ROW_2.forEach { sym ->
                HorizCharKey(
                    label = sym,
                    fontSizeSp = 16.5f,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }

        // Row 3: 1.5f 符号 + 7 × 1.0f punctuation + 1.5f ⌫ (total = 10.0f)
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            T9ActionKey(
                label = tr("符号", "Sym", "符號"),
                containerColor = palette.keyCapSecondaryBg,
                contentColor = palette.keyTextPrimary,
                consumeUpAck = false,
                onClick = onOpenSymbolPanel,
                modifier = Modifier
                    .weight(1.5f)
                    .fillMaxHeight()
            )
            T9_HORIZ_NUM_ROW_3.forEach { sym ->
                HorizCharKey(
                    label = sym,
                    fontSizeSp = 17.0f,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
            T9BackspaceKey(
                onBackspace = onBackspace,
                onBackspaceRepeat = onBackspaceRepeat,
                onSwipeUpUndo = onSwipeUpBackspaceAction,
                onSwipeDownUndo = onSwipeDownBackspaceAction,
                swipeUpBadge = swipeUpBackspaceBadge,
                swipeDownBadge = swipeDownBackspaceBadge,
                modifier = Modifier
                    .weight(1.5f)
                    .fillMaxHeight()
            )
        }

        // Row 4: 1.35f 返回 + 1.00f 😊 + 1.00f , + 3.95f 空格 + 1.00f . + 1.70f 回车 (total = 10.0f)
        Row(
            modifier = Modifier
                .weight(1.04f)
                .fillMaxWidth()
        ) {
            T9SymbolEmojiKey(
                label = tr("返回", "ABC", "返回"),
                topBadge = "↑☺",
                containerColor = palette.keyCapSecondaryBg,
                contentColor = palette.keyTextPrimary,
                onTap = onReturnToMain,
                onOpenEmoji = onOpenEmojiPanel,
                modifier = Modifier
                    .weight(1.35f)
                    .fillMaxHeight()
            )

            var emojiPressed by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .weight(1.00f)
                    .fillMaxHeight()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            emojiPressed = true
                            keyFeedback.onTouchFeedback(HapticTier.FUNCTION_KEY, hostView, KeySoundType.STANDARD, false)
                            var inside = true
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if (!ch.pressed) {
                                    ch.consume()
                                    break
                                }
                                val p = ch.position
                                inside = p.x >= -size.width * 0.35f &&
                                    p.x <= size.width * 1.35f &&
                                    p.y >= -size.height * 0.45f &&
                                    p.y <= size.height * 1.45f
                                ch.consume()
                            }
                            emojiPressed = false
                            if (inside) {
                                onOpenEmojiPanel()
                            }
                        }
                    }
                    .padding(horizontal = T9_CELL_PAD, vertical = metrics.keyRowVerticalPad)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(T9_KEY_CORNER))
                        .background(palette.keyShadow)
                        .padding(bottom = T9_KEY_RIM)
                        .clip(RoundedCornerShape(T9_KEY_CORNER))
                        .background(if (emojiPressed) palette.capsuleSelectedBg else palette.keyCapSecondaryBg)
                        .border(0.6.dp, palette.keyBorder.copy(alpha = 0.7f), RoundedCornerShape(T9_KEY_CORNER))
                ) {
                    Icon(
                        imageVector = TypeFreeIcons.EmojiSmile,
                        contentDescription = tr("表情", "Emoji", "表情"),
                        tint = palette.keyTextPrimary,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(19.dp)
                    )
                }
            }

            HorizCharKey(
                label = ",",
                fontSizeSp = 17.5f,
                modifier = Modifier
                    .weight(1.00f)
                    .fillMaxHeight()
            )

            T9SpaceKey(
                label = tr("空格", "Space", "空格"),
                isComposing = false,
                spaceLongPressAction = spaceLongPressAction,
                isInPlaceVoiceActive = isInPlaceVoiceActive,
                rootOriginInWindow = rootOriginInWindow,
                onShowPreview = onShowPreview,
                onHidePreview = onHidePreview,
                onTapSpace = onInsertSpace,
                onMoveCursorByStep = onMoveCursorByStep,
                onHoldStartInPlaceVoice = onHoldStartInPlaceVoice,
                onHoldReleaseInPlaceVoice = onHoldReleaseInPlaceVoice,
                modifier = Modifier
                    .weight(3.95f)
                    .fillMaxHeight()
            )

            HorizCharKey(
                label = ".",
                fontSizeSp = 17.5f,
                modifier = Modifier
                    .weight(1.00f)
                    .fillMaxHeight()
            )

            T9ActionKey(
                label = enterActionInfo.label,
                containerColor = palette.primaryMicSolid,
                contentColor = palette.onPrimaryMic,
                fontWeight = FontWeight.Bold,
                onClick = onEnterOrNewline,
                modifier = Modifier
                    .weight(1.70f)
                    .fillMaxHeight()
            )
        }
    }
}

@Composable
private fun T9SymbolPad(
    enterActionInfo: EnterActionInfo,
    isMoreSymbols: Boolean,
    onToggleMoreSymbols: () -> Unit,
    onCommitSymbol: (String) -> Unit,
    onInsertSpace: () -> Unit,
    onBackspace: () -> Unit,
    onSwipeUpBackspaceAction: () -> Unit = {},
    onSwipeDownBackspaceAction: () -> Unit = {},
    swipeUpBackspaceBadge: String = "",
    swipeDownBackspaceBadge: String = "",
    onEnterOrNewline: () -> Unit,
    onReturnToMain: () -> Unit
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val grid = if (isMoreSymbols) T9_SYMBOL_PAGE_2 else T9_SYMBOL_PAGE_1

    Column(modifier = Modifier.fillMaxSize()) {
        grid.forEach { rowSyms ->
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                rowSyms.forEach { sym ->
                    T9ActionKey(
                        label = sym,
                        containerColor = palette.keyCapBg,
                        contentColor = palette.keyTextPrimary,
                        fontSizeSp = 16,
                        onClick = { onCommitSymbol(sym) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            T9ActionKey(
                label = "返回",
                containerColor = palette.keyCapSecondaryBg,
                contentColor = palette.keyTextPrimary,
                consumeUpAck = false,
                onClick = onReturnToMain,
                modifier = Modifier
                    .weight(1.1f)
                    .fillMaxHeight()
            )
            T9ActionKey(
                label = if (isMoreSymbols) "中文符" else "英文符",
                containerColor = palette.keyCapSecondaryBg,
                contentColor = palette.keyTextPrimary,
                consumeUpAck = false,
                onClick = onToggleMoreSymbols,
                modifier = Modifier
                    .weight(1.15f)
                    .fillMaxHeight()
            )
            T9ActionKey(
                label = "空格",
                containerColor = palette.keyCapBg,
                contentColor = palette.keyTextPrimary,
                onClick = onInsertSpace,
                modifier = Modifier
                    .weight(1.45f)
                    .fillMaxHeight()
            )
            T9BackspaceKey(
                onBackspace = onBackspace,
                onSwipeUpUndo = onSwipeUpBackspaceAction,
                onSwipeDownUndo = onSwipeDownBackspaceAction,
                swipeUpBadge = swipeUpBackspaceBadge,
                swipeDownBadge = swipeDownBackspaceBadge,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
            T9ActionKey(
                label = enterActionInfo.label,
                containerColor = palette.primaryMicSolid,
                contentColor = palette.onPrimaryMic,
                fontWeight = FontWeight.Bold,
                onClick = onEnterOrNewline,
                modifier = Modifier
                    .weight(1.15f)
                    .fillMaxHeight()
            )
        }
    }
}

internal object T9SwipeGestureGuard {
    const val IDLE_SWIPE_THRESHOLD_DP: Float = 26f
    const val COMPOSING_CHAR_SWIPE_THRESHOLD_DP: Float = 32f
    const val VERTICAL_SLOPE_RATIO: Float = 1.45f
    const val IDLE_MIN_DURATION_MS: Long = 45L
    const val COMPOSING_CHAR_MIN_DURATION_MS: Long = 80L
    const val FAST_FLICK_OVERRIDE_MULTIPLIER: Float = 1.38f

    /**
     * Guards T9 digit/char keys against accidental swipe-up digit commits caused by natural
     * upward thumb rebound during rapid multi-syllable T9 typing (Issue #54):
     * - Raises base travel threshold from 18dp to 26dp (32dp while actively composing on 2..9 keys).
     * - Requires clear vertical intent (`|dy| > |dx| * 1.45`) to reject diagonal neighbor transitions.
     * - Applies a brief duration floor (45ms idle / 80ms composing) while still allowing deliberate
     *   fast flicks exceeding 1.38x the threshold to arm immediately.
     */
    fun shouldArmVerticalSwipe(
        dxPx: Float,
        dyPx: Float,
        elapsedMs: Long,
        density: Float,
        isComposing: Boolean,
        isDelimiterKey: Boolean,
        isUpward: Boolean
    ): Boolean {
        val strictComposing = isComposing && !isDelimiterKey
        val thresholdDp = if (strictComposing) {
            COMPOSING_CHAR_SWIPE_THRESHOLD_DP
        } else {
            IDLE_SWIPE_THRESHOLD_DP
        }
        val thresholdPx = thresholdDp * density
        val directedDy = if (isUpward) -dyPx else dyPx
        if (directedDy < thresholdPx) return false
        if (directedDy <= abs(dxPx) * VERTICAL_SLOPE_RATIO) return false
        val minDurationMs = if (strictComposing) {
            COMPOSING_CHAR_MIN_DURATION_MS
        } else {
            IDLE_MIN_DURATION_MS
        }
        if (elapsedMs < minDurationMs && directedDy < thresholdPx * FAST_FLICK_OVERRIDE_MULTIPLIER) {
            return false
        }
        return true
    }
}

@Composable
private fun T9DigitCharKey(
    spec: T9KeySpec,
    isComposing: Boolean,
    rootOriginInWindow: Offset,
    onShowPreview: (String, Float, Float) -> Long,
    onHidePreview: (Long) -> Unit,
    onUpdateLongPressStrip: (T9LongPressStripState?) -> Unit = {},
    swipeUpBinding: KeyGestureBinding? = null,
    swipeDownBinding: KeyGestureBinding? = null,
    longPressBinding: KeyGestureBinding? = null,
    keycapBadgeMode: KeycapBadgeMode = KeycapBadgeMode.SWIPE_UP,
    onExecuteGesture: (KeyGestureBinding) -> Unit = {},
    onTap: () -> Unit,
    onSecondaryCommit: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val metrics = LocalKeyboardMetrics.current
    val density = LocalDensity.current
    val keyFeedback = LocalKeyFeedbackTrigger.current
    val hostView = LocalView.current
    val stripStepPx = with(density) { 23.dp.toPx() }
    val latestIsComposing by rememberUpdatedState(isComposing)
    val latestOnTap by rememberUpdatedState(onTap)
    val latestOnSecondaryCommit by rememberUpdatedState(onSecondaryCommit)
    val latestOnExecuteGesture by rememberUpdatedState(onExecuteGesture)
    val latestSwipeUpBinding by rememberUpdatedState(swipeUpBinding)
    val latestSwipeDownBinding by rememberUpdatedState(swipeDownBinding)
    val latestLongPressBinding by rememberUpdatedState(longPressBinding)
    val latestShowPreview by rememberUpdatedState(onShowPreview)
    val latestHidePreview by rememberUpdatedState(onHidePreview)
    val latestUpdateStrip by rememberUpdatedState(onUpdateLongPressStrip)
    val latestRootOrigin by rememberUpdatedState(rootOriginInWindow)

    val stripSpec = remember(spec.digit, spec.letters, spec.isDelimiterKey) {
        if (spec.isDelimiterKey) null else T9LongPressStripHelper.buildLetterStripOptions(spec.digit, spec.letters)
    }

    var pressed by remember { mutableStateOf(false) }
    var swipeUpArmed by remember { mutableStateOf(false) }
    var swipeDownArmed by remember { mutableStateOf(false) }
    var keyOriginInWindow by remember { mutableStateOf(Offset.Zero) }
    var keySizePx by remember { mutableStateOf(IntSize.Zero) }

    val primaryText = if (spec.isDelimiterKey) {
        if (isComposing) "分词" else "，@"
    } else {
        spec.letters
    }

    val topBadgeText = when (keycapBadgeMode) {
        KeycapBadgeMode.SWIPE_UP -> swipeUpBinding?.compactKeycapBadge().orEmpty()
        KeycapBadgeMode.LONG_PRESS -> longPressBinding?.compactKeycapBadge().orEmpty()
        KeycapBadgeMode.NONE -> ""
    }
    val bottomBadgeText = if (keycapBadgeMode != KeycapBadgeMode.NONE) {
        swipeDownBinding?.compactKeycapBadge().orEmpty()
    } else {
        ""
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                keyOriginInWindow = coords.positionInWindow()
                keySizePx = coords.size
            }
            .pointerInput(spec.digit) {
                coroutineScope {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val downUptimeMs = down.uptimeMillis
                        pressed = true
                        keyFeedback.onTouchFeedback(HapticTier.ALPHA_KEY, hostView, KeySoundType.STANDARD, true)
                        swipeUpArmed = false
                        swipeDownArmed = false
                        val cx = (keyOriginInWindow.x - latestRootOrigin.x) + keySizePx.width / 2f
                        val topY = keyOriginInWindow.y - latestRootOrigin.y
                        var previewToken = latestShowPreview(if (spec.isDelimiterKey) "1" else spec.letters, cx, topY)
                        var longPressFired = false
                        var stripActive = false
                        var stripSelectedIndex = stripSpec?.second ?: 0

                        val longPressJob: Job? = if (latestLongPressBinding != null) {
                            launch {
                                delay(ImeLogic.SECONDARY_KEY_LONG_PRESS_MS)
                                val lpBind = latestLongPressBinding
                                if (isActive && !swipeUpArmed && !swipeDownArmed && lpBind != null) {
                                    longPressFired = true
                                    keyFeedback.onTouchFeedback(HapticTier.GESTURE_CONFIRM, hostView, KeySoundType.NONE, false)
                                    latestHidePreview(previewToken)
                                    val localStrip = stripSpec
                                    if (lpBind.type == KeyGestureActionType.T9_LETTER_STRIP && localStrip != null) {
                                        stripActive = true
                                        stripSelectedIndex = localStrip.second
                                        latestUpdateStrip(
                                            T9LongPressStripState(
                                                keyDigit = spec.digit,
                                                options = localStrip.first,
                                                defaultIndex = localStrip.second,
                                                selectedIndex = stripSelectedIndex,
                                                anchorCenterXInRootPx = cx,
                                                keyTopInRootPx = topY
                                            )
                                        )
                                    } else {
                                        val badge = lpBind.compactKeycapBadge().ifEmpty { lpBind.displayBadge() }
                                        if (badge.isNotEmpty()) {
                                            previewToken = latestShowPreview(badge, cx, topY)
                                        }
                                        latestOnExecuteGesture(lpBind)
                                    }
                                }
                            }
                        } else {
                            null
                        }

                        var cancelled = false
                        var dy = 0f
                        var dx = 0f
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                dx = change.position.x - down.position.x
                                dy = change.position.y - down.position.y
                                if (stripActive && stripSpec != null) {
                                    val newIdx = T9LongPressStripHelper.computeSelectedIndex(
                                        dxPx = dx,
                                        stepPx = stripStepPx,
                                        defaultIndex = stripSpec.second,
                                        optionCount = stripSpec.first.size
                                    )
                                    if (newIdx != stripSelectedIndex) {
                                        stripSelectedIndex = newIdx
                                        keyFeedback.onTouchFeedback(HapticTier.CURSOR_TICK, hostView, KeySoundType.NONE, false)
                                        latestUpdateStrip(
                                            T9LongPressStripState(
                                                keyDigit = spec.digit,
                                                options = stripSpec.first,
                                                defaultIndex = stripSpec.second,
                                                selectedIndex = stripSelectedIndex,
                                                anchorCenterXInRootPx = cx,
                                                keyTopInRootPx = topY
                                            )
                                        )
                                    }
                                } else {
                                    val upBind = latestSwipeUpBinding
                                    val downBind = latestSwipeDownBinding
                                    val elapsedMs = (change.uptimeMillis - downUptimeMs).coerceAtLeast(0L)
                                    val nowSwipeUp = upBind != null && T9SwipeGestureGuard.shouldArmVerticalSwipe(
                                        dxPx = dx,
                                        dyPx = dy,
                                        elapsedMs = elapsedMs,
                                        density = density.density,
                                        isComposing = latestIsComposing,
                                        isDelimiterKey = spec.isDelimiterKey,
                                        isUpward = true
                                    )
                                    val nowSwipeDown = downBind != null && T9SwipeGestureGuard.shouldArmVerticalSwipe(
                                        dxPx = dx,
                                        dyPx = dy,
                                        elapsedMs = elapsedMs,
                                        density = density.density,
                                        isComposing = latestIsComposing,
                                        isDelimiterKey = spec.isDelimiterKey,
                                        isUpward = false
                                    )
                                    if ((nowSwipeUp != swipeUpArmed || nowSwipeDown != swipeDownArmed) && !longPressFired) {
                                        swipeUpArmed = nowSwipeUp
                                        swipeDownArmed = nowSwipeDown
                                        if (nowSwipeUp) {
                                            longPressJob?.cancel()
                                            keyFeedback.onTouchFeedback(HapticTier.GESTURE_CONFIRM, hostView, KeySoundType.NONE, false)
                                            latestHidePreview(previewToken)
                                            val b = upBind.compactKeycapBadge().ifEmpty { upBind.displayBadge() }
                                            if (b.isNotEmpty()) previewToken = latestShowPreview(b, cx, topY)
                                        } else if (nowSwipeDown) {
                                            longPressJob?.cancel()
                                            keyFeedback.onTouchFeedback(HapticTier.GESTURE_CONFIRM, hostView, KeySoundType.NONE, false)
                                            latestHidePreview(previewToken)
                                            val b = downBind.compactKeycapBadge().ifEmpty { downBind.displayBadge() }
                                            if (b.isNotEmpty()) previewToken = latestShowPreview(b, cx, topY)
                                        }
                                    }
                                    if (abs(dx) > keySizePx.width * 1.4f && !nowSwipeUp && !nowSwipeDown && !longPressFired) {
                                        cancelled = true
                                        longPressJob?.cancel()
                                    }
                                }
                                change.consume()
                            }
                        } finally {
                            longPressJob?.cancel()
                            pressed = false
                            if (stripActive) {
                                latestUpdateStrip(null)
                            }
                        }

                        val triggerUp = swipeUpArmed && !longPressFired
                        val triggerDown = swipeDownArmed && !longPressFired
                        swipeUpArmed = false
                        swipeDownArmed = false
                        if (stripActive && stripSpec != null) {
                            val chosen = stripSpec.first.getOrNull(stripSelectedIndex).orEmpty()
                            if (chosen.isNotEmpty()) {
                                latestOnSecondaryCommit(chosen)
                            }
                        } else if (!longPressFired && !cancelled) {
                            val upBind = latestSwipeUpBinding
                            val downBind = latestSwipeDownBinding
                            when {
                                triggerUp && upBind != null -> latestOnExecuteGesture(upBind)
                                triggerDown && downBind != null -> latestOnExecuteGesture(downBind)
                                else -> latestOnTap()
                            }
                        }
                        launch {
                            delay(70L)
                            latestHidePreview(previewToken)
                        }
                    }
                }
            }
            .padding(horizontal = T9_CELL_PAD, vertical = LocalKeyboardMetrics.current.keyRowVerticalPad)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = if (pressed) 0.965f else 1f
                    scaleX = s
                    scaleY = s
                }
                .clip(RoundedCornerShape(T9_KEY_CORNER))
                .background(palette.keyShadow)
                .padding(bottom = T9_KEY_RIM)
                .clip(RoundedCornerShape(T9_KEY_CORNER))
                .background(if (pressed) palette.capsuleSelectedBg else palette.keyCapBg)
                .border(0.6.dp, palette.keyBorder.copy(alpha = 0.7f), RoundedCornerShape(T9_KEY_CORNER))
        ) {
            if (topBadgeText.isNotEmpty()) {
                Text(
                    text = topBadgeText,
                    fontSize = (11.2f * metrics.keyFontScale).sp,
                    fontWeight = if (swipeUpArmed) FontWeight.Bold else FontWeight.Medium,
                    color = if (swipeUpArmed) palette.primaryMicSolid else palette.keyTextMuted.copy(alpha = 0.80f),
                    maxLines = 1,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 2.5.dp)
                )
            }

            // Center main letters / delimiter label (4-letter keys PQRS/WXYZ gently damped so 125% keyFontScale never clips keycap edges)
            val baseMainSp = when {
                spec.isDelimiterKey -> 15.8f
                primaryText.length >= 4 && metrics.keyFontScale > 1.05f -> 16.8f
                else -> 18.5f
            }
            Text(
                text = primaryText,
                fontSize = (baseMainSp * metrics.keyFontScale).sp,
                fontWeight = if (spec.isDelimiterKey && isComposing) FontWeight.Medium else FontWeight.Normal,
                color = if (spec.isDelimiterKey && isComposing) palette.primaryMicSolid else palette.keyTextPrimary,
                maxLines = 1,
                softWrap = false,
                letterSpacing = if (spec.isDelimiterKey || primaryText.length >= 4) 0.sp else 0.6.sp,
                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(top = if (topBadgeText.isNotEmpty()) 6.5.dp else 0.dp)
            )

            if (bottomBadgeText.isNotEmpty()) {
                Text(
                    text = bottomBadgeText,
                    fontSize = (9.2f * metrics.keyFontScale).sp,
                    fontWeight = if (swipeDownArmed) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (swipeDownArmed) palette.primaryMicSolid else palette.keyTextMuted.copy(alpha = 0.80f),
                    maxLines = 1,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(bottom = 2.dp, end = 3.5.dp)
                )
            }
        }
    }
}

@Composable
private fun T9SpaceKey(
    label: String,
    isComposing: Boolean,
    spaceLongPressAction: SpaceLongPressAction = SpaceLongPressAction.VOICE_HOLD,
    isInPlaceVoiceActive: Boolean = false,
    rootOriginInWindow: Offset = Offset.Zero,
    onShowPreview: (String, Float, Float) -> Long = { _, _, _ -> 0L },
    onHidePreview: (Long) -> Unit = {},
    onTapSpace: () -> Unit,
    swipeUpBinding: KeyGestureBinding? = null,
    swipeDownBinding: KeyGestureBinding? = null,
    longPressBinding: KeyGestureBinding? = null,
    keycapBadgeMode: KeycapBadgeMode = KeycapBadgeMode.SWIPE_UP,
    onExecuteGesture: (KeyGestureBinding) -> Unit = {},
    onMoveCursorByStep: (Int) -> Unit,
    onHoldStartInPlaceVoice: (() -> Unit)? = null,
    onHoldReleaseInPlaceVoice: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val metrics = LocalKeyboardMetrics.current
    val view = LocalView.current
    val keyFeedback = LocalKeyFeedbackTrigger.current
    val density = LocalDensity.current
    val slideActivatePx = with(density) { ImeLogic.SPACE_CURSOR_SLIDE_ACTIVATE_DP.dp.toPx() }
    val stepPx = with(density) { ImeLogic.SPACE_CURSOR_SLIDE_STEP_DP.dp.toPx() }
    val swipeUpThresholdPx = with(density) { 18.dp.toPx() }
    val latestTap by rememberUpdatedState(onTapSpace)
    val latestSwipeUpBinding by rememberUpdatedState(swipeUpBinding)
    val latestSwipeDownBinding by rememberUpdatedState(swipeDownBinding)
    val latestLongPressBinding by rememberUpdatedState(longPressBinding)
    val latestExecuteGesture by rememberUpdatedState(onExecuteGesture)
    val latestMove by rememberUpdatedState(onMoveCursorByStep)
    val latestComposing by rememberUpdatedState(isComposing)
    val latestSpaceAction by rememberUpdatedState(spaceLongPressAction)
    val latestOnHoldStartVoice by rememberUpdatedState(onHoldStartInPlaceVoice)
    val latestOnHoldReleaseVoice by rememberUpdatedState(onHoldReleaseInPlaceVoice)
    val latestShowPreview by rememberUpdatedState(onShowPreview)
    val latestHidePreview by rememberUpdatedState(onHidePreview)
    val latestRootOrigin by rememberUpdatedState(rootOriginInWindow)
    var pressed by remember { mutableStateOf(false) }
    var isCursorSliding by remember { mutableStateOf(false) }
    var isVoiceHolding by remember { mutableStateOf(false) }
    var swipeUpArmed by remember { mutableStateOf(false) }
    var swipeDownArmed by remember { mutableStateOf(false) }
    var keyOriginInWindow by remember { mutableStateOf(Offset.Zero) }
    var keySizePx by remember { mutableStateOf(IntSize.Zero) }

    val topBadgeText = when (keycapBadgeMode) {
        KeycapBadgeMode.SWIPE_UP -> swipeUpBinding?.compactKeycapBadge().orEmpty()
        KeycapBadgeMode.LONG_PRESS -> longPressBinding?.takeIf { it.type != KeyGestureActionType.SPACE_DEFAULT_HOLD }?.compactKeycapBadge().orEmpty()
        KeycapBadgeMode.NONE -> ""
    }
    val bottomBadgeText = if (keycapBadgeMode != KeycapBadgeMode.NONE) {
        swipeDownBinding?.compactKeycapBadge().orEmpty()
    } else {
        ""
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                keyOriginInWindow = coords.positionInWindow()
                keySizePx = coords.size
            }
            .pointerInput(Unit) {
                coroutineScope {
                    val outerScope = this
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        pressed = true
                        keyFeedback.onTouchFeedback(HapticTier.FUNCTION_KEY, view, KeySoundType.SPACEBAR, true)
                        isCursorSliding = false
                        isVoiceHolding = false
                        swipeUpArmed = false
                        swipeDownArmed = false
                        val startPos = down.position
                        var lastX = startPos.x
                        var accumDx = 0f
                        var didSlide = false
                        var holdTriggered = false
                        var voiceHoldStarted = false
                        var voiceHoldReleased = false
                        var swipePreviewToken = 0L

                        val lpBind = latestLongPressBinding
                        val useDefaultVoiceHold = lpBind != null && lpBind.type == KeyGestureActionType.SPACE_DEFAULT_HOLD
                        val holdJob: Job? = if (useDefaultVoiceHold) {
                            if (
                                !latestComposing &&
                                latestSpaceAction == SpaceLongPressAction.VOICE_HOLD &&
                                latestOnHoldStartVoice != null
                            ) {
                                outerScope.launch {
                                    delay(ImeLogic.SPACE_VOICE_HOLD_MS)
                                    if (!didSlide && !swipeUpArmed && !swipeDownArmed && !holdTriggered && !latestComposing) {
                                        holdTriggered = true
                                        voiceHoldStarted = true
                                        isVoiceHolding = true
                                        keyFeedback.onTouchFeedback(HapticTier.MIC_STRONG, view, KeySoundType.NONE, false)
                                        latestOnHoldStartVoice?.invoke()
                                    }
                                }
                            } else {
                                null
                            }
                        } else if (lpBind != null && lpBind.isEnabled) {
                            outerScope.launch {
                                delay(ImeLogic.SECONDARY_KEY_LONG_PRESS_MS)
                                if (!didSlide && !swipeUpArmed && !swipeDownArmed && !holdTriggered) {
                                    holdTriggered = true
                                    keyFeedback.onTouchFeedback(HapticTier.GESTURE_CONFIRM, view, KeySoundType.NONE, false)
                                    val cx = (keyOriginInWindow.x - latestRootOrigin.x) + keySizePx.width / 2f
                                    val topY = keyOriginInWindow.y - latestRootOrigin.y
                                    val b = lpBind.compactKeycapBadge().ifEmpty { lpBind.displayBadge() }
                                    if (b.isNotEmpty()) {
                                        swipePreviewToken = latestShowPreview(b, cx, topY)
                                    }
                                    latestExecuteGesture(lpBind)
                                }
                            }
                        } else {
                            null
                        }

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                val totalDx = change.position.x - startPos.x
                                val totalDy = change.position.y - startPos.y
                                val deltaX = change.position.x - lastX
                                lastX = change.position.x

                                if (!didSlide && !holdTriggered) {
                                    val upBind = latestSwipeUpBinding
                                    val downBind = latestSwipeDownBinding
                                    val nowSwipeUp = upBind != null && totalDy <= -swipeUpThresholdPx && abs(totalDy) > abs(totalDx) * 1.15f
                                    val nowSwipeDown = downBind != null && totalDy >= swipeUpThresholdPx && abs(totalDy) > abs(totalDx) * 1.15f
                                    if (nowSwipeUp != swipeUpArmed || nowSwipeDown != swipeDownArmed) {
                                        swipeUpArmed = nowSwipeUp
                                        swipeDownArmed = nowSwipeDown
                                        if (nowSwipeUp && upBind != null) {
                                            holdJob?.cancel()
                                            keyFeedback.onTouchFeedback(HapticTier.GESTURE_CONFIRM, view, KeySoundType.NONE, false)
                                            val cx = (keyOriginInWindow.x - latestRootOrigin.x) + keySizePx.width / 2f
                                            val topY = keyOriginInWindow.y - latestRootOrigin.y
                                            latestHidePreview(swipePreviewToken)
                                            val b = upBind.compactKeycapBadge().ifEmpty { upBind.displayBadge() }
                                            if (b.isNotEmpty()) swipePreviewToken = latestShowPreview(b, cx, topY)
                                        } else if (nowSwipeDown && downBind != null) {
                                            holdJob?.cancel()
                                            keyFeedback.onTouchFeedback(HapticTier.GESTURE_CONFIRM, view, KeySoundType.NONE, false)
                                            val cx = (keyOriginInWindow.x - latestRootOrigin.x) + keySizePx.width / 2f
                                            val topY = keyOriginInWindow.y - latestRootOrigin.y
                                            latestHidePreview(swipePreviewToken)
                                            val b = downBind.compactKeycapBadge().ifEmpty { downBind.displayBadge() }
                                            if (b.isNotEmpty()) swipePreviewToken = latestShowPreview(b, cx, topY)
                                        } else if (swipePreviewToken != 0L) {
                                            latestHidePreview(swipePreviewToken)
                                            swipePreviewToken = 0L
                                        }
                                    }
                                }

                                if (!latestComposing && !holdTriggered && !swipeUpArmed && !swipeDownArmed) {
                                    if (!didSlide && abs(totalDx) >= slideActivatePx && abs(totalDx) >= abs(totalDy)) {
                                        didSlide = true
                                        isCursorSliding = true
                                        holdJob?.cancel()
                                        accumDx = totalDx
                                    } else if (didSlide) {
                                        accumDx += deltaX
                                    }
                                    if (didSlide) {
                                        val (steps, rem) = ImeLogic.computeSpaceCursorSlideSteps(accumDx, stepPx)
                                        if (steps != 0) {
                                            accumDx = rem
                                            latestMove(steps)
                                        }
                                    }
                                }
                                change.consume()
                            }
                        } finally {
                            pressed = false
                            isCursorSliding = false
                            isVoiceHolding = false
                            holdJob?.cancel()
                            if (voiceHoldStarted && !voiceHoldReleased) {
                                voiceHoldReleased = true
                                latestOnHoldReleaseVoice?.invoke()
                            }
                        }
                        val commitUp = swipeUpArmed && !didSlide && !holdTriggered
                        val commitDown = swipeDownArmed && !didSlide && !holdTriggered
                        swipeUpArmed = false
                        swipeDownArmed = false
                        if (swipePreviewToken != 0L) {
                            val tok = swipePreviewToken
                            outerScope.launch {
                                delay(70L)
                                latestHidePreview(tok)
                            }
                        }
                        val upBind = latestSwipeUpBinding
                        val downBind = latestSwipeDownBinding
                        when {
                            commitUp && upBind != null -> latestExecuteGesture(upBind)
                            commitDown && downBind != null -> latestExecuteGesture(downBind)
                            !didSlide && !holdTriggered -> latestTap()
                        }
                    }
                }
            }
            .padding(horizontal = T9_CELL_PAD, vertical = LocalKeyboardMetrics.current.keyRowVerticalPad)
    ) {
        val activeSpaceVoice = isVoiceHolding && isInPlaceVoiceActive
        val faceBg = when {
            activeSpaceVoice -> palette.panelAccentSolid.copy(alpha = if (palette.isDark) 0.22f else 0.14f)
            pressed -> palette.capsuleSelectedBg
            else -> palette.keyCapBg
        }
        val borderColor = if (activeSpaceVoice) {
            palette.panelAccentSolid.copy(alpha = 0.68f)
        } else {
            palette.keyBorder.copy(alpha = 0.7f)
        }
        val displayLabel = when {
            activeSpaceVoice -> tr("🎙 松手上屏", "🎙 Release", "🎙 放開上屏")
            isCursorSliding -> tr("‹ 滑动 ›", "‹ Slide ›", "‹ 滑動 ›")
            else -> label
        }
        val textColor = when {
            activeSpaceVoice -> palette.panelAccent
            isComposing || isCursorSliding -> palette.primaryMicSolid
            else -> palette.keyTextMuted
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(T9_KEY_CORNER))
                .background(palette.keyShadow)
                .padding(bottom = T9_KEY_RIM)
                .clip(RoundedCornerShape(T9_KEY_CORNER))
                .background(faceBg)
                .border(0.6.dp, borderColor, RoundedCornerShape(T9_KEY_CORNER)),
            contentAlignment = Alignment.Center
        ) {
            if (!activeSpaceVoice && !isCursorSliding && topBadgeText.isNotEmpty()) {
                Text(
                    text = topBadgeText,
                    fontSize = (10.5f * metrics.keyFontScale).sp,
                    fontWeight = if (swipeUpArmed) FontWeight.Bold else FontWeight.Medium,
                    color = if (swipeUpArmed) palette.primaryMicSolid else palette.keyTextMuted.copy(alpha = 0.80f),
                    maxLines = 1,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.5.dp, end = 5.dp)
                )
            }
            if (!activeSpaceVoice && !isCursorSliding && bottomBadgeText.isNotEmpty()) {
                Text(
                    text = bottomBadgeText,
                    fontSize = (9.0f * metrics.keyFontScale).sp,
                    fontWeight = if (swipeDownArmed) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (swipeDownArmed) palette.primaryMicSolid else palette.keyTextMuted.copy(alpha = 0.80f),
                    maxLines = 1,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(bottom = 2.dp, end = 5.dp)
                )
            }
            Text(
                text = displayLabel,
                fontSize = ((if (activeSpaceVoice) 12.0f else 14.2f) * metrics.keyFontScale).sp,
                fontWeight = if (activeSpaceVoice || isComposing) FontWeight.SemiBold else FontWeight.Medium,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
            )
        }
    }
}

@Composable
private fun T9BackspaceKey(
    onBackspace: () -> Unit,
    onBackspaceRepeat: (Int) -> Unit = { onBackspace() },
    onSwipeUpUndo: () -> Unit,
    onSwipeDownUndo: () -> Unit = onSwipeUpUndo,
    swipeUpBadge: String = "",
    swipeDownBadge: String = "",
    modifier: Modifier = Modifier
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val density = LocalDensity.current
    val keyFeedback = LocalKeyFeedbackTrigger.current
    val hostView = LocalView.current
    val swipeThresholdPx = with(density) { 18.dp.toPx() }
    val latestBackspace by rememberUpdatedState(onBackspace)
    val latestBackspaceRepeat by rememberUpdatedState(onBackspaceRepeat)
    val latestSwipeUp by rememberUpdatedState(onSwipeUpUndo)
    val latestSwipeDown by rememberUpdatedState(onSwipeDownUndo)
    var pressed by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                coroutineScope {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        pressed = true
                        keyFeedback.onTouchFeedback(HapticTier.FUNCTION_KEY, hostView, KeySoundType.DELETE, true)
                        var swipedVertical = BackspaceVerticalSwipe.NONE
                        var didRepeat = false
                        val repeatJob = launch {
                            delay(340L)
                            var tick = 0
                            while (isActive && swipedVertical == BackspaceVerticalSwipe.NONE) {
                                didRepeat = true
                                tick++
                                keyFeedback.onTouchFeedback(HapticTier.CURSOR_TICK, hostView, KeySoundType.DELETE, true)
                                latestBackspaceRepeat(tick)
                                delay(48L)
                            }
                        }
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            val dx = change.position.x - down.position.x
                            val dy = change.position.y - down.position.y
                            if (!didRepeat && swipedVertical == BackspaceVerticalSwipe.NONE) {
                                val classified = ImeLogic.classifyBackspaceVerticalSwipe(
                                    dxPx = dx,
                                    dyPx = dy,
                                    thresholdPx = swipeThresholdPx
                                )
                                if (classified != BackspaceVerticalSwipe.NONE) {
                                    swipedVertical = classified
                                    repeatJob.cancel()
                                    keyFeedback.onTouchFeedback(HapticTier.GESTURE_CONFIRM, hostView, KeySoundType.NONE, false)
                                }
                            }
                            change.consume()
                        }
                        repeatJob.cancel()
                        pressed = false
                        when (swipedVertical) {
                            BackspaceVerticalSwipe.SWIPE_UP -> latestSwipeUp()
                            BackspaceVerticalSwipe.SWIPE_DOWN -> latestSwipeDown()
                            BackspaceVerticalSwipe.NONE -> if (!didRepeat) latestBackspace()
                        }
                    }
                }
            }
            .padding(horizontal = T9_CELL_PAD, vertical = LocalKeyboardMetrics.current.keyRowVerticalPad)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(T9_KEY_CORNER))
                .background(palette.keyShadow)
                .padding(bottom = T9_KEY_RIM)
                .clip(RoundedCornerShape(T9_KEY_CORNER))
                .background(if (pressed) palette.capsuleSelectedBg else palette.keyCapSecondaryBg)
                .border(0.6.dp, palette.keyBorder.copy(alpha = 0.7f), RoundedCornerShape(T9_KEY_CORNER)),
            contentAlignment = Alignment.Center
        ) {
            if (swipeUpBadge.isNotEmpty()) {
                Text(
                    text = swipeUpBadge,
                    color = palette.keyTextMuted.copy(alpha = 0.62f),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.dp, end = 3.5.dp)
                )
            }
            if (swipeDownBadge.isNotEmpty()) {
                Text(
                    text = swipeDownBadge,
                    color = palette.keyTextMuted.copy(alpha = 0.62f),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(bottom = 2.dp, end = 3.5.dp)
                )
            }
            Icon(
                imageVector = TypeFreeIcons.Backspace,
                contentDescription = "删除",
                tint = palette.keyTextPrimary,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun T9SymbolEmojiKey(
    label: String,
    topBadge: String,
    containerColor: Color,
    contentColor: Color,
    onTap: () -> Unit,
    onOpenEmoji: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val metrics = LocalKeyboardMetrics.current
    val density = LocalDensity.current
    val keyFeedback = LocalKeyFeedbackTrigger.current
    val hostView = LocalView.current
    val swipeUpPx = with(density) { 18.dp.toPx() }
    val latestOnTap by rememberUpdatedState(onTap)
    val latestOnOpenEmoji by rememberUpdatedState(onOpenEmoji)
    var pressed by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                coroutineScope {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        pressed = true
                        keyFeedback.onTouchFeedback(HapticTier.FUNCTION_KEY, hostView, KeySoundType.STANDARD, true)
                        var gestureFired = false
                        val longJob = launch {
                            delay(ImeLogic.SECONDARY_KEY_LONG_PRESS_MS)
                            if (isActive && !gestureFired) {
                                gestureFired = true
                                keyFeedback.onTouchFeedback(HapticTier.GESTURE_CONFIRM, hostView, KeySoundType.NONE, false)
                                latestOnOpenEmoji()
                            }
                        }
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                val dx = change.position.x - down.position.x
                                val dy = change.position.y - down.position.y
                                if (!gestureFired && dy <= -swipeUpPx && abs(dy) > abs(dx)) {
                                    gestureFired = true
                                    longJob.cancel()
                                    change.consume()
                                    keyFeedback.onTouchFeedback(HapticTier.GESTURE_CONFIRM, hostView, KeySoundType.NONE, false)
                                    latestOnOpenEmoji()
                                }
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                            }
                        } finally {
                            pressed = false
                            longJob.cancel()
                        }
                        if (!gestureFired) {
                            latestOnTap()
                        }
                    }
                }
            }
            .padding(horizontal = T9_CELL_PAD, vertical = LocalKeyboardMetrics.current.keyRowVerticalPad)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(T9_KEY_CORNER))
                .background(palette.keyShadow)
                .padding(bottom = T9_KEY_RIM)
                .clip(RoundedCornerShape(T9_KEY_CORNER))
                .background(if (pressed) palette.capsuleSelectedBg else containerColor)
                .border(0.6.dp, palette.keyBorder.copy(alpha = 0.7f), RoundedCornerShape(T9_KEY_CORNER))
        ) {
            if (topBadge.isNotEmpty()) {
                Text(
                    text = topBadge,
                    fontSize = (9.0f * metrics.widthScale).sp,
                    lineHeight = (10.5f * metrics.widthScale).sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.keyTextMuted.copy(alpha = 0.80f),
                    maxLines = 1,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 2.5.dp)
                )
            }
            Text(
                text = label,
                fontSize = (14.2f * metrics.keyFontScale).sp,
                fontWeight = FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = if (topBadge.isNotEmpty()) 3.5.dp else 0.dp)
            )
        }
    }
}

@Composable
private fun T9ActionKey(
    label: String,
    containerColor: Color,
    contentColor: Color,
    fontSizeSp: Number = 14.2f,
    fontWeight: FontWeight = FontWeight.Medium,
    consumeUpAck: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val metrics = LocalKeyboardMetrics.current
    val keyFeedback = LocalKeyFeedbackTrigger.current
    val hostView = LocalView.current
    val latestConsumeUpAck by rememberUpdatedState(consumeUpAck)
    val interaction = remember { MutableInteractionSource() }
    LaunchedEffect(interaction) {
        interaction.interactions.collect { ev ->
            if (ev is PressInteraction.Press) {
                keyFeedback.onTouchFeedback(HapticTier.FUNCTION_KEY, hostView, KeySoundType.STANDARD, latestConsumeUpAck)
            }
        }
    }
    Box(
        modifier = modifier
            .padding(horizontal = T9_CELL_PAD, vertical = LocalKeyboardMetrics.current.keyRowVerticalPad)
            .clip(RoundedCornerShape(T9_KEY_CORNER))
            .background(palette.keyShadow)
            .padding(bottom = T9_KEY_RIM)
            .clip(RoundedCornerShape(T9_KEY_CORNER))
            .background(containerColor)
            .border(0.6.dp, palette.keyBorder.copy(alpha = 0.7f), RoundedCornerShape(T9_KEY_CORNER))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        val density = LocalDensity.current
        val resolvedFontSize = (fontSizeSp.toFloat() * metrics.keyFontScale).sp
        val isSinglePunct = label.length == 1 && label[0] in "，。、：；"
        val opticalDxPx = if (isSinglePunct) {
            val fPx = with(density) { resolvedFontSize.toPx() }
            remember(label, fPx) { computeOpticalHorizontalCenterOffsetPx(label, fPx) }
        } else 0f
        Text(
            text = label,
            fontSize = resolvedFontSize,
            fontWeight = fontWeight,
            color = contentColor,
            maxLines = 1,
            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
            modifier = Modifier.graphicsLayer { translationX = opticalDxPx }
        )
    }
}

private val T9_TOP_NUMBER_DIGITS: List<String> = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

@Composable
private fun T9TopNumberRow(
    rootOriginInWindow: Offset,
    onShowPreview: (String, Float, Float) -> Long,
    onHidePreview: (Long) -> Unit,
    onCommitDigit: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val metrics = LocalKeyboardMetrics.current
    val keyFeedback = LocalKeyFeedbackTrigger.current
    val hostView = LocalView.current
    val latestShowPreview by rememberUpdatedState(onShowPreview)
    val latestHidePreview by rememberUpdatedState(onHidePreview)
    val latestCommitDigit by rememberUpdatedState(onCommitDigit)
    val latestRootOrigin by rememberUpdatedState(rootOriginInWindow)

    Row(modifier = modifier) {
        T9_TOP_NUMBER_DIGITS.forEach { digit ->
            var pressed by remember { mutableStateOf(false) }
            var keyOriginInWindow by remember { mutableStateOf(Offset.Zero) }
            var keySizePx by remember { mutableStateOf(IntSize.Zero) }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .onGloballyPositioned { coords ->
                        keyOriginInWindow = coords.positionInWindow()
                        keySizePx = coords.size
                    }
                    .pointerInput(digit) {
                        coroutineScope {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                down.consume()
                                pressed = true
                                keyFeedback.onTouchFeedback(HapticTier.ALPHA_KEY, hostView, KeySoundType.STANDARD, true)
                                val cx = (keyOriginInWindow.x - latestRootOrigin.x) + keySizePx.width / 2f
                                val topY = keyOriginInWindow.y - latestRootOrigin.y
                                val previewToken = latestShowPreview(digit, cx, topY)
                                var cancelled = false
                                try {
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val chg = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!chg.pressed) {
                                            chg.consume()
                                            break
                                        }
                                        val dx = chg.position.x - down.position.x
                                        val dy = chg.position.y - down.position.y
                                        if (abs(dx) > keySizePx.width * 1.35f || abs(dy) > keySizePx.height * 1.45f) {
                                            cancelled = true
                                        }
                                        chg.consume()
                                    }
                                } finally {
                                    pressed = false
                                }
                                if (!cancelled) {
                                    latestCommitDigit(digit)
                                }
                                launch {
                                    delay(65L)
                                    latestHidePreview(previewToken)
                                }
                            }
                        }
                    }
                    .padding(horizontal = 1.4.dp, vertical = 1.6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(T9_KEY_CORNER))
                        .background(palette.keyShadow)
                        .padding(bottom = T9_KEY_RIM)
                        .clip(RoundedCornerShape(T9_KEY_CORNER))
                        .background(if (pressed) palette.capsuleSelectedBg else palette.keyCapBg)
                        .border(0.6.dp, palette.keyBorder.copy(alpha = 0.7f), RoundedCornerShape(T9_KEY_CORNER)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = digit,
                        fontSize = (16.5f * metrics.keyFontScale).sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.keyTextPrimary,
                        maxLines = 1,
                        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                    )
                }
            }
        }
    }
}

/**
 * Compact host adapter keeping `KeyboardScreen.kt` well under the 650-line architecture guard.
 */
@Composable
fun BuiltInT9KeyboardHost(
    uiState: ImeUiState,
    showKeyPopupPreview: Boolean,
    onAction: (ImeUiAction) -> Unit,
    showNumberRow: Boolean = false,
    t9KeyGestureProfile: T9KeyGestureProfile? = null,
    keycapBadgeMode: KeycapBadgeMode = KeycapBadgeMode.SWIPE_UP,
    backspaceSwipeUpClearEnabled: Boolean = false,
    spaceLongPressAction: SpaceLongPressAction = SpaceLongPressAction.VOICE_HOLD,
    modifier: Modifier = Modifier,
    languageKeyAlignment: LanguageKeyAlignment = LanguageKeyAlignment.LEFT_ALIGNED,
    onNumberLayerStateChanged: (isNumberLayer: Boolean, isNineGrid: Boolean) -> Unit = { _, _ -> },
    autoPopNineGridNumberPad: Boolean = false,
    externalNineGridOverride: Boolean? = null,
    leftRailSymbols: List<String> = com.typefree.ime.data.T9LeftRailSymbols.DEFAULT_T9_SYMBOLS,
    nineGridSideSymbols: List<String> = com.typefree.ime.data.T9LeftRailSymbols.DEFAULT_NINE_GRID_SYMBOLS
) {
    BuiltInT9Keyboard(
        enterActionInfo = uiState.enterActionInfo,
        isComposing = uiState.isFlypyComposing,
        composingCode = uiState.flypyComposingCode,
        t9Syllables = uiState.t9Syllables,
        onCommitChar = { onAction(ImeUiAction.CommitQwertyChar(it)) },
        onCommitSecondarySymbol = { onAction(ImeUiAction.CommitSecondarySymbol(it)) },
        onInsertPairedSymbol = { l, r -> onAction(ImeUiAction.InsertPairedSymbol(l, r)) },
        onSelectT9Syllable = { onAction(ImeUiAction.SelectT9Syllable(it)) },
        onMoveCursorByStep = { onAction(ImeUiAction.MoveCursorByChars(it)) },
        onInsertSpace = { onAction(ImeUiAction.InsertSpace) },
        onToggleLanguageMode = { onAction(ImeUiAction.ToggleFlypyLanguageMode) },
        onClearComposing = { onAction(ImeUiAction.ClearFlypyComposing) },
        onFlushComposingBeforeLayerSwitch = { onAction(ImeUiAction.FlushFlypyComposing) },
        onBackspace = { onAction(ImeUiAction.Backspace) },
        onBackspaceRepeat = { tick -> onAction(ImeUiAction.BackspaceRepeat(tick)) },
        onSwipeUpBackspaceUndo = {
            onAction(if (backspaceSwipeUpClearEnabled) ImeUiAction.ClearInputBox else ImeUiAction.TriggerUndo)
        },
        onSwipeDownBackspaceUndo = {
            onAction(ImeUiAction.TriggerUndo)
        },
        swipeUpBackspaceBadge = if (backspaceSwipeUpClearEnabled) tr("清", "Clr", "清") else tr("撤", "Undo", "撤"),
        swipeDownBackspaceBadge = if (backspaceSwipeUpClearEnabled) tr("撤", "Undo", "撤") else "",
        onEnterOrNewline = { onAction(ImeUiAction.EnterOrNewline) },
        onSwitchToVoice = { onAction(ImeUiAction.SelectTab(KeyboardTabMode.VOICE)) },
        onHideKeyboard = { onAction(ImeUiAction.HideKeyboard) },
        onTapKey1IdlePunctuation = { onAction(ImeUiAction.TapT9Key1Punctuation) },
        spaceLongPressAction = spaceLongPressAction,
        isInPlaceVoiceActive = uiState.tabMode == KeyboardTabMode.QWERTY && uiState.voicePhase is VoicePhase.Recording,
        onHoldStartInPlaceVoice = { onAction(ImeUiAction.HoldStartInPlaceVoice) },
        onHoldReleaseInPlaceVoice = { onAction(ImeUiAction.HoldReleaseInPlaceVoice) },
        onOpenExpressionPanel = { onAction(ImeUiAction.OpenExpressionPanel(it)) },
        inputSessionToken = uiState.inputSessionToken,
        showKeyPopupPreview = showKeyPopupPreview,
        showNumberRow = showNumberRow,
        t9KeyGestureProfile = t9KeyGestureProfile,
        keycapBadgeMode = keycapBadgeMode,
        onTriggerKeyGesture = { onAction(ImeUiAction.TriggerKeyGesture(it)) },
        modifier = modifier,
        languageKeyAlignment = languageKeyAlignment,
        onNumberLayerStateChanged = onNumberLayerStateChanged,
        autoPopNineGridNumberPad = autoPopNineGridNumberPad,
        externalNineGridOverride = externalNineGridOverride,
        leftRailSymbols = leftRailSymbols,
        nineGridSideSymbols = nineGridSideSymbols
    )
}
