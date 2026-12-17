package com.typefree.ime.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.core.content.FileProvider
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.typefree.core.offline.OfflineMode
import com.typefree.ime.BuildConfig
import com.typefree.ime.TypeFreeApp
import com.typefree.ime.bubble.TypeFreeBubbleController
import com.typefree.ime.data.AppRepository
import com.typefree.ime.data.AppSettings
import com.typefree.ime.data.HapticPreset
import com.typefree.ime.data.ThemePreference
import com.typefree.ime.data.stats.StatsTimeRange
import com.typefree.ime.diagnostics.ImeDiagnosticLogger
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.i18n.AppStrings
import com.typefree.ime.i18n.LocalAppLanguage
import com.typefree.ime.i18n.tr
import com.typefree.ime.ime.HapticFeedbackPlanner
import com.typefree.ime.ime.HapticTier
import com.typefree.ime.ime.KeyFeedbackController
import com.typefree.ime.ime.KeySoundType
import com.typefree.ime.network.AppUpdateChecker
import com.typefree.ime.network.UpdateCheckInfo
import com.typefree.ime.ui.components.AlignedOptionTile
import com.typefree.ime.ui.components.AlignedSelectionGrid
import com.typefree.ime.ui.components.ContinuousRoundedCornerShape
import com.typefree.ime.ui.components.MochiGroupedCard
import com.typefree.ime.ui.components.SpringSegmentedControl
import com.typefree.ime.ui.components.TypeFreeIcons
import com.typefree.ime.ui.components.TypeFreeSwitch
import com.typefree.ime.ui.search.LocalSettingsSearchController
import com.typefree.ime.ui.search.SettingAnchorId
import com.typefree.ime.ui.search.SettingsExpandSectionIds
import com.typefree.ime.ui.search.SettingsSearchIconButton
import com.typefree.ime.ui.search.settingSearchAnchor
import com.typefree.ime.ui.theme.TypeFreeAmber
import com.typefree.ime.ui.theme.TypeFreeEmerald
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal object AboutDiagnosticsSnapshotHelper {
    const val DEFAULT_EXPANDED: Boolean = false

    fun buildExtraState(
        settings: AppSettings,
        imeEnabled: Boolean,
        imeSelected: Boolean,
        accessibilityEnabled: Boolean,
        localServiceAlive: Boolean = false,
        localServiceDeathCount: Int = 0,
        installedLocalModels: List<String> = emptyList(),
        romDisplay: String = Build.DISPLAY.orEmpty()
    ): Map<String, String> = linkedMapOf(
        "imeEnabled" to imeEnabled.toString(),
        "imeSelected" to imeSelected.toString(),
        "a11yEnabled" to accessibilityEnabled.toString(),
        "bubbleEnabled" to settings.bubbleEnabled.toString(),
        "inputScheme" to settings.inputScheme.name,
        "pipelineMode" to settings.pipelineMode.name,
        "offlineMode" to settings.offlineConfig.mode.name,
        "localAsrOn" to settings.offlineConfig.asrSlotOn.toString(),
        "localSlmOn" to settings.offlineConfig.slmSlotOn.toString(),
        "localAsrModel" to settings.offlineConfig.selectedAsrModelId.orEmpty().ifBlank { "none" },
        "localSlmModel" to settings.offlineConfig.selectedSlmModelId.orEmpty().ifBlank { "none" },
        "localInstalled" to installedLocalModels.joinToString(",").ifBlank { "none" },
        "localAiAlive" to localServiceAlive.toString(),
        "localAiDeaths" to localServiceDeathCount.toString(),
        "sttProto" to settings.sttConfig.protocol.name,
        "sttModel" to settings.sttConfig.model.trim().ifBlank { "default" },
        "sttHasKey" to settings.sttConfig.apiKey.isNotBlank().toString(),
        "sttProxy" to ImeDiagnosticLogger.maskEndpointHost(settings.sttConfig.baseUrl),
        "llmEnabled" to settings.llmConfig.enabled.toString(),
        "llmModel" to settings.llmConfig.model.trim().ifBlank { "default" },
        "llmHasKey" to settings.llmConfig.apiKey.isNotBlank().toString(),
        "llmProxy" to ImeDiagnosticLogger.maskEndpointHost(settings.llmConfig.baseUrl),
        "romDisplay" to romDisplay.ifBlank { "unknown" }
    ).apply {
        putAll(ImeDiagnosticLogger.snapshotRuntimeState())
    }

    fun buildSnapshotText(
        settings: AppSettings,
        imeEnabled: Boolean,
        imeSelected: Boolean,
        accessibilityEnabled: Boolean,
        context: Context? = null,
        localServiceAlive: Boolean = false,
        localServiceDeathCount: Int = 0,
        installedLocalModels: List<String> = emptyList(),
        romDisplay: String = Build.DISPLAY.orEmpty(),
        appVersion: String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
        deviceSummary: String = "${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
    ): String {
        val processExits = ImeDiagnosticLogger.collectProcessExitSummary(context)
        val lastCrash = ImeDiagnosticLogger.readLastCrashSummary(context)
        return ImeDiagnosticLogger.exportSnapshot(
            appVersion = appVersion,
            deviceSummary = deviceSummary,
            extraState = buildExtraState(
                settings = settings,
                imeEnabled = imeEnabled,
                imeSelected = imeSelected,
                accessibilityEnabled = accessibilityEnabled,
                localServiceAlive = localServiceAlive,
                localServiceDeathCount = localServiceDeathCount,
                installedLocalModels = installedLocalModels,
                romDisplay = romDisplay
            ),
            processExits = processExits,
            lastCrashSummary = lastCrash
        )
    }

    fun shareSnapshotAsFile(
        context: Context,
        snapshotText: String,
        lang: AppLang
    ): Boolean {
        return runCatching {
            val exportDir = File(context.cacheDir, "diag_exports").apply { mkdirs() }
            exportDir.listFiles()?.forEach { old ->
                if (old.isFile && old.name.startsWith("typefree_diag_")) {
                    runCatching { old.delete() }
                }
            }
            val outFile = File(exportDir, "typefree_diag_${System.currentTimeMillis()}.txt")
            outFile.writeText(snapshotText, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(
                    Intent.EXTRA_SUBJECT,
                    "TypeFree Diagnostic Snapshot v${BuildConfig.VERSION_NAME}"
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(
                shareIntent,
                AppStrings.pick(lang, "分享排障诊断文件", "Share Diagnostic File", "分享排障診斷檔案")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun sectionHeaderLabel(lang: AppLang): String = AppStrings.pick(
        lang,
        "高级排障与运行快照",
        "Troubleshooting & Diagnostics",
        "進階排障與執行快照"
    )

    fun copyActionLabel(copied: Boolean, lang: AppLang): String {
        return if (copied) {
            AppStrings.pick(
                lang,
                "✓ 已复制运行诊断快照",
                "✓ Diagnostic Snapshot Copied",
                "✓ 已複製執行診斷快照"
            )
        } else {
            AppStrings.pick(
                lang,
                "复制运行诊断快照",
                "Copy Diagnostic Snapshot",
                "複製執行診斷快照"
            )
        }
    }

    fun shareFileActionLabel(lang: AppLang): String = AppStrings.pick(
        lang,
        "分享诊断文件 (.txt)",
        "Share Diagnostic File (.txt)",
        "分享診斷檔案 (.txt)"
    )

    fun privacyNoticeLabel(lang: AppLang): String = AppStrings.pick(
        lang,
        "仅含窗口/语音错误码、脱敏配置状态、宿主包名、崩溃栈与进程退出原因，绝不含打字/语音/聊天正文或 API Key",
        "Contains error codes, redacted config state, host packages, crash & process exit reasons only — never includes typed/voice/chat text or API keys",
        "僅含視窗/語音錯誤碼、脫敏設定狀態、宿主包名、崩潰堆疊與行程退出原因，絕不含打字/語音/聊天正文或 API Key"
    )

    fun copiedToastLabel(lang: AppLang): String = AppStrings.pick(
        lang,
        "✓ 已复制运行诊断快照（零隐私正文）",
        "✓ Diagnostic snapshot copied (Zero-PII)",
        "✓ 已複製執行診斷快照（零隱私正文）"
    )
}

internal object HapticSettingsUiHelper {
    const val DEFAULT_EXPANDED: Boolean = false

    val SELECTABLE_PRESETS: List<HapticPreset> = listOf(
        HapticPreset.OFF,
        HapticPreset.SYSTEM,
        HapticPreset.SOFT,
        HapticPreset.CRISP,
        HapticPreset.STRONG
    )

    fun sectionHeaderLabel(lang: AppLang): String = AppStrings.pick(
        lang,
        "震感与音效精细调节",
        "Haptic & Sound Fine-Tuning",
        "震感與音效精細調節"
    )

    fun presetLabel(preset: HapticPreset, lang: AppLang): String = when (preset) {
        HapticPreset.OFF -> AppStrings.pick(lang, "关闭", "Off", "關閉")
        HapticPreset.SYSTEM -> AppStrings.pick(lang, "跟随系统", "System", "跟隨系統")
        HapticPreset.SOFT -> AppStrings.pick(lang, "轻柔", "Soft", "輕柔")
        HapticPreset.CRISP -> AppStrings.pick(lang, "清脆", "Crisp", "清脆")
        HapticPreset.STRONG -> AppStrings.pick(lang, "强劲", "Strong", "強勁")
        HapticPreset.CUSTOM -> AppStrings.pick(lang, "自定义", "Custom", "自訂")
    }

    fun formatCollapsedSummary(settings: AppSettings, lang: AppLang): String {
        val effective = HapticFeedbackPlanner.resolveEffectivePreset(settings)
        val hapticPart = when (effective) {
            HapticPreset.OFF -> presetLabel(HapticPreset.OFF, lang)
            HapticPreset.SYSTEM -> presetLabel(HapticPreset.SYSTEM, lang)
            HapticPreset.CUSTOM -> "${presetLabel(HapticPreset.CUSTOM, lang)} ${settings.hapticStrength.coerceIn(10, 100)}%"
            else -> presetLabel(effective, lang)
        }
        val soundPart = if (settings.interactionSounds) {
            val vol = settings.keySoundVolume.coerceIn(0, 100)
            if (vol == 0) {
                AppStrings.pick(lang, "静音", "Muted", "靜音")
            } else {
                AppStrings.pick(lang, "音效 $vol%", "Sound $vol%", "音效 $vol%")
            }
        } else {
            AppStrings.pick(lang, "静音", "Muted", "靜音")
        }
        return "$hapticPart · $soundPart"
    }
}

@Composable
fun GeneralSettingsScreen(
    repository: AppRepository,
    initialOpenClipboardManager: Boolean = false,
    onConsumeOpenClipboardManager: () -> Unit = {},
    pendingEditPhraseId: String? = null,
    onConsumeEditPhraseId: () -> Unit = {}
) {
    val context = LocalContext.current
    val appLang = LocalAppLanguage.current
    val coroutineScope = rememberCoroutineScope()
    val searchController = LocalSettingsSearchController.current
    val settings by repository.settings.collectAsState()
    val clipboardItems by repository.clipboardItems.collectAsState()
    val statsRev by repository.dailyStatsRevision.collectAsState()
    val statsMeta = remember(settings, statsRev) {
        repository.computeInsightsSnapshot(StatsTimeRange.ALL)
    }
    val formattedStatsKb = remember(statsMeta.statsDbSizeBytes) {
        val bytes = statsMeta.statsDbSizeBytes.coerceAtLeast(0L)
        when {
            bytes == 0L -> "0 KB"
            bytes < 1024L -> "< 1 KB"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        }
    }

    var showResetStatsConfirm by remember { mutableStateOf(false) }
    var showClipboardManagerPage by rememberSaveable { mutableStateOf(initialOpenClipboardManager) }
    var activeEditPhraseId by rememberSaveable { mutableStateOf(pendingEditPhraseId) }

    LaunchedEffect(initialOpenClipboardManager, pendingEditPhraseId) {
        if (initialOpenClipboardManager || !pendingEditPhraseId.isNullOrBlank()) {
            showClipboardManagerPage = true
            if (!pendingEditPhraseId.isNullOrBlank()) {
                activeEditPhraseId = pendingEditPhraseId
            }
            onConsumeOpenClipboardManager()
        }
    }

    BackHandler(enabled = showClipboardManagerPage) {
        showClipboardManagerPage = false
    }
    if (showClipboardManagerPage) {
        ClipboardAndPhrasesScreen(
            repository = repository,
            initialEditPhraseId = activeEditPhraseId,
            onConsumeEditPhraseId = {
                activeEditPhraseId = null
                onConsumeEditPhraseId()
            },
            onBack = { showClipboardManagerPage = false }
        )
        return
    }

    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateDialogState by remember { mutableStateOf<SharedUpdateDialogState?>(null) }
    var availableUpdate by remember {
        mutableStateOf<UpdateCheckInfo?>(
            AppUpdateChecker.peekCachedUpdate(BuildConfig.VERSION_NAME)
        )
    }
    var dismissedUpdateTag by rememberSaveable { mutableStateOf<String?>(null) }

    val bannerUpdate = availableUpdate?.takeIf { it.hasUpdate && it.latestTag != dismissedUpdateTag }

    Column(modifier = Modifier.fillMaxSize()) {
        // Pinned Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tr("通用", "General", "一般"),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = {
                            val cached = availableUpdate
                            if (cached != null && cached.hasUpdate) {
                                updateDialogState = SharedUpdateDialogState.UpdateAvailable(cached)
                            } else {
                                openExternalBrowserUrl(context, AppUpdateChecker.GITHUB_RELEASES_PAGE_URL)
                            }
                        },
                        enabled = !isCheckingUpdate,
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (availableUpdate?.hasUpdate == true) {
                                TypeFreeEmerald.copy(alpha = 0.60f)
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (isCheckingUpdate) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(11.dp),
                                    strokeWidth = 1.6.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else if (availableUpdate?.hasUpdate == true) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(TypeFreeEmerald)
                                )
                            }
                            Text(
                                text = when {
                                    isCheckingUpdate -> tr("检查更新中…", "Checking…", "檢查更新中…")
                                    availableUpdate?.hasUpdate == true -> tr("有更新 v${availableUpdate!!.latestVersion}", "Update v${availableUpdate!!.latestVersion}", "有更新 v${availableUpdate!!.latestVersion}")
                                    else -> "v${BuildConfig.VERSION_NAME}"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = if (availableUpdate?.hasUpdate == true) {
                                    TypeFreeEmerald
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                    SettingsSearchIconButton()
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AnimatedVisibility(visible = bannerUpdate != null) {
                bannerUpdate?.let { info ->
                    SettingsUpdatePromptBanner(
                        info = info,
                        onUpdateClick = {
                            updateDialogState = SharedUpdateDialogState.UpdateAvailable(info)
                        },
                        onDismiss = {
                            dismissedUpdateTag = info.latestTag
                        }
                    )
                }
            }

            // =====================================================================
            // Group 1: 数据与快捷效率
            // =====================================================================
            MochiGroupedCard {
                GeneralGroupHeader(
                    title = tr("数据与快捷效率", "Clipboard & Quick Phrases", "資料與快捷效率")
                )

                // Row 3: 剪贴板与常用语
                val phraseCount = settings.snippets.size
                val clipRetentionText = AppStrings.historyRetentionLabel(settings.clipboardRetention, appLang)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ContinuousRoundedCornerShape(10.dp))
                        .clickable { showClipboardManagerPage = true }
                        .padding(vertical = 2.dp),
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
                            text = tr("剪贴板与常用语", "Clipboard & Common Phrases", "剪貼簿與常用語"),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (settings.clipboardEnabled) {
                                tr(
                                    "常用语 $phraseCount 条 · 历史 ${clipboardItems.size} 条 · $clipRetentionText",
                                    "$phraseCount phrases · ${clipboardItems.size} clips · $clipRetentionText",
                                    "常用語 $phraseCount 筆 · 歷史 ${clipboardItems.size} 筆 · $clipRetentionText"
                                )
                            } else {
                                tr(
                                    "常用语 $phraseCount 条 · 剪贴板自动记录已暂停",
                                    "$phraseCount phrases · History paused",
                                    "常用語 $phraseCount 筆 · 剪貼簿自動紀錄已暫停"
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = tr("管理 ›", "Manage ›", "管理 ›"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // =====================================================================
            // Group 2: 界面、手感与语言
            // =====================================================================
            MochiGroupedCard {
                GeneralGroupHeader(
                    title = tr("界面、手感与语言", "Interface, Feel & Language", "介面、手感與語言")
                )

                // Row 1: App 界面深浅色（紧凑单行三选胶囊）
                val themeOptions = listOf(
                    ThemePreference.LIGHT to tr("浅色", "Light", "淺色"),
                    ThemePreference.DARK to tr("深色", "Dark", "深色"),
                    ThemePreference.SYSTEM to tr("系统", "Auto", "系統")
                )
                val selectedThemeIdx = themeOptions.indexOfFirst { it.first == settings.themePreference }
                    .let { if (it < 0) 2 else it }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .settingSearchAnchor(SettingAnchorId.GENERAL_APPEARANCE, cornerRadius = 10.dp),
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
                            text = tr("App 界面深浅色", "App Appearance", "App 介面深淺色"),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = tr(
                                "切换应用、键盘与悬浮语音球配色",
                                "App, keyboard & voice bubble theme",
                                "切換應用、鍵盤與懸浮語音球配色"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    SpringSegmentedControl(
                        options = themeOptions.map { it.second },
                        selectedIndex = selectedThemeIdx,
                        onSelect = { idx ->
                            val picked = themeOptions.getOrNull(idx)?.first ?: ThemePreference.SYSTEM
                            repository.updateSettings { it.copy(themePreference = picked) }
                        },
                        modifier = Modifier.width(136.dp),
                        compact = true
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

                // Row 2: 记忆上一次键盘模式
                PreferenceSwitchRow(
                    title = tr("记忆上一次键盘模式", "Remember Last Keyboard Mode", "記憶上一次鍵盤模式"),
                    subtitle = tr(
                        "切换应用后自动恢复上次面板与中英文态",
                        "Restore your last active panel across apps",
                        "切換應用後自動恢復上次面板與中英文態"
                    ),
                    checked = settings.rememberLastKeyboardMode,
                    onCheckedChange = { enabled ->
                        repository.updateSettings { it.copy(rememberLastKeyboardMode = enabled) }
                    }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

                // Row 3: 按键与录音提示音
                PreferenceSwitchRow(
                    title = tr("按键与录音提示音", "Key & Mic Sounds", "按鍵與錄音提示音"),
                    subtitle = tr(
                        "点击按键及启停录音时播放轻提示音",
                        "Subtle audio cues for key taps and mic",
                        "點擊按鍵及啟停錄音時播放輕提示音"
                    ),
                    checked = settings.interactionSounds,
                    onCheckedChange = { enabled ->
                        repository.updateSettings { it.copy(interactionSounds = enabled) }
                    }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

                // Row 4: 触觉振动反馈 + 默认折叠的震感与音效精细调节
                val effectiveHapticPreset = HapticFeedbackPlanner.resolveEffectivePreset(settings)
                PreferenceSwitchRow(
                    title = tr("触觉振动反馈", "Haptic Feedback", "觸覺震動回饋"),
                    subtitle = tr(
                        "按键瞬间触觉响应，区分字母与功能键手感",
                        "Instant touch-down haptics per key tier",
                        "按鍵瞬間觸覺回應，區分字母與功能鍵手感"
                    ),
                    checked = effectiveHapticPreset != HapticPreset.OFF,
                    onCheckedChange = { enabled ->
                        repository.updateSettings { prev ->
                            prev.copy(
                                hapticFeedback = enabled,
                                hapticPreset = when {
                                    !enabled -> HapticPreset.OFF
                                    prev.hapticPreset == HapticPreset.OFF -> HapticPreset.SYSTEM
                                    else -> prev.hapticPreset
                                }
                            )
                        }
                    },
                    modifier = Modifier.settingSearchAnchor(SettingAnchorId.GENERAL_HAPTICS_AND_SOUND)
                )

                var showHapticTuning by rememberSaveable {
                    mutableStateOf(HapticSettingsUiHelper.DEFAULT_EXPANDED)
                }
                LaunchedEffect(searchController?.expandRequestToken) {
                    if (searchController?.isExpandRequestActive(SettingsExpandSectionIds.GENERAL_HAPTIC_TUNING) == true) {
                        showHapticTuning = true
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ContinuousRoundedCornerShape(8.dp))
                        .clickable { showHapticTuning = !showHapticTuning }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = HapticSettingsUiHelper.sectionHeaderLabel(appLang),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = HapticSettingsUiHelper.formatCollapsedSummary(settings, appLang),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f)
                        )
                        Text(
                            text = if (showHapticTuning) "▾" else "▸",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                AnimatedVisibility(visible = showHapticTuning) {
                    val hostView = LocalView.current
                    val previewController = remember(context) {
                        KeyFeedbackController(context) { repository.settings.value }
                    }
                    var strengthSliderValue by remember(settings.hapticStrength) {
                        mutableFloatStateOf(settings.hapticStrength.coerceIn(10, 100).toFloat())
                    }
                    var lastPreviewStrength by remember {
                        mutableIntStateOf(settings.hapticStrength.coerceIn(10, 100))
                    }
                    var soundSliderValue by remember(settings.keySoundVolume) {
                        mutableFloatStateOf(settings.keySoundVolume.coerceIn(0, 100).toFloat())
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = ContinuousRoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = tr("震感档位（点击立即试震）", "Haptic Profile (Tap to Preview)", "震感檔位（點擊立即試震）"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            AlignedSelectionGrid(
                                items = HapticSettingsUiHelper.SELECTABLE_PRESETS,
                                columns = 3,
                                horizontalSpacing = 8.dp,
                                verticalSpacing = 8.dp
                            ) { preset, itemModifier ->
                                val selected = effectiveHapticPreset == preset
                                AlignedOptionTile(
                                    label = HapticSettingsUiHelper.presetLabel(preset, appLang),
                                    selected = selected,
                                    onClick = {
                                        val nextStrength = if (preset.defaultStrength > 0) {
                                            preset.defaultStrength
                                        } else {
                                            settings.hapticStrength
                                        }
                                        strengthSliderValue = nextStrength.coerceIn(10, 100).toFloat()
                                        lastPreviewStrength = nextStrength.coerceIn(10, 100)
                                        repository.updateSettings { prev ->
                                            prev.copy(
                                                hapticFeedback = preset != HapticPreset.OFF,
                                                hapticPreset = preset,
                                                hapticStrength = if (preset.defaultStrength > 0) preset.defaultStrength else prev.hapticStrength
                                            )
                                        }
                                        if (preset != HapticPreset.OFF) {
                                            previewController.previewInSettings(
                                                preset = preset,
                                                strengthPercent = nextStrength,
                                                tier = HapticTier.ALPHA_KEY,
                                                view = hostView
                                            )
                                        }
                                    },
                                    modifier = itemModifier
                                )
                            }

                            // Strength slider (available whenever haptics is not OFF; dragging switches to CUSTOM)
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tr("震动强度", "Vibration Strength", "震動強度"),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = when (effectiveHapticPreset) {
                                            HapticPreset.OFF -> tr("已关闭", "Off", "已關閉")
                                            HapticPreset.SYSTEM -> tr("系统默认（拖动自定义）", "System (drag to customize)", "系統預設（拖動自訂）")
                                            else -> "${strengthSliderValue.roundToInt()}%"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Slider(
                                    value = strengthSliderValue,
                                    onValueChange = { raw ->
                                        val snapped = raw.roundToInt().coerceIn(10, 100)
                                        strengthSliderValue = snapped.toFloat()
                                        if (abs(snapped - lastPreviewStrength) >= 6) {
                                            lastPreviewStrength = snapped
                                            previewController.previewInSettings(
                                                preset = HapticPreset.CUSTOM,
                                                strengthPercent = snapped,
                                                tier = HapticTier.ALPHA_KEY,
                                                view = hostView
                                            )
                                        }
                                    },
                                    onValueChangeFinished = {
                                        val finalVal = strengthSliderValue.roundToInt().coerceIn(10, 100)
                                        lastPreviewStrength = finalVal
                                        repository.updateSettings { prev ->
                                            prev.copy(
                                                hapticFeedback = true,
                                                hapticPreset = HapticPreset.CUSTOM,
                                                hapticStrength = finalVal
                                            )
                                        }
                                        previewController.previewInSettings(
                                            preset = HapticPreset.CUSTOM,
                                            strengthPercent = finalVal,
                                            tier = HapticTier.ALPHA_KEY,
                                            view = hostView
                                        )
                                    },
                                    valueRange = 10f..100f,
                                    enabled = effectiveHapticPreset != HapticPreset.OFF
                                )
                            }

                            // Key sound volume slider
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tr("按键音效音量", "Key Sound Volume", "按鍵音效音量"),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (settings.interactionSounds) {
                                            val pct = soundSliderValue.roundToInt().coerceIn(0, 100)
                                            if (pct == 0) {
                                                tr("0%（静音）", "0% (Muted)", "0%（靜音）")
                                            } else {
                                                "$pct%"
                                            }
                                        } else {
                                            tr("请先开启上方提示音", "Enable sounds above", "請先開啟上方提示音")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Slider(
                                    value = soundSliderValue,
                                    onValueChange = { raw ->
                                        soundSliderValue = raw.roundToInt().coerceIn(0, 100).toFloat()
                                    },
                                    onValueChangeFinished = {
                                        val finalVol = soundSliderValue.roundToInt().coerceIn(0, 100)
                                        repository.updateSettings { it.copy(keySoundVolume = finalVol) }
                                        if (settings.interactionSounds && finalVol > 0) {
                                            previewController.previewSoundInSettings(finalVol)
                                        }
                                    },
                                    valueRange = 0f..100f,
                                    enabled = settings.interactionSounds
                                )
                            }

                            // Quick tactile tier test row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val testTiers = listOf(
                                    Triple(tr("试按字母键", "Letter", "試按字母鍵"), HapticTier.ALPHA_KEY, KeySoundType.STANDARD),
                                    Triple(tr("试按空格键", "Space", "試按空格鍵"), HapticTier.FUNCTION_KEY, KeySoundType.SPACEBAR),
                                    Triple(tr("试按上滑确认", "Swipe Up", "試按上滑確認"), HapticTier.GESTURE_CONFIRM, KeySoundType.NONE)
                                )
                                testTiers.forEach { (label, tier, sound) ->
                                    OutlinedButton(
                                        onClick = {
                                            val presetToPreview = if (effectiveHapticPreset == HapticPreset.OFF) {
                                                HapticPreset.SYSTEM
                                            } else {
                                                effectiveHapticPreset
                                            }
                                            previewController.previewInSettings(
                                                preset = presetToPreview,
                                                strengthPercent = strengthSliderValue.roundToInt(),
                                                tier = tier,
                                                view = hostView
                                            )
                                            if (settings.interactionSounds && sound != KeySoundType.NONE) {
                                                previewController.playKeySound(sound)
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            val hwHint = if (previewController.hardwareCaps.supportsLowTick || previewController.hardwareCaps.supportsClick) {
                                tr(
                                    "当前设备支持硬件线性马达瞬态原语，已启用主动刹停波形",
                                    "Linear motor primitives detected — active-braked waveforms enabled",
                                    "目前裝置支援硬體線性馬達瞬態原語，已啟用主動煞停波形"
                                )
                            } else {
                                tr(
                                    "已自动适配短促瞬态脉冲（4–13ms）与系统触感曲线",
                                    "Adaptive short crisp pulse (4–13ms) and system haptic curve active",
                                    "已自動適配短促瞬態脈衝（4–13ms）與系統觸感曲線"
                                )
                            }
                            Text(
                                text = hwHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

                // Row 5: 界面语言（组内精致折叠行）
                var langRowExpanded by rememberSaveable { mutableStateOf(false) }
                LaunchedEffect(searchController?.expandRequestToken) {
                    if (searchController?.isExpandRequestActive(SettingsExpandSectionIds.GENERAL_LANGUAGE) == true) {
                        langRowExpanded = true
                    }
                }
                val normalizedCurrentLang = AppStrings.normalizeAppLanguage(settings.appLanguage)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .settingSearchAnchor(SettingAnchorId.GENERAL_APP_LANGUAGE, cornerRadius = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ContinuousRoundedCornerShape(10.dp))
                            .clickable { langRowExpanded = !langRowExpanded }
                            .padding(vertical = 2.dp),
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
                                text = tr("界面语言", "Language", "介面語言"),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr(
                                    "实时切换应用、键盘与 AI 提示语言",
                                    "Switch app, keyboard & AI language live",
                                    "即時切換應用、鍵盤與 AI 提示語言"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = AppStrings.languageOptionLabel(normalizedCurrentLang, appLang),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (langRowExpanded) "▴" else "▸",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    AnimatedVisibility(visible = langRowExpanded) {
                        AlignedSelectionGrid(
                            items = AppStrings.LANGUAGE_OPTIONS,
                            columns = 2,
                            horizontalSpacing = 8.dp,
                            verticalSpacing = 8.dp,
                            modifier = Modifier.padding(top = 4.dp)
                        ) { opt, itemModifier ->
                            val selected = normalizedCurrentLang == opt
                            AlignedOptionTile(
                                label = AppStrings.languageOptionLabel(opt, appLang),
                                selected = selected,
                                onClick = {
                                    repository.updateSettings { it.copy(appLanguage = opt) }
                                },
                                modifier = itemModifier
                            )
                        }
                    }
                }
            }

            // =====================================================================
            // Group 3: 隐私、更新与关于
            // =====================================================================
            MochiGroupedCard {
                GeneralGroupHeader(
                    title = tr("隐私、更新与关于", "Privacy, Updates & About", "隱私、更新與關於")
                )

                // Row 2: 本地表达统计与隐私（默认折叠）
                var statsCardExpanded by rememberSaveable { mutableStateOf(false) }
                LaunchedEffect(searchController?.expandRequestToken) {
                    if (searchController?.isExpandRequestActive(SettingsExpandSectionIds.GENERAL_STATS_PRIVACY) == true) {
                        statsCardExpanded = true
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .settingSearchAnchor(SettingAnchorId.GENERAL_INCOGNITO_MODE, cornerRadius = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ContinuousRoundedCornerShape(10.dp))
                            .clickable { statsCardExpanded = !statsCardExpanded }
                            .padding(vertical = 2.dp),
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
                                text = tr("本地表达统计与隐私", "Local Numeric Insights", "本機表達統計與隱私"),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (settings.inputStatsEnabled) {
                                    tr("纯本地计数 · ${statsMeta.statsTrackedDays} 天", "Local counters · ${statsMeta.statsTrackedDays}d", "純本機計數 · ${statsMeta.statsTrackedDays} 天")
                                } else {
                                    tr("已关闭", "Off", "已關閉")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = if (statsCardExpanded) "▴" else "▸",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(visible = statsCardExpanded) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            PreferenceSwitchRow(
                                title = tr("手动无痕模式", "Manual Incognito Mode", "手動無痕模式"),
                                subtitle = tr(
                                    "开启后强制暂停个人词库学习、剪贴板记录、语音历史与纯数字统计",
                                    "Pause personal learning, clipboard history, voice logs, and numeric counters",
                                    "開啟後強制暫停個人詞庫學習、剪貼簿紀錄、語音歷史與純數字統計"
                                ),
                                checked = settings.manualIncognitoMode,
                                onCheckedChange = { enabled ->
                                    repository.updateSettings { it.copy(manualIncognitoMode = enabled) }
                                }
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))

                            PreferenceSwitchRow(
                                title = tr("开启按日纯数字统计", "Enable Daily Numeric Counters", "開啟按日純數字統計"),
                                subtitle = tr(
                                    "仅计字数与耗时，无痕与密码框自动跳过",
                                    "Numbers only; skipped in Incognito & passwords",
                                    "僅計字數與耗時，無痕與密碼框自動跳過"
                                ),
                                checked = settings.inputStatsEnabled,
                                onCheckedChange = { enabled ->
                                    repository.setInputStatsEnabled(enabled)
                                }
                            )

                            Text(
                                text = tr(
                                    "本地累计：${statsMeta.statsTrackedDays} 天（占用 $formattedStatsKb）· 绝不记录输入正文",
                                    "Stored locally: ${statsMeta.statsTrackedDays} days ($formattedStatsKb) · Never stores text",
                                    "本機累計：${statsMeta.statsTrackedDays} 天（佔用 $formattedStatsKb）· 絕不紀錄輸入正文"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            OutlinedButton(
                                onClick = { showResetStatsConfirm = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(11.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr("重置累计统计数据", "Reset Numeric Stats", "重置累計統計資料"),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

                // Row 3: 版本更新、反馈与排障（默认折叠）
                var aboutCardExpanded by rememberSaveable { mutableStateOf(false) }
                LaunchedEffect(searchController?.expandRequestToken) {
                    if (searchController?.isExpandRequestActive(SettingsExpandSectionIds.GENERAL_DIAGNOSTICS) == true) {
                        aboutCardExpanded = true
                    }
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ContinuousRoundedCornerShape(10.dp))
                            .clickable { aboutCardExpanded = !aboutCardExpanded }
                            .padding(vertical = 2.dp),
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
                                text = tr("版本更新、反馈与排障", "Updates, Feedback & Diagnostics", "版本更新、回饋與排障"),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (availableUpdate?.hasUpdate == true) {
                                    tr("有新版本 v${availableUpdate!!.latestVersion}", "Update v${availableUpdate!!.latestVersion}", "有新版本 v${availableUpdate!!.latestVersion}")
                                } else {
                                    "v${BuildConfig.VERSION_NAME}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (availableUpdate?.hasUpdate == true) {
                                    TypeFreeEmerald
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = if (aboutCardExpanded) "▴" else "▸",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(visible = aboutCardExpanded) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(ContinuousRoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.primary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = TypeFreeIcons.LogoMark,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "TypeFree",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = tr(
                                            "v${BuildConfig.VERSION_NAME} · 支持本机离线与自定义模型直连",
                                            "v${BuildConfig.VERSION_NAME} · On-Device & Direct Model Edition",
                                            "v${BuildConfig.VERSION_NAME} · 支援本機離線與自訂模型直連"
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = ContinuousRoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = null,
                                            tint = TypeFreeEmerald,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = tr("手机直连无中转 · 数据仅存本机", "Direct Connection & Local Privacy", "手機直連無中轉 · 資料僅存本機"),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Text(
                                        text = tr(
                                            "• 音频与文本在本机处理或由手机直接发送至你配置的模型服务，无第三方中转。\n• 模型密钥、历史记录、个人词库、剪贴板与风格配置均保存在当前设备本地。",
                                            "• Audio and text run locally or connect straight from your phone to your chosen model endpoint — zero relay.\n• Keys, history, personal dictionary, and clipboard stay strictly on your device.",
                                            "• 音訊與文字在本機處理或由手機直接發送至您設定的模型服務，無第三方中轉。\n• 金鑰、歷史紀錄、個人詞庫與剪貼簿均保存在本機。"
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        lineHeight = 19.sp
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        openExternalBrowserUrl(
                                            context,
                                            AppUpdateChecker.GITHUB_RELEASES_PAGE_URL
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "GitHub Releases",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    repository.updateSettings { it.copy(onboardingCompleted = false) }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Text(tr("重新查看首次引导", "Replay Onboarding", "重新查看首次引導"), style = MaterialTheme.typography.labelLarge)
                            }

                            // 默认收起的高级排障与运行诊断快照复制区
                            var showDiagnosticsSection by rememberSaveable {
                                mutableStateOf(AboutDiagnosticsSnapshotHelper.DEFAULT_EXPANDED)
                            }
                            LaunchedEffect(searchController?.expandRequestToken) {
                                if (searchController?.isExpandRequestActive(SettingsExpandSectionIds.GENERAL_DIAGNOSTICS) == true) {
                                    showDiagnosticsSection = true
                                }
                            }
                            var diagnosticCopiedFeedback by remember { mutableStateOf(false) }
                            LaunchedEffect(diagnosticCopiedFeedback) {
                                if (diagnosticCopiedFeedback) {
                                    delay(2200L)
                                    diagnosticCopiedFeedback = false
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(ContinuousRoundedCornerShape(8.dp))
                                    .clickable {
                                        val next = !showDiagnosticsSection
                                        showDiagnosticsSection = next
                                        if (!next) diagnosticCopiedFeedback = false
                                    }
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = AboutDiagnosticsSnapshotHelper.sectionHeaderLabel(appLang),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (showDiagnosticsSection) "▾" else "▸",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            AnimatedVisibility(visible = showDiagnosticsSection) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .settingSearchAnchor(SettingAnchorId.GENERAL_ABOUT_DIAGNOSTICS, cornerRadius = 12.dp),
                                    shape = ContinuousRoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = AboutDiagnosticsSnapshotHelper.privacyNoticeLabel(appLang),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            lineHeight = 17.sp
                                        )

                                        val buildCurrentSnapshot: () -> String = {
                                            val imeEnabled = isSystemImeEnabled(context)
                                            val imeSelected = isSystemImeSelected(context)
                                            val a11yEnabled = TypeFreeBubbleController.isAccessibilityEnabledInSettings(context)
                                            val appInst = runCatching { TypeFreeApp.instance }.getOrNull()
                                            val localClient = appInst?.localAiClient
                                            val localInstalled = appInst?.localModelRegistry?.snapshot?.value
                                                ?.records
                                                ?.values
                                                ?.filter { it.status == com.typefree.core.offline.LocalModelInstallStatus.INSTALLED }
                                                ?.map { it.modelId }
                                                .orEmpty()
                                            AboutDiagnosticsSnapshotHelper.buildSnapshotText(
                                                settings = settings,
                                                imeEnabled = imeEnabled,
                                                imeSelected = imeSelected,
                                                accessibilityEnabled = a11yEnabled,
                                                context = context,
                                                localServiceAlive = localClient?.isServiceAlive?.value == true,
                                                localServiceDeathCount = localClient?.serviceDeathCount?.value ?: 0,
                                                installedLocalModels = localInstalled
                                            )
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    val snapshotText = buildCurrentSnapshot()
                                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                    cm?.setPrimaryClip(
                                                        ClipData.newPlainText("TypeFree Diagnostic Snapshot", snapshotText)
                                                    )
                                                    diagnosticCopiedFeedback = true
                                                    Toast.makeText(
                                                        context,
                                                        AboutDiagnosticsSnapshotHelper.copiedToastLabel(appLang),
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                },
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (diagnosticCopiedFeedback) {
                                                        TypeFreeEmerald.copy(alpha = 0.65f)
                                                    } else {
                                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                                    }
                                                ),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                            ) {
                                                Text(
                                                    text = AboutDiagnosticsSnapshotHelper.copyActionLabel(
                                                        copied = diagnosticCopiedFeedback,
                                                        lang = appLang
                                                    ),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    color = if (diagnosticCopiedFeedback) {
                                                        TypeFreeEmerald
                                                    } else {
                                                        MaterialTheme.colorScheme.primary
                                                    }
                                                )
                                            }

                                            OutlinedButton(
                                                onClick = {
                                                    val snapshotText = buildCurrentSnapshot()
                                                    val ok = AboutDiagnosticsSnapshotHelper.shareSnapshotAsFile(
                                                        context = context,
                                                        snapshotText = snapshotText,
                                                        lang = appLang
                                                    )
                                                    if (!ok) {
                                                        Toast.makeText(
                                                            context,
                                                            AppStrings.pick(
                                                                appLang,
                                                                "导出诊断文件失败",
                                                                "Failed to share diagnostic file",
                                                                "匯出診斷檔案失敗"
                                                            ),
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                },
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(
                                                    1.dp,
                                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                                ),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                            ) {
                                                Text(
                                                    text = AboutDiagnosticsSnapshotHelper.shareFileActionLabel(appLang),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showResetStatsConfirm) {
        AlertDialog(
            onDismissRequest = { showResetStatsConfirm = false },
            title = { Text(tr("重置累计纯数字统计与里程碑", "Reset Numeric Stats & Milestones", "重置累計純數字統計與里程碑")) },
            text = {
                Text(
                    tr(
                        "确定要清零本机累计的 ${statsMeta.statsTrackedDays} 天纯数字表达统计、24 小时节律与里程碑进度吗？此操作不会影响你的识别历史或个人词典，且无法撤销。",
                        "Clear ${statsMeta.statsTrackedDays} days of local numeric stats, 24h rhythm, and milestones? Your dictation history and personal dictionary will NOT be affected. This cannot be undone.",
                        "確定要清零本機累計的 ${statsMeta.statsTrackedDays} 天純數字表達統計、24 小時節律與里程碑進度嗎？此操作不會影響您的識別歷史或個人詞典，且無法復原。"
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        repository.resetDailyStats()
                        showResetStatsConfirm = false
                        Toast.makeText(
                            context,
                            AppStrings.pick(appLang, "已重置累计纯数字统计与里程碑", "Numeric stats & milestones reset", "已重置累計純數字統計與里程碑"),
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    )
                ) {
                    Text(tr("确认重置", "Reset", "確認重置"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetStatsConfirm = false }) {
                    Text(tr("取消", "Cancel", "取消"))
                }
            }
        )
    }

    updateDialogState?.let { dialogState ->
        SharedAppUpdateDialog(
            state = dialogState,
            onOpenUrl = { url -> openExternalBrowserUrl(context, url) },
            onDismiss = { updateDialogState = null }
        )
    }
}

@Composable
private fun GeneralGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        letterSpacing = 0.2.sp
    )
}
