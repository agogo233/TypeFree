package com.typefree.ime.ui.screens.insights

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.ui.theme.LocalTypeFreeKeyboardPalette
import com.typefree.ime.ui.theme.TypeFreeEmerald
import com.typefree.ime.ui.theme.TypeFreeEmeraldLight
import java.util.Locale

internal fun formatChartCompactChars(chars: Int, lang: AppLang = AppLang.ZH_CN): String {
    val safe = chars.coerceAtLeast(0)
    return if (lang == AppLang.EN) {
        if (safe >= 10_000) {
            String.format(Locale.US, "%.1fk", safe / 1_000.0)
        } else {
            String.format(Locale.US, "%,d", safe)
        }
    } else {
        if (safe >= 10_000) {
            String.format(Locale.US, "%.1fw", safe / 10_000.0)
        } else {
            String.format(Locale.US, "%,d", safe)
        }
    }
}

/**
 * Compact 7-bar vertical activity waveform used in the Home HeroMetricsCard.
 * Highlights today's bar (rightmost) in TypeFreeEmerald while earlier bars graduate in primary alpha.
 */
@Composable
fun MiniSevenDayWaveform(
    values: List<Int>,
    modifier: Modifier = Modifier
) {
    val normalized = remember(values) {
        val tail = values.takeLast(7).map { it.coerceAtLeast(0) }
        List(7 - tail.size) { 0 } + tail
    }
    val maxVal = remember(normalized) {
        normalized.maxOrNull()?.coerceAtLeast(1) ?: 1
    }

    val animatedFractions = normalized.mapIndexed { idx, value ->
        val target = if (value <= 0) 0f else (value.toFloat() / maxVal.toFloat()).coerceIn(0.14f, 1f)
        val animated by animateFloatAsState(
            targetValue = target,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 360f),
            label = "miniWaveBar_$idx"
        )
        animated
    }

    val isDark = LocalTypeFreeKeyboardPalette.current.isDark
    val primaryColor = MaterialTheme.colorScheme.primary
    val todayColor = if (isDark) TypeFreeEmeraldLight else TypeFreeEmerald
    val emptyBarColor = MaterialTheme.colorScheme.outline.copy(alpha = if (isDark) 0.45f else 0.55f)

    Canvas(
        modifier = modifier.defaultMinSize(minWidth = 76.dp, minHeight = 32.dp)
    ) {
        if (size.width <= 1f || size.height <= 1f) return@Canvas
        val count = 7
        val gap = (size.width * 0.065f).coerceIn(2.5.dp.toPx(), 5.dp.toPx())
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(3.dp.toPx())
        val minBarHeight = (size.height * 0.14f).coerceAtLeast(3.dp.toPx())
        val corner = CornerRadius(barWidth / 2f, barWidth / 2f)

        for (i in 0 until count) {
            val rawValue = normalized[i]
            val frac = animatedFractions[i]
            val barHeight = if (rawValue <= 0) {
                minBarHeight
            } else {
                (minBarHeight + (size.height - minBarHeight) * frac).coerceAtMost(size.height)
            }
            val x = i * (barWidth + gap)
            val y = size.height - barHeight

            val barColor = when {
                rawValue <= 0 -> emptyBarColor
                i == count - 1 -> todayColor
                else -> {
                    val alpha = 0.24f + (i.toFloat() / (count - 1).toFloat()) * 0.42f
                    primaryColor.copy(alpha = alpha)
                }
            }

            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, y),
                size = Size(barWidth, barHeight),
                cornerRadius = corner
            )
        }
    }
}

/**
 * 24-hour dual-track stacked waveform supporting both tap selection and smooth horizontal drag scrubbing.
 */
