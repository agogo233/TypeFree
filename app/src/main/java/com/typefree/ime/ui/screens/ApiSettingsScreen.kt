package com.typefree.ime.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.typefree.core.offline.AiTask
import com.typefree.core.offline.AsrRoute
import com.typefree.core.offline.ExecutionSource
import com.typefree.core.offline.LocalModelInstallStatus
import com.typefree.core.offline.LocalModelRegistrySnapshot
import com.typefree.core.offline.LocalModelSlot
import com.typefree.core.offline.OfflineMode
import com.typefree.core.offline.OfflineModelCatalog
import com.typefree.core.offline.ReadinessState
import com.typefree.core.offline.RoutePlan
import com.typefree.core.offline.TextRoute
import com.typefree.ime.TypeFreeApp
import com.typefree.ime.data.ApiPreset
import com.typefree.ime.data.AppRepository
import com.typefree.ime.diagnostics.ImeDiagnosticLogger
import com.typefree.ime.data.AppSettings
import com.typefree.ime.data.AppToneRule
import com.typefree.ime.data.DefaultPresets
import com.typefree.ime.data.DictionaryEntry
import com.typefree.ime.data.DictionarySource
import com.typefree.ime.data.DiscoveredModelItem
import com.typefree.ime.data.HistoryRetention
import com.typefree.ime.data.InputScheme
import com.typefree.ime.data.KeyboardHeightMode
import com.typefree.ime.data.LlmConfig
import com.typefree.ime.data.ModelCapabilitySlot
import com.typefree.ime.data.ModelProbeResult
import com.typefree.ime.data.MultimodalConfig
import com.typefree.ime.data.MultimodalProtocol
import com.typefree.ime.data.OfflineRouteBridge
import com.typefree.ime.data.PipelineMode
import com.typefree.ime.data.ProviderCredential
import com.typefree.ime.data.SnippetEntry
import com.typefree.ime.data.SttConfig
import com.typefree.ime.data.SttProtocol
import com.typefree.ime.data.ThemePreference
import com.typefree.ime.data.ThinkingMode
import com.typefree.ime.data.ToneStyle
import com.typefree.ime.data.UnifiedProviderCatalog
import com.typefree.ime.data.UnifiedProviderSpec
import com.typefree.ime.data.stats.FullBackupMergeSummary
import com.typefree.ime.data.stats.FullBackupOptions
import com.typefree.ime.data.stats.TokenFeatureKeys
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.i18n.AppStrings
import com.typefree.ime.i18n.LocalAppLanguage
import com.typefree.ime.i18n.tr
import com.typefree.ime.network.AiPipelineEngine
import com.typefree.ime.network.EndpointResolver
import com.typefree.ime.network.PipelineExecutionResult
import com.typefree.ime.network.asr.VolcengineSaucAsrClient
import com.typefree.ime.ui.components.AlignedOptionTile
import com.typefree.ime.ui.components.AlignedSelectionGrid
import com.typefree.ime.ui.components.ContinuousRoundedCornerShape
import com.typefree.ime.ui.components.MochiGroupedCard
import com.typefree.ime.ui.components.SmoothDisclosure
import com.typefree.ime.ui.components.SpringSegmentedControl
import com.typefree.ime.ui.components.TypeFreeIcons
import com.typefree.ime.ui.components.TypeFreeSwitch
import com.typefree.ime.ui.components.rememberLocalModelRegistrySnapshot
import com.typefree.ime.ui.screens.insights.TokenUsageSummaryJumpStrip
import com.typefree.ime.ui.search.LocalSettingsSearchController
import com.typefree.ime.ui.search.SettingAnchorId
import com.typefree.ime.ui.search.SettingsExpandSectionIds
import com.typefree.ime.ui.search.settingSearchAnchor
import com.typefree.ime.ui.theme.TypeFreeAmber
import com.typefree.ime.ui.theme.TypeFreeEmerald
import com.typefree.ime.ui.theme.TypeFreeRose
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private const val DEFAULT_LIVE_TEST_INPUT =
    "嗯那个明天下午两点，哦不对改成三点半，跟王总对一下太普利斯API接口方案"
private const val DEFAULT_LIVE_TEST_INPUT_EN =
    "Um, let's meet tomorrow at 2 PM—actually make it 3:30 PM—to review the TypeFree API spec with Alex."
private const val DEFAULT_LIVE_TEST_INPUT_TW =
    "嗯那個明天下午兩點，喔不對改成三點半，跟王總對一下太普利斯 API 介面方案"

private val ALL_DEFAULT_TEST_INPUTS = setOf(
    DEFAULT_LIVE_TEST_INPUT,
    DEFAULT_LIVE_TEST_INPUT_EN,
    DEFAULT_LIVE_TEST_INPUT_TW
)

private fun defaultLiveTestInput(lang: AppLang): String = AppStrings.pick(
    lang,
    DEFAULT_LIVE_TEST_INPUT,
    DEFAULT_LIVE_TEST_INPUT_EN,
    DEFAULT_LIVE_TEST_INPUT_TW
)

