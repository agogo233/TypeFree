package com.typefree.ime.ime.chrome

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.SurfaceControl
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.inline.InlineContentView
import androidx.annotation.RequiresApi
import androidx.compose.runtime.key
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import com.typefree.ime.data.AppSettings
import com.typefree.ime.data.ExpressionTab
import com.typefree.ime.data.ToneStyle
import com.typefree.ime.data.TopBarToolIds
import com.typefree.ime.diagnostics.ImeDiagnosticLogger
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.i18n.AppStrings
import com.typefree.ime.i18n.LocalAppLanguage
import com.typefree.ime.i18n.tr
import com.typefree.ime.ime.ImeLogic
import com.typefree.ime.ime.ImeUiAction
import com.typefree.ime.ime.ImeUiState
import com.typefree.ime.ime.autofill.InflatedInlineChip
import java.util.IdentityHashMap
import com.typefree.ime.ime.KeyboardTabMode
import com.typefree.ime.ime.LocalKeyboardMetrics
import com.typefree.ime.ime.VoicePhase
import com.typefree.ime.ime.autofill.InlineAutofillUiState
import com.typefree.ime.ime.clipboard.ClipboardSmartExtractor
import com.typefree.ime.ime.clipboard.SmartClipKind
import com.typefree.ime.ui.components.TypeFreeIcons
import com.typefree.ime.ui.theme.LocalTypeFreeKeyboardPalette
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class TopBarLeftSlotState(
    val showUndoButton: Boolean,
    val showClipboardQuickPaste: Boolean,
    val showVoicePenPill: Boolean,
    val voicePenLabel: String,
    val showClipboardButton: Boolean = true,
    val showStyleBadge: Boolean = false,
    val showQwertyHoldVoiceCapsule: Boolean = false
)

data class QwertyTopBarLayoutPlan(
    val bannerTakesOverMiddle: Boolean,
    val showClipboardIconButton: Boolean,
    val showRightAskAi: Boolean,
    val showRightVoicePen: Boolean,
    val showLeftInlineBanner: Boolean,
    val compactAskAiIconOnly: Boolean = false,
    val compactVoicePenIconOnly: Boolean = false
)

/**
 * Pure policy for TypeFree Top Bar slot priority & intent convergence:
 * 1. When [hasUndoSnapshot] is true, [TopBarUndoIconButton] is ALWAYS kept visible so a fresh
 *    clipboard banner never swallows the 1-tap Undo safety net.
 * 2. A permanent 26.dp [TopBarClipboardIconButton] (`[📋]`) is always exposed when not composing
 *    for 1-tap clipboard access, with a green notification dot when [hasFreshClipboardBanner] is true.
 * 3. The AI Tone Style badge (`💼 职场▾`) is ONLY shown in [KeyboardTabMode.VOICE] (hidden in QWERTY).
 * 4. In [KeyboardTabMode.QWERTY] idle state, the right cluster converges to `[🔍 问AI]` (contextual)
 *    + `[✍️ 帮写/改写]` + dark primary `[🎤 语音]` capsule (tap `< 220ms` switches to Voice panel;
 *    hold `>= 220ms` dictates in-place).
 */
object TopBarSlotPolicy {
    fun resolveLeftSlots(
        activeTab: KeyboardTabMode,
        isComposing: Boolean,
        hasUndoSnapshot: Boolean,
        hasFreshClipboardBanner: Boolean,
        hasActiveSelection: Boolean,
        lang: AppLang = AppLang.ZH_CN
    ): TopBarLeftSlotState {
        val penLabel = if (hasActiveSelection) {
            AppStrings.pick(lang, "改写", "Edit", "改寫")
        } else {
            AppStrings.pick(lang, "帮写", "Write", "幫寫")
        }
        if (isComposing) {
            return TopBarLeftSlotState(
                showUndoButton = false,
                showClipboardQuickPaste = false,
                showVoicePenPill = false,
                voicePenLabel = penLabel,
                showClipboardButton = false,
                showStyleBadge = false,
                showQwertyHoldVoiceCapsule = false
            )
        }
        val showVoicePen = activeTab == KeyboardTabMode.QWERTY ||
            (activeTab != KeyboardTabMode.VOICE && hasActiveSelection)
        return TopBarLeftSlotState(
            showUndoButton = hasUndoSnapshot,
            showClipboardQuickPaste = hasFreshClipboardBanner,
            showVoicePenPill = showVoicePen,
            voicePenLabel = penLabel,
            showClipboardButton = true,
            showStyleBadge = activeTab == KeyboardTabMode.VOICE,
            showQwertyHoldVoiceCapsule = activeTab == KeyboardTabMode.QWERTY
        )
    }

    const val MIN_INLINE_BANNER_WIDTH_DP = 72f
    private const val WIDTH_TOOL_BUTTON_DP = 28f
    private const val WIDTH_SMALL_ICON_SLOT_DP = 31f // 26dp icon + 5dp gap
    private const val WIDTH_INCOGNITO_BADGE_DP = 52f
    private const val WIDTH_GAP_BETWEEN_CLUSTERS_DP = 6f
    private const val WIDTH_VOICE_CAPSULE_DP = 64f
    private const val WIDTH_RIGHT_PILL_SLOT_DP = 60f // ~55dp pill + 5dp gap

    fun shouldShowTopBarAskAiPill(
        settings: AppSettings,
        activeTab: KeyboardTabMode,
        isComposing: Boolean,
        isToolPanelOpen: Boolean,
        isClipboardOpen: Boolean,
        currentInputType: Int,
        currentEditorText: String,
        currentImeOptions: Int = 0,
        rawSelectedText: String = ""
    ): Boolean {
        if (!settings.equalEqualAskAiEnabled) return false
        if (activeTab != KeyboardTabMode.QWERTY || isComposing || isToolPanelOpen || isClipboardOpen) return false
        if (ImeLogic.isPasswordEditorInputType(currentInputType)) return false
        val inputClass = currentInputType and android.text.InputType.TYPE_MASK_CLASS
        if (inputClass == android.text.InputType.TYPE_CLASS_NUMBER ||
            inputClass == android.text.InputType.TYPE_CLASS_PHONE ||
            inputClass == android.text.InputType.TYPE_CLASS_DATETIME
        ) {
            return false
        }
        if (rawSelectedText.trim().isNotEmpty()) {
            return true
        }
        val imeAction = currentImeOptions and EditorInfo.IME_MASK_ACTION
        if (imeAction == EditorInfo.IME_ACTION_SEARCH || imeAction == EditorInfo.IME_ACTION_GO) {
            return false
        }
        return currentEditorText.trim().length >= 2
    }

