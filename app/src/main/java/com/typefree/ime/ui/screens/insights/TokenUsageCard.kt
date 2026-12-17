package com.typefree.ime.ui.screens.insights

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.typefree.ime.data.AppRepository
import com.typefree.ime.data.stats.StatsTimeRange
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.i18n.AppStrings
import com.typefree.ime.i18n.LocalAppLanguage
import com.typefree.ime.i18n.tr
import com.typefree.ime.ui.components.ContinuousRoundedCornerShape
import java.util.Locale

/**
 * Compact 1-line summary card for `ApiSettingsScreen` that routes users to the unified
 * `InsightsScreen` without cluttering the API configuration flow.
 */
@Composable
fun TokenUsageSummaryJumpStrip(
    repository: AppRepository,
    onOpenInsights: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appLang = LocalAppLanguage.current
    val statsRevision by repository.dailyStatsRevision.collectAsState()
    val weekSnapshot = remember(statsRevision) {
        repository.computeTokenUsageSnapshot(StatsTimeRange.DAYS_7)
    }
    val summarySubtitle = remember(weekSnapshot, appLang) {
        when {
            weekSnapshot.totalTokens > 0L -> {
                val cacheSuffix = if (weekSnapshot.cacheHitPercent > 0) {
                    AppStrings.pick(
                        appLang,
                        " · 缓存命中 ${weekSnapshot.cacheHitPercent}%",
                        " · ${weekSnapshot.cacheHitPercent}% cached",
                        " · 快取命中 ${weekSnapshot.cacheHitPercent}%"
                    )
                } else {
                    ""
                }
                AppStrings.pick(
                    appLang,
                    "近 7 天云端消耗 ${formatCompactTokens(weekSnapshot.totalTokens)} Tokens$cacheSuffix",
                    "Last 7d cloud usage: ${formatCompactTokens(weekSnapshot.totalTokens)} Tokens$cacheSuffix",
                    "近 7 天雲端消耗 ${formatCompactTokens(weekSnapshot.totalTokens)} Tokens$cacheSuffix"
                )
            }
            weekSnapshot.offlineVoiceDurationMs > 0L || weekSnapshot.cloudVoiceDurationMs > 0L -> {
                val totalVoice = weekSnapshot.offlineVoiceDurationMs + weekSnapshot.cloudVoiceDurationMs
                AppStrings.pick(
                    appLang,
                    "近 7 天语音转写 ${formatVoiceDuration(totalVoice, appLang)}",
                    "Last 7d voice transcription: ${formatVoiceDuration(totalVoice, appLang)}",
                    "近 7 天語音轉寫 ${formatVoiceDuration(totalVoice, appLang)}"
                )
            }
            else -> AppStrings.pick(
                appLang,
                "按功能与模型统计真实 Token 与转写时长，已统一归入表达洞察",
                "Real token & voice duration breakdown by feature and model in Insights",
                "依功能與模型統計真實 Token 與轉寫時長，已統一歸入表達洞察"
            )
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(ContinuousRoundedCornerShape(16.dp))
            .clickable(onClick = onOpenInsights),
        shape = ContinuousRoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.48f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = tr("模型 Token 与语音时长统计", "Model Token & Voice Duration Stats", "模型 Token 與語音時長統計"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = summarySubtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = tr("查看统计", "View Stats", "查看統計"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = tr("查看表达洞察", "Open Expression Insights", "查看表達洞察"),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

internal fun formatCompactTokens(tokens: Long): String {
    val safe = tokens.coerceAtLeast(0L)
    return when {
        safe >= 10_000_000L -> String.format(Locale.US, "%.1fM", safe / 1_000_000.0)
        safe >= 1_000_000L -> String.format(Locale.US, "%.2fM", safe / 1_000_000.0)
        safe >= 100_000L -> String.format(Locale.US, "%.1fK", safe / 1_000.0)
        else -> String.format(Locale.US, "%,d", safe)
    }
}

internal fun formatVoiceDuration(durationMs: Long, lang: AppLang = AppLang.ZH_CN): String {
    val totalSec = (durationMs.coerceAtLeast(0L) + 500L) / 1000L
    if (totalSec <= 0L) return AppStrings.pick(lang, "0 秒", "0s", "0 秒")
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return when {
        hours > 0L -> AppStrings.pick(lang, "${hours}小时${mins}分", "${hours}h ${mins}m", "${hours}小時${mins}分")
        mins > 0L -> AppStrings.pick(lang, "${mins}分${secs}秒", "${mins}m ${secs}s", "${mins}分${secs}秒")
        else -> AppStrings.pick(lang, "${secs}秒", "${secs}s", "${secs}秒")
    }
}