internal fun resolveModelDiscoveryEndpoint(
    slot: ModelCapabilitySlot,
    settings: AppSettings,
    aiEngine: AiPipelineEngine,
    hydratedVault: Map<String, ProviderCredential> = UnifiedProviderCatalog.hydrateVaultFromSettings(settings)
): Triple<String, String, MultimodalProtocol> {
    return when (slot) {
        ModelCapabilitySlot.STT -> {
            val effStt = aiEngine.resolveEffectiveSttConfig(settings)
            val rawUrl = effStt.baseUrl.trim()
            val isWsOrToolsAsr = rawUrl.startsWith("wss://", ignoreCase = true) ||
                rawUrl.startsWith("ws://", ignoreCase = true) ||
                rawUrl.trimEnd('/').endsWith("/tools/asr", ignoreCase = true)
            val pid = UnifiedProviderCatalog.inferSttProviderId(effStt)
            val httpBaseUrl = if (isWsOrToolsAsr) {
                val spec = UnifiedProviderCatalog.specFor(pid)
                hydratedVault[pid]?.customBaseUrl
                    ?.trim()
                    ?.removeSuffix("/tools/asr")
                    ?.trimEnd('/')
                    ?.ifBlank { null }
                    ?: spec.defaultBaseUrl
            } else {
                rawUrl
            }
            val httpApiKey = if (pid == UnifiedProviderCatalog.ID_VOLCENGINE && isWsOrToolsAsr) {
                hydratedVault[pid]?.apiKey?.ifBlank { effStt.apiKey }.orEmpty()
            } else {
                effStt.apiKey
            }
            Triple(
                httpBaseUrl,
                httpApiKey,
                MultimodalProtocol.OPENAI_AUDIO_CHAT
            )
        }
        ModelCapabilitySlot.LLM -> {
            val effLlm = aiEngine.resolveEffectiveLlmConfig(settings)
            Triple(
                effLlm.baseUrl,
                effLlm.apiKey,
                MultimodalProtocol.OPENAI_AUDIO_CHAT
            )
        }
        ModelCapabilitySlot.MULTIMODAL -> {
            val mm = settings.multimodalConfig
            if (mm.apiKey.isNotBlank() || AiPipelineEngine.isLocalEndpoint(mm.baseUrl)) {
                Triple(mm.baseUrl, mm.apiKey, mm.protocol)
            } else {
                val mmPid = UnifiedProviderCatalog.inferMultimodalProviderId(mm)
                val mmCred = hydratedVault[mmPid]
                val mmVaultKey = mmCred?.apiKey.orEmpty()
                if (mmVaultKey.isNotBlank()) {
                    val mmSpec = UnifiedProviderCatalog.specFor(mmPid)
                    val cleanBase = mmCred?.customBaseUrl
                        ?.trim()
                        ?.removeSuffix("/tools/asr")
                        ?.trimEnd('/')
                        .orEmpty()
                    val resolvedBase = when {
                        mm.baseUrl.isBlank() -> cleanBase.ifBlank { mmSpec.defaultBaseUrl }
                        mmSpec.supportsCustomBaseUrl &&
                            cleanBase.isNotBlank() &&
                            mm.baseUrl.trimEnd('/').equals(mmSpec.defaultBaseUrl.trimEnd('/'), ignoreCase = true) ->
                            cleanBase
                        else -> mm.baseUrl
                    }
                    Triple(resolvedBase, mmVaultKey, mm.protocol)
                } else {
                    val effLlm = aiEngine.resolveEffectiveLlmConfig(settings)
                    val fallbackProtocol = if (EndpointResolver.isGeminiNativeHttpUrl(effLlm.baseUrl)) {
                        MultimodalProtocol.GEMINI_NATIVE
                    } else {
                        MultimodalProtocol.OPENAI_AUDIO_CHAT
                    }
                    Triple(effLlm.baseUrl, effLlm.apiKey, fallbackProtocol)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApiSettingsScreen(
    repository: AppRepository,
    aiEngine: AiPipelineEngine,
    showScreenHeader: Boolean = true,
    initialOpenOfflineModels: Boolean = false,
    onConsumeOpenOfflineModels: () -> Unit = {},
    onOpenInsights: () -> Unit = {},
    onOpenOfflineModels: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val appLang = LocalAppLanguage.current
    val coroutineScope = rememberCoroutineScope()
    val settings by repository.settings.collectAsState()
    val registrySnapshot = rememberLocalModelRegistrySnapshot()

    var showOfflineModelsScreen by rememberSaveable {
        mutableStateOf(initialOpenOfflineModels && onOpenOfflineModels == null)
    }
    val openOfflineManager: () -> Unit = {
        if (onOpenOfflineModels != null) {
            onOpenOfflineModels()
        } else {
            showOfflineModelsScreen = true
        }
    }
    LaunchedEffect(initialOpenOfflineModels) {
        if (initialOpenOfflineModels) {
            openOfflineManager()
            onConsumeOpenOfflineModels()
        }
    }

    if (onOpenOfflineModels == null && showOfflineModelsScreen) {
        OfflineModelsScreen(
            repository = repository,
            onBack = { showOfflineModelsScreen = false }
        )
        return
    }

    val hydratedVault = remember(settings) {
        UnifiedProviderCatalog.hydrateVaultFromSettings(settings)
    }

    val activePrimaryProviderId = remember(settings.pipelineMode, settings.sttConfig, settings.multimodalConfig) {
        if (settings.pipelineMode == PipelineMode.MULTIMODAL_DIRECT) {
            UnifiedProviderCatalog.inferMultimodalProviderId(settings.multimodalConfig)
        } else {
            UnifiedProviderCatalog.inferSttProviderId(settings.sttConfig)
        }
    }
    val activeLlmProviderId = remember(settings.llmConfig) {
        UnifiedProviderCatalog.inferLlmProviderId(settings.llmConfig)
    }

    val cloudProviders = remember(appLang) {
        OnboardingProviderOrderHelper.orderedCloudProviders(preferDomesticOrder = appLang == AppLang.ZH_CN)
    }

    var selectedVaultProviderId by rememberSaveable {
        mutableStateOf(
            activePrimaryProviderId.takeIf { id ->
                UnifiedProviderCatalog.providers.any { it.id == id }
            } ?: cloudProviders.first().id
        )
    }
    val effectiveCloudProviderId = remember(selectedVaultProviderId, activePrimaryProviderId, cloudProviders) {
        val validCloudIds = cloudProviders.map { it.id }.toSet()
        when {
            selectedVaultProviderId in validCloudIds -> selectedVaultProviderId
            activePrimaryProviderId in validCloudIds -> activePrimaryProviderId
            else -> cloudProviders.first().id
        }
    }

    // Active Material 3 Bottom Sheet slot picker for Visual AI Pipeline nodes
    var activePickerSlot by remember { mutableStateOf<PipelinePickerSlot?>(null) }

    // Collapsible Advanced & Backup Drawers (collapsed by default)
    val searchController = LocalSettingsSearchController.current
    var showAdvancedDrawer by rememberSaveable { mutableStateOf(false) }
    var showBackupDrawer by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(searchController?.expandRequestToken) {
        if (searchController?.isExpandRequestActive(SettingsExpandSectionIds.API_ADVANCED_DRAWER) == true) {
            showAdvancedDrawer = true
        }
    }

    // Live API Tester state
    var testInput by remember { mutableStateOf(defaultLiveTestInput(appLang)) }
    LaunchedEffect(appLang) {
        if (testInput in ALL_DEFAULT_TEST_INPUTS) {
            testInput = defaultLiveTestInput(appLang)
        }
    }
    var isTestingApi by remember { mutableStateOf(false) }
    var testSuccessResult by remember { mutableStateOf<PipelineExecutionResult?>(null) }
    var testErrorMessage by remember { mutableStateOf<String?>(null) }
    var copiedTestResult by remember { mutableStateOf(false) }
    var copiedDiagLog by remember { mutableStateOf(false) }

    // Backup / Import status banner & full backup module toggles
    val historyItems by repository.history.collectAsState()
    val clipboardItems by repository.clipboardItems.collectAsState()
    val statsRevision by repository.dailyStatsRevision.collectAsState()
    val dailyStatsDaysCount = remember(statsRevision) {
        repository.dailyStatsStore.listAllRecords().size
    }
    val pinnedClipboardCount = remember(clipboardItems) {
        clipboardItems.count { it.isPinned }
    }

    var backupStatusMsg by remember { mutableStateOf<String?>(null) }
    var backupIsError by remember { mutableStateOf(false) }
    var isBackupBusy by remember { mutableStateOf(false) }
    var includeHistoryBackup by remember { mutableStateOf(true) }
    var includeDailyStatsBackup by remember { mutableStateOf(true) }
    var includePredictionsBackup by remember { mutableStateOf(true) }
    var includePinnedClipboardBackup by remember { mutableStateOf(true) }

    fun currentFullBackupOptions(includeSecrets: Boolean = true): FullBackupOptions {
        return FullBackupOptions(
            includeSecrets = includeSecrets,
            includeHistory = includeSecrets && includeHistoryBackup,
            includeDailyStats = includeSecrets && includeDailyStatsBackup,
            includePredictions = includeSecrets && includePredictionsBackup,
            includePinnedClipboard = includeSecrets && includePinnedClipboardBackup
        )
    }

    fun formatMergeSuccessMessage(
        outcome: ApiConfigBackupHelper.FullBackupImportOutcome
    ): String {
        val parts = mutableListOf<String>()
        val merge: FullBackupMergeSummary = outcome.mergeSummary
        if (merge.mergedDailyStatsDays > 0) {
            parts.add(
                AppStrings.pick(
                    appLang,
                    "每日统计 ${merge.mergedDailyStatsDays} 天",
                    "Daily stats (${merge.mergedDailyStatsDays}d)",
                    "每日統計 ${merge.mergedDailyStatsDays} 天"
                )
            )
        }
        if (merge.mergedHistoryCount > 0) {
            parts.add(
                AppStrings.pick(
                    appLang,
                    "历史 +${merge.mergedHistoryCount} 条",
                    "History +${merge.mergedHistoryCount}",
                    "歷史 +${merge.mergedHistoryCount} 筆"
                )
            )
        }
        val predTotal = merge.mergedBigramCount + merge.mergedTrigramCount
        if (predTotal > 0) {
            parts.add(
                AppStrings.pick(
                    appLang,
                    "L2 连词库 $predTotal 条",
                    "L2 predictions ($predTotal)",
                    "L2 連詞庫 $predTotal 筆"
                )
            )
        }
        if (merge.mergedPinnedClipboardCount > 0) {
            parts.add(
                AppStrings.pick(
                    appLang,
                    "置顶剪贴板 +${merge.mergedPinnedClipboardCount} 条",
                    "Pinned clips +${merge.mergedPinnedClipboardCount}",
                    "置頂剪貼簿 +${merge.mergedPinnedClipboardCount} 筆"
                )
            )
        }
        val joined = parts.joinToString(" · ")
        val extra = if (parts.isNotEmpty()) {
            AppStrings.pick(
                appLang,
                "；无损合并：$joined",
                "; losslessly merged: $joined",
                "；無損合併：$joined"
            )
        } else {
            ""
        }
        return AppStrings.pick(
            appLang,
            "✓ 全量配置与数据导入成功！已同步密钥库、短语与个人词典$extra",
            "✓ Full backup imported! Synced API vault, snippets, and personal dictionary$extra",
            "✓ 全量設定與資料匯入成功！已同步金鑰庫、片語與個人詞典$extra"
        )
    }

    fun executeImportJsonPayload(rawJson: String) {
        if (rawJson.isBlank()) {
            backupIsError = true
            backupStatusMsg = AppStrings.pick(
                appLang,
                "✕ 未检测到可导入的备份 JSON 内容",
                "✕ No valid backup JSON content found",
                "✕ 未偵測到可匯入的備份 JSON 內容"
            )
            return
        }
        coroutineScope.launch {
            isBackupBusy = true
            val res = withContext(Dispatchers.IO) {
                ApiConfigBackupHelper.importFullBackupJson(
                    rawJson = rawJson,
                    existingSettings = settings,
                    repository = repository
                )
            }
            isBackupBusy = false
            res.onSuccess { outcome ->
                val fuzzyRulesChanged = !outcome.settings.fuzzyPinyinConfig.hasSameEngineRules(settings.fuzzyPinyinConfig)
                val typoCorrectionChanged = outcome.settings.pinyinTypoCorrectionEnabled != settings.pinyinTypoCorrectionEnabled
                repository.updateSettings { outcome.settings }
                if (fuzzyRulesChanged || typoCorrectionChanged) {
                    coroutineScope.launch(Dispatchers.IO) {
                        runCatching {
                            val app = com.typefree.ime.TypeFreeApp.instance
                            app.rimeDataManager.applyFuzzyPinyinConfig(
                                config = outcome.settings.fuzzyPinyinConfig,
                                activeScheme = outcome.settings.inputScheme,
                                doublePinyinLayout = outcome.settings.doublePinyinLayout,
                                pinyinTypoCorrectionEnabled = outcome.settings.pinyinTypoCorrectionEnabled
                            )
                            if (outcome.settings.inputScheme.usesRime &&
                                !app.rimeDataManager.isSchemeHandledByEnhancedEngine(outcome.settings.inputScheme)
                            ) {
                                app.rimeInputEngine.setInputScheme(
                                    outcome.settings.inputScheme,
                                    outcome.settings.doublePinyinLayout,
                                    forceReapply = true
                                )
                            }
                        }
                    }
                }
                backupIsError = false
                backupStatusMsg = formatMergeSuccessMessage(outcome = outcome)
            }.onFailure { err ->
                backupIsError = true
                val fallbackErr = AppStrings.pick(appLang, "导入备份失败", "Failed to import backup", "匯入備份失敗")
                backupStatusMsg = "✕ ${err.message ?: fallbackErr}"
            }
        }
    }

    val exportBackupFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            isBackupBusy = true
            val options = currentFullBackupOptions(includeSecrets = true)
            val writeRes = withContext(Dispatchers.IO) {
                runCatching {
                    val dailyStats = if (options.includeDailyStats) {
                        repository.dailyStatsStore.flushBlocking(1_000L)
                        repository.dailyStatsStore.listAllRecords()
                    } else {
                        emptyList()
                    }
                    val predictions = if (options.includePredictions) {
                        repository.exportPredictionsArchive()
                    } else {
                        com.typefree.ime.data.stats.PredictionBackupArchive()
                    }
                    val json = ApiConfigBackupHelper.exportFullBackupJson(
                        settings = settings,
                        options = options,
                        history = if (options.includeHistory) repository.history.value else emptyList(),
                        dailyStats = dailyStats,
                        predictions = predictions,
                        pinnedClipboard = if (options.includePinnedClipboard) repository.clipboardItems.value else emptyList()
                    )
                    val bytes = json.toByteArray(Charsets.UTF_8)
                    val out = context.contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException(
                            AppStrings.pick(appLang, "无法写入所选文件", "Cannot write to selected file", "無法寫入所選檔案")
                        )
                    out.use { it.write(bytes) }
                    bytes.size
                }
            }
            isBackupBusy = false
            writeRes.onSuccess { byteCount ->
                val kb = String.format(Locale.US, "%.1f KB", byteCount / 1024.0)
                backupIsError = false
                backupStatusMsg = AppStrings.pick(
                    appLang,
                    "✓ 全量数据备份已导出为 .json 文件（$kb，包含所选数据与密钥库，请妥善保管）",
                    "✓ Full backup exported to .json ($kb, includes API keys & selected data — keep it safe)",
                    "✓ 全量資料備份已匯出為 .json 檔案（$kb，包含所選資料與金鑰庫，請妥善保管）"
                )
            }.onFailure { err ->
                backupIsError = true
                val unknownErr = AppStrings.pick(appLang, "未知错误", "Unknown error", "未知錯誤")
                backupStatusMsg = AppStrings.pick(
                    appLang,
                    "✕ 导出 .json 文件失败：${err.message ?: unknownErr}",
                    "✕ Failed to export .json file: ${err.message ?: unknownErr}",
                    "✕ 匯出 .json 檔案失敗：${err.message ?: unknownErr}"
                )
            }
        }
    }

    val importBackupFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            isBackupBusy = true
            val readRes = withContext(Dispatchers.IO) {
                runCatching {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException(
                            AppStrings.pick(appLang, "无法读取所选文件", "Cannot read selected file", "無法讀取所選檔案")
                        )
                    input.bufferedReader(Charsets.UTF_8).use { it.readText() }
                }
            }
            isBackupBusy = false
            readRes.onSuccess { raw ->
                executeImportJsonPayload(rawJson = raw)
            }.onFailure { err ->
                backupIsError = true
                val unknownErr = AppStrings.pick(appLang, "未知错误", "Unknown error", "未知錯誤")
                backupStatusMsg = AppStrings.pick(
                    appLang,
                    "✕ 读取 .json 文件失败：${err.message ?: unknownErr}",
                    "✕ Failed to read .json file: ${err.message ?: unknownErr}",
                    "✕ 讀取 .json 檔案失敗：${err.message ?: unknownErr}"
                )
            }
        }
    }

    // Universal Provider Model Discovery state (STT / LLM / Multimodal)
    var fetchingSlot by remember { mutableStateOf<ModelCapabilitySlot?>(null) }
    var modelFetchErrors by remember { mutableStateOf<Map<ModelCapabilitySlot, String>>(emptyMap()) }
    var pickerDialogSlot by remember { mutableStateOf<ModelCapabilitySlot?>(null) }
    var discoveredModels by remember { mutableStateOf<List<DiscoveredModelItem>>(emptyList()) }

    fun triggerModelDiscovery(slot: ModelCapabilitySlot) {
        val (baseUrl, apiKey, protocol) = resolveModelDiscoveryEndpoint(
            slot = slot,
            settings = settings,
            aiEngine = aiEngine,
            hydratedVault = hydratedVault
        )
        coroutineScope.launch {
            fetchingSlot = slot
            modelFetchErrors = modelFetchErrors - slot
            val res = aiEngine.fetchAvailableModels(
                slot = slot,
                baseUrl = baseUrl,
                apiKey = apiKey,
                protocol = protocol
            )
            fetchingSlot = null
            res.onSuccess { list ->
                discoveredModels = list
                pickerDialogSlot = slot
            }.onFailure { err ->
                val fallback = AppStrings.pick(appLang, "拉取模型列表失败", "Failed to fetch model list", "拉取模型列表失敗")
                modelFetchErrors = modelFetchErrors + (slot to (err.message ?: fallback))
            }
        }
    }

    val readiness = remember(settings, registrySnapshot) {
        SetupStatsHelper.resolveReadiness(settings, registrySnapshot)
    }
    val dictatePlan = remember(settings, registrySnapshot) {
        OfflineRouteBridge.resolvePlan(
            task = AiTask.DICTATE,
            settings = settings,
            registrySnapshot = registrySnapshot
        )
    }
    val isFullReady = readiness is ReadinessState.Ready

    activePickerSlot?.let { slot ->
        ModelSlotPickerSheet(
            slot = slot,
            settings = settings,
            registrySnapshot = registrySnapshot,
            vault = hydratedVault,
            cloudProviders = cloudProviders,
            fetchingSlot = fetchingSlot,
            modelFetchErrors = modelFetchErrors,
            onDismiss = { activePickerSlot = null },
            onSelectLocalAsr = {
                val installedAsr = OfflineModelCatalog.asrModels.firstOrNull { registrySnapshot.isInstalled(it.id) }
                repository.updateOfflineConfig { curr ->
                    val nextAsrId = curr.selectedAsrModelId?.takeIf { registrySnapshot.isInstalled(it) }
                        ?: installedAsr?.id
                        ?: curr.selectedAsrModelId
                    curr.copy(
                        mode = if (curr.mode == OfflineMode.OFF) OfflineMode.HYBRID else curr.mode,
                        asrSlotOn = true,
                        selectedAsrModelId = nextAsrId
                    )
                }
            },
            onSelectLocalAsrModel = { modelId ->
                repository.updateOfflineConfig { curr ->
                    curr.copy(
                        mode = if (curr.mode == OfflineMode.OFF) OfflineMode.HYBRID else curr.mode,
                        asrSlotOn = true,
                        selectedAsrModelId = modelId
                    )
                }
            },
            onSelectLocalSlm = {
                val installedSlm = OfflineModelCatalog.slmModels.firstOrNull {
                    registrySnapshot.isInstalled(it.id)
                }
                repository.updateSettings { curr ->
                    val nextSlmId = curr.offlineConfig.selectedSlmModelId
                        ?.takeIf { registrySnapshot.isInstalled(it) }
                        ?: installedSlm?.id
                        ?: OfflineModelCatalog.ID_SLM_CORE_0_8B
                    curr.copy(
                        llmConfig = curr.llmConfig.copy(enabled = true),
                        offlineConfig = curr.offlineConfig.copy(
                            mode = if (curr.offlineConfig.mode == OfflineMode.OFF) OfflineMode.HYBRID else curr.offlineConfig.mode,
                            slmSlotOn = true,
                            selectedSlmModelId = nextSlmId
                        )
                    )
                }
            },
            onSelectLocalSlmModel = { modelId ->
                repository.updateSettings { curr ->
                    curr.copy(
                        llmConfig = curr.llmConfig.copy(enabled = true),
                        offlineConfig = curr.offlineConfig.copy(
                            mode = if (curr.offlineConfig.mode == OfflineMode.OFF) OfflineMode.HYBRID else curr.offlineConfig.mode,
                            slmSlotOn = true,
                            selectedSlmModelId = modelId
                        )
                    )
                }
            },
            onQuickDownloadLocalModel = { _ ->
                activePickerSlot = null
                Toast.makeText(
                    context,
                    AppStrings.pick(
                        appLang,
                        "请前往模型管理导入本地模型文件",
                        "Open Model Manager to import a local model file",
                        "請前往模型管理匯入本機模型檔案"
                    ),
                    Toast.LENGTH_SHORT
                ).show()
                openOfflineManager()
            },
            onOpenOfflineModels = {
                activePickerSlot = null
                openOfflineManager()
            },
            onSelectSttProvider = { pid ->
                selectedVaultProviderId = pid
                val wasLocked = settings.offlineConfig.mode == OfflineMode.OFFLINE_ONLY
                val willDisableAllOffline = !settings.offlineConfig.slmSlotOn
                repository.updateSettings { curr ->
                    val updated = UnifiedProviderCatalog.selectSttProvider(curr, pid)
                    val nextMode = when {
                        !curr.offlineConfig.slmSlotOn -> OfflineMode.OFF
                        curr.offlineConfig.mode == OfflineMode.OFFLINE_ONLY -> OfflineMode.HYBRID
                        else -> curr.offlineConfig.mode
                    }
                    updated.copy(
                        offlineConfig = curr.offlineConfig.copy(
                            mode = nextMode,
                            asrSlotOn = false
                        )
                    )
                }
                if (willDisableAllOffline) {
                    coroutineScope.launch {
                        runCatching { TypeFreeApp.instance.localAiClient.unloadAll() }
                    }
                } else {
                    coroutineScope.launch {
                        runCatching { TypeFreeApp.instance.localAiClient.unloadSlot(LocalModelSlot.ASR) }
                    }
                }
                if (wasLocked) {
                    Toast.makeText(
                        context,
                        AppStrings.pick(
                            appLang,
                            "已自动解除纯离线锁，切为端云混合/云端听音",
                            "Unlocked Offline Lock — switched to Hybrid / Cloud ASR",
                            "已自動解除純離線鎖，切為端雲混合/雲端聽音"
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onSelectLlmProvider = { pid ->
                selectedVaultProviderId = pid
                val wasLocked = settings.offlineConfig.mode == OfflineMode.OFFLINE_ONLY
                val willDisableAllOffline = !settings.offlineConfig.asrSlotOn
                repository.updateSettings { curr ->
                    val updated = UnifiedProviderCatalog.selectLlmProvider(curr, pid)
                    val nextMode = when {
                        !curr.offlineConfig.asrSlotOn -> OfflineMode.OFF
                        curr.offlineConfig.mode == OfflineMode.OFFLINE_ONLY -> OfflineMode.HYBRID
                        else -> curr.offlineConfig.mode
                    }
                    updated.copy(
                        offlineConfig = curr.offlineConfig.copy(
                            mode = nextMode,
                            slmSlotOn = false
                        )
                    )
                }
                if (willDisableAllOffline) {
                    coroutineScope.launch {
                        runCatching { TypeFreeApp.instance.localAiClient.unloadAll() }
                    }
                } else {
                    coroutineScope.launch {
                        runCatching { TypeFreeApp.instance.localAiClient.unloadSlot(LocalModelSlot.SLM) }
                    }
                }
                if (wasLocked) {
                    Toast.makeText(
                        context,
                        AppStrings.pick(
                            appLang,
                            "已自动解除纯离线锁，切为端云混合润色",
                            "Unlocked Offline Lock — switched to Hybrid Cloud Polish",
                            "已自動解除純離線鎖，切為端雲混合潤飾"
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onSelectMultimodalProvider = { pid ->
                selectedVaultProviderId = pid
                repository.updateSettings { UnifiedProviderCatalog.selectMultimodalProvider(it, pid) }
            },
            onUpdateStt = { updated -> repository.updateSettings { it.copy(sttConfig = updated) } },
            onUpdateLlm = { updated -> repository.updateSettings { it.copy(llmConfig = updated) } },
            onUpdateMultimodal = { updated -> repository.updateSettings { it.copy(multimodalConfig = updated) } },
            onFetchModels = ::triggerModelDiscovery
        )
    }

    pickerDialogSlot?.let { activeSlot ->
        val (activeBaseUrl, activeApiKey, activeProtocol) = resolveModelDiscoveryEndpoint(
            slot = activeSlot,
            settings = settings,
            aiEngine = aiEngine,
            hydratedVault = hydratedVault
        )
        val currentModel: String
        val activeThinkingMode: ThinkingMode
        when (activeSlot) {
            ModelCapabilitySlot.STT -> {
                currentModel = settings.sttConfig.model
                activeThinkingMode = ThinkingMode.DISABLED
            }
            ModelCapabilitySlot.LLM -> {
                currentModel = settings.llmConfig.model
                activeThinkingMode = settings.llmConfig.thinkingMode
            }
            ModelCapabilitySlot.MULTIMODAL -> {
                currentModel = settings.multimodalConfig.model
                activeThinkingMode = settings.multimodalConfig.thinkingMode
            }
        }
        ProviderModelPickerDialog(
            slot = activeSlot,
            baseUrl = activeBaseUrl,
            apiKey = activeApiKey,
            currentModel = currentModel,
            protocol = activeProtocol,
            thinkingMode = activeThinkingMode,
            aiEngine = aiEngine,
            models = discoveredModels,
            isRefreshing = fetchingSlot == activeSlot,
            onRefresh = { triggerModelDiscovery(activeSlot) },
            onDismiss = { pickerDialogSlot = null },
            onSelectModel = { chosenId ->
                when (activeSlot) {
                    ModelCapabilitySlot.STT -> repository.updateSettings {
                        it.copy(sttConfig = it.sttConfig.copy(model = chosenId))
                    }
                    ModelCapabilitySlot.LLM -> repository.updateSettings {
                        val effLlm = aiEngine.resolveEffectiveLlmConfig(it)
                        val nextLlm = if (it.llmConfig.apiKey.isBlank() &&
                            !AiPipelineEngine.isLocalEndpoint(it.llmConfig.baseUrl) &&
                            effLlm.apiKey.isNotBlank()
                        ) {
                            it.llmConfig.copy(
                                presetId = effLlm.presetId,
                                baseUrl = effLlm.baseUrl,
                                model = chosenId
                            )
                        } else {
                            it.llmConfig.copy(model = chosenId)
                        }
                        it.copy(llmConfig = nextLlm)
                    }
                    ModelCapabilitySlot.MULTIMODAL -> repository.updateSettings {
                        it.copy(multimodalConfig = it.multimodalConfig.copy(model = chosenId))
                    }
                }
                pickerDialogSlot = null
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (showScreenHeader) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = tr(
                        "统一 API 服务商与模型路由",
                        "Unified API Providers & Model Routing",
                        "統一 API 服務商與模型路由"
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = tr(
                        "同一服务商只需填写一次 Key，一键切换 Google Gemini 0.5s 流式、DeepSeek 单 Key 方案、百炼、豆包或自由混搭",
                        "Enter one API key per provider — switch between Google Gemini ~0.5s Live, DeepSeek 1-Key, Bailian, Doubao, or custom mix-and-match",
                        "同一服務商只需填寫一次 Key，一鍵切換 Google Gemini 0.5s 串流、DeepSeek 單 Key 方案、百煉、豆包或自由混搭"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Top Readiness Summary Banner (only when standalone; VoiceAiStudioScreen header already shows live pill)
        if (showScreenHeader) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = ContinuousRoundedCornerShape(14.dp),
                color = if (isFullReady) {
                    TypeFreeEmerald.copy(alpha = 0.08f)
                } else {
                    TypeFreeAmber.copy(alpha = 0.10f)
                },
                border = BorderStroke(
                    1.dp,
                    if (isFullReady) TypeFreeEmerald.copy(alpha = 0.35f) else TypeFreeAmber.copy(alpha = 0.45f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isFullReady) TypeFreeEmerald else TypeFreeAmber)
                        )
                        Text(
                            text = when (readiness) {
                                is ReadinessState.Ready -> {
                                    val badgeText = formatLocalizedPipelineBadge(settings, registrySnapshot, appLang)
                                    tr("引擎就绪 · $badgeText", "Ready · $badgeText", "引擎就緒 · $badgeText")
                                }
                                is ReadinessState.DegradedRawOnly -> {
                                    val shortLbl = localizeRouteShortLabel(readiness.badge.shortLabel, appLang)
                                    tr("仅转写 · $shortLbl", "Raw ASR · $shortLbl", "僅轉寫 · $shortLbl")
                                }
                                is ReadinessState.NotReady -> {
                                    val reasonLbl = localizeNotReadyReason(readiness.reason, appLang)
                                    tr("待配置 · $reasonLbl", "Setup Needed · $reasonLbl", "待設定 · $reasonLbl")
                                }
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = when {
                            dictatePlan.badge.isPureOffline -> tr("纯离线零出网", "Zero Network", "純離線零連網")
                            dictatePlan.badge.isHybrid -> tr("端云混合路由", "Hybrid Route", "端雲混合路由")
                            else -> tr("本地加密直连", "Direct TLS", "本地加密直連")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Section 1: Visual AI Pipeline Stage Cards + Mode Capsule + Pure Offline Lock
        VisualAiPipelineCard(
            settings = settings,
            dictatePlan = dictatePlan,
            registrySnapshot = registrySnapshot,
            vault = hydratedVault,
            isFullReady = isFullReady,
            onSelectMode = { mode ->
                repository.updateSettings { it.copy(pipelineMode = mode) }
                testSuccessResult = null
                testErrorMessage = null
            },
            onOpenSlotPicker = { slot -> activePickerSlot = slot },
            onToggleLlmEnabled = { enabled ->
                repository.updateSettings { it.copy(llmConfig = it.llmConfig.copy(enabled = enabled)) }
            },
            onActivatePureOffline = {
                val installedAsr = OfflineModelCatalog.asrModels.firstOrNull { registrySnapshot.isInstalled(it.id) }
                val installedSlm = OfflineModelCatalog.slmModels.firstOrNull { registrySnapshot.isInstalled(it.id) }
                if (installedAsr == null) {
                    Toast.makeText(
                        context,
                        AppStrings.pick(
                            appLang,
                            "请先下载至少一个本机听音模型（推荐 SenseVoiceSmall）",
                            "Please download at least one local ASR model first (SenseVoiceSmall recommended)",
                            "請先下載至少一個本機聽音模型（推薦 SenseVoiceSmall）"
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                    openOfflineManager()
                } else {
                    repository.updateSettings { curr ->
                        val nextAsrId = curr.offlineConfig.selectedAsrModelId
                            ?.takeIf { registrySnapshot.isInstalled(it) }
                            ?: installedAsr.id
                        val nextSlmId = curr.offlineConfig.selectedSlmModelId
                            ?.takeIf { registrySnapshot.isInstalled(it) }
                            ?: installedSlm?.id
                        val enableSlm = nextSlmId != null && registrySnapshot.slmEngineAvailable
                        curr.copy(
                            pipelineMode = PipelineMode.DUAL_STAGE,
                            llmConfig = curr.llmConfig.copy(enabled = enableSlm),
                            offlineConfig = curr.offlineConfig.copy(
                                mode = OfflineMode.OFFLINE_ONLY,
                                asrSlotOn = true,
                                slmSlotOn = enableSlm,
                                selectedAsrModelId = nextAsrId,
                                selectedSlmModelId = nextSlmId
                            )
                        )
                    }
                    testSuccessResult = null
                    testErrorMessage = null
                    Toast.makeText(
                        context,
                        if (installedSlm != null && registrySnapshot.slmEngineAvailable) {
                            AppStrings.pick(
                                appLang,
                                "✓ 已开启纯离线零出网（本机听音 + 本机净写）",
                                "✓ Offline Lock enabled (Local ASR + Local Polish)",
                                "✓ 已開啟純離線零連網（本機聽音 + 本機淨寫）"
                            )
                        } else {
                            AppStrings.pick(
                                appLang,
                                "✓ 已开启纯离线零出网（本机听音直出）",
                                "✓ Offline Lock enabled (Local ASR raw output)",
                                "✓ 已開啟純離線零連網（本機聽音直出）"
                            )
                        },
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onUnlockPureOffline = {
                repository.updateOfflineConfig { curr ->
                    if (curr.asrSlotOn || curr.slmSlotOn) {
                        curr.copy(mode = OfflineMode.HYBRID)
                    } else {
                        curr.copy(mode = OfflineMode.OFF)
                    }
                }
                Toast.makeText(
                    context,
                    AppStrings.pick(
                        appLang,
                        "已解除纯离线零出网锁（保留当前本机模型）",
                        "Unlocked Offline Lock (local models kept active)",
                        "已解除純離線零連網鎖（保留目前本機模型）"
                    ),
                    Toast.LENGTH_SHORT
                ).show()
            },
            onOpenOfflineModels = openOfflineManager
        )

        // Section 2: Cloud Providers Key Vault (1-Key Setup)
        CloudQuickStartCard(
            settings = settings,
            vault = hydratedVault,
            cloudProviders = cloudProviders,
            selectedProviderId = effectiveCloudProviderId,
            activePrimaryProviderId = activePrimaryProviderId,
            activeLlmProviderId = activeLlmProviderId,
            isLlmEnabled = settings.llmConfig.enabled,
            hasConfiguredStt = UnifiedProviderCatalog.hasConfiguredSttCredential(settings.sttConfig),
            onSelectProvider = { selectedVaultProviderId = it },
            onUpdateCredential = { updatedCred ->
                repository.updateSettings { curr ->
                    UnifiedProviderCatalog.updateProviderCredential(curr, updatedCred)
                }
            },
            onApplyQuickSetup = { providerId, keepExistingThirdPartyStt ->
                val wasOffline = settings.offlineConfig.mode != OfflineMode.OFF
                repository.updateSettings { curr ->
                    val next = UnifiedProviderCatalog.applyQuickProviderSetup(
                        settings = curr,
                        providerId = providerId,
                        keepExistingThirdPartyStt = keepExistingThirdPartyStt
                    )
                    if (providerId == UnifiedProviderCatalog.ID_DEEPSEEK && keepExistingThirdPartyStt && curr.offlineConfig.asrSlotOn) {
                        next.copy(
                            offlineConfig = curr.offlineConfig.copy(
                                mode = OfflineMode.HYBRID,
                                slmSlotOn = false
                            )
                        )
                    } else {
                        next.copy(
                            offlineConfig = curr.offlineConfig.copy(
                                mode = OfflineMode.OFF,
                                asrSlotOn = false,
                                slmSlotOn = false
                            )
                        )
                    }
                }
                if (wasOffline && !(providerId == UnifiedProviderCatalog.ID_DEEPSEEK && keepExistingThirdPartyStt && settings.offlineConfig.asrSlotOn)) {
                    coroutineScope.launch {
                        runCatching { TypeFreeApp.instance.localAiClient.unloadAll() }
                    }
                }
                testSuccessResult = null
                testErrorMessage = null
                val spec = localizedProviderSpec(UnifiedProviderCatalog.specFor(providerId), appLang)
                Toast.makeText(
                    context,
                    when {
                        providerId == UnifiedProviderCatalog.ID_DEEPSEEK && keepExistingThirdPartyStt ->
                            AppStrings.pick(
                                appLang,
                                "✓ 已将 DeepSeek 设为文本大脑（保留当前听音引擎）",
                                "✓ Set DeepSeek as text brain (kept current speech engine)",
                                "✓ 已將 DeepSeek 設為文字大腦（保留目前聽音引擎）"
                            )
                        providerId == UnifiedProviderCatalog.ID_DEEPSEEK ->
                            AppStrings.pick(
                                appLang,
                                "✓ 已启用 DeepSeek 单 Key 方案（语音识别 + 润色与帮写）",
                                "✓ Enabled DeepSeek 1-Key suite (ASR + Polish & Help Write)",
                                "✓ 已啟用 DeepSeek 單 Key 方案（語音識別 + 潤飾與幫寫）"
                            )
                        else ->
                            AppStrings.pick(
                                appLang,
                                "✓ 已切换主力方案：${spec.name}",
                                "✓ Switched primary provider: ${spec.name}",
                                "✓ 已切換主力方案：${spec.name}"
                            )
                    },
                    Toast.LENGTH_SHORT
                ).show()
            },
            onPasteClipboard = { readFromClipboard(context) }
        )

        // Section 3: Collapsed Drawer — Gateway Parameters + Live Connectivity & Latency Tester
        val (activeStyle, _) = remember(settings) {
            repository.resolveActiveStyle(context.packageName)
        }
        val activeDictCount = remember(settings.dictionary) {
            settings.dictionary.count { it.enabled && it.term.isNotBlank() }
        }

        CollapsibleStudioDrawer(
            title = tr(
                "网关参数与连通性实测",
                "Gateway Params & Live Tester",
                "閘道參數與連通性實測"
            ),
            subtitle = tr(
                "思考模式、采样温度、反代地址与端到端延迟测速",
                "Thinking mode, temperature, custom proxy URL & end-to-end latency test",
                "思考模式、取樣溫度、反向代理位址與端到端延遲測速"
            ),
            expanded = showAdvancedDrawer,
            onToggle = { showAdvancedDrawer = !showAdvancedDrawer },
            modifier = Modifier.settingSearchAnchor(SettingAnchorId.API_GATEWAY_PARAMS, cornerRadius = 20.dp)
        ) {
            AdvancedParametersDrawerContent(
                settings = settings,
                onUpdateStt = { updated -> repository.updateSettings { it.copy(sttConfig = updated) } },
                onUpdateLlm = { updated -> repository.updateSettings { it.copy(llmConfig = updated) } },
                onUpdateMultimodal = { updated -> repository.updateSettings { it.copy(multimodalConfig = updated) } }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

            Text(
                text = tr(
                    "连通性实测与毫秒级诊断日志",
                    "Live Connectivity & Latency Diagnostics",
                    "連通性實測與毫秒級診斷日誌"
                ),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            LiveApiTesterContent(
                testInput = testInput,
                onTestInputChange = { testInput = it },
                onResetDefaultInput = { testInput = defaultLiveTestInput(appLang) },
                activeStyleLabel = "${activeStyle.emoji} ${AppStrings.toneStyleName(activeStyle, appLang)}",
                activeDictionaryCount = activeDictCount,
                isTesting = isTestingApi,
                successResult = testSuccessResult,
                errorMessage = testErrorMessage,
                copiedResult = copiedTestResult,
                copiedDiagLog = copiedDiagLog,
                isGeminiSmartSingleStage = settings.pipelineMode == PipelineMode.DUAL_STAGE &&
                    settings.sttConfig.protocol == SttProtocol.GEMINI_LIVE_WS &&
                    !settings.llmConfig.enabled,
                isDualStageLlmDisabled = settings.pipelineMode == PipelineMode.DUAL_STAGE &&
                    settings.sttConfig.protocol != SttProtocol.GEMINI_LIVE_WS &&
                    !settings.llmConfig.enabled,
                onRunTest = {
                    if (testInput.isBlank()) {
                        testErrorMessage = AppStrings.pick(
                            appLang,
                            "请先输入一段待润色的测试文字",
                            "Please enter sample text to test first",
                            "請先輸入一段待潤飾的測試文字"
                        )
                        testSuccessResult = null
                        return@LiveApiTesterContent
                    }
                    coroutineScope.launch {
                        isTestingApi = true
                        testErrorMessage = null
                        testSuccessResult = null
                        copiedTestResult = false
                        copiedDiagLog = false

                        val (styleNow, _) = repository.resolveActiveStyle(context.packageName)
                        val res = aiEngine.runTextTransform(
                            settings = settings,
                            activeStyle = styleNow,
                            rawOrSelectedText = testInput,
                            explicitInstruction = null,
                            targetAppName = AppStrings.pick(appLang, "API 实测台", "API Live Tester", "API 實測台")
                        )
                        isTestingApi = false
                        res.onSuccess { exec ->
                            if (settings.inputStatsEnabled && !settings.manualIncognitoMode) {
                                repository.dailyStatsStore.recordTokenUsage(
                                    usage = exec.tokenUsage,
                                    modelName = exec.modelName,
                                    featureKey = TokenFeatureKeys.API_TEST,
                                    enabled = true,
                                    incognito = false
                                )
                            }
                            testSuccessResult = exec
                        }.onFailure { err ->
                            testErrorMessage = err.message ?: AppStrings.pick(
                                appLang,
                                "请求失败，请检查网络连接与接口地址",
                                "Request failed — please check your network connection and Base URL",
                                "請求失敗，請檢查網路連線與介面位址"
                            )
                        }
                    }
                },
                onCopyPolishedResult = { text ->
                    writeToClipboard(context, "TypeFree Test Output", text)
                    copiedTestResult = true
                },
                onCopyDiagnosticLog = { diagText ->
                    writeToClipboard(context, "TypeFree API Diagnostic Log", diagText)
                    copiedDiagLog = true
                }
            )
        }

        // Section 4: Collapsible Full Data Backup / Cross-Package Migration Drawer
        CollapsibleStudioDrawer(
            title = tr(
                "全量数据备份与跨机迁移",
                "Full Data Backup & Device Migration",
                "全量資料備份與跨機遷移"
            ),
            subtitle = tr(
                "支持 .json 文件与剪贴板无损迁移：密钥、词典、短语、历史、每日统计、Token、连词库与置顶剪贴板",
                "Lossless .json file & clipboard migration: API keys, dictionary, snippets, history, stats, tokens, predictions & pinned clips",
                "支援 .json 檔案與剪貼簿無損遷移：金鑰、詞典、片語、歷史、每日統計、Token、連詞庫與置頂剪貼簿"
            ),
            expanded = showBackupDrawer,
            onToggle = { showBackupDrawer = !showBackupDrawer }
        ) {
            ConfigBackupContent(
                statusMessage = backupStatusMsg,
                statusIsError = backupIsError,
                isBusy = isBackupBusy,
                historyCount = historyItems.size,
                dailyStatsDaysCount = dailyStatsDaysCount,
                pinnedClipboardCount = pinnedClipboardCount,
                includeHistory = includeHistoryBackup,
                onIncludeHistoryChange = { includeHistoryBackup = it },
                includeDailyStats = includeDailyStatsBackup,
                onIncludeDailyStatsChange = { includeDailyStatsBackup = it },
                includePredictions = includePredictionsBackup,
                onIncludePredictionsChange = { includePredictionsBackup = it },
                includePinnedClipboard = includePinnedClipboardBackup,
                onIncludePinnedClipboardChange = { includePinnedClipboardBackup = it },
                onExportToJsonFile = {
                    val stamp = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)
                    exportBackupFileLauncher.launch("typefree-backup-$stamp.json")
                },
                onImportFromJsonFile = {
                    importBackupFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
                onExportFullJsonToClipboard = {
                    coroutineScope.launch {
                        isBackupBusy = true
                        val options = currentFullBackupOptions(includeSecrets = true)
                        val json = withContext(Dispatchers.IO) {
                            val dailyStats = if (options.includeDailyStats) {
                                repository.dailyStatsStore.flushBlocking(1_000L)
                                repository.dailyStatsStore.listAllRecords()
                            } else {
                                emptyList()
                            }
                            val predictions = if (options.includePredictions) {
                                repository.exportPredictionsArchive()
                            } else {
                                com.typefree.ime.data.stats.PredictionBackupArchive()
                            }
                            ApiConfigBackupHelper.exportFullBackupJson(
                                settings = settings,
                                options = options,
                                history = if (options.includeHistory) repository.history.value else emptyList(),
                                dailyStats = dailyStats,
                                predictions = predictions,
                                pinnedClipboard = if (options.includePinnedClipboard) repository.clipboardItems.value else emptyList()
                            )
                        }
                        isBackupBusy = false
                        val byteSize = json.toByteArray(Charsets.UTF_8).size
                        if (byteSize > ApiConfigBackupHelper.CLIPBOARD_SAFE_MAX_BYTES) {
                            val kb = String.format(Locale.US, "%.1f KB", byteSize / 1024.0)
                            backupIsError = true
                            backupStatusMsg = AppStrings.pick(
                                appLang,
                                "全量备份体积约 $kb，超过系统剪贴板安全上限，请点「导出 .json 文件」进行无损迁移",
                                "Full backup is ~$kb, exceeding the safe Android clipboard limit — please use \"Export .json File\" instead",
                                "全量備份體積約 $kb，超過系統剪貼簿安全上限，請點「匯出 .json 檔案」進行無損遷移"
                            )
                        } else {
                            writeToClipboard(context, "TypeFree Full Backup", json)
                            val kb = String.format(Locale.US, "%.1f KB", byteSize / 1024.0)
                            backupIsError = false
                            backupStatusMsg = AppStrings.pick(
                                appLang,
                                "✓ 全量备份 JSON（$kb）已复制到剪贴板（包含密钥与所选数据，请妥善保管）",
                                "✓ Full backup JSON ($kb) copied to clipboard (contains API keys & selected data — keep it safe)",
                                "✓ 全量備份 JSON（$kb）已複製到剪貼簿（包含金鑰與所選資料，請妥善保管）"
                            )
                        }
                    }
                },
                onExportRedactedJson = {
                    val json = ApiConfigBackupHelper.exportFullBackupJson(
                        settings = settings,
                        options = FullBackupOptions(
                            includeSecrets = false,
                            includeHistory = false,
                            includeDailyStats = false,
                            includePredictions = false,
                            includePinnedClipboard = false
                        )
                    )
                    writeToClipboard(context, "TypeFree Config Share", json)
                    backupIsError = false
                    backupStatusMsg = AppStrings.pick(
                        appLang,
                        "✓ 脱敏配置 JSON 已复制到剪贴板（已隐藏所有 API Key，不含历史与剪贴板，可安全分享）",
                        "✓ Redacted config JSON copied to clipboard (all API keys & personal data stripped — safe to share)",
                        "✓ 去識別化設定 JSON 已複製到剪貼簿（已隱藏所有 API Key，不含歷史與剪貼簿，可安全分享）"
                    )
                },
                onImportFromClipboard = {
                    executeImportJsonPayload(rawJson = readFromClipboard(context))
                }
            )
        }

        // Section 5 (Bottom): Compact 1-Line Token & Voice Duration Summary Jump Strip -> Unified InsightsScreen
        TokenUsageSummaryJumpStrip(
            repository = repository,
            onOpenInsights = onOpenInsights
        )

        Spacer(modifier = Modifier.height(12.dp))
    }
}

// =============================================================================
// Layer 1: Visual AI Pipeline Card + Cloud Key Vault + Model Slot Picker Sheet
// =============================================================================

private const val ID_LOCAL_OFFLINE_PROVIDER = "local_offline"

private enum class PipelinePickerSlot { ASR, LLM, MULTIMODAL }

private data class PickerProviderOption(
    val id: String,
    val label: String,
    val ready: Boolean
)

private val LOCAL_OFFLINE_VAULT_SPEC = UnifiedProviderSpec(
    id = ID_LOCAL_OFFLINE_PROVIDER,
    name = "本机离线",
    badge = "免Key/零费用",
    summary = "语音听音与端侧净写均在本机运行，不消耗 API 额度、断网可用。",
    defaultBaseUrl = "",
    supportsStt = true,
    supportsLlm = true,
    supportsMultimodal = false,
    hasSeparateSpeechToken = false
)

@Composable
private fun VisualAiPipelineCard(
    settings: AppSettings,
    dictatePlan: RoutePlan,
    registrySnapshot: LocalModelRegistrySnapshot,
    vault: Map<String, ProviderCredential>,
    isFullReady: Boolean,
    onSelectMode: (PipelineMode) -> Unit,
    onOpenSlotPicker: (PipelinePickerSlot) -> Unit,
    onToggleLlmEnabled: (Boolean) -> Unit,
    onActivatePureOffline: () -> Unit,
    onUnlockPureOffline: () -> Unit,
    onOpenOfflineModels: () -> Unit
) {
    val appLang = LocalAppLanguage.current
    val offlineCfg = settings.offlineConfig
    val isPureOfflineLocked = offlineCfg.mode == OfflineMode.OFFLINE_ONLY
    val installedAsrModels = remember(registrySnapshot) {
        OfflineModelCatalog.asrModels.filter { registrySnapshot.isInstalled(it.id) }
    }
    val installedSlmModels = remember(registrySnapshot) {
        OfflineModelCatalog.slmModels.filter { registrySnapshot.isInstalled(it.id) }
    }

    val activeSttPid = remember(settings.sttConfig) {
        UnifiedProviderCatalog.inferSttProviderId(settings.sttConfig)
    }
    val activeLlmPid = remember(settings.llmConfig) {
        UnifiedProviderCatalog.inferLlmProviderId(settings.llmConfig)
    }
    val activeMmPid = remember(settings.multimodalConfig) {
        UnifiedProviderCatalog.inferMultimodalProviderId(settings.multimodalConfig)
    }

    val isLocalAsrSelected = offlineCfg.mode != OfflineMode.OFF && offlineCfg.asrSlotOn
    val isLocalSlmSelected = settings.llmConfig.enabled &&
        offlineCfg.mode != OfflineMode.OFF &&
        offlineCfg.slmSlotOn &&
        (registrySnapshot.slmEngineAvailable || installedSlmModels.isNotEmpty())

    val notInstalledText = tr("未安装", "Not Installed", "未安裝")
    val localTagText = tr("本机离线", "On-Device", "本機離線")
    val activeAsrModelDesc = OfflineModelCatalog.findById(offlineCfg.selectedAsrModelId)
        ?.takeIf { registrySnapshot.isInstalled(it.id) }
        ?: installedAsrModels.firstOrNull()
    val activeAsrName = activeAsrModelDesc?.let { offlineModelDisplayName(it, appLang) } ?: notInstalledText

    val effectiveSlmId = com.typefree.core.offline.OfflineRoutePlanner.resolveEffectiveModelId(
        config = offlineCfg.toCoreData(),
        registry = registrySnapshot,
        slot = LocalModelSlot.SLM
    ) ?: offlineCfg.selectedSlmModelId
    val activeSlmModelDesc = OfflineModelCatalog.findById(effectiveSlmId)
        ?.takeIf { registrySnapshot.isInstalled(it.id) }
        ?: installedSlmModels.firstOrNull()
    val activeSlmName = activeSlmModelDesc?.let { offlineModelDisplayName(it, appLang) }
        ?: if (registrySnapshot.slmEngineAvailable) {
            notInstalledText
        } else {
            tr("仅听音版", "ASR-Only Build", "僅聽音版")
        }

    MochiGroupedCard(
        modifier = Modifier.settingSearchAnchor(SettingAnchorId.API_MODEL_ROUTING, cornerRadius = 20.dp),
        borderColor = if (isPureOfflineLocked) {
            TypeFreeEmerald.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
        }
    ) {
        // Card Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = tr("AI 工作流与模型路由", "AI Pipeline & Routing", "AI 工作流與模型路由"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = tr(
                        "点击任意阶段节点更换本机或云端模型",
                        "Tap any stage node to switch local or cloud model",
                        "點擊任意階段節點更換本機或雲端模型"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenOfflineModels)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = tr("本机模型管理", "Local Models", "本機模型管理"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Mode Capsule right at the top of the card
        SpringSegmentedControl(
            options = listOf(
                tr("实时流式 / 双阶段", "Live / Dual-Stage", "即時串流 / 雙階段"),
                tr("多模态整包直出", "Multimodal Direct", "多模態整包直出")
            ),
            selectedIndex = if (settings.pipelineMode == PipelineMode.DUAL_STAGE) 0 else 1,
            onSelect = { idx ->
                val targetMode = if (idx == 0) PipelineMode.DUAL_STAGE else PipelineMode.MULTIMODAL_DIRECT
                onSelectMode(targetMode)
            },
            modifier = Modifier.fillMaxWidth(),
            compact = true
        )

        // Visual Pipeline Stage Nodes
        when (settings.pipelineMode) {
            PipelineMode.DUAL_STAGE -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Stage 1: Speech Recognition (ASR)
                    val asrSummary: String
                    val asrDotColor: Color
                    if (isLocalAsrSelected) {
                        asrSummary = if (activeAsrModelDesc != null) {
                            "$localTagText · $activeAsrName"
                        } else {
                            "$localTagText · $notInstalledText"
                        }
                        asrDotColor = if (activeAsrModelDesc != null) TypeFreeEmerald else TypeFreeAmber
                    } else {
                        val sttSpec = UnifiedProviderCatalog.specFor(activeSttPid)
                        val providerName = localizedProviderSpec(sttSpec, appLang).name
                        val rawModel = settings.sttConfig.model.ifBlank { sttSpec.defaultSttModel }
                        val shortModel = splitModelNamespaceAndName(rawModel).second.ifBlank { rawModel }
                        val modeText = if (settings.sttConfig.protocol == SttProtocol.GEMINI_LIVE_WS) {
                            tr("Live 流式 · $shortModel", "Live · $shortModel", "Live 串流 · $shortModel")
                        } else {
                            shortModel
                        }
                        val sttReady = UnifiedProviderCatalog.isCredentialReady(activeSttPid, vault[activeSttPid]) ||
                            UnifiedProviderCatalog.hasConfiguredSttCredential(settings.sttConfig)
                        asrSummary = "$providerName · $modeText"
                        asrDotColor = if (sttReady) TypeFreeEmerald else TypeFreeAmber
                    }

                    PipelineStageNodeCard(
                        badgeText = "1",
                        stageTitle = tr("听音转写 (ASR)", "Speech Recognition (ASR)", "聽音轉寫 (ASR)"),
                        activeSummary = asrSummary,
                        statusDotColor = asrDotColor,
                        isHighlighted = isLocalAsrSelected,
                        onClick = { onOpenSlotPicker(PipelinePickerSlot.ASR) }
                    )

                    // Thin Vertical Connector between Stage 1 and Stage 2
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 23.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(1.5.dp)
                                .height(10.dp)
                                .background(
                                    if (settings.llmConfig.enabled) {
                                        TypeFreeEmerald.copy(alpha = 0.65f)
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                    }
                                )
                        )
                        Text(
                            text = when {
                                settings.llmConfig.enabled -> tr(
                                    "转写结果自动进入二阶段语义润色",
                                    "Transcript flows into Stage-2 semantic polish",
                                    "轉寫結果自動進入二階段語義潤飾"
                                )
                                settings.sttConfig.protocol == SttProtocol.GEMINI_LIVE_WS && !isLocalAsrSelected -> tr(
                                    "Gemini Live 原生直出净稿 · 下方仅用于写作快译",
                                    "Gemini Live direct clean text · Below for writing & translate",
                                    "Gemini Live 原生直出淨稿 · 下方僅用於寫作快譯"
                                )
                                else -> tr(
                                    "口述直出原文 · 下方仅用于写作快译",
                                    "Direct raw output · Below for writing & translate",
                                    "口述直出原文 · 下方僅用於寫作快譯"
                                )
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.5.sp,
                            color = if (settings.llmConfig.enabled) {
                                TypeFreeEmerald
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Stage 2: Semantic Polish & Generative LLM
                    val llmSummary: String
                    val llmDotColor: Color
                    if (isLocalSlmSelected) {
                        llmSummary = if (activeSlmModelDesc != null) {
                            "$localTagText · $activeSlmName"
                        } else {
                            "$localTagText · $notInstalledText"
                        }
                        llmDotColor = if (activeSlmModelDesc != null && registrySnapshot.slmEngineAvailable) {
                            TypeFreeEmerald
                        } else {
                            TypeFreeAmber
                        }
                    } else {
                        val llmSpec = UnifiedProviderCatalog.specFor(activeLlmPid)
                        val providerName = localizedProviderSpec(llmSpec, appLang).name
                        val rawModel = settings.llmConfig.model.ifBlank { llmSpec.defaultLlmModel }
                        val shortModel = splitModelNamespaceAndName(rawModel).second.ifBlank { rawModel }
                        val llmReady = UnifiedProviderCatalog.isCredentialReady(activeLlmPid, vault[activeLlmPid]) ||
                            settings.llmConfig.apiKey.isNotBlank() ||
                            AiPipelineEngine.isLocalEndpoint(settings.llmConfig.baseUrl)
                        llmSummary = "$providerName · $shortModel"
                        llmDotColor = if (llmReady) TypeFreeEmerald else TypeFreeAmber
                    }

                    PipelineStageNodeCard(
                        badgeText = "2",
                        stageTitle = tr("二阶段润色 & 写作", "Stage-2 Polish & Writing", "二階段潤飾 & 寫作"),
                        stageCaption = if (settings.llmConfig.enabled) {
                            tr("日常口述润色", "Dictation polish", "日常口述潤飾")
                        } else {
                            tr("仅写作快译", "Writing & translate only", "僅寫作快譯")
                        },
                        activeSummary = llmSummary,
                        statusDotColor = llmDotColor,
                        isHighlighted = isLocalSlmSelected,
                        isMutedBadge = !settings.llmConfig.enabled,
                        trailingSwitchChecked = settings.llmConfig.enabled,
                        onTrailingSwitchChange = onToggleLlmEnabled,
                        onClick = { onOpenSlotPicker(PipelinePickerSlot.LLM) }
                    )
                }
            }

            PipelineMode.MULTIMODAL_DIRECT -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (dictatePlan.asr is AsrRoute.Local || dictatePlan.text is TextRoute.Local) {
                        val asrNote = (dictatePlan.asr as? AsrRoute.Local)?.let { route ->
                            OfflineModelCatalog.findById(route.modelId)
                                ?.let { offlineModelDisplayName(it, appLang) }
                                ?: route.modelId
                        }
                        val slmNote = (dictatePlan.text as? TextRoute.Local)?.let { route ->
                            OfflineModelCatalog.findById(route.modelId)
                                ?.let { offlineModelDisplayName(it, appLang) }
                                ?: route.modelId
                        }
                        val joiner = tr(" 与 ", " & ", " 與 ")
                        val takeoverDesc = listOfNotNull(
                            asrNote?.let { tr("听音（$it）", "ASR ($it)", "聽音（$it）") },
                            slmNote?.let { tr("润色（$it）", "Polish ($it)", "潤飾（$it）") }
                        ).joinToString(joiner)
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = ContinuousRoundedCornerShape(12.dp),
                            color = TypeFreeEmerald.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, TypeFreeEmerald.copy(alpha = 0.42f))
                        ) {
                            Text(
                                text = tr(
                                    "本机离线接管中：当前由本机接管 $takeoverDesc；关闭离线开关即自动恢复下方多模态云端配置（绝不清空密钥）。",
                                    "Local Takeover Active: $takeoverDesc currently runs on device. Turning off offline mode restores the multimodal cloud setup below (keys are never erased).",
                                    "本機離線接管中：目前由本機接管 $takeoverDesc；關閉離線開關即自動恢復下方多模態雲端設定（絕不清空金鑰）。"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                lineHeight = 16.sp,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    val mmSpec = UnifiedProviderCatalog.specFor(activeMmPid)
                    val mmProviderName = localizedProviderSpec(mmSpec, appLang).name
                    val rawMmModel = settings.multimodalConfig.model.ifBlank { mmSpec.defaultMultimodalModel }
                    val shortMmModel = splitModelNamespaceAndName(rawMmModel).second.ifBlank { rawMmModel }
                    val mmReady = UnifiedProviderCatalog.isCredentialReady(activeMmPid, vault[activeMmPid]) ||
                        settings.multimodalConfig.apiKey.isNotBlank() ||
                        AiPipelineEngine.isLocalEndpoint(settings.multimodalConfig.baseUrl)

                    PipelineStageNodeCard(
                        badgeText = "1",
                        stageTitle = tr("多模态音频直出", "Multimodal Direct Audio", "多模態音訊直出"),
                        stageCaption = tr("单次请求完成听音与润色", "Single-pass audio to polished text", "單次請求完成聽音與潤飾"),
                        activeSummary = "$mmProviderName · $shortMmModel",
                        statusDotColor = if (mmReady) TypeFreeEmerald else TypeFreeAmber,
                        isHighlighted = false,
                        onClick = { onOpenSlotPicker(PipelinePickerSlot.MULTIMODAL) }
                    )
                }
            }
        }

        // Compact Bottom Pure Offline Lock Strip (preserves full pure-offline lock & local model glance)
        Surface(
            onClick = if (isPureOfflineLocked) onUnlockPureOffline else onActivatePureOffline,
            modifier = Modifier.fillMaxWidth(),
            shape = ContinuousRoundedCornerShape(12.dp),
            color = if (isPureOfflineLocked) {
                TypeFreeEmerald.copy(alpha = 0.13f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            },
            border = BorderStroke(
                width = 1.dp,
                color = if (isPureOfflineLocked) {
                    TypeFreeEmerald.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
                }
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = if (isPureOfflineLocked) {
                            TypeFreeEmerald
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(16.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = tr("纯离线零出网锁", "Offline-Only Lock", "純離線零連網鎖"),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isPureOfflineLocked) {
                                TypeFreeEmerald
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = tr(
                                "听音: $activeAsrName · 净写: $activeSlmName",
                                "ASR: $activeAsrName · Polish: $activeSlmName",
                                "聽音: $activeAsrName · 淨寫: $activeSlmName"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isPureOfflineLocked) {
                        TypeFreeEmerald.copy(alpha = 0.18f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                ) {
                    Text(
                        text = if (isPureOfflineLocked) {
                            tr("✓ 已锁定 · 解锁", "✓ Locked · Unlock", "✓ 已鎖定 · 解鎖")
                        } else {
                            tr("开启锁定", "Enable", "開啟鎖定")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isPureOfflineLocked) {
                            TypeFreeEmerald
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PipelineStageNodeCard(
    badgeText: String,
    stageTitle: String,
    activeSummary: String,
    statusDotColor: Color,
    isHighlighted: Boolean,
    onClick: () -> Unit,
    stageCaption: String? = null,
    isMutedBadge: Boolean = false,
    trailingSwitchChecked: Boolean? = null,
    onTrailingSwitchChange: ((Boolean) -> Unit)? = null
) {
    val nodeShape = remember { ContinuousRoundedCornerShape(14.dp) }
    val badgeBg = when {
        isMutedBadge -> MaterialTheme.colorScheme.surfaceVariant
        isHighlighted -> TypeFreeEmerald.copy(alpha = 0.18f)
        else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
    }
    val badgeContent = when {
        isMutedBadge -> MaterialTheme.colorScheme.onSurfaceVariant
        isHighlighted -> TypeFreeEmerald
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = nodeShape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        border = BorderStroke(
            width = 1.dp,
            color = if (isHighlighted) {
                TypeFreeEmerald.copy(alpha = 0.42f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(badgeBg),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = badgeContent
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = stageTitle,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!stageCaption.isNullOrBlank()) {
                        Text(
                            text = stageCaption,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (trailingSwitchChecked != null && onTrailingSwitchChange != null) {
                    TypeFreeSwitch(
                        checked = trailingSwitchChecked,
                        onCheckedChange = onTrailingSwitchChange
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            text = tr("更换", "Change", "更換"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Active source & model summary row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 34.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.5.dp)
                            .clip(CircleShape)
                            .background(statusDotColor)
                    )
                    Text(
                        text = activeSummary,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (trailingSwitchChecked != null && onTrailingSwitchChange != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            text = tr("更换", "Change", "更換"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CloudQuickStartCard(
    settings: AppSettings,
    vault: Map<String, ProviderCredential>,
    cloudProviders: List<UnifiedProviderSpec>,
    selectedProviderId: String,
    activePrimaryProviderId: String,
    activeLlmProviderId: String,
    isLlmEnabled: Boolean,
    hasConfiguredStt: Boolean,
    onSelectProvider: (String) -> Unit,
    onUpdateCredential: (ProviderCredential) -> Unit,
    onApplyQuickSetup: (String, Boolean) -> Unit,
    onPasteClipboard: () -> String
) {
    val appLang = LocalAppLanguage.current
    val localizedCloudSpecs = remember(cloudProviders, appLang) {
        cloudProviders.map { localizedProviderSpec(it, appLang) }
    }
    val selectedSpec = remember(selectedProviderId, localizedCloudSpecs) {
        localizedCloudSpecs.firstOrNull { it.id == selectedProviderId }
            ?: localizedCloudSpecs.first()
    }
    val selectedCred = vault[selectedSpec.id] ?: ProviderCredential(providerId = selectedSpec.id)
    val isSelectedReady = UnifiedProviderCatalog.isCredentialReady(selectedSpec.id, selectedCred)
    val cloudReadyCount = remember(cloudProviders, vault) {
        cloudProviders.count { spec ->
            UnifiedProviderCatalog.isCredentialReady(spec.id, vault[spec.id])
        }
    }

    MochiGroupedCard {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tr(
                        "云端服务商密钥（单 Key 即用）",
                        "Cloud API Keys (1-Key Setup)",
                        "雲端服務商金鑰（單 Key 即用）"
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (cloudReadyCount > 0) {
                        TypeFreeEmerald.copy(alpha = 0.12f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    Text(
                        text = tr(
                            "已就绪 $cloudReadyCount",
                            "Ready $cloudReadyCount",
                            "已就緒 $cloudReadyCount"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (cloudReadyCount > 0) {
                            TypeFreeEmerald
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                text = tr(
                    "同一服务商仅填一次 Key，直连无中转",
                    "One key per provider, direct connection with no relay",
                    "同一服務商僅填一次 Key，直連無中轉"
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Symmetric 2-column Cloud Provider Grid (2 x 3 = 6 full tiles, zero ragged wrapping)
        AlignedSelectionGrid(
            items = localizedCloudSpecs,
            columns = 2,
            horizontalSpacing = 8.dp,
            verticalSpacing = 8.dp
        ) { spec, itemModifier ->
            val isSelected = spec.id == selectedSpec.id
            val ready = UnifiedProviderCatalog.isCredentialReady(spec.id, vault[spec.id])
            AlignedOptionTile(
                label = spec.name,
                selected = isSelected,
                onClick = { onSelectProvider(spec.id) },
                modifier = itemModifier,
                statusDotColor = if (ready) TypeFreeEmerald else null,
                accentColor = TypeFreeEmerald,
                minHeight = 40.dp
            )
        }

        // Selected Cloud Provider Inset Form
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = ContinuousRoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.30f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = selectedSpec.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isSelectedReady) {
                            TypeFreeEmerald.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        }
                    ) {
                        Text(
                            text = if (isSelectedReady) {
                                tr("✓ 密钥已就绪", "✓ Key Ready", "✓ 金鑰已就緒")
                            } else {
                                selectedSpec.badge
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelectedReady) {
                                TypeFreeEmerald
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }

                Text(
                    text = selectedSpec.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 17.sp
                )

                val (primaryKeyTitle, primaryKeyHintTag) = when (selectedSpec.id) {
                    UnifiedProviderCatalog.ID_GOOGLE ->
                        "Google AI Studio Key" to "AIza..."
                    UnifiedProviderCatalog.ID_ALIYUN ->
                        tr("阿里云百炼 API Key", "Bailian API Key", "阿里雲百煉 API Key") to "sk-..."
                    UnifiedProviderCatalog.ID_VOLCENGINE ->
                        tr("火山方舟 API Key", "Volcengine Ark Key", "火山方舟 API Key") to
                            tr("豆包 LLM / 单 Key", "Doubao LLM / 1-Key", "豆包 LLM / 單 Key")
                    UnifiedProviderCatalog.ID_SILICONFLOW ->
                        tr("硅基流动 API Key", "SiliconFlow Key", "矽基流動 API Key") to "sk-..."
                    UnifiedProviderCatalog.ID_DEEPSEEK ->
                        "DeepSeek API Key" to "sk-..."
                    else ->
                        "API Key" to tr("sk-... / 本地可留空", "sk-... / Local Optional", "sk-... / 本地可留空")
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = ContinuousRoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (selectedSpec.id == UnifiedProviderCatalog.ID_CUSTOM) {
                            InsetApiTextRow(
                                title = "Base URL",
                                hintTag = tr("聚合网关 / 本地服务", "OpenAI / Local", "聚合閘道 / 本地服務"),
                                externalValue = selectedCred.customBaseUrl,
                                onValueCommit = { url ->
                                    onUpdateCredential(selectedCred.copy(customBaseUrl = url.trim()))
                                },
                                placeholder = tr(
                                    "https://api.openai.com/v1 或 http://192.168.1.10:11434/v1",
                                    "https://api.openai.com/v1 or http://192.168.1.10:11434/v1",
                                    "https://api.openai.com/v1 或 http://192.168.1.10:11434/v1"
                                ),
                                monospace = true
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
                            )
                        }

                        InsetApiSecretRow(
                            title = primaryKeyTitle,
                            hintTag = primaryKeyHintTag,
                            externalKey = selectedCred.apiKey,
                            onKeyCommit = { newKey ->
                                onUpdateCredential(selectedCred.copy(apiKey = newKey.trim()))
                            },
                            isLocalUrl = selectedSpec.id == UnifiedProviderCatalog.ID_CUSTOM &&
                                AiPipelineEngine.isLocalEndpoint(selectedCred.customBaseUrl),
                            onPasteClipboard = onPasteClipboard
                        )
                        if (selectedSpec.hasSeparateSpeechToken) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
                            )
                            InsetApiSecretRow(
                                title = tr("流式 Access Token", "Speech Access Token", "串流 Access Token"),
                                hintTag = tr("同 Key 可留空", "Optional if 1-Key", "同 Key 可留空"),
                                externalKey = selectedCred.sttApiKey,
                                onKeyCommit = { tok ->
                                    onUpdateCredential(selectedCred.copy(sttApiKey = tok.trim()))
                                },
                                isLocalUrl = false,
                                onPasteClipboard = onPasteClipboard
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
                            )
                            InsetApiTextRow(
                                title = tr("火山语音 AppID", "Volcengine AppID", "火山語音 AppID"),
                                hintTag = tr("新版单 Key 可留空", "Optional for 1-Key", "新版單 Key 可留空"),
                                externalValue = selectedCred.appId,
                                onValueCommit = { app ->
                                    onUpdateCredential(selectedCred.copy(appId = app.trim()))
                                },
                                placeholder = tr("选填，如 1234567890", "Optional, e.g. 1234567890", "選填，如 1234567890"),
                                monospace = true
                            )
                        }
                    }
                }

                val isCloudCurrentlyActive = settings.offlineConfig.mode == OfflineMode.OFF ||
                    (!settings.offlineConfig.asrSlotOn && !settings.offlineConfig.slmSlotOn)
                val isAlreadyPrimary = isCloudCurrentlyActive &&
                    selectedSpec.id == activePrimaryProviderId &&
                    (selectedSpec.id != UnifiedProviderCatalog.ID_GOOGLE || !isLlmEnabled) &&
                    (selectedSpec.id != UnifiedProviderCatalog.ID_DEEPSEEK ||
                        (activeLlmProviderId == UnifiedProviderCatalog.ID_DEEPSEEK && isLlmEnabled))
                val isDeepSeekFullLoop = isCloudCurrentlyActive &&
                    selectedSpec.id == UnifiedProviderCatalog.ID_DEEPSEEK &&
                    activePrimaryProviderId == UnifiedProviderCatalog.ID_DEEPSEEK &&
                    activeLlmProviderId == UnifiedProviderCatalog.ID_DEEPSEEK &&
                    isLlmEnabled
                val isDeepSeekLlmWithThirdPartyStt = selectedSpec.id == UnifiedProviderCatalog.ID_DEEPSEEK &&
                    (activePrimaryProviderId != UnifiedProviderCatalog.ID_DEEPSEEK || settings.offlineConfig.asrSlotOn) &&
                    activeLlmProviderId == UnifiedProviderCatalog.ID_DEEPSEEK &&
                    isLlmEnabled &&
                    !settings.offlineConfig.slmSlotOn
                val hasThirdPartySttReady = (hasConfiguredStt && activePrimaryProviderId != UnifiedProviderCatalog.ID_DEEPSEEK) ||
                    settings.offlineConfig.asrSlotOn ||
                    UnifiedProviderCatalog.resolveFallbackSttProviderFromVault(
                        vault = vault,
                        excludeProviderId = UnifiedProviderCatalog.ID_DEEPSEEK
                    ) != null
                val useSecondaryButton = isAlreadyPrimary || isDeepSeekFullLoop

                Button(
                    onClick = { onApplyQuickSetup(selectedSpec.id, false) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(11.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (useSecondaryButton) {
                            TypeFreeEmerald.copy(alpha = 0.13f)
                        } else {
                            TypeFreeEmerald
                        },
                        contentColor = if (useSecondaryButton) {
                            TypeFreeEmerald
                        } else {
                            Color.White
                        }
                    )
                ) {
                    val btnText = when {
                        isDeepSeekFullLoop -> tr(
                            "✓ 已启用 DeepSeek 单 Key 方案",
                            "✓ DeepSeek 1-Key Active",
                            "✓ 已啟用 DeepSeek 單 Key 方案"
                        )
                        selectedSpec.id == UnifiedProviderCatalog.ID_DEEPSEEK -> tr(
                            "一键设为当前主力（语音 + 润色）",
                            "Set DeepSeek as Primary (ASR + Polish)",
                            "一鍵設為目前主力（語音 + 潤飾）"
                        )
                        isAlreadyPrimary -> tr(
                            "✓ 当前已是主力（点击重置推荐模型）",
                            "✓ Active Primary (Tap to Reset Defaults)",
                            "✓ 目前已是主力（點擊重置推薦模型）"
                        )
                        else -> tr(
                            "一键设为当前主力",
                            "Set as Primary Provider",
                            "一鍵設為目前主力"
                        )
                    }
                    Text(
                        text = btnText,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (selectedSpec.id == UnifiedProviderCatalog.ID_DEEPSEEK && hasThirdPartySttReady) {
                    OutlinedButton(
                        onClick = { onApplyQuickSetup(UnifiedProviderCatalog.ID_DEEPSEEK, true) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(11.dp)
                    ) {
                        Text(
                            text = if (isDeepSeekLlmWithThirdPartyStt) {
                                tr(
                                    "✓ 当前混搭：保留听音 + DeepSeek 文本大脑",
                                    "✓ Mixed: Current ASR + DeepSeek Text Brain",
                                    "✓ 目前混搭：保留聽音 + DeepSeek 文字大腦"
                                )
                            } else {
                                tr(
                                    "仅将 DeepSeek 设为文本大脑（保留当前听音）",
                                    "Use DeepSeek for Text Brain Only (Keep Current ASR)",
                                    "僅將 DeepSeek 設為文字大腦（保留目前聽音）"
                                )
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

// =============================================================================
// Layer 2: Material 3 ModalBottomSheet Model Slot Picker
// =============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelSlotPickerSheet(
    slot: PipelinePickerSlot,
    settings: AppSettings,
    registrySnapshot: LocalModelRegistrySnapshot,
    vault: Map<String, ProviderCredential>,
    cloudProviders: List<UnifiedProviderSpec>,
    fetchingSlot: ModelCapabilitySlot?,
    modelFetchErrors: Map<ModelCapabilitySlot, String>,
    onDismiss: () -> Unit,
    onSelectLocalAsr: () -> Unit,
    onSelectLocalAsrModel: (String) -> Unit,
    onSelectLocalSlm: () -> Unit,
    onSelectLocalSlmModel: (String) -> Unit,
    onQuickDownloadLocalModel: (String) -> Unit,
    onOpenOfflineModels: () -> Unit,
    onSelectSttProvider: (String) -> Unit,
    onSelectLlmProvider: (String) -> Unit,
    onSelectMultimodalProvider: (String) -> Unit,
    onUpdateStt: (SttConfig) -> Unit,
    onUpdateLlm: (LlmConfig) -> Unit,
    onUpdateMultimodal: (MultimodalConfig) -> Unit,
    onFetchModels: (ModelCapabilitySlot) -> Unit
) {
    val appLang = LocalAppLanguage.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val installedAsrModels = remember(registrySnapshot) {
        OfflineModelCatalog.asrModels.filter { registrySnapshot.isInstalled(it.id) }
    }
    val installedSlmModels = remember(registrySnapshot) {
        OfflineModelCatalog.slmModels.filter { registrySnapshot.isInstalled(it.id) }
    }

    val activeSttPid = remember(settings.sttConfig) {
        UnifiedProviderCatalog.inferSttProviderId(settings.sttConfig)
    }
    val activeLlmPid = remember(settings.llmConfig) {
        UnifiedProviderCatalog.inferLlmProviderId(settings.llmConfig)
    }
    val activeMmPid = remember(settings.multimodalConfig) {
        UnifiedProviderCatalog.inferMultimodalProviderId(settings.multimodalConfig)
    }

    val isLocalAsrSelected = settings.offlineConfig.mode != OfflineMode.OFF && settings.offlineConfig.asrSlotOn
    val isLocalSlmSelected = settings.llmConfig.enabled &&
        settings.offlineConfig.mode != OfflineMode.OFF &&
        settings.offlineConfig.slmSlotOn &&
        (registrySnapshot.slmEngineAvailable || installedSlmModels.isNotEmpty())

    val isLocalSelected = when (slot) {
        PipelinePickerSlot.ASR -> isLocalAsrSelected
        PipelinePickerSlot.LLM -> isLocalSlmSelected
        PipelinePickerSlot.MULTIMODAL -> false
    }
    val selectedProviderId = when (slot) {
        PipelinePickerSlot.ASR -> if (isLocalAsrSelected) ID_LOCAL_OFFLINE_PROVIDER else activeSttPid
        PipelinePickerSlot.LLM -> if (isLocalSlmSelected) ID_LOCAL_OFFLINE_PROVIDER else activeLlmPid
        PipelinePickerSlot.MULTIMODAL -> activeMmPid
    }

    val localLabel = tr("本机离线", "On-Device", "本機離線")
    val providerOptions = remember(
        slot,
        cloudProviders,
        vault,
        appLang,
        installedAsrModels,
        installedSlmModels,
        registrySnapshot.slmEngineAvailable
    ) {
        buildList {
            when (slot) {
                PipelinePickerSlot.ASR -> {
                    add(
                        PickerProviderOption(
                            id = ID_LOCAL_OFFLINE_PROVIDER,
                            label = localLabel,
                            ready = installedAsrModels.isNotEmpty()
                        )
                    )
                    cloudProviders.filter { it.supportsStt }.forEach { spec ->
                        add(
                            PickerProviderOption(
                                id = spec.id,
                                label = localizedProviderSpec(spec, appLang).name,
                                ready = UnifiedProviderCatalog.isCredentialReady(spec.id, vault[spec.id])
                            )
                        )
                    }
                }
                PipelinePickerSlot.LLM -> {
                    if (registrySnapshot.slmEngineAvailable || installedSlmModels.isNotEmpty()) {
                        add(
                            PickerProviderOption(
                                id = ID_LOCAL_OFFLINE_PROVIDER,
                                label = localLabel,
                                ready = installedSlmModels.isNotEmpty()
                            )
                        )
                    }
                    cloudProviders.filter { it.supportsLlm }.forEach { spec ->
                        add(
                            PickerProviderOption(
                                id = spec.id,
                                label = localizedProviderSpec(spec, appLang).name,
                                ready = UnifiedProviderCatalog.isCredentialReady(spec.id, vault[spec.id])
                            )
                        )
                    }
                }
                PipelinePickerSlot.MULTIMODAL -> {
                    cloudProviders.filter { it.supportsMultimodal }.forEach { spec ->
                        add(
                            PickerProviderOption(
                                id = spec.id,
                                label = localizedProviderSpec(spec, appLang).name,
                                ready = UnifiedProviderCatalog.isCredentialReady(spec.id, vault[spec.id])
                            )
                        )
                    }
                }
            }
        }
    }

    val sheetTitle = when (slot) {
        PipelinePickerSlot.ASR -> tr("听音转写模型 (ASR)", "Speech Recognition Model (ASR)", "聽音轉寫模型 (ASR)")
        PipelinePickerSlot.LLM -> tr("二阶段润色 & 写作模型", "Stage-2 Polish & Writing Model", "二階段潤飾 & 寫作模型")
        PipelinePickerSlot.MULTIMODAL -> tr("多模态音频直出模型", "Multimodal Direct Audio Model", "多模態音訊直出模型")
    }
    val sheetSubtitle = when (slot) {
        PipelinePickerSlot.ASR -> tr(
            "选择本机离线听音或云端流式识别服务商",
            "Choose an on-device or cloud speech recognition provider",
            "選擇本機離線聽音或雲端串流識別服務商"
        )
        PipelinePickerSlot.LLM -> tr(
            "用于二阶段语义润色、帮我写、改写与快译",
            "Powers Stage-2 polish, Help Write, Edit & Translate",
            "用於二階段語義潤飾、幫我寫、改寫與快譯"
        )
        PipelinePickerSlot.MULTIMODAL -> tr(
            "录音结束后单次请求完成听音理解、语气适配与翻译",
            "Single-pass audio understanding, styling, and translation",
            "錄音結束後單次請求完成聽音理解、語氣適配與翻譯"
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Fixed Sheet Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = sheetTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = sheetSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = tr("关闭", "Close", "關閉"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.20f))

            // Scrollable Sheet Body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Provider Selector Grid (strict 2-column aligned tiles)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = tr("选择来源与服务商", "Source & Provider", "選擇來源與服務商"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    AlignedSelectionGrid(
                        items = providerOptions,
                        columns = 2,
                        horizontalSpacing = 8.dp,
                        verticalSpacing = 8.dp
                    ) { option, itemModifier ->
                        AlignedOptionTile(
                            label = option.label,
                            selected = option.id == selectedProviderId,
                            onClick = {
                                if (option.id == ID_LOCAL_OFFLINE_PROVIDER) {
                                    when (slot) {
                                        PipelinePickerSlot.ASR -> onSelectLocalAsr()
                                        PipelinePickerSlot.LLM -> onSelectLocalSlm()
                                        PipelinePickerSlot.MULTIMODAL -> Unit
                                    }
                                } else {
                                    when (slot) {
                                        PipelinePickerSlot.ASR -> onSelectSttProvider(option.id)
                                        PipelinePickerSlot.LLM -> onSelectLlmProvider(option.id)
                                        PipelinePickerSlot.MULTIMODAL -> onSelectMultimodalProvider(option.id)
                                    }
                                }
                            },
                            modifier = itemModifier,
                            statusDotColor = if (option.ready) TypeFreeEmerald else null,
                            accentColor = TypeFreeEmerald,
                            minHeight = 40.dp
                        )
                    }
                }

                // Model Selector Area
                if (isLocalSelected) {
                    val installedModels: List<com.typefree.core.offline.LocalModelDescriptor>
                    val activeLocalId: String?
                    val sectionLabel: String
                    val emptyTitle: String
                    val emptySubtitle: String
                    val quickDownloadModelId: String?
                    val quickDownloadLabel: String
                    val onPickLocalModel: (String) -> Unit

                    when (slot) {
                        PipelinePickerSlot.ASR -> {
                            installedModels = installedAsrModels
                            activeLocalId = settings.offlineConfig.selectedAsrModelId
                            sectionLabel = tr("已下载的本机听音模型", "Installed Local ASR Models", "已下載的本機聽音模型")
                            emptyTitle = tr("尚未下载本机听音模型", "No Local ASR Model Installed", "尚未下載本機聽音模型")
                            emptySubtitle = tr(
                                "推荐 SenseVoiceSmall（226MB，0.24s 极速中英混说）",
                                "SenseVoiceSmall recommended (~163 MB, 0.24s fast multilingual ASR)",
                                "推薦 SenseVoiceSmall（226MB，0.24s 極速中英混說）"
                            )
                            quickDownloadModelId = OfflineModelCatalog.ID_ASR_SENSEVOICE_SMALL
                            quickDownloadLabel = tr("一键下载", "Download", "一鍵下載")
                            onPickLocalModel = onSelectLocalAsrModel
                        }
                        PipelinePickerSlot.LLM -> {
                            installedModels = installedSlmModels
                            activeLocalId = com.typefree.core.offline.OfflineRoutePlanner.resolveEffectiveModelId(
                                config = settings.offlineConfig.toCoreData(),
                                registry = registrySnapshot,
                                slot = LocalModelSlot.SLM
                            ) ?: settings.offlineConfig.selectedSlmModelId
                            sectionLabel = tr("已就绪的端侧净写模型", "Installed Local Text Models", "已就緒的端側淨寫模型")
                            emptyTitle = tr("尚未下载本机净写模型", "No Local Text Model Installed", "尚未下載本機淨寫模型")
                            emptySubtitle = tr(
                                "推荐轻巧净写版（0.8B，官方底座 + 12MB 精调权重）",
                                "0.8B Compact Clean-Write recommended (base GGUF + 12 MB fine-tuned weights)",
                                "推薦輕巧淨寫版（0.8B，官方底座 + 12MB 精調權重）"
                            )
                            val canQuickDownload08b = false
                            quickDownloadModelId = if (canQuickDownload08b) OfflineModelCatalog.ID_SLM_CORE_0_8B else null
                            quickDownloadLabel = tr("一键下载 0.8B", "Get 0.8B", "一鍵下載 0.8B")
                            onPickLocalModel = onSelectLocalSlmModel
                        }
                        PipelinePickerSlot.MULTIMODAL -> {
                            installedModels = emptyList()
                            activeLocalId = null
                            sectionLabel = ""
                            emptyTitle = ""
                            emptySubtitle = ""
                            quickDownloadModelId = null
                            quickDownloadLabel = ""
                            onPickLocalModel = {}
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = sectionLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (installedModels.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                installedModels.forEach { model ->
                                    val selected = model.id == activeLocalId ||
                                        (activeLocalId.isNullOrBlank() && model == installedModels.first())
                                    LocalOfflineModelRadioCard(
                                        model = model,
                                        selected = selected,
                                        onClick = { onPickLocalModel(model.id) }
                                    )
                                }
                            }
                        } else {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = ContinuousRoundedCornerShape(14.dp),
                                color = TypeFreeAmber.copy(alpha = 0.10f),
                                border = BorderStroke(1.dp, TypeFreeAmber.copy(alpha = 0.45f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = emptyTitle,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = emptySubtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            lineHeight = 16.sp
                                        )
                                    }
                                    if (!quickDownloadModelId.isNullOrBlank()) {
                                        Button(
                                            onClick = { onQuickDownloadLocalModel(quickDownloadModelId) },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = quickDownloadLabel,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = onOpenOfflineModels,
                            modifier = Modifier.fillMaxWidth(),
                            shape = ContinuousRoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = tr("前往本机模型管理", "Go to Local Model Manager", "前往本機模型管理"),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                } else {
                    // Cloud Provider Selected
                    val selectedCloudSpec = UnifiedProviderCatalog.specFor(selectedProviderId)
                    val selectedCloudName = localizedProviderSpec(selectedCloudSpec, appLang).name
                    val selectedCloudCred = vault[selectedProviderId]
                    val isSelectedCloudLocalCustom = selectedProviderId == UnifiedProviderCatalog.ID_CUSTOM &&
                        (AiPipelineEngine.isLocalEndpoint(selectedCloudCred?.customBaseUrl.orEmpty()) ||
                            when (slot) {
                                PipelinePickerSlot.ASR -> AiPipelineEngine.isLocalEndpoint(settings.sttConfig.baseUrl)
                                PipelinePickerSlot.LLM -> AiPipelineEngine.isLocalEndpoint(settings.llmConfig.baseUrl)
                                PipelinePickerSlot.MULTIMODAL -> AiPipelineEngine.isLocalEndpoint(settings.multimodalConfig.baseUrl)
                            })
                    val isSelectedCloudReady = UnifiedProviderCatalog.isCredentialReady(selectedProviderId, selectedCloudCred) ||
                        isSelectedCloudLocalCustom ||
                        when (slot) {
                            PipelinePickerSlot.ASR -> UnifiedProviderCatalog.hasConfiguredSttCredential(settings.sttConfig)
                            PipelinePickerSlot.LLM -> settings.llmConfig.apiKey.isNotBlank()
                            PipelinePickerSlot.MULTIMODAL -> settings.multimodalConfig.apiKey.isNotBlank()
                        }

                    // Special ASR protocol info cards (Gemini Live SMART / DeepSeek ASR)
                    if (slot == PipelinePickerSlot.ASR && settings.sttConfig.protocol == SttProtocol.GEMINI_LIVE_WS) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = ContinuousRoundedCornerShape(12.dp),
                            color = TypeFreeEmerald.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, TypeFreeEmerald.copy(alpha = 0.42f))
                        ) {
                            Text(
                                text = tr(
                                    "Gemini 3.5 Live SMART 已激活：边说边实时出字，松手 ~0.5s 秒出净稿，原生自带去口癖与改口自纠！日常口述无需开启二阶段润色；使用「帮我写 / 改写 / 快译 / 问AI」时会自动共享同一把 Gemini Key 调用 Flash-Lite。",
                                    "Gemini 3.5 Live SMART Active: Real-time streaming as you speak and ~0.5s clean text on release — natively strips fillers and merges self-corrections! Stage-2 polish stays off for speed, while Help Write, Edit, Translate & Ask AI share the same Gemini key via Flash-Lite.",
                                    "Gemini 3.5 Live SMART 已啟用：邊說邊即時出字，放開 ~0.5s 秒出淨稿，原生自帶去口頭禪與改口自糾！日常口述無需開啟二階段潤飾；使用「幫我寫 / 改寫 / 快譯 / 問AI」時會自動共享同一把 Gemini Key 呼叫 Flash-Lite。"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                lineHeight = 16.sp,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    } else if (slot == PipelinePickerSlot.ASR &&
                        (activeSttPid == UnifiedProviderCatalog.ID_DEEPSEEK ||
                            EndpointResolver.isDeepSeekAsrEndpoint(settings.sttConfig.baseUrl))
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = ContinuousRoundedCornerShape(12.dp),
                            color = TypeFreeEmerald.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, TypeFreeEmerald.copy(alpha = 0.42f))
                        ) {
                            Text(
                                text = tr(
                                    "DeepSeek 官方语音识别已激活：与 DeepSeek 文本润色共用单 Key，自动检测中/粤/英/日/韩等语种。",
                                    "Official DeepSeek ASR Active: Shares a single API key with DeepSeek text polish and auto-detects ZH/YUE/EN/JA/KO.",
                                    "DeepSeek 官方語音識別已啟用：與 DeepSeek 文字潤飾共用單 Key，自動偵測中/粵/英/日/韓等語種。"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                lineHeight = 16.sp,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    // Compact Amber Missing-Key Reminder
                    if (!isSelectedCloudReady && !isSelectedCloudLocalCustom) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = ContinuousRoundedCornerShape(12.dp),
                            color = TypeFreeAmber.copy(alpha = 0.11f),
                            border = BorderStroke(1.dp, TypeFreeAmber.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = tr(
                                    "尚未填写 $selectedCloudName 的 API Key，请返回「云端服务商密钥」卡片填写后生效。",
                                    "$selectedCloudName API key is not configured yet — enter it in the Cloud API Keys card above to activate.",
                                    "尚未填寫 $selectedCloudName 的 API Key，請返回「雲端服務商金鑰」卡片填寫後生效。"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                lineHeight = 16.sp,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    val suggestedModels: List<String>
                    val currentModelId: String
                    val capabilitySlot: ModelCapabilitySlot
                    val fieldLabel: String
                    val fieldPlaceholder: String
                    val onCommitModelId: (String) -> Unit

                    when (slot) {
                        PipelinePickerSlot.ASR -> {
                            suggestedModels = UnifiedProviderCatalog.sttSuggestedModelsByProvider[activeSttPid]
                                ?: ApiConfigBackupHelper.sttModelSuggestions(
                                    settings.sttConfig.presetId,
                                    settings.sttConfig.protocol
                                )
                            currentModelId = settings.sttConfig.model
                            capabilitySlot = ModelCapabilitySlot.STT
                            fieldLabel = tr("听音模型 ID (Model)", "Speech Model ID", "聽音模型 ID (Model)")
                            fieldPlaceholder = suggestedModels.firstOrNull() ?: "FunAudioLLM/SenseVoiceSmall"
                            onCommitModelId = { m -> onUpdateStt(settings.sttConfig.copy(model = m)) }
                        }
                        PipelinePickerSlot.LLM -> {
                            suggestedModels = UnifiedProviderCatalog.llmSuggestedModelsByProvider[activeLlmPid].orEmpty()
                            currentModelId = settings.llmConfig.model
                            capabilitySlot = ModelCapabilitySlot.LLM
                            fieldLabel = tr("润色 / 写作 / 翻译模型 ID", "Polish / Writing / Translation Model ID", "潤飾 / 寫作 / 翻譯模型 ID")
                            fieldPlaceholder = suggestedModels.firstOrNull() ?: "gemini-3.5-flash-lite"
                            onCommitModelId = { m -> onUpdateLlm(settings.llmConfig.copy(model = m)) }
                        }
                        PipelinePickerSlot.MULTIMODAL -> {
                            suggestedModels = UnifiedProviderCatalog.multimodalSuggestedModelsByProvider[activeMmPid].orEmpty()
                            currentModelId = settings.multimodalConfig.model
                            capabilitySlot = ModelCapabilitySlot.MULTIMODAL
                            fieldLabel = tr("多模态音频模型 ID", "Multimodal Audio Model ID", "多模態音訊模型 ID")
                            fieldPlaceholder = suggestedModels.firstOrNull() ?: "gemini-3.5-flash-lite"
                            onCommitModelId = { m -> onUpdateMultimodal(settings.multimodalConfig.copy(model = m)) }
                        }
                    }

                    // Recommended Models (clean single-column selectable rows)
                    if (suggestedModels.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text(
                                text = tr("推荐模型", "Recommended Models", "推薦模型"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            AlignedSelectionGrid(
                                items = suggestedModels.withIndex().toList(),
                                columns = 1,
                                verticalSpacing = 7.dp
                            ) { indexedModel, itemModifier ->
                                val modelId = indexedModel.value
                                val isCurrent = currentModelId.trim() == modelId
                                RecommendedCloudModelRow(
                                    modelId = modelId,
                                    selected = isCurrent,
                                    isPrimaryPick = indexedModel.index == 0,
                                    onClick = { onCommitModelId(modelId) },
                                    modifier = itemModifier
                                )
                            }
                        }
                    }

                    // Editable Model ID + Online Model Discovery Button
                    ProviderModelFieldSection(
                        externalModel = currentModelId,
                        onModelCommit = onCommitModelId,
                        label = fieldLabel,
                        placeholder = fieldPlaceholder,
                        isFetching = fetchingSlot == capabilitySlot,
                        fetchError = modelFetchErrors[capabilitySlot],
                        onFetchModels = { onFetchModels(capabilitySlot) }
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun LocalOfflineModelRadioCard(
    model: com.typefree.core.offline.LocalModelDescriptor,
    selected: Boolean,
    onClick: () -> Unit
) {
    val appLang = LocalAppLanguage.current
    val displayName = offlineModelDisplayName(model, appLang)
    val sizeText = formatLocalModelSize(model.sizeBytes)
    val metaLine = buildList {
        if (sizeText.isNotEmpty()) add(sizeText)
        if (model.supportsTrueStreaming) {
            add(AppStrings.pick(appLang, "实时流式", "Live Streaming", "即時串流"))
        } else if (model.approxRamMb > 0) {
            add(AppStrings.pick(appLang, "约 ${model.approxRamMb}MB 内存", "~${model.approxRamMb} MB RAM", "約 ${model.approxRamMb}MB 記憶體"))
        }
    }.joinToString(" · ")

    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = ContinuousRoundedCornerShape(12.dp),
        color = if (selected) {
            TypeFreeEmerald.copy(alpha = 0.12f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.40f)
        },
        border = BorderStroke(
            width = if (selected) 1.4.dp else 1.dp,
            color = if (selected) {
                TypeFreeEmerald
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                modifier = Modifier.size(18.dp),
                shape = CircleShape,
                color = if (selected) TypeFreeEmerald else Color.Transparent,
                border = BorderStroke(
                    1.4.dp,
                    if (selected) TypeFreeEmerald else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                )
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (metaLine.isNotEmpty()) {
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (selected) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = TypeFreeEmerald.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = tr("使用中", "Active", "使用中"),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = TypeFreeEmerald,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RecommendedCloudModelRow(
    modelId: String,
    selected: Boolean,
    isPrimaryPick: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (namespacePrefix, coreName) = remember(modelId) {
        splitModelNamespaceAndName(modelId)
    }

    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ContinuousRoundedCornerShape(12.dp),
        color = if (selected) {
            TypeFreeEmerald.copy(alpha = 0.12f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f)
        },
        border = BorderStroke(
            width = if (selected) 1.4.dp else 1.dp,
            color = if (selected) {
                TypeFreeEmerald
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                modifier = Modifier.size(18.dp),
                shape = CircleShape,
                color = if (selected) TypeFreeEmerald else Color.Transparent,
                border = BorderStroke(
                    1.4.dp,
                    if (selected) TypeFreeEmerald else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                )
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = coreName,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) TypeFreeEmerald else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (namespacePrefix.isNotEmpty()) {
                    Text(
                        text = namespacePrefix,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (selected) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = TypeFreeEmerald.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = tr("当前", "Active", "目前"),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = TypeFreeEmerald,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            } else if (isPrimaryPick) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Text(
                        text = tr("推荐", "Pick", "推薦"),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

private fun formatLocalModelSize(sizeBytes: Long): String {
    if (sizeBytes <= 0L) return ""
    val mb = sizeBytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.US, "%.0f MB", mb)
    }
}

// =============================================================================
// Layer 3: Collapsible Studio Drawers (Advanced / Diagnostics / JSON Backup)
// =============================================================================

@Composable
private fun CollapsibleStudioDrawer(
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val drawerShape = remember { ContinuousRoundedCornerShape(20.dp) }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = drawerShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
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
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) tr("收起", "Collapse", "收起") else tr("展开", "Expand", "展開"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SmoothDisclosure(expanded = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    content()
                }
            }
        }
    }
}

@Composable
private fun AdvancedParametersDrawerContent(
    settings: AppSettings,
    onUpdateStt: (SttConfig) -> Unit,
    onUpdateLlm: (LlmConfig) -> Unit,
    onUpdateMultimodal: (MultimodalConfig) -> Unit
) {
    val languageOptions = listOf(
        "" to tr("自动识别", "Auto Detect", "自動識別"),
        "zh" to tr("中文 (zh)", "Chinese (zh)", "中文 (zh)"),
        "en" to tr("英文 (en)", "English (en)", "英文 (en)"),
        "ja" to tr("日文 (ja)", "Japanese (ja)", "日文 (ja)")
    )

    if (settings.pipelineMode == PipelineMode.DUAL_STAGE) {
        val sttEndpoint = remember(settings.sttConfig.baseUrl, settings.sttConfig.protocol) {
            when (settings.sttConfig.protocol) {
                SttProtocol.OPENAI_HTTP -> EndpointResolver.resolveSttEndpoint(settings.sttConfig.baseUrl)
                SttProtocol.ALIYUN_DASHSCOPE_WS -> EndpointResolver.resolveDashScopeWsEndpoint(settings.sttConfig.baseUrl)
                SttProtocol.VOLCENGINE_SAUC_WS -> EndpointResolver.resolveVolcengineSaucWsEndpoint(settings.sttConfig.baseUrl)
                SttProtocol.GEMINI_LIVE_WS -> EndpointResolver.resolveGeminiLiveWsEndpoint(
                    settings.sttConfig.baseUrl,
                    if (settings.sttConfig.apiKey.isBlank()) "YOUR_API_KEY" else "***"
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SyncedOutlinedField(
                externalValue = settings.sttConfig.baseUrl,
                onValueCommit = { onUpdateStt(settings.sttConfig.copy(baseUrl = it.trim())) },
                label = tr(
                    "听音引擎地址覆盖（反代 / 自建网关可在此修改）",
                    "Speech Base URL Override (Reverse Proxy / Custom Gateway)",
                    "聽音引擎位址覆蓋（反向代理 / 自建閘道可在此修改）"
                ),
                placeholder = "https://generativelanguage.googleapis.com/v1beta"
            )
            EndpointPreviewCaption(endpoint = sttEndpoint)
        }

        if (settings.sttConfig.protocol == SttProtocol.VOLCENGINE_SAUC_WS) {
            SyncedOutlinedField(
                externalValue = settings.sttConfig.resourceId,
                onValueCommit = { onUpdateStt(settings.sttConfig.copy(resourceId = it.trim())) },
                label = tr(
                    "火山豆包语音 Resource ID",
                    "Volcengine Doubao Speech Resource ID",
                    "火山豆包語音 Resource ID"
                ),
                placeholder = VolcengineSaucAsrClient.DEFAULT_RESOURCE_ID
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = tr("听音语言偏好", "Speech Language Hint", "聽音語言偏好"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AlignedSelectionGrid(
                items = languageOptions,
                columns = 2,
                horizontalSpacing = 8.dp,
                verticalSpacing = 8.dp
            ) { (code, label), itemModifier ->
                AlignedOptionTile(
                    label = label,
                    selected = settings.sttConfig.language == code,
                    onClick = { onUpdateStt(settings.sttConfig.copy(language = code)) },
                    modifier = itemModifier,
                    accentColor = TypeFreeEmerald,
                    minHeight = 38.dp
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SyncedOutlinedField(
                externalValue = settings.llmConfig.baseUrl,
                onValueCommit = { onUpdateLlm(settings.llmConfig.copy(baseUrl = it.trim())) },
                label = tr(
                    "LLM 润色/写作端点覆盖",
                    "LLM Polish / Writing Base URL Override",
                    "LLM 潤飾/寫作端點覆蓋"
                ),
                placeholder = "https://generativelanguage.googleapis.com/v1beta"
            )
            EndpointPreviewCaption(
                endpoint = if (EndpointResolver.isGeminiNativeHttpUrl(settings.llmConfig.baseUrl) ||
                    settings.llmConfig.presetId == "gemini_llm"
                ) {
                    EndpointResolver.resolveGeminiEndpoint(
                        settings.llmConfig.baseUrl,
                        settings.llmConfig.model,
                        "***"
                    )
                } else {
                    EndpointResolver.resolveChatEndpoint(settings.llmConfig.baseUrl)
                }
            )
        }

        ThinkingModeSelectorSection(
            thinkingMode = settings.llmConfig.thinkingMode,
            onSelectMode = { mode -> onUpdateLlm(settings.llmConfig.copy(thinkingMode = mode)) }
        )

        TemperatureSliderSection(
            temperature = settings.llmConfig.temperature,
            model = settings.llmConfig.model,
            onTemperatureChange = { temp -> onUpdateLlm(settings.llmConfig.copy(temperature = temp)) }
        )
    } else {
        val mmPreview = remember(
            settings.multimodalConfig.baseUrl,
            settings.multimodalConfig.model,
            settings.multimodalConfig.protocol,
            settings.multimodalConfig.apiKey
        ) {
            ApiConfigBackupHelper.previewMultimodalEndpoint(settings.multimodalConfig)
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = tr("多模态音频协议格式", "Multimodal Audio Protocol", "多模態音訊協定格式"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val protocolOptions = listOf(
                Triple(
                    MultimodalProtocol.GEMINI_NATIVE,
                    tr("Gemini 原生", "Gemini Native", "Gemini 原生"),
                    "generateContent"
                ),
                Triple(
                    MultimodalProtocol.OPENAI_AUDIO_CHAT,
                    tr("OpenAI 音频兼容", "OpenAI Audio Chat", "OpenAI 音訊相容"),
                    "input_audio"
                )
            )
            AlignedSelectionGrid(
                items = protocolOptions,
                columns = 2,
                horizontalSpacing = 8.dp,
                verticalSpacing = 8.dp
            ) { (protocol, label, sub), itemModifier ->
                AlignedOptionTile(
                    label = label,
                    subtitle = sub,
                    selected = settings.multimodalConfig.protocol == protocol,
                    onClick = {
                        onUpdateMultimodal(settings.multimodalConfig.copy(protocol = protocol))
                    },
                    modifier = itemModifier,
                    accentColor = TypeFreeEmerald,
                    minHeight = 46.dp
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SyncedOutlinedField(
                externalValue = settings.multimodalConfig.baseUrl,
                onValueCommit = {
                    onUpdateMultimodal(settings.multimodalConfig.copy(baseUrl = it.trim()))
                },
                label = tr("多模态网关地址覆盖", "Multimodal Base URL Override", "多模態閘道位址覆蓋"),
                placeholder = "https://generativelanguage.googleapis.com/v1beta"
            )
            EndpointPreviewCaption(endpoint = mmPreview)
        }

        ThinkingModeSelectorSection(
            thinkingMode = settings.multimodalConfig.thinkingMode,
            onSelectMode = { mode ->
                onUpdateMultimodal(settings.multimodalConfig.copy(thinkingMode = mode))
            }
        )

        TemperatureSliderSection(
            temperature = settings.multimodalConfig.temperature,
            model = settings.multimodalConfig.model,
            onTemperatureChange = { temp ->
                onUpdateMultimodal(settings.multimodalConfig.copy(temperature = temp))
            }
        )
    }
}

@Composable
private fun LiveApiTesterContent(
    testInput: String,
    onTestInputChange: (String) -> Unit,
    onResetDefaultInput: () -> Unit,
    activeStyleLabel: String,
    activeDictionaryCount: Int,
    isTesting: Boolean,
    successResult: PipelineExecutionResult?,
    errorMessage: String?,
    copiedResult: Boolean,
    copiedDiagLog: Boolean,
    isGeminiSmartSingleStage: Boolean,
    isDualStageLlmDisabled: Boolean,
    onRunTest: () -> Unit,
    onCopyPolishedResult: (String) -> Unit,
    onCopyDiagnosticLog: (String) -> Unit
) {
    val appLang = LocalAppLanguage.current
    val defaultInput = defaultLiveTestInput(appLang)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = tr(
                "当前风格：$activeStyleLabel · 启用词典：$activeDictionaryCount 条",
                "Active Style: $activeStyleLabel · Dictionary: $activeDictionaryCount terms",
                "目前風格：$activeStyleLabel · 啟用詞典：$activeDictionaryCount 條"
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        if (testInput != defaultInput) {
            TextButton(
                onClick = onResetDefaultInput,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(tr("重置示例", "Reset Sample", "重置範例"), style = MaterialTheme.typography.labelSmall)
            }
        }
    }

    if (isGeminiSmartSingleStage) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = TypeFreeEmerald.copy(alpha = 0.10f),
            border = BorderStroke(1.dp, TypeFreeEmerald.copy(alpha = 0.4f))
        ) {
            Text(
                text = tr(
                    "当前处于 Gemini Live SMART 单阶听写模式；点击下方按钮将验证同把 Gemini Key 驱动的写作/快译引擎连通性与响应延迟。",
                    "Gemini Live SMART single-stage mode is active; tapping below tests connectivity and latency of the writing/translation engine using the same Gemini key.",
                    "目前處於 Gemini Live SMART 單階聽寫模式；點擊下方按鈕將驗證同把 Gemini Key 驅動的寫作/快譯引擎連通性與回應延遲。"
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(10.dp)
            )
        }
    } else if (isDualStageLlmDisabled) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = TypeFreeAmber.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, TypeFreeAmber.copy(alpha = 0.4f))
        ) {
            Text(
                text = tr(
                    "提示：二阶段润色开关当前已关闭，此按钮仍会验证已配置的写作/快译模型连通性。",
                    "Note: Stage-2 Polish is currently off, so this test verifies your configured writing/translation LLM connectivity.",
                    "提示：二階段潤飾開關目前已關閉，此按鈕仍會驗證已設定的寫作/快譯模型連通性。"
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TypeFreeAmber,
                modifier = Modifier.padding(10.dp)
            )
        }
    }

    OutlinedTextField(
        value = testInput,
        onValueChange = onTestInputChange,
        modifier = Modifier.fillMaxWidth(),
        minLines = 2,
        maxLines = 4,
        shape = RoundedCornerShape(12.dp),
        label = {
            Text(
                tr(
                    "模拟带口癖、改口与专有名词的口述原稿",
                    "Sample transcript with fillers, self-corrections & custom terms",
                    "模擬帶口頭禪、改口與專有名詞的口述原稿"
                )
            )
        }
    )

    Button(
        onClick = onRunTest,
        enabled = !isTesting,
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        if (isTesting) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.2.dp,
                color = MaterialTheme.colorScheme.onPrimary
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                tr("正在请求接口实测连通性...", "Testing live endpoint connectivity...", "正在請求介面實測連通性..."),
                fontWeight = FontWeight.Bold
            )
        } else {
            Text(
                tr("一键发送真实连通性测试", "Run Live Connectivity Test", "一鍵發送真實連通性測試"),
                fontWeight = FontWeight.Bold
            )
        }
    }

    SmoothDisclosure(expanded = successResult != null) {
        successResult?.let { res ->
            val sourceLabel = when (res.executionSource) {
                ExecutionSource.LOCAL -> tr("本机离线推理", "On-Device Inference", "本機離線推理")
                ExecutionSource.HYBRID_LOCAL_ASR_CLOUD_LLM -> tr(
                    "混合（本机听音 + 云端润色）",
                    "Hybrid (Local ASR + Cloud Polish)",
                    "混合（本機聽音 + 雲端潤飾）"
                )
                ExecutionSource.LOCAL_RAW_PASSTHROUGH -> tr(
                    "本机直出（未润色）",
                    "Local Raw Output (Unpolished)",
                    "本機直出（未潤飾）"
                )
                ExecutionSource.CLOUD -> tr("云端接口", "Cloud API", "雲端介面")
                ExecutionSource.BLOCKED -> tr("已拦截", "Blocked", "已攔截")
            }
            val fullDiagnosticClipboard = buildString {
                appendLine(
                    AppStrings.pick(
                        appLang,
                        "TypeFree API 连通性诊断日志",
                        "TypeFree API Connectivity Diagnostic Log",
                        "TypeFree API 連通性診斷日誌"
                    )
                )
                appendLine(
                    AppStrings.pick(
                        appLang,
                        "总耗时: ${res.latencyMs} ms",
                        "Total Latency: ${res.latencyMs} ms",
                        "總耗時: ${res.latencyMs} ms"
                    )
                )
                appendLine(
                    AppStrings.pick(
                        appLang,
                        "执行路径: $sourceLabel (${res.executionSource.name})",
                        "Route: $sourceLabel (${res.executionSource.name})",
                        "執行路徑: $sourceLabel (${res.executionSource.name})"
                    )
                )
                appendLine(
                    AppStrings.pick(
                        appLang,
                        "响应模型: ${res.modeSummary}",
                        "Model: ${res.modeSummary}",
                        "回應模型: ${res.modeSummary}"
                    )
                )
                if (res.localMetricsSummary.isNotBlank()) {
                    appendLine(
                        AppStrings.pick(
                            appLang,
                            "本机性能指标: ${res.localMetricsSummary}",
                            "On-Device Metrics: ${res.localMetricsSummary}",
                            "本機效能指標: ${res.localMetricsSummary}"
                        )
                    )
                }
                if (res.diagnosticLog.isNotBlank()) {
                    appendLine(res.diagnosticLog)
                }
                append(
                    AppStrings.pick(
                        appLang,
                        "输出结果: ${res.finalOutput}",
                        "Output: ${res.finalOutput}",
                        "輸出結果: ${res.finalOutput}"
                    )
                )
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = TypeFreeEmerald.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, TypeFreeEmerald.copy(alpha = 0.50f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr(
                                "✓ 接口连通成功 · ${res.latencyMs} ms",
                                "✓ Connected · ${res.latencyMs} ms",
                                "✓ 介面連通成功 · ${res.latencyMs} ms"
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = TypeFreeEmerald
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = {
                                    onCopyDiagnosticLog(ImeDiagnosticLogger.redactSecretsOnly(fullDiagnosticClipboard))
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    text = if (copiedDiagLog) {
                                        tr("✓ 已复制日志", "✓ Log Copied", "✓ 已複製日誌")
                                    } else {
                                        tr("复制日志", "Copy Log", "複製日誌")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                onClick = { onCopyPolishedResult(res.finalOutput) },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) {
                                Icon(
                                    imageVector = TypeFreeIcons.Copy,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = TypeFreeEmerald
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (copiedResult) tr("已复制", "Copied", "已複製") else tr("复制", "Copy", "複製"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TypeFreeEmerald
                                )
                            }
                        }
                    }
                    Text(
                        text = tr(
                            "执行路径：$sourceLabel · 响应模型：${res.modeSummary}",
                            "Route: $sourceLabel · Model: ${res.modeSummary}",
                            "執行路徑：$sourceLabel · 回應模型：${res.modeSummary}"
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (res.localMetricsSummary.isNotBlank()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            color = TypeFreeEmerald.copy(alpha = 0.12f),
                            border = BorderStroke(0.5.dp, TypeFreeEmerald.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = tr(
                                    "本机指标：${res.localMetricsSummary}",
                                    "Local Metrics: ${res.localMetricsSummary}",
                                    "本機指標：${res.localMetricsSummary}"
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                    }
                    Text(
                        text = res.finalOutput,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (res.diagnosticLog.isNotBlank()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = res.diagnosticLog,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    SmoothDisclosure(expanded = errorMessage != null) {
        errorMessage?.let { errMsg ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = TypeFreeRose.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, TypeFreeRose.copy(alpha = 0.50f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr(
                                "✕ 接口请求失败（诊断详情）",
                                "✕ Request Failed (Diagnostics)",
                                "✕ 介面請求失敗（診斷詳情）"
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = TypeFreeRose
                        )
                        TextButton(
                            onClick = {
                                onCopyDiagnosticLog(ImeDiagnosticLogger.redactSecretsOnly(errMsg))
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) {
                            Text(
                                text = if (copiedDiagLog) {
                                    tr("✓ 已复制日志", "✓ Log Copied", "✓ 已複製日誌")
                                } else {
                                    tr("复制日志", "Copy Log", "複製日誌")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = TypeFreeRose
                            )
                        }
                    }
                    Text(
                        text = errMsg,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = TypeFreeRose
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ConfigBackupContent(
    statusMessage: String?,
    statusIsError: Boolean,
    isBusy: Boolean = false,
    historyCount: Int = 0,
    dailyStatsDaysCount: Int = 0,
    pinnedClipboardCount: Int = 0,
    includeHistory: Boolean = true,
    onIncludeHistoryChange: (Boolean) -> Unit = {},
    includeDailyStats: Boolean = true,
    onIncludeDailyStatsChange: (Boolean) -> Unit = {},
    includePredictions: Boolean = true,
    onIncludePredictionsChange: (Boolean) -> Unit = {},
    includePinnedClipboard: Boolean = true,
    onIncludePinnedClipboardChange: (Boolean) -> Unit = {},
    onExportToJsonFile: () -> Unit = {},
    onImportFromJsonFile: () -> Unit = {},
    onExportFullJsonToClipboard: () -> Unit,
    onExportRedactedJson: () -> Unit,
    onImportFromClipboard: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = tr(
                "包含的用户数据（默认全选，导入时自动无损合并去重）",
                "Included User Data (all selected by default; losslessly deduplicated on import)",
                "包含的使用者資料（預設全選，匯入時自動無損合併去重）"
            ),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BackupModuleFilterChip(
                selected = includeHistory,
                label = if (historyCount > 0) {
                    tr("识别历史 ($historyCount)", "History ($historyCount)", "識別歷史 ($historyCount)")
                } else {
                    tr("识别历史", "History", "識別歷史")
                },
                onClick = { onIncludeHistoryChange(!includeHistory) }
            )
            BackupModuleFilterChip(
                selected = includeDailyStats,
                label = if (dailyStatsDaysCount > 0) {
                    tr(
                        "统计与 Token (${dailyStatsDaysCount}天)",
                        "Stats & Tokens (${dailyStatsDaysCount}d)",
                        "統計與 Token (${dailyStatsDaysCount}天)"
                    )
                } else {
                    tr("统计与 Token", "Stats & Tokens", "統計與 Token")
                },
                onClick = { onIncludeDailyStatsChange(!includeDailyStats) }
            )
            BackupModuleFilterChip(
                selected = includePredictions,
                label = tr("L2 私人连词库", "L2 Predictions", "L2 私人連詞庫"),
                onClick = { onIncludePredictionsChange(!includePredictions) }
            )
            BackupModuleFilterChip(
                selected = includePinnedClipboard,
                label = if (pinnedClipboardCount > 0) {
                    tr("置顶剪贴板 ($pinnedClipboardCount)", "Pinned Clips ($pinnedClipboardCount)", "置頂剪貼簿 ($pinnedClipboardCount)")
                } else {
                    tr("置顶剪贴板", "Pinned Clips", "置頂剪貼簿")
                },
                onClick = { onIncludePinnedClipboardChange(!includePinnedClipboard) }
            )
        }
        Text(
            text = tr(
                "配置项（密钥库、短语、个人词典、风格、应用规则、手势）始终包含；脱敏导出仅保留配置结构并隐藏密钥与个人数据。",
                "Core settings (API vault, snippets, dictionary, styles, app rules, gestures) are always included. Redacted export keeps structure only and strips all keys and personal data.",
                "設定項（金鑰庫、片語、個人詞典、風格、應用規則、手勢）始終包含；去識別化匯出僅保留設定結構並隱藏金鑰與個人資料。"
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 16.sp
        )
    }

    // Primary File Export / Import Row (Recommended for Full Lossless Migration)
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = onExportToJsonFile,
            enabled = !isBusy,
            shape = RoundedCornerShape(11.dp)
        ) {
            Text(tr("导出全量 .json 文件", "Export Full .json File", "匯出全量 .json 檔案"))
        }

        FilledTonalButton(
            onClick = onImportFromJsonFile,
            enabled = !isBusy,
            shape = RoundedCornerShape(11.dp)
        ) {
            Text(tr("从 .json 文件导入", "Import .json File", "從 .json 檔案匯入"))
        }
    }

    // Secondary Clipboard Export / Import Row
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = onExportFullJsonToClipboard,
            enabled = !isBusy,
            shape = RoundedCornerShape(11.dp)
        ) {
            Icon(
                imageVector = TypeFreeIcons.Copy,
                contentDescription = null,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(tr("复制全量 JSON", "Copy Full JSON", "複製全量 JSON"))
        }

        OutlinedButton(
            onClick = onImportFromClipboard,
            enabled = !isBusy,
            shape = RoundedCornerShape(11.dp)
        ) {
            Text(tr("从剪贴板导入", "Import Clipboard", "從剪貼簿匯入"))
        }

        OutlinedButton(
            onClick = onExportRedactedJson,
            enabled = !isBusy,
            shape = RoundedCornerShape(11.dp)
        ) {
            Text(tr("脱敏分享 (隐藏 Key)", "Share Redacted", "去識別化分享 (隱藏 Key)"))
        }
    }

    if (isBusy) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp
            )
            Text(
                text = tr("正在处理全量备份数据…", "Processing backup archive…", "正在處理全量備份資料…"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    SmoothDisclosure(expanded = statusMessage != null) {
        statusMessage?.let { msg ->
            val statusColor = if (statusIsError) TypeFreeRose else TypeFreeEmerald
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = statusColor.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.40f))
            ) {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = statusColor,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BackupModuleFilterChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium
            )
        },
        leadingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp)
                )
            }
        } else null,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    )
}

// =============================================================================
// Shared Reusable Field & Model Discovery Components
// =============================================================================

@Composable
private fun SyncedOutlinedField(
    externalValue: String,
    onValueCommit: (String) -> Unit,
    label: String,
    placeholder: String
) {
    var localText by remember { mutableStateOf(externalValue) }
    LaunchedEffect(externalValue) {
        if (localText != externalValue) {
            localText = externalValue
        }
    }

    OutlinedTextField(
        value = localText,
        onValueChange = { updated ->
            localText = updated
            onValueCommit(updated)
        },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        label = { Text(label) },
        placeholder = { Text(placeholder) }
    )
}

@Composable
private fun InsetApiSecretRow(
    title: String,
    hintTag: String,
    externalKey: String,
    onKeyCommit: (String) -> Unit,
    isLocalUrl: Boolean,
    onPasteClipboard: () -> String
) {
    var localKey by remember { mutableStateOf(externalKey) }
    var keyVisible by remember { mutableStateOf(false) }

    LaunchedEffect(externalKey) {
        if (localKey != externalKey) {
            localKey = externalKey
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (hintTag.isNotBlank()) {
                Text(
                    text = hintTag,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BasicTextField(
                value = localKey,
                onValueChange = { updated ->
                    localKey = updated
                    onKeyCommit(updated)
                },
                modifier = Modifier.weight(1f),
                singleLine = true,
                textStyle = TextStyle(
                    color = MaterialTheme.colorScheme.onSurface,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.5.sp
                ),
                cursorBrush = SolidColor(TypeFreeEmerald),
                visualTransformation = if (keyVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 26.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (localKey.isEmpty()) {
                            Text(
                                text = if (isLocalUrl) {
                                    tr("局域网本地服务可留空", "Leave empty for LAN / local server", "區域網路本地服務可留空")
                                } else {
                                    tr("粘贴或输入密钥…", "Paste or enter API key…", "貼上或輸入金鑰…")
                                },
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        innerTextField()
                    }
                }
            )

            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { keyVisible = !keyVisible }
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (keyVisible) TypeFreeIcons.EyeOff else TypeFreeIcons.Eye,
                    contentDescription = if (keyVisible) {
                        tr("隐藏密钥", "Hide Key", "隱藏金鑰")
                    } else {
                        tr("显示密钥", "Show Key", "顯示金鑰")
                    },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = TypeFreeEmerald.copy(alpha = 0.12f),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        val pasted = onPasteClipboard().trim()
                        if (pasted.isNotEmpty()) {
                            localKey = pasted
                            onKeyCommit(pasted)
                        }
                    }
            ) {
                Text(
                    text = tr("粘贴", "Paste", "貼上"),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = TypeFreeEmerald,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }

        if (isLocalUrl && localKey.isBlank()) {
            Text(
                text = tr(
                    "已识别局域网 / 本地推理端点，无需填写云端 API Key 即可直接请求",
                    "LAN / local inference endpoint detected — no cloud API key required",
                    "已識別區域網路 / 本地推理端點，無需填寫雲端 API Key 即可直接請求"
                ),
                style = MaterialTheme.typography.labelSmall,
                color = TypeFreeEmerald
            )
        }
    }
}

@Composable
private fun InsetApiTextRow(
    title: String,
    hintTag: String,
    externalValue: String,
    onValueCommit: (String) -> Unit,
    placeholder: String,
    monospace: Boolean = false
) {
    var localText by remember { mutableStateOf(externalValue) }
    LaunchedEffect(externalValue) {
        if (localText != externalValue) {
            localText = externalValue
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (hintTag.isNotBlank()) {
                Text(
                    text = hintTag,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        BasicTextField(
            value = localText,
            onValueChange = { updated ->
                localText = updated
                onValueCommit(updated)
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            textStyle = TextStyle(
                color = MaterialTheme.colorScheme.onSurface,
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
                fontSize = 13.5.sp
            ),
            cursorBrush = SolidColor(TypeFreeEmerald),
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 26.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (localText.isEmpty() && placeholder.isNotEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 13.5.sp,
                                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    innerTextField()
                }
            }
        )
    }
}

@Composable
private fun EndpointPreviewCaption(endpoint: String) {
    Text(
        text = tr("实际请求端点: $endpoint", "Resolved Endpoint: $endpoint", "實際請求端點: $endpoint"),
        style = MaterialTheme.typography.labelSmall.copy(
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp
        ),
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun ProviderModelFieldSection(
    externalModel: String,
    onModelCommit: (String) -> Unit,
    label: String,
    placeholder: String,
    isFetching: Boolean,
    fetchError: String?,
    onFetchModels: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SyncedOutlinedField(
            externalValue = externalModel,
            onValueCommit = onModelCommit,
            label = label,
            placeholder = placeholder
        )

        FilledTonalButton(
            onClick = onFetchModels,
            enabled = !isFetching,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
        ) {
            if (isFetching) {
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = tr(
                        "正在拉取可用模型列表...",
                        "Fetching available models...",
                        "正在拉取可用模型清單..."
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = tr(
                        "拉取可用模型并实测延迟 (ms)",
                        "Fetch Models & Benchmark Latency (ms)",
                        "拉取可用模型並實測延遲 (ms)"
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        SmoothDisclosure(expanded = !fetchError.isNullOrBlank()) {
            fetchError?.let { err ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = TypeFreeRose.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, TypeFreeRose.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = "✕ $err",
                        style = MaterialTheme.typography.labelSmall,
                        color = TypeFreeRose,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ProviderModelPickerDialog(
    slot: ModelCapabilitySlot,
    baseUrl: String,
    apiKey: String,
    currentModel: String,
    protocol: MultimodalProtocol,
    thinkingMode: ThinkingMode,
    aiEngine: AiPipelineEngine,
    models: List<DiscoveredModelItem>,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
    onSelectModel: (String) -> Unit
) {
    val appLang = LocalAppLanguage.current
    val dialogScope = rememberCoroutineScope()
    val recommendedCount = remember(models) { models.count { it.isRecommended } }
    val hasDistinctFilter = recommendedCount in 1 until models.size
    var showRecommendedOnly by remember(models) {
        mutableStateOf(hasDistinctFilter && models.size > 6)
    }
    var selectedFamily by remember(models) { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val availableFamilies = remember(models) {
        val counts = LinkedHashMap<String, Int>()
        models.forEach { m ->
            val fam = inferModelFamilyChip(m.id)
            if (fam != null) {
                counts[fam] = (counts[fam] ?: 0) + 1
            }
        }
        counts.entries
            .filter { it.value >= 2 }
            .sortedByDescending { it.value }
            .take(6)
            .map { it.key to it.value }
    }

    var probeResults by remember(models, thinkingMode, baseUrl) {
        mutableStateOf<Map<String, ModelProbeResult>>(emptyMap())
    }
    var probingIds by remember(models, thinkingMode, baseUrl) {
        mutableStateOf<Set<String>>(emptySet())
    }

    val canAutoProbe = remember(apiKey, baseUrl) {
        apiKey.isNotBlank() || AiPipelineEngine.isLocalEndpoint(baseUrl)
    }

    fun launchBatchProbe(targetIds: List<String>) {
        val cleanIds = targetIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanIds.isEmpty()) return
        probingIds = probingIds + cleanIds
        dialogScope.launch {
            try {
                aiEngine.probeModelsBatch(
                    slot = slot,
                    baseUrl = baseUrl,
                    apiKey = apiKey,
                    modelIds = cleanIds,
                    protocol = protocol,
                    thinkingMode = thinkingMode,
                    maxConcurrency = 3,
                    onEachResult = { res ->
                        dialogScope.launch {
                            probeResults = probeResults + (res.modelId to res)
                            probingIds = probingIds - res.modelId
                        }
                    }
                )
            } finally {
                probingIds = probingIds - cleanIds.toSet()
            }
        }
    }

    LaunchedEffect(models, thinkingMode, baseUrl, canAutoProbe) {
        if (!canAutoProbe || models.isEmpty()) return@LaunchedEffect
        val trimmedCurrent = currentModel.trim()
        val initialPool = models.filter { !showRecommendedOnly || it.isRecommended || it.id == trimmedCurrent }
            .ifEmpty { models }
        val autoTargets = buildList {
            if (trimmedCurrent.isNotEmpty() && models.any { it.id == trimmedCurrent }) {
                add(trimmedCurrent)
            }
            initialPool.forEach { item ->
                if (size < 8 && item.id !in this) {
                    add(item.id)
                }
            }
        }
        launchBatchProbe(autoTargets)
    }

    val filteredModels = remember(models, showRecommendedOnly, selectedFamily, searchQuery, probeResults) {
        val q = searchQuery.trim().lowercase()
        val baseFiltered = models.filter { item ->
            val passFilter = !showRecommendedOnly || item.isRecommended || item.id == currentModel.trim()
            val passFamily = selectedFamily == null || inferModelFamilyChip(item.id) == selectedFamily
            val passQuery = q.isEmpty() ||
                item.id.lowercase().contains(q) ||
                item.displayName.lowercase().contains(q) ||
                item.ownedBy.lowercase().contains(q)
            passFilter && passFamily && passQuery
        }
        baseFiltered.sortedWith(
            compareBy<DiscoveredModelItem> { item ->
                if (item.id == currentModel.trim()) -1 else {
                    val res = probeResults[item.id]
                    when {
                        res?.latencyMs != null -> 0
                        res == null -> 1
                        else -> 2
                    }
                }
            }.thenBy { item ->
                probeResults[item.id]?.latencyMs ?: Long.MAX_VALUE
            }
        )
    }

    val slotDisp = modelSlotLabel(slot, appLang)
    val thinkingDisp = AppStrings.thinkingModeLabel(thinkingMode, appLang)

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 20.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = tr(
                                "选择模型 · $slotDisp",
                                "Select Model · $slotDisp",
                                "選擇模型 · $slotDisp"
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (slot == ModelCapabilitySlot.STT) {
                                tr(
                                    "已拉取 ${models.size} 个模型 · 完整展示后缀与实测延迟",
                                    "${models.size} models · Full model IDs & live latency",
                                    "已拉取 ${models.size} 個模型 · 完整展示後綴與實測延遲"
                                )
                            } else {
                                tr(
                                    "已拉取 ${models.size} 个模型 · 首包测速（$thinkingDisp）自动排最前",
                                    "${models.size} models · Sorted by live 1-token latency ($thinkingDisp)",
                                    "已拉取 ${models.size} 個模型 · 首包測速（$thinkingDisp）自動排最前"
                                )
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = onRefresh,
                            enabled = !isRefreshing,
                            modifier = Modifier.size(34.dp)
                        ) {
                            if (isRefreshing) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = tr("重新拉取", "Refresh", "重新拉取"),
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = tr("关闭", "Close", "關閉"),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }

                // Search Box + Batch Probe Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        textStyle = MaterialTheme.typography.bodyMedium,
                        placeholder = {
                            Text(
                                tr(
                                    "搜索名称或后缀（如 pro / flash / r1）",
                                    "Filter by name or suffix (pro / flash / r1)",
                                    "搜尋名稱或後綴（如 pro / flash / r1）"
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                        },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = tr("清空搜索", "Clear search", "清空搜尋"),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        } else null
                    )

                    Surface(
                        onClick = {
                            if (probingIds.isEmpty() && filteredModels.isNotEmpty()) {
                                launchBatchProbe(filteredModels.take(12).map { it.id })
                            }
                        },
                        enabled = filteredModels.isNotEmpty() && probingIds.isEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        color = TypeFreeEmerald.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, TypeFreeEmerald.copy(alpha = 0.50f))
                    ) {
                        Text(
                            text = if (probingIds.isNotEmpty()) {
                                tr("测速中 ${probingIds.size}", "Probing ${probingIds.size}", "測速中 ${probingIds.size}")
                            } else {
                                tr("批量测速", "Probe", "批量測速")
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = TypeFreeEmerald,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 14.dp)
                        )
                    }
                }

                // Horizontal Filter Chips (Recommended / All + Auto-Detected Model Families)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hasDistinctFilter) {
                        FilterChip(
                            selected = showRecommendedOnly && selectedFamily == null,
                            onClick = {
                                showRecommendedOnly = true
                                selectedFamily = null
                            },
                            label = {
                                Text(
                                    tr("适配 ($recommendedCount)", "Fit ($recommendedCount)", "適配 ($recommendedCount)"),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        )
                        FilterChip(
                            selected = !showRecommendedOnly && selectedFamily == null,
                            onClick = {
                                showRecommendedOnly = false
                                selectedFamily = null
                            },
                            label = {
                                Text(
                                    tr("全部 (${models.size})", "All (${models.size})", "全部 (${models.size})"),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        )
                    }
                    availableFamilies.forEach { (fam, count) ->
                        val active = selectedFamily == fam
                        FilterChip(
                            selected = active,
                            onClick = {
                                selectedFamily = if (active) null else fam
                                if (!active) showRecommendedOnly = false
                            },
                            label = {
                                Text("$fam ($count)", style = MaterialTheme.typography.labelSmall)
                            }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.20f))

                if (filteredModels.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = tr("未找到匹配的模型", "No matching models found", "未找到相符的模型"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (showRecommendedOnly || selectedFamily != null) {
                                TextButton(onClick = {
                                    showRecommendedOnly = false
                                    selectedFamily = null
                                }) {
                                    Text(tr("查看全部 ${models.size} 个模型", "Show all ${models.size} models", "查看全部 ${models.size} 個模型"))
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        items(filteredModels, key = { it.id }) { item ->
                            val isSelected = item.id == currentModel.trim()
                            val probeResult = probeResults[item.id]
                            val isProbingItem = item.id in probingIds
                            val (namespacePrefix, coreModelName) = remember(item.id) {
                                splitModelNamespaceAndName(item.id)
                            }
                            val semanticTags = remember(item.id, item.badge, appLang) {
                                buildModelSemanticTags(item, appLang)
                            }

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectModel(item.id) },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) {
                                    TypeFreeEmerald.copy(alpha = 0.12f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                                },
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 0.8.dp,
                                    color = if (isSelected) {
                                        TypeFreeEmerald.copy(alpha = 0.85f)
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                    }
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    // Selection Indicator Circle
                                    Surface(
                                        modifier = Modifier.size(18.dp),
                                        shape = CircleShape,
                                        color = if (isSelected) TypeFreeEmerald else Color.Transparent,
                                        border = BorderStroke(
                                            1.4.dp,
                                            if (isSelected) TypeFreeEmerald else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                                        )
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                            }
                                        }
                                    }

                                    // Full Wrapping Model Name + Structured Namespace/Variant Tags
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = coreModelName,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 13.sp,
                                                lineHeight = 17.5.sp
                                            ),
                                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 3
                                        )

                                        if (namespacePrefix.isNotEmpty() || semanticTags.isNotEmpty() || item.displayName.isNotBlank()) {
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                verticalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                if (namespacePrefix.isNotEmpty()) {
                                                    Surface(
                                                        shape = RoundedCornerShape(5.dp),
                                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                                        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.30f))
                                                    ) {
                                                        Text(
                                                            text = namespacePrefix,
                                                            style = MaterialTheme.typography.labelSmall.copy(
                                                                fontFamily = FontFamily.Monospace,
                                                                fontSize = 10.sp
                                                            ),
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                                        )
                                                    }
                                                }
                                                semanticTags.forEach { tag ->
                                                    Surface(
                                                        shape = RoundedCornerShape(5.dp),
                                                        color = TypeFreeEmerald.copy(alpha = 0.12f)
                                                    ) {
                                                        Text(
                                                            text = tag,
                                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = TypeFreeEmerald,
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                                        )
                                                    }
                                                }
                                                val humanDesc = item.displayName.takeIf {
                                                    it.isNotBlank() && !it.equals(item.id, ignoreCase = true) && !it.equals(coreModelName, ignoreCase = true)
                                                }
                                                if (humanDesc != null) {
                                                    Text(
                                                        text = humanDesc,
                                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    ModelLatencyBadge(
                                        probeResult = probeResult,
                                        isProbing = isProbingItem,
                                        onTriggerProbe = {
                                            if (!isProbingItem) {
                                                launchBatchProbe(listOf(item.id))
                                            }
                                        }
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

private fun splitModelNamespaceAndName(rawId: String): Pair<String, String> {
    val clean = rawId.trim()
    val slashIdx = clean.lastIndexOf('/')
    if (slashIdx <= 0 || slashIdx >= clean.lastIndex) {
        return "" to clean
    }
    val prefix = clean.substring(0, slashIdx).replace("/", " / ")
    val core = clean.substring(slashIdx + 1)
    return prefix to core
}

private fun inferModelFamilyChip(rawId: String): String? {
    val lower = rawId.lowercase()
    return when {
        "deepseek" in lower -> "DeepSeek"
        "gemini" in lower -> "Gemini"
        "qwen" in lower || "qwq" in lower -> "Qwen"
        "doubao" in lower || "seed" in lower -> "Doubao"
        "claude" in lower -> "Claude"
        "gpt-" in lower || "o1" in lower || "o3" in lower || "o4" in lower -> "OpenAI"
        "glm" in lower -> "GLM"
        "kimi" in lower || "moonshot" in lower -> "Kimi"
        "minimax" in lower -> "MiniMax"
        "whisper" in lower || "sensevoice" in lower || "paraformer" in lower -> "ASR"
        else -> null
    }
}

private fun buildModelSemanticTags(item: DiscoveredModelItem, lang: AppLang): List<String> {
    val lower = item.id.lowercase()
    return buildList {
        if (item.badge.isNotBlank()) {
            add(localizeDiscoveredBadge(item.badge, lang))
        }
        if ("thinking" in lower || "reasoner" in lower || "-r1" in lower || "/r1" in lower || "qwq" in lower) {
            add(AppStrings.pick(lang, "深度思考", "Reasoning", "深度思考"))
        }
        if ("flash" in lower || "lite" in lower || "mini" in lower || "turbo" in lower) {
            add(AppStrings.pick(lang, "低延迟", "Fast", "低延遲"))
        }
        if ("-vl" in lower || "vision" in lower) {
            add(AppStrings.pick(lang, "视觉", "Vision", "視覺"))
        }
        if (":free" in lower || "-free" in lower) {
            add(AppStrings.pick(lang, "免费", "Free", "免費"))
        }
    }.distinct().take(3)
}

@Composable
private fun ModelLatencyBadge(
    probeResult: ModelProbeResult?,
    isProbing: Boolean,
    onTriggerProbe: () -> Unit
) {
    val appLang = LocalAppLanguage.current
    val latency = probeResult?.latencyMs
    val error = probeResult?.errorSummary?.let { localizeProbeError(it, appLang) }

    val (bgColor, borderColor, textColor, labelText) = when {
        isProbing -> Quad(
            MaterialTheme.colorScheme.surface,
            MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
            MaterialTheme.colorScheme.onSurfaceVariant,
            tr("测速中", "Probing", "測速中")
        )
        latency != null && latency < 400L -> Quad(
            TypeFreeEmerald.copy(alpha = 0.14f),
            TypeFreeEmerald.copy(alpha = 0.50f),
            TypeFreeEmerald,
            "$latency ms"
        )
        latency != null && latency <= 900L -> Quad(
            TypeFreeAmber.copy(alpha = 0.14f),
            TypeFreeAmber.copy(alpha = 0.50f),
            TypeFreeAmber,
            "$latency ms"
        )
        latency != null -> Quad(
            TypeFreeRose.copy(alpha = 0.12f),
            TypeFreeRose.copy(alpha = 0.45f),
            TypeFreeRose,
            "$latency ms"
        )
        error != null -> Quad(
            TypeFreeRose.copy(alpha = 0.10f),
            TypeFreeRose.copy(alpha = 0.40f),
            TypeFreeRose,
            error
        )
        else -> Quad(
            MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
            MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
            MaterialTheme.colorScheme.primary,
            tr("测速", "Probe", "測速")
        )
    }

    Surface(
        onClick = onTriggerProbe,
        shape = RoundedCornerShape(8.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (isProbing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(10.dp),
                    strokeWidth = 1.6.dp,
                    color = textColor
                )
            }
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                fontWeight = FontWeight.Bold,
                color = textColor,
                maxLines = 1
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun ThinkingModeSelectorSection(
    thinkingMode: ThinkingMode,
    onSelectMode: (ThinkingMode) -> Unit
) {
    val appLang = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = tr(
                "深度思考开关 (Thinking / CoT)",
                "Reasoning / Thinking Mode (CoT)",
                "深度思考開關 (Thinking / CoT)"
            ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AlignedSelectionGrid(
            items = ThinkingMode.entries,
            columns = 3,
            horizontalSpacing = 8.dp,
            verticalSpacing = 8.dp
        ) { mode, itemModifier ->
            AlignedOptionTile(
                label = AppStrings.thinkingModeLabel(mode, appLang),
                selected = thinkingMode == mode,
                onClick = { onSelectMode(mode) },
                modifier = itemModifier,
                accentColor = TypeFreeEmerald,
                minHeight = 38.dp
            )
        }
        val modeDesc = thinkingModeDescription(thinkingMode, appLang)
        Text(
            text = tr(
                "$modeDesc（若所选模型不支持该参数，将无感自动回退并记忆）",
                "$modeDesc (automatically falls back and remembers if unsupported by the model)",
                "$modeDesc（若所選模型不支援該參數，將無感自動回退並記憶）"
            ),
            style = MaterialTheme.typography.labelSmall,
            color = if (thinkingMode == ThinkingMode.DISABLED) {
                TypeFreeEmerald
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            lineHeight = 16.sp
        )
    }
}

@Composable
private fun TemperatureSliderSection(
    temperature: Float,
    model: String = "",
    onTemperatureChange: (Float) -> Unit
) {
    val isTempDeprecated = remember(model) {
        AiPipelineEngine.isSamplingTemperatureDeprecated(model)
    }
    val thinkingLevel = remember(model) {
        AiPipelineEngine.recommendedGeminiThinkingLevel(model)
    }
    val cleanModel = model.trim()

    if (isTempDeprecated) {
        Text(
            text = if (thinkingLevel != null) {
                tr(
                    "当前模型（$cleanModel）自动管理采样温度与思考档位，无需手动调节。",
                    "Model ($cleanModel) manages sampling temperature and thinking level automatically.",
                    "目前模型（$cleanModel）自動管理取樣溫度與思考檔位，無需手動調節。"
                )
            } else {
                tr(
                    "当前模型（$cleanModel）自动管理采样参数，无需手动调节温度。",
                    "Model ($cleanModel) manages sampling parameters automatically — no manual temperature tuning needed.",
                    "目前模型（$cleanModel）自動管理取樣參數，無需手動調節溫度。"
                )
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("采样温度 (Temperature)", "Sampling Temperature", "取樣溫度 (Temperature)"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = String.format(Locale.US, "%.2f", temperature),
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Slider(
                value = temperature.coerceIn(0.0f, 1.0f),
                onValueChange = { raw ->
                    val stepped = (raw * 20f).roundToInt() / 20f
                    onTemperatureChange(stepped.coerceIn(0.0f, 1.0f))
                },
                valueRange = 0.0f..1.0f,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary
                )
            )
            Text(
                text = tr(
                    "建议保持在 0.10 ~ 0.30，数值越低越忠实还原口述原意，避免模型自由发挥",
                    "Keep around 0.10–0.30: lower values preserve your spoken intent faithfully without hallucinated edits",
                    "建議保持在 0.10 ~ 0.30，數值越低越忠實還原口述原意，避免模型自由發揮"
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun localizedLocalVaultSpec(
    isPureOfflineLocked: Boolean,
    lang: AppLang
): UnifiedProviderSpec {
    return LOCAL_OFFLINE_VAULT_SPEC.copy(
        name = AppStrings.pick(lang, "本机离线", "On-Device", "本機離線"),
        badge = if (isPureOfflineLocked) {
            AppStrings.pick(lang, "纯离线零出网", "Offline Lock", "純離線零連網")
        } else {
            AppStrings.pick(lang, "免Key/零费用", "No Key · Free", "免Key/零費用")
        },
        summary = AppStrings.pick(
            lang,
            "语音听音与端侧净写均在本机运行，不消耗 API 额度、断网可用。",
            "Speech recognition and text cleanup run locally on device — zero API cost, works offline.",
            "語音聽音與端側淨寫均在本機執行，不消耗 API 額度、斷網可用。"
        )
    )
}

private fun localizedProviderSpec(spec: UnifiedProviderSpec, lang: AppLang): UnifiedProviderSpec {
    return when (spec.id) {
        ID_LOCAL_OFFLINE_PROVIDER -> localizedLocalVaultSpec(isPureOfflineLocked = false, lang = lang)
        UnifiedProviderCatalog.ID_GOOGLE -> spec.copy(
            name = "Google Gemini",
            badge = AppStrings.pick(lang, "实测 0.5s 旗舰推荐", "~0.5s Live Pick", "實測 0.5s 旗艦推薦"),
            summary = AppStrings.pick(
                lang,
                "单 Key 通吃：Live 流式自带去口癖与改口合并 (~0.5s)，帮我写/快译自动调 Flash-Lite",
                "Single key for all: ~0.5s Live streaming strips fillers & self-corrections; Help Write & Translate use Flash-Lite",
                "單 Key 通吃：Live 串流自帶去口頭禪與改口合併 (~0.5s)，幫我寫/快譯自動調 Flash-Lite"
            )
        )
        UnifiedProviderCatalog.ID_ALIYUN -> spec.copy(
            name = AppStrings.pick(lang, "阿里云百炼", "Alibaba Bailian", "阿里雲百煉"),
            badge = AppStrings.pick(lang, "国内直连单 Key", "CN Direct · 1 Key", "國內直連單 Key"),
            summary = AppStrings.pick(
                lang,
                "单个 sk-Key 同时驱动 Paraformer 实时流式识别与 Qwen 极速润色",
                "One sk-Key powers both Paraformer live streaming ASR and fast Qwen text polish",
                "單個 sk-Key 同時驅動 Paraformer 即時串流識別與 Qwen 極速潤飾"
            )
        )
        UnifiedProviderCatalog.ID_VOLCENGINE -> spec.copy(
            name = AppStrings.pick(lang, "火山引擎豆包", "Volcengine Doubao", "火山引擎豆包"),
            badge = AppStrings.pick(lang, "国内直连流式", "CN Streaming", "國內直連串流"),
            summary = AppStrings.pick(
                lang,
                "豆包同源 SeedASR 2.0 实时流式 + 方舟 Seed-2.1-Lite 极速关思考润色",
                "Doubao SeedASR 2.0 live streaming + Ark Seed-2.1-Lite fast non-thinking polish",
                "豆包同源 SeedASR 2.0 即時串流 + 方舟 Seed-2.1-Lite 極速關思考潤飾"
            )
        )
        UnifiedProviderCatalog.ID_SILICONFLOW -> spec.copy(
            name = AppStrings.pick(lang, "硅基流动", "SiliconFlow", "矽基流動"),
            badge = AppStrings.pick(lang, "免费高速", "Free & Fast", "免費高速"),
            summary = AppStrings.pick(
                lang,
                "国内直连免费 SenseVoiceSmall 语音识别 + Qwen 系列高速推理",
                "Free SenseVoiceSmall speech recognition + fast Qwen series inference",
                "國內直連免費 SenseVoiceSmall 語音識別 + Qwen 系列高速推理"
            )
        )
        UnifiedProviderCatalog.ID_DEEPSEEK -> spec.copy(
            name = "DeepSeek",
            badge = AppStrings.pick(lang, "单 Key 通用 / 润色标杆", "1-Key All-in-One", "單 Key 通用 / 潤飾標竿"),
            summary = AppStrings.pick(
                lang,
                "单 Key 支持官方语音识别、二阶段中文润色与快译，以及 ✍️ 帮我写和 🔍 问AI",
                "One key powers official DeepSeek ASR, Stage-2 polish & translation, ✍️ Help Me Write, and 🔍 Ask AI",
                "單 Key 支援官方語音識別、二階段中文潤飾與快譯，以及 ✍️ 幫我寫和 🔍 問AI"
            )
        )
        UnifiedProviderCatalog.ID_CUSTOM -> spec.copy(
            name = AppStrings.pick(lang, "自定义 / 聚合网关", "Custom / Gateway", "自訂 / 聚合閘道"),
            badge = AppStrings.pick(lang, "NewAPI / OpenAI / 本地", "OpenAI / Local", "NewAPI / OpenAI / 本地"),
            summary = AppStrings.pick(
                lang,
                "接入 OneAPI / NewAPI / OpenRouter / Groq / 智谱 GLM / 局域网 Ollama",
                "Connect OpenAI, OpenRouter, Groq, OneAPI/NewAPI, Zhipu GLM, or LAN Ollama",
                "接入 OneAPI / NewAPI / OpenRouter / Groq / 智譜 GLM / 區域網路 Ollama"
            )
        )
        else -> spec
    }
}

private fun formatLocalizedPipelineBadge(
    settings: AppSettings,
    registrySnapshot: LocalModelRegistrySnapshot,
    lang: AppLang
): String {
    val raw = SetupStatsHelper.formatActivePipelineBadge(settings, registrySnapshot, lang)
    return localizeRouteShortLabel(raw, lang)
}

private fun localizeShortModelTag(tag: String, lang: AppLang): String {
    return tag
        .replace("Zipformer 双语", AppStrings.pick(lang, "Zipformer 双语", "Zipformer ZH-EN", "Zipformer 雙語"))
        .replace("Paraformer 流式", AppStrings.pick(lang, "Paraformer 流式", "Paraformer Stream", "Paraformer 串流"))
}

private fun localizeRouteShortLabel(raw: String, lang: AppLang): String {
    val cleanRaw = raw.removePrefix("⚡ ").removePrefix("📱 ").removePrefix("☁️ ").trim()
    return when {
        cleanRaw == "安全输入域禁用" -> AppStrings.pick(lang, cleanRaw, "Disabled in Secure Field", "安全輸入域停用")
        cleanRaw == "纯离线不支持" -> AppStrings.pick(lang, cleanRaw, "Unsupported Offline", "純離線不支援")
        cleanRaw == "纯离线未就绪" -> AppStrings.pick(lang, cleanRaw, "Offline Not Ready", "純離線未就緒")
        cleanRaw == "本机模型不可用" -> AppStrings.pick(lang, cleanRaw, "Local Model Unavailable", "本機模型不可用")
        cleanRaw == "未配置引擎" -> AppStrings.pick(lang, cleanRaw, "Setup Required", "未設定引擎")
        cleanRaw == "混合 · 本机净写 + 云端进阶" ->
            AppStrings.pick(lang, cleanRaw, "Hybrid · Local Polish + Cloud", "混合 · 本機淨寫 + 雲端進階")
        cleanRaw == "混合 · 本机听音 + 云端润色" ->
            AppStrings.pick(lang, cleanRaw, "Hybrid · Local ASR + Cloud Polish", "混合 · 本機聽音 + 雲端潤飾")
        cleanRaw == "本机听音 · 仅转写" ->
            AppStrings.pick(lang, cleanRaw, "Local ASR · Raw Only", "本機聽音 · 僅轉寫")
        cleanRaw == "云端 · 双阶段" ->
            AppStrings.pick(lang, cleanRaw, "Cloud · Dual-Stage", "雲端 · 雙階段")
        cleanRaw == "云端 · Gemini 多模态" ->
            AppStrings.pick(lang, cleanRaw, "Cloud · Gemini Multimodal", "雲端 · Gemini 多模態")
        cleanRaw == "云端 · 音频直连" ->
            AppStrings.pick(lang, cleanRaw, "Cloud · Direct Audio", "雲端 · 音訊直連")
        cleanRaw.startsWith("纯离线 · 仅转写 (") && cleanRaw.endsWith(")") -> {
            val inner = localizeShortModelTag(cleanRaw.removePrefix("纯离线 · 仅转写 (").removeSuffix(")"), lang)
            AppStrings.pick(lang, cleanRaw, "Offline · Raw ($inner)", "純離線 · 僅轉寫 ($inner)")
        }
        cleanRaw.startsWith("纯离线 · ") -> {
            val inner = localizeShortModelTag(cleanRaw.removePrefix("纯离线 · "), lang)
            AppStrings.pick(lang, cleanRaw, "Offline · $inner", "純離線 · $inner")
        }
        cleanRaw.startsWith("混合 · 本机大脑 (") && cleanRaw.endsWith(")") -> {
            val inner = localizeShortModelTag(cleanRaw.removePrefix("混合 · 本机大脑 (").removeSuffix(")"), lang)
            AppStrings.pick(lang, cleanRaw, "Hybrid · Local Brain ($inner)", "混合 · 本機大腦 ($inner)")
        }
        cleanRaw.startsWith("混合 · ") -> {
            val inner = localizeShortModelTag(cleanRaw.removePrefix("混合 · "), lang)
            AppStrings.pick(lang, cleanRaw, "Hybrid · $inner", "混合 · $inner")
        }
        else -> cleanRaw
    }
}

private fun localizeNotReadyReason(raw: String, lang: AppLang): String {
    if (lang == AppLang.ZH_CN) return raw
    return when (raw) {
        "当前为密码框或安全输入域，语音与 AI 已禁用" -> AppStrings.pick(
            lang,
            raw,
            "Voice & AI are disabled in password or secure fields",
            "目前為密碼框或安全輸入域，語音與 AI 已停用"
        )
        "纯离线锁已开启，当前任务不支持离线执行" -> AppStrings.pick(
            lang,
            raw,
            "Offline Lock is enabled and this task is not supported offline",
            "純離線鎖已開啟，目前任務不支援離線執行"
        )
        "纯离线锁已开启，请先下载并启用离线模型" -> AppStrings.pick(
            lang,
            raw,
            "Offline Lock is on — download and enable a local model first",
            "純離線鎖已開啟，請先下載並啟用離線模型"
        )
        "已选本机模型损坏或离线推理服务不可用，请重新校验或切换模型" -> AppStrings.pick(
            lang,
            raw,
            "Selected local model is corrupted or unavailable — re-verify or switch models",
            "已選本機模型損壞或離線推理服務不可用，請重新校驗或切換模型"
        )
        "尚未配置云端 API 或启用本机离线模型" -> AppStrings.pick(
            lang,
            raw,
            "Configure a cloud API key or enable an on-device model",
            "尚未設定雲端 API 或啟用本機離線模型"
        )
        else -> raw
    }
}

private fun modelSlotLabel(slot: ModelCapabilitySlot, lang: AppLang): String = when (slot) {
    ModelCapabilitySlot.STT -> AppStrings.pick(lang, "STT 语音识别", "Speech-to-Text (STT)", "STT 語音識別")
    ModelCapabilitySlot.LLM -> AppStrings.pick(lang, "LLM 语义润色", "LLM Text Polish", "LLM 語義潤飾")
    ModelCapabilitySlot.MULTIMODAL -> AppStrings.pick(lang, "多模态音频直出", "Multimodal Direct Audio", "多模態音訊直出")
}

private fun thinkingModeDescription(mode: ThinkingMode, lang: AppLang): String = when (mode) {
    ThinkingMode.DISABLED -> AppStrings.pick(
        lang,
        "显式下发非思考指令，砍掉隐藏 CoT 推理空转，语音上屏最快",
        "Explicitly disables hidden CoT reasoning for the fastest dictation latency",
        "顯式下發非思考指令，砍掉隱藏 CoT 推理空轉，語音上屏最快"
    )
    ThinkingMode.AUTO -> AppStrings.pick(
        lang,
        "不额外注入思考开关字段，遵循服务端与模型原生默认行为",
        "Omits thinking override fields and follows the model's native default behavior",
        "不額外注入思考開關欄位，遵循伺服器與模型原生預設行為"
    )
    ThinkingMode.ENABLED -> AppStrings.pick(
        lang,
        "显式启用深度推理，适合长文「帮我写」但首字延迟会增加",
        "Explicitly enables deep reasoning — best for long Help Write tasks, with higher first-token latency",
        "顯式啟用深度推理，適合長文「幫我寫」但首字延遲會增加"
    )
}

private fun localizeDiscoveredBadge(badge: String, lang: AppLang): String = when (badge) {
    "🔊 语音转写", "语音转写" -> AppStrings.pick(lang, "语音转写", "Speech-to-Text", "語音轉寫")
    "🎙 原生音频", "原生音频" -> AppStrings.pick(lang, "原生音频", "Native Audio", "原生音訊")
    else -> badge
}

private fun localizeProbeError(err: String, lang: AppLang): String = when (err) {
    "超时" -> AppStrings.pick(lang, "超时", "Timeout", "逾時")
    "连接失败" -> AppStrings.pick(lang, "连接失败", "Conn Failed", "連線失敗")
    "模型为空" -> AppStrings.pick(lang, "模型为空", "Empty Model", "模型為空")
    else -> err
}

private fun readFromClipboard(context: Context): String {
    return try {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = cm?.primaryClip
        if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
        } else {
            ""
        }
    } catch (_: Exception) {
        ""
    }
}

private fun writeToClipboard(context: Context, label: String, text: String) {
    try {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
    } catch (_: Exception) {
    }
}