@Composable
fun DualTrack24hWaveform(
    hourlyVoice: List<Int>,
    hourlyKey: List<Int>,
    selectedHour: Int,
    onSelectHour: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeVoice = remember(hourlyVoice) {
        List(24) { idx -> hourlyVoice.getOrElse(idx) { 0 }.coerceAtLeast(0) }
    }
    val safeKey = remember(hourlyKey) {
        List(24) { idx -> hourlyKey.getOrElse(idx) { 0 }.coerceAtLeast(0) }
    }
    val safeSelectedHour = selectedHour.coerceIn(0, 23)
    val maxTotal = remember(safeVoice, safeKey) {
        (0 until 24).maxOfOrNull { safeVoice[it] + safeKey[it] }?.coerceAtLeast(1) ?: 1
    }

    val latestOnSelect by rememberUpdatedState(onSelectHour)
    val haptic = LocalHapticFeedback.current
    var lastHapticHour by remember { mutableIntStateOf(safeSelectedHour) }

    val isDark = LocalTypeFreeKeyboardPalette.current.isDark
    val voiceColor = if (isDark) TypeFreeEmeraldLight else TypeFreeEmerald
    val keyColor = MaterialTheme.colorScheme.primary
    val stubColor = MaterialTheme.colorScheme.outline.copy(alpha = if (isDark) 0.3f else 0.42f)
    val highlightPillColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.72f else 0.9f)
    val baselineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)

    // Smoothly animate overall amplitude changes when switching time ranges
    val animatedTotals = (0 until 24).map { hour ->
        val total = safeVoice[hour] + safeKey[hour]
        val target = if (total <= 0) 0f else (total.toFloat() / maxTotal.toFloat()).coerceIn(0.08f, 1f)
        val frac by animateFloatAsState(
            targetValue = target,
            animationSpec = spring(dampingRatio = 0.80f, stiffness = 380f),
            label = "hourBar_$hour"
        )
        frac
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val hour = ((offset.x / size.width.coerceAtLeast(1)) * 24f)
                            .toInt()
                            .coerceIn(0, 23)
                        lastHapticHour = hour
                        latestOnSelect(hour)
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            val hour = ((offset.x / size.width.coerceAtLeast(1)) * 24f)
                                .toInt()
                                .coerceIn(0, 23)
                            if (hour != lastHapticHour) {
                                lastHapticHour = hour
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            latestOnSelect(hour)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val hour = ((change.position.x / size.width.coerceAtLeast(1)) * 24f)
                                .toInt()
                                .coerceIn(0, 23)
                            if (hour != lastHapticHour) {
                                lastHapticHour = hour
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                latestOnSelect(hour)
                            }
                        }
                    )
                }
        ) {
            if (size.width <= 1f || size.height <= 1f) return@Canvas
            val slotW = size.width / 24f
            val barW = (slotW * 0.56f).coerceIn(3.5.dp.toPx(), 9.dp.toPx()).coerceAtMost(slotW)
            val chartBottom = (size.height - 2.dp.toPx()).coerceAtLeast(1f)
            val maxBarH = (chartBottom - 6.dp.toPx()).coerceAtLeast(1f)
            val barCorner = CornerRadius(barW / 2f, barW / 2f)

            // Baseline
            drawLine(
                color = baselineColor,
                start = Offset(0f, chartBottom),
                end = Offset(size.width, chartBottom),
                strokeWidth = 0.8.dp.toPx()
            )

            // Selected hour soft highlight column
            val selCenterX = safeSelectedHour * slotW + slotW / 2f
            val pillW = (slotW * 1.15f)
                .coerceAtLeast(barW + 6.dp.toPx())
                .coerceAtMost(size.width)
            val maxPillX = (size.width - pillW).coerceAtLeast(0f)
            drawRoundRect(
                color = highlightPillColor,
                topLeft = Offset((selCenterX - pillW / 2f).coerceIn(0f, maxPillX), 0f),
                size = Size(pillW, chartBottom),
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            )

            for (hour in 0 until 24) {
                val v = safeVoice[hour]
                val k = safeKey[hour]
                val total = v + k
                val isSelected = hour == safeSelectedHour
                val left = hour * slotW + (slotW - barW) / 2f

                if (total <= 0) {
                    val stubH = 3.dp.toPx()
                    drawRoundRect(
                        color = if (isSelected) keyColor.copy(alpha = 0.45f) else stubColor,
                        topLeft = Offset(left, chartBottom - stubH),
                        size = Size(barW, stubH),
                        cornerRadius = barCorner
                    )
                    continue
                }

                val totalH = (maxBarH * animatedTotals[hour]).coerceAtLeast(6.dp.toPx())
                val voiceShare = v.toFloat() / total.toFloat()
                val voiceH = if (v > 0) (totalH * voiceShare).coerceAtLeast(3.dp.toPx()) else 0f
                val keyH = if (k > 0) (totalH - voiceH).coerceAtLeast(3.dp.toPx()) else 0f

                val kAlpha = if (isSelected) 0.90f else 0.42f
                val vAlpha = if (isSelected) 1.0f else 0.72f

                if (keyH > 0f) {
                    val clampedK = keyH.coerceAtMost(maxBarH)
                    drawRoundRect(
                        color = keyColor.copy(alpha = kAlpha),
                        topLeft = Offset(left, chartBottom - clampedK),
                        size = Size(barW, clampedK),
                        cornerRadius = barCorner
                    )
                }
                if (voiceH > 0f) {
                    val gap = if (keyH > 0f) 1.2.dp.toPx() else 0f
                    val clampedV = voiceH.coerceAtMost((maxBarH - keyH - gap).coerceAtLeast(3.dp.toPx()))
                    val topY = (chartBottom - keyH - gap - clampedV).coerceAtLeast(2.dp.toPx())
                    drawRoundRect(
                        color = voiceColor.copy(alpha = vAlpha),
                        topLeft = Offset(left, topY),
                        size = Size(barW, clampedV),
                        cornerRadius = barCorner
                    )
                }
            }
        }

        // 5-point time axis labels
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("00:00", "06:00", "12:00", "18:00", "23:00").forEach { tick ->
                Text(
                    text = tick,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
                )
            }
        }
    }
}