    /**
     * Resolves QWERTY idle top-bar width budget:
     * 1. Transient banners (clipboard quick paste, in-place voice status, auto-learn / quick toasts)
     *    temporarily take over the middle lane instead of getting squished alongside 4 pills.
     * 2. Adaptive Icon-Collapse (Approach 1): When horizontal width is tight (e.g. English labels,
     *    Undo + Incognito badges, or narrow split/foldable screens), secondary AI pills smoothly
     *    collapse from `[icon + label]` into `28.dp` circular `[icon]` buttons one by one instead of
     *    disappearing — keeping muscle memory and feature reachability intact at every width.
     *    Only on ultra-microscopic viewports (`< ~200dp`) after all secondary pills are already
     *    icon-only does overflow fallback hide secondary buttons.
     */
    fun resolveQwertyBarLayout(
        availableWidthDp: Float,
        showUndoButton: Boolean,
        showClipboardButton: Boolean,
        isIncognito: Boolean,
        hasPriorityBanner: Boolean,
        isClipboardBannerActive: Boolean,
        wantAskAi: Boolean,
        wantVoicePen: Boolean,
        lang: AppLang = AppLang.ZH_CN,
        hasActiveSelection: Boolean = false,
        measuredAskAiFullDp: Float? = null,
        measuredPenFullDp: Float? = null,
        measuredVoiceFullDp: Float? = null,
        preferIconOnlyAiButtons: Boolean = false,
        showHideKeyboardButton: Boolean = false,
        leftToolCount: Int = if (showClipboardButton) 1 else 0
    ): QwertyTopBarLayoutPlan {
        // When a fresh clipboard paste banner takes over the middle, hide the redundant
        // clipboard icon on the left to maximize readable preview space (user can dismiss via ×).
        val effectiveClipboardIcon = showClipboardButton && !isClipboardBannerActive
        val isEn = lang == AppLang.EN
        val pillGap = 4f
        val compactIconSlot = if (preferIconOnlyAiButtons) (34f + 2f) else (28f + pillGap)

        val voiceWidth = measuredVoiceFullDp ?: 60f
        val hideKeyboardWidth = if (showHideKeyboardButton) (34f + 8f) else 0f // 34dp touch target + 8dp anti-mis-tap gap
        val fullPenSlot = (measuredPenFullDp ?: if (isEn) 54f else 52f) + pillGap
        val fullAskAiSlot = (measuredAskAiFullDp ?: if (isEn) 58f else 54f) + pillGap
        val smallIconSlot = if (preferIconOnlyAiButtons) 35f else 30f
        val toolBtnWidth = if (preferIconOnlyAiButtons) 34f else WIDTH_TOOL_BUTTON_DP
        val resolvedLeftCount = if (effectiveClipboardIcon) {
            leftToolCount.coerceAtLeast(1)
        } else if (showClipboardButton && isClipboardBannerActive) {
            (leftToolCount - 1).coerceAtLeast(0)
        } else {
            leftToolCount.coerceAtLeast(0)
        }

        val leftFixedWidth = toolBtnWidth +
            (if (showUndoButton) smallIconSlot else 0f) +
            (resolvedLeftCount * smallIconSlot) +
            (if (isIncognito) WIDTH_INCOGNITO_BADGE_DP else 0f) +
            WIDTH_GAP_BETWEEN_CLUSTERS_DP

        if (hasPriorityBanner) {
            val remainingForBanner = availableWidthDp - leftFixedWidth - voiceWidth - hideKeyboardWidth
            val canShowBanner = remainingForBanner >= MIN_INLINE_BANNER_WIDTH_DP
            return QwertyTopBarLayoutPlan(
                bannerTakesOverMiddle = canShowBanner,
                showClipboardIconButton = if (canShowBanner) effectiveClipboardIcon else showClipboardButton,
                showRightAskAi = false,
                showRightVoicePen = false,
                showLeftInlineBanner = canShowBanner
            )
        }

        var showAskAi = wantAskAi
        var showPen = wantVoicePen
        // Recommended clean mode: idle Help Write stays a borderless icon;
        // contextual triggers ([Ask AI] when editor has text, [Edit] when text is selected) dynamically expand.
        var compactAskAi = false
        var compactPen = preferIconOnlyAiButtons && !hasActiveSelection

        fun rightClusterWidth(): Float {
            var w = voiceWidth + hideKeyboardWidth
            if (showPen) w += if (compactPen) compactIconSlot else fullPenSlot
            if (showAskAi) w += if (compactAskAi) compactIconSlot else fullAskAiSlot
            return w
        }

        // Phase 1: Collapse secondary pills from [icon + text] -> [28dp icon] one by one without dropping any entry!
        if (leftFixedWidth + rightClusterWidth() > availableWidthDp && showAskAi && !compactAskAi) {
            compactAskAi = true
        }
        if (leftFixedWidth + rightClusterWidth() > availableWidthDp && showPen && !compactPen) {
            compactPen = true
        }

        // Phase 2: Extreme microscopic fallback (< ~200dp floating pip) — only drop if even 28dp icons cannot fit
        if (leftFixedWidth + rightClusterWidth() > availableWidthDp && showAskAi && !hasActiveSelection) {
            showAskAi = false
        }
        if (leftFixedWidth + rightClusterWidth() > availableWidthDp && showAskAi) {
            showAskAi = false
        }
        if (leftFixedWidth + rightClusterWidth() > availableWidthDp && showPen) {
            showPen = false
        }

        return QwertyTopBarLayoutPlan(
            bannerTakesOverMiddle = false,
            showClipboardIconButton = showClipboardButton,
            showRightAskAi = showAskAi,
            showRightVoicePen = showPen,
            showLeftInlineBanner = false,
            compactAskAiIconOnly = compactAskAi,
            compactVoicePenIconOnly = compactPen
        )
    }
}

