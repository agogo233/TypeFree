package com.typefree.ime.ime.chrome

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.i18n.LocalAppLanguage
import com.typefree.ime.i18n.tr
import com.typefree.ime.ime.AiInlineInputTarget
import com.typefree.ime.ime.BackspaceVerticalSwipe
import com.typefree.ime.ime.HapticTier
import com.typefree.ime.ime.ImeLogic
import com.typefree.ime.ime.ImeUiAction
import com.typefree.ime.ime.ImeUiState
import com.typefree.ime.ime.KeySoundType
import com.typefree.ime.ime.LocalKeyFeedbackTrigger
import com.typefree.ime.ime.LocalKeyboardMetrics
import com.typefree.ime.ime.VoicePhase
import com.typefree.ime.ui.components.TypeFreeIcons
import com.typefree.ime.ui.theme.LocalTypeFreeKeyboardPalette
import com.typefree.ime.ui.theme.TypeFreeAmber
import com.typefree.ime.ui.theme.TypeFreeRose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sin

@Composable
fun SubPanelHeaderBridgeBar(
    isFlypyChineseMode: Boolean,
    inputSchemeShortBadge: String = "鹤",
    hasFreshClipboard: Boolean,
    onSwitchToQwerty: () -> Unit,
    onOpenClipboard: () -> Unit,
    closeDescription: String,
    onClose: () -> Unit
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // 1-Tap Jump to Built-in QWERTY (`拼/鹤 打字` / `EN 打字`) to type directly over selection
        Box(
            modifier = Modifier
                .height(26.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(palette.keyCapBg)
                .border(1.dp, palette.keyBorder, RoundedCornerShape(13.dp))
                .clickable(onClick = onSwitchToQwerty)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            val appLang = LocalAppLanguage.current
            Text(
                text = if (isFlypyChineseMode) {
                    if (appLang == AppLang.EN) "ABC" else "$inputSchemeShortBadge 打字"
                } else {
                    tr("EN 打字", "ABC", "EN 打字")
                },
                style = androidx.compose.ui.text.TextStyle(
                    color = palette.keyTextPrimary,
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)
                ),
                maxLines = 1,
                softWrap = false
            )
        }

        // 1-Tap Jump to Built-in Clipboard to paste over selection
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(palette.keyCapBg)
                .border(1.dp, palette.keyBorder, CircleShape)
                .clickable(onClick = onOpenClipboard),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = TypeFreeIcons.Clipboard,
                contentDescription = "剪贴板",
                tint = palette.keyTextPrimary,
                modifier = Modifier.size(13.5.dp)
            )
            if (hasFreshClipboard) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.5.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(palette.panelAccentSolid)
                )
            }
        }

        // Dismiss Sub-Panel (`×`)
        CircleFloatingKey(
            size = 26.dp,
            onClick = onClose
        ) {
            Icon(
                imageVector = TypeFreeIcons.Close,
                contentDescription = closeDescription,
                tint = palette.keyTextPrimary,
                modifier = Modifier.size(13.5.dp)
            )
        }
    }
}

/**
 * Monochrome `28.dp` mode badge `[ 帮写 / Write ]` for the top-left of `HelpMeWritePanel`.
 */
