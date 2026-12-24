package com.typefree.ime.ime.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.typefree.ime.data.AppSettings
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.i18n.AppStrings
import com.typefree.ime.i18n.LocalAppLanguage
import com.typefree.ime.i18n.tr
import com.typefree.ime.ime.AiInlineInputTarget
import com.typefree.ime.ime.ImeLogic
import com.typefree.ime.ime.ImeUiAction
import com.typefree.ime.ime.ImeUiState
import com.typefree.ime.ime.LocalKeyboardMetrics
import com.typefree.ime.ime.QuickEditChip
import com.typefree.ime.ime.VoicePhase
import com.typefree.ime.ime.chrome.ErrorContextBanner
import com.typefree.ime.ime.chrome.SubPanelHeaderBridgeBar
import com.typefree.ime.ime.chrome.SubPanelVoiceTriggerRow
import com.typefree.ime.ui.AppDestinations
import com.typefree.ime.ui.components.TypeFreeIcons
import com.typefree.ime.ui.theme.LocalTypeFreeKeyboardPalette

@Composable
fun SpeakToEditPanel(
    uiState: ImeUiState,
    settings: AppSettings = AppSettings(),
    amplitudeProvider: () -> Float = { 0f },
    amplitudes: List<Float> = emptyList(),
    elapsedMs: Long,
    onDismissSelection: () -> Unit,
    onSwitchToQwerty: () -> Unit,
    onOpenClipboard: () -> Unit,
    onQuickChipClick: (QuickEditChip) -> Unit,
    onStartRecording: () -> Unit,
    onReleaseRecording: () -> Unit,
    onFinishHandsFree: () -> Unit,
    onCancelRecording: () -> Unit,
    onOpenHostApp: (Int) -> Unit,
    onRetryLastAudio: () -> Unit,
    onDismissError: () -> Unit,
    onHideKeyboard: () -> Unit,
    onSwitchKeyboard: () -> Unit,
    onShowImePicker: () -> Unit,
    onAskAiSelection: (() -> Unit)? = null,
    onAction: (ImeUiAction) -> Unit = {}
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val s = LocalKeyboardMetrics.current.elementScale
    val phase = uiState.voicePhase
    val isBusy = phase is VoicePhase.Recording || phase is VoicePhase.Processing
    val inlineTypedDraft = uiState.aiInlineInputBuffer.trim()

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = (2f * s).dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Header: Brand Logo + `TypeFree · 语音编辑` + Top-Right Direct QWERTY / Clipboard / `×`
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .requiredWidth(IntrinsicSize.Max)
                            .padding(vertical = 3.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = TypeFreeIcons.LogoMark,
                            contentDescription = null,
                            tint = palette.keyTextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "TypeFree",
                            color = palette.keyTextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = tr("· 语音编辑", "· Voice Edit", "· 語音編輯"),
                        color = palette.keyTextMuted,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                SubPanelHeaderBridgeBar(
                    isFlypyChineseMode = uiState.isFlypyChineseMode,
                    inputSchemeShortBadge = uiState.activeInputScheme.shortBadge,
                    hasFreshClipboard = uiState.freshClipboardBannerItem != null,
                    onSwitchToQwerty = onSwitchToQwerty,
                    onOpenClipboard = onOpenClipboard,
                    closeDescription = tr("忽略选区切回普通口述", "Dismiss selection", "忽略選取切回一般口述"),
                    onClose = onDismissSelection
                )
            }

            if (phase is VoicePhase.Error) {
                ErrorContextBanner(
                    error = phase,
                    onRetry = onRetryLastAudio,
                    onOpenApiSetup = { onOpenHostApp(AppDestinations.TAB_API) },
                    onOpenPermissionSetup = { onOpenHostApp(AppDestinations.TAB_HOME) },
                    onDismiss = onDismissError
                )
            } else {
                // Selected Text Preview Card + Quick Rewrite Chips (`ImeLogic.quickEditChips`)
                Column(verticalArrangement = Arrangement.spacedBy((6f * s).dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.cardElevatedBg)
                            .border(1.dp, palette.keyBorder, RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = (6f * s).dp)
                    ) {
                        Text(
                            text = ImeLogic.formatSelectionPreview(uiState.effectiveSelectedText, 64),
                            color = palette.keyTextPrimary,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    if (palette.isDark) {
                                        Color(0xFF1E3A5F).copy(alpha = 0.55f)
                                    } else {
                                        Color(0xFFBFDBFE).copy(alpha = 0.65f)
                                    }
                                )
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val appLang = LocalAppLanguage.current
                        val resolvedChips = remember(settings.aiActionPresets, settings.translationTargets, appLang) {
                            ImeLogic.resolveQuickEditChips(settings, appLang)
                        }
                        if (onAskAiSelection != null) {
                            val askIndigo = Color(0xFF6366F1)
                            val askFg = if (palette.isDark) Color(0xFFA5B4FC) else Color(0xFF4F46E5)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(askIndigo.copy(alpha = if (palette.isDark) 0.18f else 0.12f))
                                    .border(1.dp, askIndigo.copy(alpha = if (palette.isDark) 0.45f else 0.40f), RoundedCornerShape(12.dp))
                                    .clickable(enabled = !isBusy) { onAskAiSelection() }
                                    .padding(horizontal = 10.dp, vertical = (5f * s).dp)
                            ) {
                                Text(
                                    text = tr("🔍 问AI", "🔍 Ask AI", "🔍 問AI"),
                                    color = if (isBusy) palette.keyTextMuted else askFg,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        resolvedChips.forEach { chip ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.keyCapBg)
                                    .border(1.dp, palette.keyBorder, RoundedCornerShape(12.dp))
                                    .clickable(enabled = !isBusy) { onQuickChipClick(chip) }
                                    .padding(horizontal = 10.dp, vertical = (5f * s).dp)
                            ) {
                                Text(
                                    text = chip.label,
                                    color = if (isBusy) palette.keyTextMuted else palette.keyTextPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            // Bottom-Left Pulsing Circle Button + `Speak to edit`
            SubPanelVoiceTriggerRow(
                phase = phase,
                amplitudeProvider = amplitudeProvider,
                amplitudes = amplitudes,
                elapsedMs = elapsedMs,
                idleTitle = tr("Speak to edit · 语音编辑", "Speak to edit", "Speak to edit · 語音編輯"),
                idleSubtitle = if (inlineTypedDraft.isNotEmpty()) {
                    tr(
                        "⌨ 已输入：「${ImeLogic.formatSelectionPreview(inlineTypedDraft, 20)}」· 点胶囊结合或点改写",
                        "⌨ Typed: \"${ImeLogic.formatSelectionPreview(inlineTypedDraft, 20)}\"",
                        "⌨ 已輸入：「${ImeLogic.formatSelectionPreview(inlineTypedDraft, 20)}」"
                    )
                } else {
                    tr(
                        "轻点说出修改指令，或不方便说话时点右侧「⌨ 打字」",
                        "Speak how to rewrite, or tap \"⌨ Type\" on the right",
                        "輕點說出修改指令，或不方便說話時點右側「⌨ 打字」"
                    )
                },
                recordingTitle = tr("Speak to edit · 正在聆听修改指令", "Listening for edit instruction", "正在聆聽修改指令"),
                directActionLabel = if (inlineTypedDraft.isNotEmpty()) tr("改写", "Run", "改寫") else null,
                onDirectActionClick = {
                    if (inlineTypedDraft.isNotEmpty()) {
                        onQuickChipClick(QuickEditChip("typed_inline_edit", "打字改写", inlineTypedDraft))
                    }
                },
                inlineTypeActionLabel = if (inlineTypedDraft.isNotEmpty()) {
                    tr("⌨ 改字", "⌨ Edit", "⌨ 改字")
                } else {
                    tr("⌨ 打字", "⌨ Type", "⌨ 打字")
                },
                onInlineTypeClick = { onAction(ImeUiAction.EnterAiInlineInput(AiInlineInputTarget.SPEAK_TO_EDIT)) },
                onStartRecording = onStartRecording,
                onReleaseRecording = onReleaseRecording,
                onFinishHandsFree = onFinishHandsFree,
                onCancelRecording = onCancelRecording
            )
        }
    }
}