@Composable
fun TopBarToolPanelButton(
    isOpen: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val bgColor = if (isOpen) palette.primaryMicSolid else Color.Transparent
    val iconTint = if (isOpen) palette.onPrimaryMic else palette.keyTextPrimary

    Box(
        modifier = Modifier
            .width(34.dp)
            .height(32.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = TypeFreeIcons.LogoMark,
            contentDescription = if (isOpen) "收起工具面板" else "展开工具面板",
            tint = iconTint,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun TypeFreeTopBar(
    uiState: ImeUiState,
    settings: AppSettings,
    activeStyle: ToneStyle,
    isAutoMatched: Boolean,
    onToggleToolPanel: () -> Unit,
    onSelectTabMode: (KeyboardTabMode) -> Unit,
    onOpenHelpMeWrite: () -> Unit,
    onToggleFlypyLanguageMode: () -> Unit,
    onToggleStylePicker: () -> Unit,
    onPerformUndo: () -> Unit,
    onPasteClipboardText: (String) -> Unit,
    onDismissFreshClipboardBanner: () -> Unit = {},
    onToggleManualIncognito: () -> Unit = {},
    onOpenAskAiCard: () -> Unit = {},
    onToggleClipboard: () -> Unit = {},
    onStartVoiceDictation: () -> Unit = {},
    onStopVoiceDictation: () -> Unit = {},
    onDismissInlineAutofill: () -> Unit = {},
    isNumberLayerActive: Boolean = false,
    isNineGridNumberPad: Boolean = false,
    onSelectNineGridNumberPad: (Boolean) -> Unit = {},
    onAction: (ImeUiAction) -> Unit = {}
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val appLang = LocalAppLanguage.current
    val metrics = LocalKeyboardMetrics.current
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 42.dp.toPx() }
    val currentTab by rememberUpdatedState(uiState.tabMode)
    val currentOnSelectTab by rememberUpdatedState(onSelectTabMode)
    val freshClip = if (settings.clipboardEnabled && settings.clipboardQuickPasteSuggestion) {
        uiState.freshClipboardBannerItem
    } else {
        null
    }

    val slotState = remember(
        uiState.tabMode,
        uiState.isFlypyComposing,
        uiState.undoSnapshot,
        freshClip,
        uiState.rawSelectedText,
        appLang
    ) {
        TopBarSlotPolicy.resolveLeftSlots(
            activeTab = uiState.tabMode,
            isComposing = uiState.isFlypyComposing,
            hasUndoSnapshot = uiState.undoSnapshot != null,
            hasFreshClipboardBanner = freshClip != null,
            hasActiveSelection = uiState.rawSelectedText.isNotBlank(),
            lang = appLang
        )
    }

    val isQwertyRightCluster = slotState.showQwertyHoldVoiceCapsule && !uiState.isToolPanelOpen
    val isInPlaceQwertyVoiceActive = uiState.tabMode == KeyboardTabMode.QWERTY &&
        (uiState.voicePhase is VoicePhase.Recording || uiState.voicePhase is VoicePhase.Processing)
    val isInlineAutofillBannerActive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
        !uiState.isFlypyComposing &&
        !isInPlaceQwertyVoiceActive &&
        uiState.inlineAutofillState.hasVisibleSuggestions &&
        (uiState.inlineAutofillState.regularChips.any { it.view != null } ||
            uiState.inlineAutofillState.pinnedActionChips.any { it.view != null })
    val learnedTerm = uiState.autoLearnedToastTerm
    val quickToast = uiState.quickActionToast
    val isClipboardBannerActive = !isInPlaceQwertyVoiceActive &&
        !isInlineAutofillBannerActive &&
        learnedTerm.isNullOrBlank() &&
        quickToast.isNullOrBlank() &&
        slotState.showClipboardQuickPaste &&
        freshClip != null
    val hasPriorityBanner = isInPlaceQwertyVoiceActive ||
        isInlineAutofillBannerActive ||
        !learnedTerm.isNullOrBlank() ||
        !quickToast.isNullOrBlank() ||
        isClipboardBannerActive

    val wantAskAi = if (isQwertyRightCluster) {
        TopBarSlotPolicy.shouldShowTopBarAskAiPill(
            settings = settings,
            activeTab = uiState.tabMode,
            isComposing = uiState.isFlypyComposing,
            isToolPanelOpen = uiState.isToolPanelOpen,
            isClipboardOpen = uiState.isClipboardOpen,
            currentInputType = uiState.currentInputType,
            currentEditorText = uiState.currentEditorText,
            currentImeOptions = uiState.currentImeOptions,
            rawSelectedText = uiState.rawSelectedText
        )
    } else {
        false
    }

    val textMeasurer = rememberTextMeasurer()
    val isEnUi = appLang == AppLang.EN
    val pillFontSp = if (isEnUi) 10.5.sp else 11.sp
    val askAiText = AppStrings.pick(appLang, "问AI", "Ask AI", "問AI")
    val voiceIdleText = AppStrings.pick(appLang, "语音", "Voice", "語音")

    val (measuredAskAiDp, measuredPenDp, measuredVoiceDp) = remember(
        textMeasurer,
        density,
        isEnUi,
        askAiText,
        slotState.voicePenLabel,
        voiceIdleText
    ) {
        val style = TextStyle(fontSize = pillFontSp, fontWeight = FontWeight.Bold)
        fun measurePillDp(label: String, hPadEachDp: Float, iconDp: Float, gapDp: Float): Float {
            val textWidthDp = with(density) {
                textMeasurer.measure(text = label, style = style, maxLines = 1, softWrap = false).size.width.toDp().value
            }
            return (hPadEachDp * 2f) + iconDp + gapDp + textWidthDp + 2f
        }
        val hPad = if (isEnUi) 7f else 8.5f
        val gap = if (isEnUi) 3f else 3.5f
        val voicePad = if (isEnUi) 8f else 9.5f
        Triple(
            measurePillDp(askAiText, hPad, 13.5f, gap),
            measurePillDp(slotState.voicePenLabel, hPad, 13.5f, gap),
            measurePillDp(voiceIdleText, voicePad, 14f, 3.5f)
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(metrics.topBarHeight)
    ) {
        val leftTools = remember(settings.topBarLeftToolsCsv) { settings.resolvedTopBarLeftTools() }
        val effectiveShowClip = slotState.showClipboardButton && (TopBarToolIds.CLIPBOARD in leftTools)
        val effectiveShowPen = slotState.showVoicePenPill && settings.topBarShowWritePill
        val preferIconOnlyAi = !settings.topBarShowAiTextLabels
        val showHideBtn = settings.topBarShowHideKeyboard

        if (uiState.isToolPanelOpen && (uiState.isToolPanelTextEditExpanded || uiState.isToolPanelHeightExpanded)) {
            ToolPanelSubViewTopBarHeader(
                uiState = uiState,
                onCloseToolPanel = onToggleToolPanel,
                onAction = onAction
            )
            return@BoxWithConstraints
        }

        if (isNumberLayerActive && !uiState.isFlypyComposing && !uiState.isToolPanelOpen && !isInlineAutofillBannerActive) {
            val isCompactBar = maxWidth < 368.dp
            val isUltraNarrow = maxWidth < 312.dp
            val showNumberLayerUndo = slotState.showUndoButton && maxWidth >= 344.dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    TopBarToolPanelButton(
                        isOpen = uiState.isToolPanelOpen,
                        onClick = onToggleToolPanel
                    )
                    if (effectiveShowClip && !isUltraNarrow) {
                        TopBarClipboardIconButton(
                            isOpen = uiState.isClipboardOpen,
                            hasFreshClip = freshClip != null,
                            onClick = onToggleClipboard
                        )
                    }
                    if (showNumberLayerUndo) {
                        TopBarUndoIconButton(onClick = onPerformUndo)
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                TopBarNumberLayerSegmentedCapsule(
                    isNineGridNumberPad = isNineGridNumberPad,
                    compactPadding = isCompactBar,
                    onSelectNineGridNumberPad = onSelectNineGridNumberPad
                )

                Spacer(modifier = Modifier.weight(1f))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QwertyTopBarHoldVoiceCapsule(
                        isRecordingInPlace = uiState.voicePhase is VoicePhase.Recording,
                        onTapSwitchToVoice = { onSelectTabMode(KeyboardTabMode.VOICE) },
                        onStartVoiceDictation = onStartVoiceDictation,
                        onStopVoiceDictation = onStopVoiceDictation
                    )
                    if (showHideBtn && !isUltraNarrow) {
                        TopBarHideKeyboardButton(
                            onClick = { onAction(ImeUiAction.HideKeyboard) }
                        )
                    }
                }
            }
            return@BoxWithConstraints
        }

        // Dedicated full-width 34dp takeover for Android 11+ Inline Autofill suggestions
        if (!uiState.isFlypyComposing &&
            isInlineAutofillBannerActive &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TopBarToolPanelButton(
                    isOpen = uiState.isToolPanelOpen,
                    onClick = onToggleToolPanel
                )
                if (effectiveShowClip) {
                    TopBarClipboardIconButton(
                        isOpen = uiState.isClipboardOpen,
                        hasFreshClip = freshClip != null,
                        onClick = onToggleClipboard
                    )
                }
                Api30InlineAutofillViewHost.InlineAutofillBannerRow(
                    autofillState = uiState.inlineAutofillState,
                    chipHeight = metrics.candidateChipHeight,
                    onDismiss = onDismissInlineAutofill,
                    modifier = Modifier.weight(1f)
                )
            }
            return@BoxWithConstraints
        }

        val qwertyPlan = if (isQwertyRightCluster) {
            TopBarSlotPolicy.resolveQwertyBarLayout(
                availableWidthDp = maxWidth.value,
                showUndoButton = slotState.showUndoButton,
                showClipboardButton = effectiveShowClip,
                isIncognito = uiState.isIncognitoMode,
                hasPriorityBanner = hasPriorityBanner,
                isClipboardBannerActive = isClipboardBannerActive || isInlineAutofillBannerActive,
                wantAskAi = wantAskAi,
                wantVoicePen = effectiveShowPen,
                lang = appLang,
                hasActiveSelection = uiState.rawSelectedText.isNotBlank(),
                measuredAskAiFullDp = measuredAskAiDp,
                measuredPenFullDp = measuredPenDp,
                measuredVoiceFullDp = measuredVoiceDp,
                preferIconOnlyAiButtons = preferIconOnlyAi,
                showHideKeyboardButton = showHideBtn,
                leftToolCount = leftTools.size
            )
        } else {
            null
        }
        val showClipboardBtn = qwertyPlan?.showClipboardIconButton ?: effectiveShowClip
        val allowInlineBanner = qwertyPlan?.showLeftInlineBanner ?: true

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val start = down.position
                        var last = start
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            last = change.position
                            if (!change.pressed) break
                        }
                        val next = ImeLogic.resolveNextTabByHorizontalSwipe(
                            currentTab = currentTab,
                            dragOffsetX = last.x - start.x,
                            dragOffsetY = last.y - start.y,
                            thresholdPx = swipeThresholdPx
                        )
                        if (next != null) {
                            currentOnSelectTab(next)
                        }
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
        // Left Cluster: [⊞] + [↶] + [📋] + Smart Paste / Status / Style Badge (VOICE only)
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            TopBarToolPanelButton(
                isOpen = uiState.isToolPanelOpen,
                onClick = onToggleToolPanel
            )

            // 1. Stationary Left Shortcut Slots (defaults to [clipboard], never shifted when Undo pops in)
            leftTools.forEach { toolId ->
                when (toolId) {
                    TopBarToolIds.CLIPBOARD -> if (showClipboardBtn) {
                        TopBarClipboardIconButton(
                            isOpen = uiState.isClipboardOpen,
                            hasFreshClip = freshClip != null,
                            onClick = onToggleClipboard
                        )
                    }
                    TopBarToolIds.EMOJI -> TopBarPinnedToolIconButton(
                        icon = TypeFreeIcons.EmojiSmile,
                        contentDesc = tr("表情", "Emoji", "表情"),
                        active = uiState.isExpressionPanelOpen && uiState.activeExpressionTab != ExpressionTab.SYMBOL,
                        onClick = { onAction(ImeUiAction.OpenExpressionPanel(ExpressionTab.EMOJI)) }
                    )
                    TopBarToolIds.SYMBOLS -> TopBarPinnedToolIconButton(
                        icon = TypeFreeIcons.SymbolsMark,
                        contentDesc = tr("符号", "Symbols", "符號"),
                        active = uiState.isExpressionPanelOpen && uiState.activeExpressionTab == ExpressionTab.SYMBOL,
                        onClick = { onAction(ImeUiAction.OpenExpressionPanel(ExpressionTab.SYMBOL)) }
                    )
                    TopBarToolIds.TEXT_EDIT -> TopBarPinnedToolIconButton(
                        icon = TypeFreeIcons.TextCursorEdit,
                        contentDesc = tr("文本编辑", "Text Edit", "文字編輯"),
                        active = uiState.isToolPanelOpen && uiState.isToolPanelTextEditExpanded,
                        onClick = { onAction(ImeUiAction.ToggleToolPanelTextEdit) }
                    )
                    TopBarToolIds.INCOGNITO -> TopBarPinnedToolIconButton(
                        icon = TypeFreeIcons.IncognitoMask,
                        contentDesc = tr("无痕模式", "Incognito", "無痕模式"),
                        active = uiState.isIncognitoMode || settings.manualIncognitoMode,
                        onClick = onToggleManualIncognito
                    )
                    TopBarToolIds.WHISPER -> TopBarPinnedToolIconButton(
                        icon = TypeFreeIcons.WhisperWave,
                        contentDesc = tr("轻声模式", "Whisper", "輕聲模式"),
                        active = settings.whisperModeEnabled,
                        onClick = { onAction(ImeUiAction.ToggleWhisperMode) }
                    )
                    TopBarToolIds.SCHEME -> TopBarPinnedToolIconButton(
                        icon = TypeFreeIcons.KeyboardGrid,
                        contentDesc = tr("输入方案", "Scheme", "輸入方案"),
                        active = false,
                        onClick = { onAction(ImeUiAction.CycleInputScheme) }
                    )
                    TopBarToolIds.ADJUST -> TopBarPinnedToolIconButton(
                        icon = TypeFreeIcons.Tune,
                        contentDesc = tr("键盘调节", "Adjust", "鍵盤調節"),
                        active = uiState.isInlineResizeActive || uiState.isToolPanelHeightExpanded,
                        onClick = { onAction(ImeUiAction.OpenTopBarAdjust) }
                    )
                }
            }

            // 2. Always-visible Undo button when undoSnapshot != null (never swallowed by freshClip!)
            if (slotState.showUndoButton) {
                TopBarUndoIconButton(onClick = onPerformUndo)
            }

            // In VOICE / TRANSLATE / ToolPanel mode, render [✍️ 帮写/改写] on the left
            if (!isQwertyRightCluster && effectiveShowPen) {
                TopBarVoicePenPill(
                    label = slotState.voicePenLabel,
                    isHighlighted = uiState.shouldShowTopBarSpeakToEditPill,
                    compactIconOnly = (preferIconOnlyAi && uiState.rawSelectedText.isBlank()) || this@BoxWithConstraints.maxWidth < 300.dp,
                    onClick = onOpenHelpMeWrite
                )
            }

            if (uiState.isIncognitoMode) {
                Row(
                    modifier = Modifier
                        .height(24.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.panelAccentSolid.copy(alpha = 0.16f))
                        .border(1.dp, palette.panelAccentSolid.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .clickable(onClick = onToggleManualIncognito)
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    val incTint = palette.panelAccent
                    Icon(
                        imageVector = TypeFreeIcons.IncognitoMask,
                        contentDescription = tr("无痕模式", "Incognito Mode", "無痕模式"),
                        tint = incTint,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = tr("无痕", "Incog", "無痕"),
                        color = incTint,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            if (allowInlineBanner && isInPlaceQwertyVoiceActive) {
                val statusLabel = if (uiState.voicePhase is VoicePhase.Processing) {
                    tr("🎙 正在转写上屏…", "🎙 Transcribing…", "🎙 正在轉寫上屏…")
                } else {
                    tr("🎙 聆听中 · 松手上屏", "🎙 Listening · Release", "🎙 聆聽中 · 放開上屏")
                }
                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.panelAccentSolid.copy(alpha = 0.16f))
                        .border(1.dp, palette.panelAccentSolid.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = statusLabel,
                        color = palette.panelAccent,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else if (allowInlineBanner && isInlineAutofillBannerActive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Api30InlineAutofillViewHost.InlineAutofillBannerRow(
                    autofillState = uiState.inlineAutofillState,
                    chipHeight = metrics.candidateChipHeight,
                    onDismiss = onDismissInlineAutofill,
                    modifier = Modifier.weight(1f, fill = false)
                )
            } else if (allowInlineBanner && !learnedTerm.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.panelAccentSolid.copy(alpha = 0.15f))
                        .border(1.dp, palette.panelAccentSolid.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = tr(
                            "✓ 已自动收入词典「$learnedTerm」",
                            "✓ Added \"$learnedTerm\" to dictionary",
                            "✓ 已自動收入詞典「$learnedTerm」"
                        ),
                        color = palette.panelAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else if (allowInlineBanner && !quickToast.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.capsuleSelectedBg)
                        .border(1.dp, palette.keyBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = quickToast,
                        color = palette.keyTextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else if (allowInlineBanner && isClipboardBannerActive) {
                val smart = remember(freshClip.text) {
                    ClipboardSmartExtractor.extractPrimary(freshClip.text)
                }
                val clipTint = palette.panelAccent
                if (smart != null && smart.extractedValue != freshClip.text.trim()) {
                    val smartIcon: ImageVector = when (smart.kind) {
                        SmartClipKind.OTP_CODE -> TypeFreeIcons.HashCode
                        SmartClipKind.PICKUP_CODE -> TypeFreeIcons.PackageBox
                        else -> TypeFreeIcons.Clipboard
                    }
                    Row(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .height(26.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(palette.panelAccentSolid.copy(alpha = 0.15f))
                                .border(1.dp, palette.panelAccentSolid.copy(alpha = 0.48f), RoundedCornerShape(13.dp))
                                .clickable { onPasteClipboardText(smart.extractedValue) }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = smartIcon,
                                contentDescription = null,
                                tint = clipTint,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = smart.extractedValue,
                                color = clipTint,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            modifier = Modifier
                                .height(26.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(palette.keyCapBg)
                                .border(1.dp, palette.keyBorder, RoundedCornerShape(13.dp))
                                .clickable { onPasteClipboardText(freshClip.text) }
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = TypeFreeIcons.Clipboard,
                                contentDescription = null,
                                tint = palette.keyTextPrimary,
                                modifier = Modifier.size(10.5.dp)
                            )
                            Text(
                                text = tr("全文", "Full", "全文"),
                                color = palette.keyTextPrimary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                        Box(
                            modifier = Modifier
                                .requiredSize(22.dp)
                                .clip(CircleShape)
                                .background(palette.keyCapBg)
                                .border(1.dp, palette.keyBorder, CircleShape)
                                .clickable(onClick = onDismissFreshClipboardBanner),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = TypeFreeIcons.Close,
                                contentDescription = "关闭粘贴提示",
                                tint = palette.keyTextMuted,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    }
                } else {
                    val previewText = ClipboardSmartExtractor.formatSingleLinePreview(freshClip.text, 10)
                    Row(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .height(26.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(palette.panelAccentSolid.copy(alpha = 0.15f))
                                .border(1.dp, palette.panelAccentSolid.copy(alpha = 0.48f), RoundedCornerShape(13.dp))
                                .clickable { onPasteClipboardText(freshClip.text) }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = TypeFreeIcons.Clipboard,
                                contentDescription = null,
                                tint = clipTint,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = tr("粘贴「$previewText」", "Paste \"$previewText\"", "貼上「$previewText」"),
                                color = clipTint,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .requiredSize(22.dp)
                                .clip(CircleShape)
                                .background(palette.keyCapBg)
                                .border(1.dp, palette.keyBorder, CircleShape)
                                .clickable(onClick = onDismissFreshClipboardBanner),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = TypeFreeIcons.Close,
                                contentDescription = "关闭粘贴提示",
                                tint = palette.keyTextMuted,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    }
                }
            } else if (slotState.showStyleBadge) {
                // Compact Clickable Scene Style Badge (ONLY in VOICE mode, hidden in QWERTY!)
                val localizedStyle = activeStyle.copy(name = AppStrings.toneStyleName(activeStyle, appLang))
                val badgeLabel = ImeLogic.buildCompactStyleBadgeText(localizedStyle, isAutoMatched)
                val chevron = if (uiState.isStylePickerExpanded) "▴" else "▾"
                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .height(26.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(
                            if (uiState.isStylePickerExpanded) palette.capsuleSelectedBg else palette.keyCapBg
                        )
                        .border(1.dp, palette.keyBorder, RoundedCornerShape(13.dp))
                        .clickable(onClick = onToggleStylePicker)
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = badgeLabel,
                        color = palette.keyTextMuted,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        text = chevron,
                        color = palette.keyTextMuted,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(4.dp))

        // Right Cluster:
        // - In QWERTY mode: [🔍 问AI] (contextual) + [✍️ 帮写/改写] + Dark Primary [🎤 语音] (tap <220ms switches to VOICE; hold >=220ms dictates in-place)
        //   When a transient banner (clipboard paste / toast / voice listening) takes over the middle, secondary AI pills yield cleanly.
        // - In VOICE / TRANSLATE mode: Compact 2-Segment Track [鹤 打字 | 文A]
        if (isQwertyRightCluster && qwertyPlan != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (qwertyPlan.showRightAskAi) {
                    TopBarAskAiPill(
                        isSelectionActive = uiState.rawSelectedText.isNotBlank(),
                        compactIconOnly = qwertyPlan.compactAskAiIconOnly,
                        onClick = onOpenAskAiCard
                    )
                }
                if (qwertyPlan.showRightVoicePen) {
                    TopBarVoicePenPill(
                        label = slotState.voicePenLabel,
                        isHighlighted = uiState.shouldShowTopBarSpeakToEditPill,
                        compactIconOnly = qwertyPlan.compactVoicePenIconOnly,
                        onClick = onOpenHelpMeWrite
                    )
                }
                if (qwertyPlan.showRightAskAi || qwertyPlan.showRightVoicePen) {
                    Spacer(modifier = Modifier.width(2.dp))
                }
                QwertyTopBarHoldVoiceCapsule(
                    isRecordingInPlace = uiState.voicePhase is VoicePhase.Recording,
                    onTapSwitchToVoice = { onSelectTabMode(KeyboardTabMode.VOICE) },
                    onStartVoiceDictation = onStartVoiceDictation,
                    onStopVoiceDictation = onStopVoiceDictation
                )
                if (showHideBtn) {
                    // 8dp anti-mis-tap spacing (3dp row spacing + 5dp spacer) between hold-voice capsule and Hide Keyboard
                    Spacer(modifier = Modifier.width(5.dp))
                    TopBarHideKeyboardButton(
                        onClick = { onAction(ImeUiAction.HideKeyboard) }
                    )
                }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .height(29.dp)
                        .clip(RoundedCornerShape(14.5.dp))
                        .background(palette.capsuleTrackBg)
                        .border(1.dp, palette.keyBorder, RoundedCornerShape(14.5.dp))
                        .padding(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (uiState.tabMode != KeyboardTabMode.VOICE) {
                        ModeSegmentItem(
                            selected = false,
                            width = 30.dp,
                            onClick = { onSelectTabMode(KeyboardTabMode.VOICE) }
                        ) { contentColor ->
                            Icon(
                                imageVector = TypeFreeIcons.VoiceWaveform,
                                contentDescription = "语音模式",
                                tint = contentColor,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    val schemeBadge = if (uiState.isFlypyChineseMode) {
                        AppStrings.inputSchemeShortBadge(uiState.activeInputScheme, appLang)
                    } else {
                        "EN"
                    }
                    ModeSegmentItem(
                        selected = uiState.tabMode == KeyboardTabMode.QWERTY && !uiState.isToolPanelOpen,
                        width = 52.dp,
                        onClick = {
                            if (uiState.tabMode == KeyboardTabMode.QWERTY && !uiState.isToolPanelOpen) {
                                onToggleFlypyLanguageMode()
                            } else {
                                onSelectTabMode(KeyboardTabMode.QWERTY)
                            }
                        }
                    ) { contentColor ->
                        Text(
                            text = if (appLang == AppLang.EN) {
                                if (uiState.isFlypyChineseMode) "$schemeBadge Type" else "ABC"
                            } else {
                                "$schemeBadge 打字"
                            },
                            color = contentColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    ModeSegmentItem(
                        selected = uiState.tabMode == KeyboardTabMode.TRANSLATE && !uiState.isToolPanelOpen,
                        width = 34.dp,
                        onClick = { onSelectTabMode(KeyboardTabMode.TRANSLATE) }
                    ) { contentColor ->
                        Text(
                            text = "文A",
                            color = contentColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
                if (showHideBtn) {
                    TopBarHideKeyboardButton(
                        onClick = { onAction(ImeUiAction.HideKeyboard) }
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun TopBarNumberLayerSegmentedCapsule(
    isNineGridNumberPad: Boolean,
    compactPadding: Boolean = false,
    onSelectNineGridNumberPad: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val view = LocalView.current
    val hPad = if (compactPadding) 6.dp else 9.dp

    Row(
        modifier = modifier
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.capsuleTrackBg)
            .border(1.dp, palette.keyBorder, RoundedCornerShape(14.dp))
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        val rowSelected = !isNineGridNumberPad
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(if (rowSelected) palette.capsuleSelectedBg else Color.Transparent)
                .then(
                    if (rowSelected) {
                        Modifier.border(0.6.dp, palette.keyBorder, RoundedCornerShape(12.dp))
                    } else {
                        Modifier
                    }
                )
                .clickable {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    onSelectNineGridNumberPad(false)
                }
                .padding(horizontal = hPad),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = tr("横排数符", "Row", "橫排數符"),
                color = if (rowSelected) palette.keyTextPrimary else palette.keyTextMuted,
                fontSize = 11.sp,
                fontWeight = if (rowSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }

        val nineSelected = isNineGridNumberPad
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(if (nineSelected) palette.capsuleSelectedBg else Color.Transparent)
                .then(
                    if (nineSelected) {
                        Modifier.border(0.6.dp, palette.keyBorder, RoundedCornerShape(12.dp))
                    } else {
                        Modifier
                    }
                )
                .clickable {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    onSelectNineGridNumberPad(true)
                }
                .padding(horizontal = hPad),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = tr("九宫数字", "9-Pad", "九宮數字"),
                color = if (nineSelected) palette.keyTextPrimary else palette.keyTextMuted,
                fontSize = 11.sp,
                fontWeight = if (nineSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TopBarVoicePenPill(
    label: String,
    isHighlighted: Boolean,
    compactIconOnly: Boolean = false,
    onClick: () -> Unit
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val isEn = LocalAppLanguage.current == AppLang.EN
    if (compactIconOnly) {
        Box(
            modifier = Modifier
                .width(34.dp)
                .height(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (isHighlighted) palette.primaryMicSolid else Color.Transparent)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = TypeFreeIcons.EditPen,
                contentDescription = label,
                tint = if (isHighlighted) palette.onPrimaryMic else palette.keyTextPrimary,
                modifier = Modifier.size(20.5.dp)
            )
        }
        return
    }
    Row(
        modifier = Modifier
            .height(29.dp)
            .clip(RoundedCornerShape(14.5.dp))
            .background(if (isHighlighted) palette.primaryMicSolid else palette.keyCapBg)
            .then(
                if (isHighlighted) Modifier
                else Modifier.border(1.dp, palette.keyBorder, RoundedCornerShape(14.5.dp))
            )
            .clickable(onClick = onClick)
            .padding(horizontal = if (isEn) 7.dp else 8.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isEn) 3.dp else 3.5.dp)
    ) {
        Icon(
            imageVector = TypeFreeIcons.EditPen,
            contentDescription = label,
            tint = if (isHighlighted) palette.onPrimaryMic else palette.keyTextPrimary,
            modifier = Modifier.size(13.5.dp)
        )
        Text(
            text = label,
            color = if (isHighlighted) palette.onPrimaryMic else palette.keyTextPrimary,
            fontSize = if (isEn) 10.5.sp else 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

private val AskAiPillIndigo = Color(0xFF6366F1)

@Composable
fun TopBarAskAiPill(
    isSelectionActive: Boolean = false,
    compactIconOnly: Boolean = false,
    onClick: () -> Unit
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val isEn = LocalAppLanguage.current == AppLang.EN
    val fgColor = if (palette.isDark) Color(0xFFA5B4FC) else Color(0xFF4F46E5)
    val bgAlpha = if (isSelectionActive) 0.24f else if (palette.isDark) 0.17f else 0.12f
    if (compactIconOnly) {
        Box(
            modifier = Modifier
                .width(34.dp)
                .height(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(AskAiPillIndigo.copy(alpha = bgAlpha))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = TypeFreeIcons.Search,
                contentDescription = tr("问AI", "Ask AI", "問AI"),
                tint = fgColor,
                modifier = Modifier.size(18.dp)
            )
        }
        return
    }
    Row(
        modifier = Modifier
            .height(29.dp)
            .clip(RoundedCornerShape(14.5.dp))
            .background(AskAiPillIndigo.copy(alpha = bgAlpha))
            .then(
                if (isSelectionActive) {
                    Modifier.border(1.dp, AskAiPillIndigo.copy(alpha = 0.55f), RoundedCornerShape(14.5.dp))
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = if (isEn) 7.dp else 8.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isEn) 3.dp else 3.5.dp)
    ) {
        Icon(
            imageVector = TypeFreeIcons.Search,
            contentDescription = tr("问AI", "Ask AI", "問AI"),
            tint = fgColor,
            modifier = Modifier.size(13.5.dp)
        )
        Text(
            text = tr("问AI", "Ask AI", "問AI"),
            color = fgColor,
            fontSize = if (isEn) 10.5.sp else 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun QwertyTopBarHoldVoiceCapsule(
    isRecordingInPlace: Boolean,
    onTapSwitchToVoice: () -> Unit,
    onStartVoiceDictation: () -> Unit,
    onStopVoiceDictation: () -> Unit
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val currentOnTap by rememberUpdatedState(onTapSwitchToVoice)
    val currentOnStart by rememberUpdatedState(onStartVoiceDictation)
    val currentOnStop by rememberUpdatedState(onStopVoiceDictation)
    var isHoldingMic by remember { mutableStateOf(false) }

    val activeHighlight = isHoldingMic || isRecordingInPlace
    val bgColor = if (activeHighlight) palette.panelAccentSolid else palette.primaryMicSolid
    val fgColor = if (activeHighlight) Color.White else palette.onPrimaryMic

    Row(
        modifier = Modifier
            .height(29.dp)
            .clip(RoundedCornerShape(14.5.dp))
            .background(bgColor)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    var holdTriggered = false
                    val holdJob: Job = scope.launch {
                        delay(ImeLogic.TOP_BAR_VOICE_HOLD_MS)
                        holdTriggered = true
                        isHoldingMic = true
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        currentOnStart()
                    }
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                        }
                    } finally {
                        holdJob.cancel()
                        isHoldingMic = false
                    }
                    if (holdTriggered) {
                        currentOnStop()
                    } else {
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        currentOnTap()
                    }
                }
            }
            .padding(horizontal = if (LocalAppLanguage.current == AppLang.EN) 8.dp else 9.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.5.dp)
    ) {
        Icon(
            imageVector = TypeFreeIcons.Mic,
            contentDescription = tr("轻点切语音 / 按住说上屏", "Tap for Voice / Hold to dictate", "輕點切語音 / 按住說上屏"),
            tint = fgColor,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = if (activeHighlight) tr("松手上屏", "Release", "放開上屏") else tr("语音", "Voice", "語音"),
            color = fgColor,
            fontSize = if (LocalAppLanguage.current == AppLang.EN) 10.5.sp else 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TopBarHideKeyboardButton(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    Box(
        modifier = Modifier
            .width(34.dp)
            .height(32.dp)
            .clip(RoundedCornerShape(10.dp))
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                } else {
                    Modifier.clickable(onClick = onClick)
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = TypeFreeIcons.KeyboardHide,
            contentDescription = tr("收起键盘", "Hide Keyboard", "收起鍵盤"),
            tint = palette.keyTextPrimary,
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
fun TopBarClipboardIconButton(
    isOpen: Boolean,
    hasFreshClip: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val bgColor = if (isOpen) palette.primaryMicSolid else Color.Transparent
    val iconTint = if (isOpen) palette.onPrimaryMic else palette.keyTextPrimary

    Box(
        modifier = Modifier
            .width(34.dp)
            .height(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(34.dp)
                .height(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(bgColor)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = TypeFreeIcons.Clipboard,
                contentDescription = "剪贴板",
                tint = iconTint,
                modifier = Modifier.size(20.5.dp)
            )
        }
        if (hasFreshClip && !isOpen) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-4).dp, y = 4.dp)
                    .requiredSize(6.dp)
                    .clip(CircleShape)
                    .background(palette.panelAccentSolid)
            )
        }
    }
}

@Composable
fun TopBarUndoIconButton(
    onClick: () -> Unit
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    Box(
        modifier = Modifier
            .width(34.dp)
            .height(32.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = TypeFreeIcons.Undo,
            contentDescription = "撤销",
            tint = palette.keyTextPrimary,
            modifier = Modifier.size(20.5.dp)
        )
    }
}

@Composable
private fun ModeSegmentItem(
    selected: Boolean,
    width: androidx.compose.ui.unit.Dp = 33.dp,
    onClick: () -> Unit,
    content: @Composable (Color) -> Unit
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val contentColor = if (selected) palette.keyTextPrimary else palette.keyTextMuted

    Box(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .clip(RoundedCornerShape(13.dp))
            .background(if (selected) palette.capsuleSelectedBg else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content(contentColor)
    }
}

@Composable
fun InlineStyleSelectorStrip(
    settings: AppSettings,
    onSelectAutoStyle: () -> Unit,
    onSelectManualStyle: (ToneStyle) -> Unit,
    onOpenStyleRules: () -> Unit
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val appLang = LocalAppLanguage.current
    val isAutoSelected = settings.selectedManualStyleId == "auto"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StyleChoicePill(
            text = tr("自动场景感知", "Auto App-Aware", "自動場景感知"),
            leadingIcon = TypeFreeIcons.Sparkles,
            selected = isAutoSelected,
            onClick = onSelectAutoStyle
        )

        settings.styles.forEach { style ->
            val selected = !isAutoSelected && settings.selectedManualStyleId == style.id
            StyleChoicePill(
                text = "${style.emoji} ${AppStrings.toneStyleName(style, appLang)}",
                selected = selected,
                onClick = { onSelectManualStyle(style) }
            )
        }

        Box(
            modifier = Modifier
                .fillMaxHeight()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.keyCapBg)
                .border(1.dp, palette.keyBorder, RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenStyleRules)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = tr("管理风格 ›", "Manage Styles ›", "管理風格 ›"),
                color = palette.keyTextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun StyleChoicePill(
    text: String,
    leadingIcon: ImageVector? = null,
    selected: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val fgColor = if (selected) palette.onPrimaryMic else palette.keyTextPrimary
    Row(
        modifier = Modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) palette.primaryMicSolid else palette.keyCapBg)
            .border(
                width = 1.dp,
                color = if (selected) Color.Transparent else palette.keyBorder,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(12.dp)
            )
        }
        Text(
            text = text,
            color = fgColor,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}

/**
 * Isolated Android 11+ (`API 30+`) host for [InlineContentView] system autofill/OTP chips (`Issue #14`).
 * Kept inside a `@RequiresApi(R)` object so pre-API-30 ART class verification never touches `InlineContentView`.
 */
internal data class InlineClipBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    fun toAndroidRect(): Rect = Rect(left, top, right, bottom)
}

internal fun computeInlineChipClipBounds(
    scrollX: Int,
    viewportWidth: Int,
    childLeft: Int,
    childWidth: Int,
    childHeight: Int
): InlineClipBounds? {
    if (viewportWidth <= 0 || childWidth <= 0 || childHeight <= 0) return null
    val visLeft = (scrollX - childLeft).coerceIn(0, childWidth)
    val visRight = (scrollX + viewportWidth - childLeft).coerceIn(0, childWidth)
    if (visLeft >= visRight) return InlineClipBounds(0, 0, 0, 0)
    if (visLeft == 0 && visRight == childWidth) return null
    return InlineClipBounds(visLeft, 0, visRight, childHeight)
}

internal fun computeInlineChipClipRect(
    scrollX: Int,
    viewportWidth: Int,
    childLeft: Int,
    childWidth: Int,
    childHeight: Int
): Rect? = computeInlineChipClipBounds(
    scrollX = scrollX,
    viewportWidth = viewportWidth,
    childLeft = childLeft,
    childWidth = childWidth,
    childHeight = childHeight
)?.toAndroidRect()

@RequiresApi(Build.VERSION_CODES.R)
private object Api30InlineAutofillViewHost {

    @Composable
    fun InlineAutofillBannerRow(
        autofillState: InlineAutofillUiState,
        chipHeight: Dp,
        onDismiss: () -> Unit,
        modifier: Modifier = Modifier
    ) {
        val palette = LocalTypeFreeKeyboardPalette.current
        val density = LocalDensity.current
        val chipGapPx = remember(density) { with(density) { 4.dp.roundToPx() } }

        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            val visibleRegularChips = remember(autofillState.regularChips) {
                autofillState.regularChips.filter { it.view != null }
            }
            val visiblePinnedChips = remember(autofillState.pinnedActionChips) {
                autofillState.pinnedActionChips.filter { it.view != null }
            }

            Box(
                modifier = Modifier
                    .requiredSize(26.dp)
                    .clip(CircleShape)
                    .background(palette.keyCapBg)
                    .border(1.dp, palette.keyBorder, CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = TypeFreeIcons.Close,
                    contentDescription = tr("关闭自动填充建议", "Dismiss autofill", "關閉自動填入建議"),
                    tint = palette.keyTextMuted,
                    modifier = Modifier.size(11.dp)
                )
            }

            visiblePinnedChips.forEach { chip ->
                val inlineView = chip.view ?: return@forEach
                key(autofillState.sessionId, chip.descriptor.index) {
                    InlineChipAndroidView(
                        inlineView = inlineView,
                        targetWidthPx = chip.widthPx,
                        targetHeightPx = chip.heightPx
                    )
                }
            }

            if (visibleRegularChips.isNotEmpty()) {
                AndroidView(
                    modifier = Modifier
                        .weight(1f)
                        .height(chipHeight),
                    factory = { ctx ->
                        InlineAutofillScrollView(ctx).apply {
                            syncChips(
                                sessionId = autofillState.sessionId,
                                chips = visibleRegularChips,
                                chipGapPx = chipGapPx
                            )
                        }
                    },
                    update = { scrollView ->
                        scrollView.syncChips(
                            sessionId = autofillState.sessionId,
                            chips = visibleRegularChips,
                            chipGapPx = chipGapPx
                        )
                    },
                    onRelease = { scrollView ->
                        scrollView.clearChips()
                    }
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }

    private class InlineAutofillScrollView(context: Context) : HorizontalScrollView(context) {

        private data class ChipSpec(
            val view: InlineContentView,
            val widthPx: Int,
            val heightPx: Int
        )

        private data class SyncedClipState(
            val visible: Boolean,
            val bounds: InlineClipBounds?,
            val syncedSurfaceControl: SurfaceControl?
        )

        private val contentRow: LinearLayout = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
        }

        private val surfaceControls = IdentityHashMap<InlineContentView, SurfaceControl>()
        private val lastSyncedStates = IdentityHashMap<InlineContentView, SyncedClipState>()

        private var lastSessionId: Long = Long.MIN_VALUE
        private var currentChipSpecs: List<ChipSpec> = emptyList()
        private var currentGapPx: Int = -1

        private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
            updateInlineClipBounds(forceTx = false)
            true
        }

        init {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isFillViewport = false
            clipChildren = true
            clipToPadding = true
            addView(
                contentRow,
                LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }

        fun syncChips(
            sessionId: Long,
            chips: List<InflatedInlineChip>,
            chipGapPx: Int
        ) {
            val targetSpecs = chips.mapNotNull { chip ->
                val inlineView = chip.view ?: return@mapNotNull null
                val resolvedWidthPx = chip.widthPx.takeIf { it > 0 }
                    ?: inlineView.layoutParams?.width?.takeIf { it > 0 }
                    ?: 0
                val resolvedHeightPx = chip.heightPx.takeIf { it > 0 }
                    ?: inlineView.layoutParams?.height?.takeIf { it > 0 }
                    ?: 0
                ChipSpec(inlineView, resolvedWidthPx, resolvedHeightPx)
            }

            val sameListAndSizes = sessionId == lastSessionId &&
                chipGapPx == currentGapPx &&
                targetSpecs.size == currentChipSpecs.size &&
                targetSpecs.indices.all { i ->
                    val a = targetSpecs[i]
                    val b = currentChipSpecs[i]
                    a.view === b.view &&
                        a.widthPx == b.widthPx &&
                        a.heightPx == b.heightPx &&
                        a.view.parent === contentRow
                }
            if (sameListAndSizes) {
                updateInlineClipBounds(forceTx = false)
                return
            }

            resetAllChildClipStates()
            contentRow.removeAllViews()

            targetSpecs.forEachIndexed { idx, spec ->
                val childView = spec.view
                (childView.parent as? ViewGroup)?.removeView(childView)
                childView.visibility = View.VISIBLE
                runCatching { childView.clipBounds = null }
                runCatching { childView.isZOrderedOnTop = true }
                runCatching {
                    childView.surfaceControl?.takeIf { it.isValid }?.let { sc ->
                        surfaceControls[childView] = sc
                    }
                    childView.setSurfaceControlCallback(
                        object : InlineContentView.SurfaceControlCallback {
                            override fun onCreated(surfaceControl: SurfaceControl) {
                                surfaceControls[childView] = surfaceControl
                                lastSyncedStates.remove(childView)
                                updateInlineClipBounds(forceTx = true)
                            }

                            override fun onDestroyed(surfaceControl: SurfaceControl) {
                                if (surfaceControls[childView] === surfaceControl) {
                                    surfaceControls.remove(childView)
                                }
                                lastSyncedStates.remove(childView)
                            }
                        }
                    )
                }
                val lp = LinearLayout.LayoutParams(
                    if (spec.widthPx > 0) spec.widthPx else ViewGroup.LayoutParams.WRAP_CONTENT,
                    if (spec.heightPx > 0) spec.heightPx else ViewGroup.LayoutParams.WRAP_CONTENT
                )
                if (idx < targetSpecs.lastIndex) {
                    lp.marginEnd = chipGapPx
                }
                contentRow.addView(childView, lp)
            }

            currentChipSpecs = targetSpecs
            currentGapPx = chipGapPx
            if (sessionId != lastSessionId) {
                lastSessionId = sessionId
                scrollTo(0, 0)
            }
            post { updateInlineClipBounds(forceTx = true) }
        }

        fun clearChips() {
            resetAllChildClipStates()
            contentRow.removeAllViews()
            currentChipSpecs = emptyList()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            viewTreeObserver.removeOnPreDrawListener(preDrawListener)
            viewTreeObserver.addOnPreDrawListener(preDrawListener)
            post { updateInlineClipBounds(forceTx = true) }
        }

        override fun onDetachedFromWindow() {
            if (viewTreeObserver.isAlive) {
                viewTreeObserver.removeOnPreDrawListener(preDrawListener)
            }
            resetAllChildClipStates()
            super.onDetachedFromWindow()
        }

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                ImeDiagnosticLogger.record(
                    category = "AUTOFILL",
                    event = "hsv_down",
                    detail = "vw=${width.coerceAtMost(99_999)} cw=${contentRow.width.coerceAtMost(99_999)} sx=${scrollX.coerceAtMost(99_999)}"
                )
            }
            return super.dispatchTouchEvent(ev)
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN || ev.actionMasked == MotionEvent.ACTION_MOVE) {
                if (canScrollHorizontally(-1) || canScrollHorizontally(1)) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
            }
            return super.onInterceptTouchEvent(ev)
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN || ev.actionMasked == MotionEvent.ACTION_MOVE) {
                if (canScrollHorizontally(-1) || canScrollHorizontally(1)) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
            }
            return super.onTouchEvent(ev)
        }

        override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
            super.onScrollChanged(l, t, oldl, oldt)
            updateInlineClipBounds(forceTx = true)
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            super.onLayout(changed, l, t, r, b)
            updateInlineClipBounds(forceTx = true)
        }

        @RequiresApi(Build.VERSION_CODES.TIRAMISU)
        private fun applySurfaceCropApi33(
            tx: SurfaceControl.Transaction,
            sc: SurfaceControl,
            crop: Rect?
        ) {
            tx.setCrop(sc, crop)
        }

        private fun resolveSurfaceControl(child: InlineContentView): SurfaceControl? {
            val cached = surfaceControls[child]
            if (cached != null && cached.isValid) return cached
            val live = runCatching { child.surfaceControl }.getOrNull()
            if (live != null && live.isValid) {
                surfaceControls[child] = live
                return live
            }
            return null
        }

        private fun resetAllChildClipStates() {
            val supportsApi33Crop = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            var tx: SurfaceControl.Transaction? = null
            for (i in 0 until contentRow.childCount) {
                val child = contentRow.getChildAt(i) as? InlineContentView ?: continue
                runCatching { child.setSurfaceControlCallback(null) }
                child.visibility = View.VISIBLE
                runCatching { child.clipBounds = null }
                val sc = resolveSurfaceControl(child)
                if (sc != null) {
                    val activeTx = tx ?: SurfaceControl.Transaction().also { tx = it }
                    runCatching { activeTx.setVisibility(sc, true) }
                    if (supportsApi33Crop) {
                        runCatching { applySurfaceCropApi33(activeTx, sc, null) }
                    }
                }
            }
            tx?.let { activeTx ->
                runCatching { activeTx.apply() }
                runCatching { activeTx.close() }
            }
            surfaceControls.clear()
            lastSyncedStates.clear()
        }

        private fun updateInlineClipBounds(forceTx: Boolean = false) {
            val viewportWidth = width - paddingLeft - paddingRight
            if (viewportWidth <= 0) return
            val effectiveScrollX = scrollX + paddingLeft
            val rowLeftOffset = contentRow.left
            val supportsApi33Crop = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            var tx: SurfaceControl.Transaction? = null

            for (i in 0 until contentRow.childCount) {
                val child = contentRow.getChildAt(i) as? InlineContentView ?: continue
                val nextBounds = computeInlineChipClipBounds(
                    scrollX = effectiveScrollX,
                    viewportWidth = viewportWidth,
                    childLeft = rowLeftOffset + child.left,
                    childWidth = child.width,
                    childHeight = child.height
                )

                val wantVisible: Boolean
                val wantViewClip: InlineClipBounds?
                val wantSurfaceCrop: InlineClipBounds?
                when {
                    nextBounds == null -> {
                        wantVisible = true
                        wantViewClip = null
                        wantSurfaceCrop = null
                    }
                    nextBounds.left >= nextBounds.right -> {
                        wantVisible = false
                        wantViewClip = nextBounds
                        wantSurfaceCrop = nextBounds
                    }
                    supportsApi33Crop -> {
                        wantVisible = true
                        wantViewClip = nextBounds
                        wantSurfaceCrop = nextBounds
                    }
                    nextBounds.left > 0 -> {
                        wantVisible = false
                        wantViewClip = InlineClipBounds(0, 0, 0, 0)
                        wantSurfaceCrop = null
                    }
                    else -> {
                        wantVisible = true
                        wantViewClip = nextBounds
                        wantSurfaceCrop = null
                    }
                }

                if (child.visibility != View.VISIBLE) {
                    child.visibility = View.VISIBLE
                }
                val prevRect = child.clipBounds
                val viewClipUnchanged = if (wantViewClip == null) {
                    prevRect == null
                } else {
                    prevRect != null &&
                        prevRect.left == wantViewClip.left &&
                        prevRect.top == wantViewClip.top &&
                        prevRect.right == wantViewClip.right &&
                        prevRect.bottom == wantViewClip.bottom
                }
                if (!viewClipUnchanged) {
                    runCatching { child.clipBounds = wantViewClip?.toAndroidRect() }
                }

                val sc = resolveSurfaceControl(child)
                val prevSync = lastSyncedStates[child]
                val syncChanged = prevSync == null ||
                    prevSync.visible != wantVisible ||
                    prevSync.bounds != wantSurfaceCrop ||
                    prevSync.syncedSurfaceControl !== sc
                if (sc != null && (syncChanged || forceTx)) {
                    val activeTx = tx ?: SurfaceControl.Transaction().also { tx = it }
                    runCatching { activeTx.setVisibility(sc, wantVisible) }
                    if (supportsApi33Crop) {
                        runCatching { applySurfaceCropApi33(activeTx, sc, wantSurfaceCrop?.toAndroidRect()) }
                    }
                    lastSyncedStates[child] = SyncedClipState(wantVisible, wantSurfaceCrop, sc)
                } else if (sc == null) {
                    lastSyncedStates[child] = SyncedClipState(wantVisible, wantSurfaceCrop, null)
                }
            }

            tx?.let { activeTx ->
                runCatching { activeTx.apply() }
                runCatching { activeTx.close() }
            }
        }
    }

    @Composable
    private fun InlineChipAndroidView(
        inlineView: InlineContentView,
        targetWidthPx: Int,
        targetHeightPx: Int
    ) {
        val density = LocalDensity.current
        val resolvedWidthPx = remember(inlineView, targetWidthPx) {
            targetWidthPx.takeIf { it > 0 }
                ?: inlineView.layoutParams?.width?.takeIf { it > 0 }
                ?: 0
        }
        val resolvedHeightPx = remember(inlineView, targetHeightPx) {
            targetHeightPx.takeIf { it > 0 }
                ?: inlineView.layoutParams?.height?.takeIf { it > 0 }
                ?: 0
        }
        val sizeModifier = with(density) {
            var mod: Modifier = Modifier
            if (resolvedWidthPx > 0) mod = mod.width(resolvedWidthPx.toDp())
            if (resolvedHeightPx > 0) mod = mod.height(resolvedHeightPx.toDp())
            mod
        }
        AndroidView(
            modifier = sizeModifier,
            factory = { ctx ->
                FrameLayout(ctx).apply {
                    clipChildren = true
                    clipToPadding = true
                    (inlineView.parent as? ViewGroup)?.removeView(inlineView)
                    inlineView.visibility = View.VISIBLE
                    runCatching { inlineView.clipBounds = null }
                    runCatching { inlineView.isZOrderedOnTop = true }
                    val lp = FrameLayout.LayoutParams(
                        if (resolvedWidthPx > 0) resolvedWidthPx else ViewGroup.LayoutParams.WRAP_CONTENT,
                        if (resolvedHeightPx > 0) resolvedHeightPx else ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                    addView(inlineView, lp)
                }
            },
            update = { container ->
                if (inlineView.parent !== container) {
                    (inlineView.parent as? ViewGroup)?.removeView(inlineView)
                    inlineView.visibility = View.VISIBLE
                    runCatching { inlineView.clipBounds = null }
                    runCatching { inlineView.isZOrderedOnTop = true }
                    val lp = FrameLayout.LayoutParams(
                        if (resolvedWidthPx > 0) resolvedWidthPx else ViewGroup.LayoutParams.WRAP_CONTENT,
                        if (resolvedHeightPx > 0) resolvedHeightPx else ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                    container.addView(inlineView, lp)
                } else {
                    val curLp = inlineView.layoutParams
                    if (resolvedWidthPx > 0 && curLp != null && curLp.width != resolvedWidthPx) {
                        curLp.width = resolvedWidthPx
                        if (resolvedHeightPx > 0) curLp.height = resolvedHeightPx
                        inlineView.layoutParams = curLp
                    }
                    runCatching { inlineView.clipBounds = null }
                    runCatching { inlineView.isZOrderedOnTop = true }
                }
            }
        )
    }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopBarPinnedToolIconButton(
    icon: ImageVector? = null,
    glyph: String? = null,
    contentDesc: String,
    active: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val activeTint = palette.panelAccent
    Box(
        modifier = Modifier
            .width(34.dp)
            .height(32.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) palette.panelAccentSolid.copy(alpha = 0.16f) else Color.Transparent)
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                } else {
                    Modifier.clickable(onClick = onClick)
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = if (active) activeTint else palette.keyTextPrimary,
                modifier = Modifier.size(20.5.dp)
            )
        } else if (glyph != null) {
            Text(
                text = glyph,
                color = if (active) activeTint else palette.keyTextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ToolPanelSubViewTopBarHeader(
    uiState: ImeUiState,
    onCloseToolPanel: () -> Unit,
    onAction: (ImeUiAction) -> Unit
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    if (uiState.isToolPanelTextEditExpanded) {
        val activeAccent = palette.panelAccent
        val toastText = uiState.quickActionToast?.takeIf { it.isNotBlank() }
        val isSelectHighlighted = uiState.isTextEditSelectionMode || uiState.textEditSelectedCharCount > 0
        val statusText = when {
            toastText != null -> toastText
            uiState.textEditSelectedCharCount > 0 -> tr(
                "已选 ${uiState.textEditSelectedCharCount} 字",
                "${uiState.textEditSelectedCharCount} sel",
                "已選 ${uiState.textEditSelectedCharCount} 字"
            )
            uiState.isTextEditSelectionMode -> tr("选择模式", "Select Mode", "選擇模式")
            else -> tr("移动光标", "Move Cursor", "移動游標")
        }
        val useEmeraldPill = toastText == null && isSelectHighlighted
        val pillBg = when {
            toastText != null -> palette.capsuleSelectedBg
            useEmeraldPill -> palette.panelAccentSolid.copy(alpha = if (palette.isDark) 0.22f else 0.14f)
            else -> palette.capsuleTrackBg
        }
        val pillBorder = when {
            useEmeraldPill -> palette.panelAccentSolid.copy(alpha = 0.65f)
            else -> palette.keyBorder
        }
        val pillFg = when {
            toastText != null -> palette.keyTextPrimary
            useEmeraldPill -> activeAccent
            else -> palette.keyTextMuted
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .requiredSize(26.dp)
                        .clip(CircleShape)
                        .background(palette.keyCapBg)
                        .border(1.dp, palette.keyBorder, CircleShape)
                        .clickable { onAction(ImeUiAction.ToggleToolPanelTextEdit) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = TypeFreeIcons.ChevronLeft,
                        contentDescription = tr("返回上一级", "Back", "返回上一層"),
                        tint = palette.keyTextPrimary,
                        modifier = Modifier.size(13.5.dp)
                    )
                }

                Text(
                    text = tr("文本编辑", "Text Edit", "文字編輯"),
                    color = palette.keyTextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )

                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .height(23.dp)
                        .clip(RoundedCornerShape(11.5.dp))
                        .background(pillBg)
                        .border(0.8.dp, pillBorder, RoundedCornerShape(11.5.dp))
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = statusText,
                        color = pillFg,
                        fontSize = 10.5.sp,
                        fontWeight = if (useEmeraldPill || toastText != null) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Box(
                modifier = Modifier
                    .height(26.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(palette.keyCapBg)
                    .border(1.dp, palette.keyBorder, RoundedCornerShape(13.dp))
                    .clickable(onClick = onCloseToolPanel)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = tr("返回", "Back", "返回"),
                    color = palette.keyTextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
        return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .requiredSize(26.dp)
                    .clip(CircleShape)
                    .background(palette.keyCapBg)
                    .border(1.dp, palette.keyBorder, CircleShape)
                    .clickable { onAction(ImeUiAction.ToggleToolPanelHeight) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = TypeFreeIcons.ChevronLeft,
                    contentDescription = tr("返回上一级", "Back", "返回上一層"),
                    tint = palette.keyTextPrimary,
                    modifier = Modifier.size(13.5.dp)
                )
            }

            Text(
                text = tr("键盘调节", "Keyboard Size", "鍵盤調節"),
                color = palette.keyTextPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }

        Box(
            modifier = Modifier
                .requiredSize(28.dp)
                .clip(CircleShape)
                .background(palette.capsuleSelectedBg)
                .border(1.dp, palette.keyBorder, CircleShape)
                .clickable(onClick = onCloseToolPanel),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = TypeFreeIcons.Close,
                contentDescription = tr("关闭面板", "Close", "關閉面板"),
                tint = palette.keyTextPrimary,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}