@Composable
fun SubPanelWriteModeBadge() {
    val palette = LocalTypeFreeKeyboardPalette.current
    Row(
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.primaryMicSolid)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.5.dp)
    ) {
        Icon(
            imageVector = TypeFreeIcons.VoicePen,
            contentDescription = tr("帮写", "Write", "幫寫"),
            tint = palette.onPrimaryMic,
            modifier = Modifier.size(11.dp)
        )
        Text(
            text = tr("帮写", "Write", "幫寫"),
            color = palette.onPrimaryMic,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
fun SubPanelVoiceTriggerRow(
    phase: VoicePhase,
    amplitudeProvider: () -> Float = { 0f },
    amplitudes: List<Float> = emptyList(),
    elapsedMs: Long,
    idleTitle: String,
    idleSubtitle: String,
    recordingTitle: String,
    directActionLabel: String? = null,
    onDirectActionClick: () -> Unit = {},
    inlineTypeActionLabel: String? = null,
    onInlineTypeClick: (() -> Unit)? = null,
    onStartRecording: () -> Unit,
    onReleaseRecording: () -> Unit,
    onFinishHandsFree: () -> Unit,
    onCancelRecording: () -> Unit
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val s = LocalKeyboardMetrics.current.elementScale
    val isRecording = phase is VoicePhase.Recording
    val isProcessing = phase is VoicePhase.Processing

    val currentPhaseState by rememberUpdatedState(phase)
    val currentOnStart by rememberUpdatedState(onStartRecording)
    val currentOnRelease by rememberUpdatedState(onReleaseRecording)
    val currentOnFinish by rememberUpdatedState(onFinishHandsFree)

    val infiniteTransition = rememberInfiniteTransition(label = "subPanelPulse")
    val haloScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.16f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "subHaloScale"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Left Pulsing Halo + Circular Dark Voice Button
        Box(
            modifier = Modifier
                .size((64f * s).dp)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val initial = currentPhaseState
                        if (initial is VoicePhase.Processing) return@awaitEachGesture

                        val startedFromHandsFree =
                            initial is VoicePhase.Recording && initial.isHandsFree
                        if (!startedFromHandsFree) {
                            currentOnStart()
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.all { !it.pressed }) {
                                event.changes.forEach { it.consume() }
                                break
                            }
                        }

                        if (startedFromHandsFree) {
                            currentOnFinish()
                        } else {
                            currentOnRelease()
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size((58f * s).dp)
                    .scale(if (isRecording) haloScale else 1.03f)
                    .clip(CircleShape)
                    .background(palette.pulseHaloColor.copy(alpha = if (isRecording) 0.72f else 0.45f))
            )

            Box(
                modifier = Modifier
                    .size((46f * s).dp)
                    .clip(CircleShape)
                    .background(palette.primaryMicBrush),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isRecording -> {
                        SymmetricalSevenBarWaveform(
                            amplitudeProvider = amplitudeProvider,
                            amplitudes = amplitudes,
                            color = palette.onPrimaryMic,
                            modifier = Modifier.size(width = (26f * s).dp, height = (20f * s).dp)
                        )
                    }
                    isProcessing -> {
                        CircularProgressIndicator(
                            color = palette.onPrimaryMic,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size((20f * s).dp)
                        )
                    }
                    else -> {
                        Icon(
                            imageVector = TypeFreeIcons.VoiceWaveform,
                            contentDescription = idleTitle,
                            tint = palette.onPrimaryMic,
                            modifier = Modifier.size((22f * s).dp)
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = when {
                    isRecording -> "$recordingTitle · ${ImeLogic.formatElapsedTimer(elapsedMs)}"
                    phase is VoicePhase.Processing -> phase.stageText
                    else -> idleTitle
                },
                color = palette.keyTextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = when {
                    phase is VoicePhase.Recording && phase.isHandsFree ->
                        tr("Tap again to finish · 轻点完成", "Tap again to finish", "輕點完成")
                    isRecording -> tr("松手立即执行 · 轻点保持免提", "Release to finish · Tap for hands-free", "放開立即執行 · 輕點保持免持")
                    isProcessing -> tr("请稍候，正在生成...", "Generating...", "請稍候，正在生成...")
                    else -> idleSubtitle
                },
                color = palette.keyTextMuted,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (isRecording || isProcessing) {
            CircleFloatingKey(
                size = (32f * s).dp,
                onClick = onCancelRecording
            ) {
                Icon(
                    imageVector = TypeFreeIcons.Close,
                    contentDescription = "取消",
                    tint = palette.keyTextPrimary,
                    modifier = Modifier.size((15f * s).dp)
                )
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (onInlineTypeClick != null) {
                    Box(
                        modifier = Modifier
                            .height((34f * s).dp)
                            .clip(RoundedCornerShape(17.dp))
                            .background(palette.keyCapBg)
                            .border(1.dp, palette.keyBorder, RoundedCornerShape(17.dp))
                            .clickable(onClick = onInlineTypeClick)
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = inlineTypeActionLabel ?: tr("⌨ 打字", "⌨ Type", "⌨ 打字"),
                            color = palette.keyTextPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
                if (!directActionLabel.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .height((34f * s).dp)
                            .clip(RoundedCornerShape(17.dp))
                            .background(palette.panelAccentSolid)
                            .clickable(onClick = onDirectActionClick)
                            .padding(horizontal = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = directActionLabel,
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * 7-Bar symmetrical waveform reading [amplitudeProvider] lazily inside [Canvas] DrawScope
 * so high-frequency microphone amplitude updates do not trigger parent Composable recompositions.
 */
@Composable
fun SymmetricalSevenBarWaveform(
    amplitudeProvider: () -> Float = { 0f },
    amplitudes: List<Float> = emptyList(),
    color: Color,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "sevenBarWave")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 6.283185f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 760, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhase"
    )

    // 7 symmetrical envelope weights (`· | ||| | ·`)
    val envelope = remember { floatArrayOf(0.18f, 0.48f, 0.78f, 1.0f, 0.78f, 0.48f, 0.18f) }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val barCount = 7
        val barWidth = (w / 13.5f).coerceAtLeast(2.2f)
        val totalBarsWidth = barWidth * barCount
        val gap = ((w - totalBarsWidth) / (barCount - 1)).coerceAtLeast(1.5f)
        val corner = CornerRadius(barWidth / 2f, barWidth / 2f)

        val currentAmp = amplitudeProvider().coerceIn(0f, 1f)
        val liveEnergy = if (currentAmp > 0f) {
            currentAmp.coerceIn(0.08f, 1.0f)
        } else {
            amplitudes.takeLast(4)
                .let { tail -> if (tail.isEmpty()) 0.12f else tail.average().toFloat() }
                .coerceIn(0.08f, 1.0f)
        }

        for (i in 0 until barCount) {
            val mirrorIdx = if (i <= 3) i else 6 - i
            val sampleAmp = amplitudes.getOrElse((amplitudes.size - 1 - mirrorIdx).coerceAtLeast(0)) {
                liveEnergy
            }.coerceIn(0.08f, 1.0f)

            val breathing = 0.16f * ((sin(wavePhase + mirrorIdx * 0.9f) + 1f) * 0.5f)
            val combined = (0.24f + sampleAmp * 0.76f + breathing).coerceIn(0.16f, 1.0f)
            val targetRatio = (envelope[i] * combined).coerceIn(0.14f, 0.98f)

            val barHeight = (h * targetRatio).coerceAtLeast(barWidth)
            val x = i * (barWidth + gap)
            val y = (h - barHeight) / 2f

            drawRoundRect(
                color = color,
                topLeft = Offset(x, y),
                size = Size(barWidth, barHeight),
                cornerRadius = corner
            )
        }
    }
}

@Composable
fun CircleFloatingKey(
    size: Dp,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val bg = when {
        highlighted -> palette.primaryMicSolid
        isPressed -> palette.keyCapSecondaryBg
        else -> palette.keyCapBg
    }

    Box(
        modifier = Modifier
            .size(size)
            .scale(if (isPressed) 0.93f else 1f)
            .clip(CircleShape)
            .background(bg)
            .border(
                width = 1.dp,
                color = if (highlighted) Color.Transparent else palette.keyBorder,
                shape = CircleShape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
fun RepeatingCircleBackspaceKey(
    size: Dp,
    onBackspace: () -> Unit,
    onSwipeUpAction: (() -> Unit)? = null,
    onSwipeDownAction: (() -> Unit)? = null
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val density = LocalDensity.current
    val keyFeedback = LocalKeyFeedbackTrigger.current
    val hostView = LocalView.current
    val swipeThresholdPx = with(density) { 18.dp.toPx() }
    val currentOnBackspace by rememberUpdatedState(onBackspace)
    val currentOnSwipeUp by rememberUpdatedState(onSwipeUpAction)
    val currentOnSwipeDown by rememberUpdatedState(onSwipeDownAction)
    var isHolding by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .size(size)
            .scale(if (isHolding) 0.93f else 1f)
            .clip(CircleShape)
            .background(if (isHolding) palette.keyCapSecondaryBg else palette.keyCapBg)
            .border(1.dp, palette.keyBorder, CircleShape)
            .pointerInput(Unit) {
                coroutineScope {
                    val outerScope = this
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val startPos = down.position
                        isHolding = true
                        val hasVerticalGestures = currentOnSwipeUp != null || currentOnSwipeDown != null
                        if (!hasVerticalGestures) {
                            currentOnBackspace()
                        } else {
                            keyFeedback.onTouchFeedback(HapticTier.FUNCTION_KEY, hostView, KeySoundType.DELETE, true)
                        }
                        var swipedVertical = BackspaceVerticalSwipe.NONE
                        var repeatStarted = false
                        val repeatJob = outerScope.launch {
                            delay(350L)
                            if (swipedVertical == BackspaceVerticalSwipe.NONE) {
                                repeatStarted = true
                                while (isActive && swipedVertical == BackspaceVerticalSwipe.NONE) {
                                    currentOnBackspace()
                                    delay(50L)
                                }
                            }
                        }
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change != null && hasVerticalGestures && !repeatStarted && swipedVertical == BackspaceVerticalSwipe.NONE) {
                                    val classified = ImeLogic.classifyBackspaceVerticalSwipe(
                                        dxPx = change.position.x - startPos.x,
                                        dyPx = change.position.y - startPos.y,
                                        thresholdPx = swipeThresholdPx
                                    )
                                    val targetHandler = when (classified) {
                                        BackspaceVerticalSwipe.SWIPE_UP -> currentOnSwipeUp
                                        BackspaceVerticalSwipe.SWIPE_DOWN -> currentOnSwipeDown
                                        BackspaceVerticalSwipe.NONE -> null
                                    }
                                    if (targetHandler != null) {
                                        swipedVertical = classified
                                        repeatJob.cancel()
                                        change.consume()
                                        keyFeedback.onTouchFeedback(HapticTier.GESTURE_CONFIRM, hostView, KeySoundType.NONE, false)
                                        targetHandler()
                                    }
                                }
                                if (event.changes.all { !it.pressed }) {
                                    event.changes.forEach { it.consume() }
                                    break
                                }
                            }
                        } finally {
                            isHolding = false
                            repeatJob.cancel()
                        }
                        if (hasVerticalGestures && swipedVertical == BackspaceVerticalSwipe.NONE && !repeatStarted) {
                            currentOnBackspace()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = TypeFreeIcons.Backspace,
            contentDescription = "退格删除",
            tint = palette.keyTextPrimary,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
fun ErrorContextBanner(
    error: VoicePhase.Error,
    onRetry: () -> Unit,
    onOpenApiSetup: () -> Unit,
    onOpenPermissionSetup: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val diagTagMatch = ERROR_DIAG_TAG_REGEX.find(error.message)
    val mainErrorText = if (diagTagMatch != null) {
        error.message.substring(0, diagTagMatch.range.first).trimEnd()
    } else {
        error.message
    }
    val diagTagText = diagTagMatch?.groupValues?.getOrNull(1).orEmpty()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (palette.isDark) Color(0xFF2A141D) else Color(0xFFFFF1F2)
            )
            .border(1.dp, TypeFreeRose.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = "⚠ $mainErrorText",
                color = if (palette.isDark) Color(0xFFFECDD3) else Color(0xFF9F1239),
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (diagTagText.isNotEmpty()) {
                Text(
                    text = diagTagText,
                    color = if (palette.isDark) Color(0xFFFDA4AF).copy(alpha = 0.85f) else Color(0xFFBE123C).copy(alpha = 0.82f),
                    fontSize = 9.5.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (error.needsMicPermission) {
            BannerActionChip(
                label = tr("去授权", "Grant", "去授權"),
                color = TypeFreeAmber,
                onClick = onOpenPermissionSetup
            )
        }
        if (error.needsApiSetup) {
            BannerActionChip(
                label = tr("配置 API", "Setup AI", "設定 API"),
                color = palette.primaryMicSolid,
                textColor = palette.onPrimaryMic,
                onClick = onOpenApiSetup
            )
        }
        if (error.canRetryAudio) {
            BannerActionChip(
                label = tr("重试", "Retry", "重試"),
                color = palette.panelAccentSolid,
                onClick = onRetry
            )
        }

        Icon(
            imageVector = TypeFreeIcons.Close,
            contentDescription = "关闭提示",
            tint = palette.keyTextMuted,
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .clickable(onClick = onDismiss)
                .padding(2.dp)
        )
    }
}

private val ERROR_DIAG_TAG_REGEX = Regex("""\s*·\s*(E:[A-Z0-9_]+(?:\s+#[0-9a-f]{4})?)$""")

@Composable
private fun BannerActionChip(
    label: String,
    color: Color,
    textColor: Color = Color.White,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/**
 * Compact 36.dp inline instruction input bar mounted above TypeFree's built-in QWERTY/T9 keyboard
 * when the user taps `[⌨ 打字]` inside Help-Me-Write or Speak-to-Edit.
 * Preserves host selection/draft untouched while supporting full Rime composing & Enter submission.
 */
@Composable
fun AiInlinePromptTopBar(
    uiState: ImeUiState,
    onAction: (ImeUiAction) -> Unit
) {
    val palette = LocalTypeFreeKeyboardPalette.current
    val metrics = LocalKeyboardMetrics.current
    val target = uiState.aiInlineInputTarget ?: return
    val buf = uiState.aiInlineInputBuffer
    val safeCursor = uiState.aiInlineInputCursor.coerceIn(0, buf.length)
    val displayWithCaret = if (buf.isEmpty()) {
        ""
    } else {
        buf.substring(0, safeCursor) + "▏" + buf.substring(safeCursor)
    }

    val badgeText = when (target) {
        AiInlineInputTarget.HELP_WRITE -> {
            val presetLbl = uiState.selectedHelpWritePreset?.label
            if (!presetLbl.isNullOrBlank()) presetLbl.take(7) else tr("帮写", "Write", "幫寫")
        }
        AiInlineInputTarget.SPEAK_TO_EDIT -> tr("改写", "Edit", "改寫")
    }
    val placeholder = when (target) {
        AiInlineInputTarget.HELP_WRITE -> tr("打字输入要点或补充要求，回车成稿…", "Type topic or details, Enter to draft…", "打字輸入要點或要求，回車成稿…")
        AiInlineInputTarget.SPEAK_TO_EDIT -> tr("打字输入改写指令（已保留选区），回车改写…", "Type how to edit selection, Enter to run…", "打字輸入改寫指令，回車執行…")
    }
    val submitLabel = when (target) {
        AiInlineInputTarget.HELP_WRITE -> tr("生成", "Draft", "生成")
        AiInlineInputTarget.SPEAK_TO_EDIT -> tr("改写", "Run", "改寫")
    }
    val canSubmit = buf.isNotBlank() ||
        (target == AiInlineInputTarget.HELP_WRITE && uiState.selectedHelpWritePreset != null)
    val sidePillHeight = (metrics.topBarHeight - 5.dp).coerceIn(27.dp, 32.dp)
    val inputBoxHeight = (metrics.topBarHeight - 3.dp).coerceIn(29.dp, 35.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(metrics.topBarHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Back to AI Panel (keeps typed draft so user can also tap a preset chip)
        Box(
            modifier = Modifier
                .height(sidePillHeight)
                .clip(RoundedCornerShape(15.dp))
                .background(palette.keyCapBg)
                .border(1.dp, palette.keyBorder, RoundedCornerShape(15.dp))
                .clickable { onAction(ImeUiAction.ExitAiInlineInput(clearBuffer = false)) }
                .padding(horizontal = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = tr("← 面板", "← Panel", "← 面板"),
                color = palette.keyTextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }

        // Inline Buffer Display Box
        Row(
            modifier = Modifier
                .weight(1f)
                .height(inputBoxHeight)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.cardElevatedBg)
                .border(1.dp, palette.primaryMicSolid.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = badgeText,
                color = palette.primaryMicSolid,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = if (buf.isEmpty()) placeholder else displayWithCaret,
                color = if (buf.isEmpty()) palette.keyTextMuted else palette.keyTextPrimary,
                fontSize = 12.sp,
                fontWeight = if (buf.isEmpty()) FontWeight.Normal else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (buf.isNotEmpty()) {
                Icon(
                    imageVector = TypeFreeIcons.Close,
                    contentDescription = tr("清空", "Clear", "清空"),
                    tint = palette.keyTextMuted,
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .clickable { onAction(ImeUiAction.ClearAiInlineInputBuffer) }
                        .padding(2.dp)
                )
            }
        }

        // Immediate Submit Pill
        Box(
            modifier = Modifier
                .height(sidePillHeight)
                .clip(RoundedCornerShape(15.dp))
                .background(if (canSubmit) palette.panelAccentSolid else palette.keyCapBg)
                .border(
                    width = 1.dp,
                    color = if (canSubmit) palette.panelAccentSolid else palette.keyBorder,
                    shape = RoundedCornerShape(15.dp)
                )
                .clickable(enabled = canSubmit) { onAction(ImeUiAction.SubmitAiInlineInput) }
                .padding(horizontal = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = submitLabel,
                color = if (canSubmit) Color.White else palette.keyTextMuted,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}
