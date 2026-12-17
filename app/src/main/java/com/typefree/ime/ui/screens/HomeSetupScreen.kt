package com.typefree.ime.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.typefree.core.offline.LocalModelRegistrySnapshot
import com.typefree.core.offline.OfflineMode
import com.typefree.core.offline.ReadinessState
import com.typefree.ime.audio.WavAudioRecorder
import com.typefree.ime.bubble.TypeFreeBubbleController
import com.typefree.ime.data.AppRepository
import com.typefree.ime.data.AppSettings
import com.typefree.ime.data.HistoryRecord
import com.typefree.ime.data.InputScheme
import com.typefree.ime.data.OfflineRouteBridge
import com.typefree.ime.data.PipelineMode
import com.typefree.ime.data.SttProtocol
import com.typefree.ime.data.VoiceIntentMode
import com.typefree.ime.data.stats.HeatmapDayCell
import com.typefree.ime.data.stats.InsightsSnapshot
import com.typefree.ime.data.stats.StatsTimeRange
import com.typefree.ime.data.stats.TokenFeatureKeys
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.i18n.AppStrings
import com.typefree.ime.i18n.LocalAppLanguage
import com.typefree.ime.i18n.tr
import com.typefree.ime.network.AiPipelineEngine
import com.typefree.ime.network.EndpointResolver
import com.typefree.ime.network.PipelineStage
import com.typefree.ime.network.VoiceLatencyTraceAssembler
import com.typefree.ime.network.asr.StreamingAsrSession
import com.typefree.ime.ui.AppDestinations
import com.typefree.ime.ui.components.AlignedOptionTile
import com.typefree.ime.ui.components.AlignedSelectionGrid
import com.typefree.ime.ui.components.ContinuousRoundedCornerShape
import com.typefree.ime.ui.components.MochiGroupedCard
import com.typefree.ime.ui.components.SmoothDisclosure
import com.typefree.ime.ui.components.TypeFreeIcons
import com.typefree.ime.ui.components.TypeFreeSwitch
import com.typefree.ime.ui.components.rememberLocalModelRegistrySnapshot
import com.typefree.ime.ui.components.springPressScale
import com.typefree.ime.ui.screens.home.PlaygroundBottomSheet
import com.typefree.ime.ui.screens.home.SandboxPreviewDiff
import com.typefree.ime.ui.screens.insights.InsightsScreen
import com.typefree.ime.ui.search.SettingAnchorId
import com.typefree.ime.ui.search.SettingsSearchIconButton
import com.typefree.ime.ui.search.settingSearchAnchor
import com.typefree.ime.ui.theme.LocalTypeFreeKeyboardPalette
import com.typefree.ime.ui.theme.TypeFreeAmber
import com.typefree.ime.ui.theme.TypeFreeEmerald
import com.typefree.ime.ui.theme.TypeFreeEmeraldLight
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

data class ProductivityStats(
    val totalPolishedChars: Int,
    val voiceInputCount: Int,
    val savedMinutes: Double,
    val avgLatencyMs: Long
)

object SetupStatsHelper {

    /**
     * Computes cumulative dictation metrics from user history records.
     * Assumes ~40 chars/min mobile thumb typing speed vs actual speaking duration.
     */
    fun computeProductivityStats(history: List<HistoryRecord>): ProductivityStats {
        if (history.isEmpty()) {
            return ProductivityStats(
                totalPolishedChars = 0,
                voiceInputCount = 0,
                savedMinutes = 0.0,
                avgLatencyMs = 0L
            )
        }

        val totalChars = history.sumOf { it.polishedText.length }
        val count = history.size
        val savedMin = history.sumOf { record ->
            val chars = record.polishedText.length
            if (chars <= 0) {
                0.0
            } else {
                val manualTypingMinutes = chars / 40.0
                val voiceMinutes = if (record.durationMs > 0L) {
                    record.durationMs / 60_000.0
                } else {
                    chars / 160.0
                }
                (manualTypingMinutes - voiceMinutes).coerceAtLeast(0.0)
            }
        }

        val latencies = history.mapNotNull { it.latencyMs.takeIf { ms -> ms > 0L } }
        val avgLatency = if (latencies.isNotEmpty()) {
            latencies.average().toLong()
        } else {
            0L
        }

        return ProductivityStats(
            totalPolishedChars = totalChars,
            voiceInputCount = count,
            savedMinutes = savedMin,
            avgLatencyMs = avgLatency
        )
    }

    fun formatCharCount(chars: Int, lang: AppLang = AppLang.ZH_CN): String {
        return if (lang == AppLang.EN) {
            if (chars >= 10_000) {
                String.format(Locale.US, "%.1fk", chars / 1_000.0)
            } else {
                String.format(Locale.US, "%,d", chars)
            }
        } else if (chars >= 10_000) {
            String.format(Locale.US, "%.1fw", chars / 10_000.0)
        } else {
            String.format(Locale.US, "%,d", chars)
        }
    }

    fun formatSavedMinutes(minutes: Double): String {
        return when {
            minutes <= 0.0 -> "0"
            minutes < 10.0 -> String.format(Locale.US, "%.1f", minutes)
            else -> String.format(Locale.US, "%.0f", minutes)
        }
    }

    /**
     * Unified readiness check delegating to [OfflineRouteBridge.resolveReadiness] so cloud BYOK,
     * hybrid offline ASR + cloud polish, pure offline, and raw-only degraded states stay consistent.
     */
    fun resolveReadiness(
        settings: AppSettings,
        registrySnapshot: LocalModelRegistrySnapshot = LocalModelRegistrySnapshot(),
        isNetworkAvailable: Boolean = false
    ): ReadinessState {
        return OfflineRouteBridge.resolveReadiness(
            settings = settings,
            registrySnapshot = registrySnapshot,
            isNetworkAvailable = isNetworkAvailable
        )
    }

    /**
     * Backward-compatible boolean readiness helper delegating to [resolveReadiness].
     *
     * Configuration presence is independent of the offline network policy: a configured
     * BYOK/cloud endpoint still counts as "ready" even when the offline build reports no network.
     */
    fun isApiConfigured(
        settings: AppSettings,
        registrySnapshot: LocalModelRegistrySnapshot = LocalModelRegistrySnapshot()
    ): Boolean {
        return resolveReadiness(settings, registrySnapshot, isNetworkAvailable = true) !is ReadinessState.NotReady
    }

    fun formatActivePipelineBadge(
        settings: AppSettings,
        registrySnapshot: LocalModelRegistrySnapshot = LocalModelRegistrySnapshot(),
        lang: AppLang = AppLang.ZH_CN
    ): String {
        val routeBadge = OfflineRouteBridge.formatBadgeForDictate(
            settings = settings,
            registrySnapshot = registrySnapshot
        )
        if (settings.offlineConfig.mode != OfflineMode.OFF &&
            (routeBadge.isPureOffline || routeBadge.isHybrid || resolveReadiness(settings, registrySnapshot) is ReadinessState.NotReady)
        ) {
            return if (lang == AppLang.EN) {
                when {
                    routeBadge.isPureOffline -> "On-Device Offline AI"
                    routeBadge.isHybrid -> "Hybrid · Local ASR + Cloud"
                    else -> routeBadge.shortLabel
                }
            } else {
                routeBadge.shortLabel
            }
        }
        return when (settings.pipelineMode) {
            PipelineMode.DUAL_STAGE -> {
                val sttShort = when (settings.sttConfig.protocol) {
                    SttProtocol.OPENAI_HTTP -> if (EndpointResolver.isDeepSeekAsrEndpoint(settings.sttConfig.baseUrl) ||
                        settings.sttConfig.presetId == "deepseek_asr"
                    ) {
                        "DeepSeek ASR"
                    } else {
                        settings.sttConfig.model.substringAfterLast('/').ifBlank { "STT" }
                    }
                    SttProtocol.ALIYUN_DASHSCOPE_WS -> AppStrings.pick(lang, "百炼流式", "Bailian WS", "百煉串流")
                    SttProtocol.VOLCENGINE_SAUC_WS -> AppStrings.pick(lang, "豆包流式", "Doubao WS", "豆包串流")
                    SttProtocol.GEMINI_LIVE_WS -> "Gemini Live"
                }
                if (settings.llmConfig.enabled) {
                    val llmShort = settings.llmConfig.model.substringAfterLast('/').ifBlank { "LLM" }
                    AppStrings.pick(lang, "双阶段 · $sttShort + $llmShort", "Dual · $sttShort + $llmShort", "雙階段 · $sttShort + $llmShort")
                } else if (settings.sttConfig.protocol == SttProtocol.GEMINI_LIVE_WS) {
                    AppStrings.pick(lang, "流式智能净写 · Gemini Live", "Live Dictate · Gemini Live", "串流智慧淨寫 · Gemini Live")
                } else {
                    AppStrings.pick(lang, "双阶段 · 仅 $sttShort", "STT Only · $sttShort", "雙階段 · 僅 $sttShort")
                }
            }

            PipelineMode.MULTIMODAL_DIRECT -> {
                val mmShort = settings.multimodalConfig.model.substringAfterLast('/').ifBlank {
                    AppStrings.pick(lang, "多模态", "Multimodal", "多模態")
                }
                AppStrings.pick(lang, "多模态 · $mmShort", "Multimodal · $mmShort", "多模態 · $mmShort")
            }
        }
    }

    /**
     * Pure helper to insert dictated text at cursor or replace selected span for Speak-to-Edit.
     * Returns updated (newText, newSelectionCursorIndex).
     */
    fun applySandboxInsertionOrReplacement(
        currentText: String,
        selectionStart: Int,
        selectionEnd: Int,
        outputText: String
    ): Pair<String, Int> {
        val safeMin = minOf(selectionStart, selectionEnd).coerceIn(0, currentText.length)
        val safeMax = maxOf(selectionStart, selectionEnd).coerceIn(0, currentText.length)
        val updated = buildString {
            append(currentText.substring(0, safeMin))
            append(outputText)
            append(currentText.substring(safeMax))
        }
        val newCursor = (safeMin + outputText.length).coerceIn(0, updated.length)
        return updated to newCursor
    }
}

private const val SAMPLE_PLAYGROUND_TEXT =
    "王总，明天下午三点那个项目评审会我可能赶不过去了，因为客户那边临时加了个 deep seek 接口联调需求，咱们能不能推迟到周四上午十点？"

private const val SAMPLE_PLAYGROUND_TEXT_EN =
    "Hey Sarah, I might not make tomorrow's 3 PM design review since the client just asked for an urgent Gemini API integration check — could we move it to Thursday at 10 AM?"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeSetupScreen(
    repository: AppRepository,
    aiEngine: AiPipelineEngine,
    onNavigateToTab: (Int) -> Unit,
    onNavigateToKeyboardScheme: () -> Unit = { onNavigateToTab(AppDestinations.TAB_KEYBOARD) },
    onNavigateToKeyboardGesture: () -> Unit = { onNavigateToTab(AppDestinations.TAB_KEYBOARD) },
    onOpenClipboardManager: () -> Unit = { onNavigateToTab(AppDestinations.TAB_GENERAL) },
    onNavigateToSettingsSubTab: (Int) -> Unit = { onNavigateToTab(AppDestinations.TAB_VOICE_AI) },
    onNavigateToVoiceAiSubTab: (Int) -> Unit = onNavigateToSettingsSubTab,
    onOpenOfflineModels: () -> Unit = { onNavigateToVoiceAiSubTab(AppDestinations.SUBTAB_VOICE_API) },
    initialOpenInsights: Boolean = false,
    onConsumeOpenInsights: () -> Unit = {}
) {
    val context = LocalContext.current
    val appLang = LocalAppLanguage.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val windowInfo = LocalWindowInfo.current
    val coroutineScope = rememberCoroutineScope()

    val settings by repository.settings.collectAsState()
    val history by repository.history.collectAsState()
    val clipboardItems by repository.clipboardItems.collectAsState()
    val statsRev by repository.dailyStatsRevision.collectAsState()
    val rimeDataManager = remember {
        runCatching { com.typefree.ime.TypeFreeApp.instance.rimeDataManager }.getOrNull()
    }
    val customSchemaSnap = if (rimeDataManager != null) {
        val st by rimeDataManager.customSchemaSnapshot.collectAsState()
        st
    } else {
        null
    }
    var showInsightsPage by rememberSaveable { mutableStateOf(initialOpenInsights) }
    LaunchedEffect(initialOpenInsights) {
        if (initialOpenInsights) {
            showInsightsPage = true
            onConsumeOpenInsights()
        }
    }
    var historyFilterDateKey by rememberSaveable { mutableStateOf<Int?>(null) }
    val weekSnapshot = remember(settings, history, statsRev, showInsightsPage) {
        repository.computeInsightsSnapshot(StatsTimeRange.DAYS_7)
    }
    val allSnapshot = remember(settings, history, statsRev, showInsightsPage) {
        repository.computeInsightsSnapshot(StatsTimeRange.ALL)
    }

    val a11yLiveConnected by TypeFreeBubbleController.isAccessibilityConnected.collectAsState()
    val forcePreviewVisible by TypeFreeBubbleController.forcePreviewVisible.collectAsState()
    val bubbleTemporarilyHidden by TypeFreeBubbleController.temporarilyHidden.collectAsState()

    // System & Bubble Permissions State (Lifecycle ON_RESUME + WindowFocus event-driven, no 1s polling loop)
    var hasMicPermission by remember {
        mutableStateOf(TypeFreeBubbleController.hasRecordAudioPermission(context))
    }
    var hasOverlayPermission by remember {
        mutableStateOf(TypeFreeBubbleController.hasOverlayPermission(context))
    }
    var isAccessibilityEnabled by remember {
        mutableStateOf(TypeFreeBubbleController.isAccessibilityEnabledInSettings(context))
    }
    var isImeEnabled by remember { mutableStateOf(checkImeEnabled(context)) }
    var isImeSelected by remember { mutableStateOf(checkImeSelected(context)) }
    var permissionDeniedOnce by remember { mutableStateOf(false) }
    var isPlaygroundSheetOpen by rememberSaveable { mutableStateOf(false) }
    var showHistoryPage by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = showHistoryPage) {
        showHistoryPage = false
        historyFilterDateKey = null
    }

    BackHandler(enabled = showInsightsPage) {
        showInsightsPage = false
    }

    if (showInsightsPage) {
        InsightsScreen(
            repository = repository,
            onBack = { showInsightsPage = false },
            onOpenHistoryForDate = { dateKey ->
                showInsightsPage = false
                historyFilterDateKey = dateKey
                showHistoryPage = true
            },
            onOpenPrivacySettings = {
                showInsightsPage = false
                onNavigateToTab(AppDestinations.TAB_GENERAL)
            },
            onOpenStylesSettings = {
                showInsightsPage = false
                onNavigateToVoiceAiSubTab(AppDestinations.SUBTAB_VOICE_AI_STYLE)
            },
            onOpenPlayground = {
                showInsightsPage = false
                isPlaygroundSheetOpen = true
            },
            onOpenApiUsage = {
                showInsightsPage = false
                onNavigateToVoiceAiSubTab(AppDestinations.SUBTAB_VOICE_API)
            }
        )
        return
    }

    if (showHistoryPage) {
        HistoryScreen(
            repository = repository,
            aiEngine = aiEngine,
            initialDateKey = historyFilterDateKey,
            onBack = {
                showHistoryPage = false
                historyFilterDateKey = null
            }
        )
        return
    }

    val registrySnapshot = rememberLocalModelRegistrySnapshot()
    val readiness = remember(settings, registrySnapshot) {
        SetupStatsHelper.resolveReadiness(settings, registrySnapshot)
    }
    val isApiReady = readiness !is ReadinessState.NotReady
    val isA11yReady = isAccessibilityEnabled || a11yLiveConnected

    fun refreshSystemReadiness() {
        hasMicPermission = TypeFreeBubbleController.hasRecordAudioPermission(context)
        hasOverlayPermission = TypeFreeBubbleController.hasOverlayPermission(context)
        isAccessibilityEnabled = TypeFreeBubbleController.isAccessibilityEnabledInSettings(context)
        isImeEnabled = checkImeEnabled(context)
        isImeSelected = checkImeSelected(context)
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshSystemReadiness()
                if (repository.settings.value.bubbleEnabled) {
                    TypeFreeBubbleController.syncBubbleService(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Refresh immediately whenever the host window regains focus (e.g. after system IME picker dialog closes)
    LaunchedEffect(windowInfo.isWindowFocused) {
        if (windowInfo.isWindowFocused) {
            refreshSystemReadiness()
        }
    }

    // Built-in Playground Audio Recorder & State
    val recorder = remember(context) { WavAudioRecorder(context.applicationContext) }
    var sandboxStreamSession by remember { mutableStateOf<StreamingAsrSession?>(null) }
    DisposableEffect(recorder) {
        onDispose {
            sandboxStreamSession?.cancel()
            sandboxStreamSession = null
            CoroutineScope(Dispatchers.IO).launch {
                recorder.cancelRecording()
            }
        }
    }

    val amplitudes by recorder.amplitudes.collectAsState()
    val elapsedMs by recorder.elapsedMs.collectAsState()

    val defaultSampleText = if (appLang == AppLang.EN) SAMPLE_PLAYGROUND_TEXT_EN else SAMPLE_PLAYGROUND_TEXT
    var sandboxValue by remember(appLang == AppLang.EN) {
        mutableStateOf(
            TextFieldValue(
                text = defaultSampleText,
                selection = TextRange(defaultSampleText.length)
            )
        )
    }
    var lastDictatedBaseline by remember(appLang == AppLang.EN) { mutableStateOf<String?>(defaultSampleText) }
    var undoSnapshot by remember { mutableStateOf<TextFieldValue?>(null) }
    var sandboxManualIntent by rememberSaveable { mutableStateOf(VoiceIntentMode.DICTATE) }

    var isRecording by remember { mutableStateOf(false) }
    var processingStage by remember { mutableStateOf<PipelineStage?>(null) }
    var sandboxDiff by remember { mutableStateOf<SandboxPreviewDiff?>(null) }
    var sandboxError by remember { mutableStateOf<String?>(null) }
    var autoLearnedBanner by remember { mutableStateOf<String?>(null) }
    var copyFeedback by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (!granted) {
            permissionDeniedOnce = true
        } else {
            sandboxError = null
        }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    val selMin = minOf(sandboxValue.selection.start, sandboxValue.selection.end)
        .coerceIn(0, sandboxValue.text.length)
    val selMax = maxOf(sandboxValue.selection.start, sandboxValue.selection.end)
        .coerceIn(0, sandboxValue.text.length)
    val selectedText = if (selMax > selMin) sandboxValue.text.substring(selMin, selMax) else ""
    val effectiveSandboxIntent = if (selectedText.isNotBlank()) {
        VoiceIntentMode.SPEAK_TO_EDIT
    } else {
        sandboxManualIntent
    }

    val (activeStyle, isAutoStyle) = remember(settings) {
        repository.resolveActiveStyle(context.packageName)
    }

    LaunchedEffect(
        settings.pipelineMode,
        settings.sttConfig.protocol,
        settings.sttConfig.apiKey,
        settings.sttConfig.baseUrl
    ) {
        runCatching {
            aiEngine.prewarmLiveStreamingIfNeeded(settings)
            aiEngine.prewarmEndpoints(settings)
        }
    }

    val hasAnySetupIssue = !hasMicPermission ||
        !isImeEnabled ||
        !isImeSelected ||
        readiness is ReadinessState.NotReady ||
        settings.pendingOfflineRestore != null

    val activeSchemeSubtitle = remember(
        settings.inputScheme,
        settings.doublePinyinLayout,
        settings.fuzzyPinyinConfig,
        customSchemaSnap,
        appLang
    ) {
        val base = if (settings.inputScheme == InputScheme.RIME_CUSTOM) {
            customSchemaSnap?.customSchemaName?.takeIf { it.isNotBlank() }
                ?: customSchemaSnap?.activeCustomSchemaId?.takeIf { it.isNotBlank() }
                ?: AppStrings.inputSchemeLabel(settings.inputScheme, appLang, settings.doublePinyinLayout)
        } else {
            AppStrings.inputSchemeLabel(settings.inputScheme, appLang, settings.doublePinyinLayout)
        }
        val supportsFuzzy = settings.inputScheme == InputScheme.RIME_PINYIN ||
            settings.inputScheme == InputScheme.RIME_T9_PINYIN ||
            settings.inputScheme == InputScheme.RIME_DOUBLE_PINYIN_FLYPY
        if (supportsFuzzy && settings.fuzzyPinyinConfig.hasActiveRule) {
            "$base · ${AppStrings.pick(appLang, "模糊音", "Fuzzy", "模糊音")}"
        } else {
            base
        }
    }

    val activeStyleSubtitle = remember(activeStyle, isAutoStyle, appLang) {
        val styleName = AppStrings.toneStyleName(activeStyle, appLang)
        val suffix = if (isAutoStyle) AppStrings.pick(appLang, " · 自动", " · Auto", " · 自動") else ""
        "${activeStyle.emoji} $styleName$suffix"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Minimalist Brand Bar (LogoMark + Bold TypeFree + API Readiness Capsule)
        TopBrandBar(
            settings = settings,
            registrySnapshot = registrySnapshot,
            readiness = readiness,
            onClickApiCapsule = {
                onNavigateToVoiceAiSubTab(AppDestinations.SUBTAB_VOICE_API)
            }
        )

        // 2. Self-Healing Repair Banner (completely hidden when all ready; auto-surfaces on top when action is needed)
        if (hasAnySetupIssue) {
            KeyboardSetupWizardCard(
                hasMicPermission = hasMicPermission,
                permissionDeniedOnce = permissionDeniedOnce,
                isImeEnabled = isImeEnabled,
                isImeSelected = isImeSelected,
                readiness = readiness,
                hasPendingOfflineRestore = settings.pendingOfflineRestore != null,
                isAccessibilityReady = isA11yReady,
                onRequestMic = {
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
                onOpenAppSettings = {
                    openAppPermissionSettings(context)
                },
                onOpenImeSettings = {
                    openSystemImeSettings(context)
                },
                onShowImePicker = {
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    if (!isImeEnabled) {
                        openSystemImeSettings(context)
                    } else {
                        imm?.showInputMethodPicker()
                    }
                },
                onOpenApiConfig = {
                    onNavigateToVoiceAiSubTab(AppDestinations.SUBTAB_VOICE_API)
                },
                onOpenOfflineModels = onOpenOfflineModels,
                onOpenAccessibility = {
                    TypeFreeBubbleController.openAccessibilitySettings(context)
                }
            )
        }

        // 3. Hero 7-Day Dual-Core Input Overview Card (7-Day Keyboard + Voice Chart + Compact 3 Metrics)
        HeroMetricsCard(
            weekSnapshot = weekSnapshot,
            allSnapshot = allSnapshot,
            onClickOpenInsights = { showInsightsPage = true },
            onClickOpenHistory = {
                historyFilterDateKey = null
                showHistoryPage = true
            }
        )

        // 4. 2x2 High-Frequency Quick Tiles Grid
        HomeQuickTilesGrid(
            schemeSubtitle = activeSchemeSubtitle,
            styleSubtitle = activeStyleSubtitle,
            gestureSubtitle = tr("26/9 键上滑与长按", "26/9-key swipe & long-press", "26/9 鍵上滑與長按"),
            clipboardSubtitle = tr(
                "${settings.snippets.size} 条常用语 · ${clipboardItems.size} 条剪贴",
                "${settings.snippets.size} phrases · ${clipboardItems.size} clips",
                "${settings.snippets.size} 條常用語 · ${clipboardItems.size} 條剪貼"
            ),
            onClickScheme = onNavigateToKeyboardScheme,
            onClickStyle = { onNavigateToVoiceAiSubTab(AppDestinations.SUBTAB_VOICE_AI_STYLE) },
            onClickGesture = onNavigateToKeyboardGesture,
            onClickClipboard = onOpenClipboardManager
        )

        // 5. Bottom Combined Compact Card (Floating Voice Bubble + Quick Typing / Voice Sandbox)
        BottomVoiceAndSandboxCard(
            showFloatingBubbleRow = true,
            bubbleEnabled = settings.bubbleEnabled,
            forcePreviewVisible = forcePreviewVisible,
            temporarilyHidden = bubbleTemporarilyHidden,
            hasMicPermission = hasMicPermission,
            hasOverlayPermission = hasOverlayPermission,
            isAccessibilityReady = isA11yReady,
            onToggleBubbleEnabled = { enabled ->
                if (enabled) {
                    TypeFreeBubbleController.setTemporarilyHidden(false)
                }
                repository.updateSettings { it.copy(bubbleEnabled = enabled) }
                if (enabled && !TypeFreeBubbleController.hasOverlayPermission(context)) {
                    Toast.makeText(
                        context,
                        AppStrings.pick(
                            appLang,
                            "请授予「悬浮窗显示权限」以启用跨应用悬浮声波球",
                            "Grant Display over other apps permission to enable the Floating Voice Bubble",
                            "請授予「懸浮視窗顯示權限」以啟用跨應用懸浮聲波球"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                    TypeFreeBubbleController.openOverlayPermissionSettings(context)
                } else {
                    if (enabled &&
                        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    TypeFreeBubbleController.syncBubbleService(context)
                }
            },
            onToggleForcePreview = { preview ->
                if (preview) {
                    if (!TypeFreeBubbleController.hasOverlayPermission(context)) {
                        Toast.makeText(
                            context,
                            AppStrings.pick(
                                appLang,
                                "请先开启「悬浮窗权限」后再预览屏幕悬浮球",
                                "Enable Display over other apps permission first to preview the floating bubble",
                                "請先開啟「懸浮視窗權限」後再預覽螢幕懸浮球"
                            ),
                            Toast.LENGTH_SHORT
                        ).show()
                        TypeFreeBubbleController.openOverlayPermissionSettings(context)
                    } else {
                        if (!settings.bubbleEnabled) {
                            repository.updateSettings { it.copy(bubbleEnabled = true) }
                        }
                        TypeFreeBubbleController.setForcePreviewVisible(true)
                        TypeFreeBubbleController.syncBubbleService(context)
                    }
                } else {
                    TypeFreeBubbleController.setForcePreviewVisible(false)
                }
            },
            onGrantMic = {
                if (permissionDeniedOnce) {
                    openAppPermissionSettings(context)
                } else {
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            onGrantOverlay = {
                TypeFreeBubbleController.openOverlayPermissionSettings(context)
            },
            onOpenAccessibility = {
                TypeFreeBubbleController.openAccessibilitySettings(context)
            },
            onRestoreTemporarilyHidden = {
                TypeFreeBubbleController.setTemporarilyHidden(false)
                TypeFreeBubbleController.syncBubbleService(context)
            },
            onOpenPlayground = { isPlaygroundSheetOpen = true }
        )

        Spacer(modifier = Modifier.height(10.dp))
    }

    if (isPlaygroundSheetOpen) {
        PlaygroundBottomSheet(
            sandboxValue = sandboxValue,
            onSandboxValueChange = { updatedValue ->
                val prevText = sandboxValue.text
                sandboxValue = updatedValue
                val baseline = lastDictatedBaseline
                if (baseline != null && updatedValue.text != prevText && updatedValue.text != baseline) {
                    val learned = repository.learnCorrectionFromDiff(baseline, updatedValue.text)
                    if (learned != null) {
                        lastDictatedBaseline = updatedValue.text
                        autoLearnedBanner = AppStrings.pick(
                            appLang,
                            "已自动学习改错词条：「${learned.term}」已加入个人词典！",
                            "Auto-learned correction: \"${learned.term}\" added to personal dictionary!",
                            "已自動學習改錯詞條：「${learned.term}」已加入個人詞典！"
                        )
                    }
                }
            },
            effectiveIntent = effectiveSandboxIntent,
            manualIntent = sandboxManualIntent,
            onSelectManualIntent = { mode -> sandboxManualIntent = mode },
            translateTarget = settings.activeTranslateTarget,
            activeStyleLabel = "${activeStyle.emoji} ${AppStrings.toneStyleName(activeStyle, appLang)}" +
                if (isAutoStyle) tr(" · 自动", " · Auto", " · 自動") else "",
            selectedLength = selectedText.length,
            undoAvailable = undoSnapshot != null,
            copyFeedback = copyFeedback,
            autoLearnedBanner = autoLearnedBanner,
            isRecording = isRecording,
            processingStage = processingStage,
            amplitudes = amplitudes,
            elapsedMs = elapsedMs,
            sandboxError = sandboxError,
            isApiReady = isApiReady,
            sandboxDiff = sandboxDiff,
            onOpenStyles = {
                isPlaygroundSheetOpen = false
                onNavigateToVoiceAiSubTab(AppDestinations.SUBTAB_VOICE_AI_STYLE)
            },
            onOpenApiConfig = {
                isPlaygroundSheetOpen = false
                onNavigateToVoiceAiSubTab(AppDestinations.SUBTAB_VOICE_API)
            },
            onOpenDictionary = {
                isPlaygroundSheetOpen = false
                onNavigateToVoiceAiSubTab(AppDestinations.SUBTAB_VOICE_MAIN)
            },
            onSelectSamplePhrase = {
                undoSnapshot = sandboxValue
                val text = sandboxValue.text.ifBlank { defaultSampleText }
                val targetSpan = if (appLang == AppLang.EN) {
                    "I might not make tomorrow's 3 PM design review"
                } else {
                    "明天下午三点那个项目评审会我可能赶不过去了"
                }
                val idx = text.indexOf(targetSpan)
                sandboxValue = if (idx >= 0) {
                    TextFieldValue(
                        text = text,
                        selection = TextRange(idx, idx + targetSpan.length)
                    )
                } else {
                    TextFieldValue(
                        text = defaultSampleText,
                        selection = TextRange(0, defaultSampleText.length)
                    )
                }
                lastDictatedBaseline = sandboxValue.text
                sandboxError = null
            },
            onResetSample = {
                undoSnapshot = sandboxValue
                sandboxValue = TextFieldValue(
                    text = defaultSampleText,
                    selection = TextRange(defaultSampleText.length)
                )
                lastDictatedBaseline = defaultSampleText
                autoLearnedBanner = null
                sandboxError = null
            },
            onUndo = {
                undoSnapshot?.let { prev ->
                    sandboxValue = prev
                    undoSnapshot = null
                }
            },
            onCopy = {
                copyToClipboard(context, sandboxValue.text)
                copyFeedback = true
                coroutineScope.launch {
                    delay(1800L)
                    copyFeedback = false
                }
            },
            onClear = {
                undoSnapshot = sandboxValue
                sandboxValue = TextFieldValue("")
                lastDictatedBaseline = null
                sandboxDiff = null
                sandboxError = null
            },
            onStartRecording = {
                sandboxError = null
                if (!recorder.hasRecordPermission()) {
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    sandboxError = AppStrings.pick(
                        appLang,
                        "请先授予麦克风录音权限后再试",
                        "Please grant microphone permission first",
                        "請先授予麥克風錄音權限後再試"
                    )
                    return@PlaygroundBottomSheet
                }
                if (!SetupStatsHelper.isApiConfigured(settings, registrySnapshot)) {
                    sandboxError = AppStrings.pick(
                        appLang,
                        "尚未配置云端 API 或启用本机离线模型，请前往「模型与 API」完成配置",
                        "No cloud API or offline model configured yet — open Models & API to set up",
                        "尚未設定雲端 API 或啟用本機離線模型，請前往「模型與 API」完成設定"
                    )
                    return@PlaygroundBottomSheet
                }
                sandboxStreamSession?.cancel()
                val liveSession = aiEngine.openLiveStreamingSession(settings)
                recorder.startRecording(
                    scope = coroutineScope,
                    onStreamChunk = if (liveSession != null) {
                        { pcm -> liveSession.sendPcmFrame(pcm) }
                    } else {
                        null
                    },
                    pauseMediaPlayback = settings.pauseMediaWhileRecording,
                    whisperMode = settings.whisperModeEnabled
                )
                    .onSuccess {
                        sandboxStreamSession = liveSession
                        isRecording = true
                        coroutineScope.launch {
                            aiEngine.prewarmEndpoints(settings)
                        }
                    }
                    .onFailure { err ->
                        liveSession?.cancel()
                        sandboxError = err.message ?: AppStrings.pick(
                            appLang,
                            "无法启动麦克风录音",
                            "Unable to start microphone recording",
                            "無法啟動麥克風錄音"
                        )
                    }
            },
            onCancelRecording = {
                sandboxStreamSession?.cancel()
                sandboxStreamSession = null
                coroutineScope.launch {
                    recorder.cancelRecording()
                    isRecording = false
                }
            },
            onStopAndProcess = {
                val capturedSnapshot = sandboxValue
                val cMin = minOf(capturedSnapshot.selection.start, capturedSnapshot.selection.end)
                    .coerceIn(0, capturedSnapshot.text.length)
                val cMax = maxOf(capturedSnapshot.selection.start, capturedSnapshot.selection.end)
                    .coerceIn(0, capturedSnapshot.text.length)
                val capturedSelection = if (cMax > cMin) {
                    capturedSnapshot.text.substring(cMin, cMax)
                } else {
                    ""
                }
                val capturedBefore = capturedSnapshot.text.substring(0, cMin)
                val capturedIntent = if (capturedSelection.isNotBlank()) {
                    VoiceIntentMode.SPEAK_TO_EDIT
                } else {
                    sandboxManualIntent
                }

                val liveSession = sandboxStreamSession
                sandboxStreamSession = null

                coroutineScope.launch {
                    isRecording = false
                    val recorded = recorder.stopRecording().getOrElse { err ->
                        liveSession?.cancel()
                        sandboxError = err.message ?: AppStrings.pick(
                            appLang,
                            "录音时间过短或未采集到声音",
                            "Recording too short or no audio captured",
                            "錄音時間過短或未擷取到聲音"
                        )
                        return@launch
                    }

                    var preTranscribed: String? = null
                    var tailWaitMs = 0L
                    if (liveSession != null) {
                        processingStage = PipelineStage.TRANSCRIBING_STT
                        val tailStart = System.currentTimeMillis()
                        val streamRes = liveSession.finishAndAwaitFinal()
                        tailWaitMs = (System.currentTimeMillis() - tailStart).coerceAtLeast(0L)
                        val candidate = streamRes.getOrNull()?.trim().orEmpty()
                        if (candidate.isNotEmpty() && !AiPipelineEngine.isHallucinatedSilence(candidate)) {
                            preTranscribed = candidate
                        }
                    }

                    if (preTranscribed == null && !recorded.hasValidSpeech) {
                        liveSession?.cancel()
                        processingStage = null
                        sandboxError = AppStrings.pick(
                            appLang,
                            "未检测到清晰说话声，请靠近麦克风重试",
                            "No clear speech detected — please speak closer to the mic",
                            "未偵測到清晰說話聲，請靠近麥克風重試"
                        )
                        return@launch
                    }

                    processingStage = when {
                        settings.pipelineMode == PipelineMode.MULTIMODAL_DIRECT -> PipelineStage.MULTIMODAL_PROCESSING
                        preTranscribed != null -> PipelineStage.POLISHING_LLM
                        else -> PipelineStage.TRANSCRIBING_STT
                    }
                    sandboxError = null

                    val (resolvedStyle, _) = repository.resolveActiveStyle(context.packageName)
                    val pipelineResult = aiEngine.processVoiceAudio(
                        wavFile = recorded.wavFile,
                        settings = settings,
                        activeStyle = resolvedStyle,
                        targetAppName = "TypeFree 沙盒",
                        selectedText = capturedSelection,
                        surroundingBeforeCursor = capturedBefore,
                        intentMode = capturedIntent,
                        translateTargetLanguage = settings.activeTranslateTarget,
                        preTranscribedText = preTranscribed,
                        sttTailWaitMs = tailWaitMs,
                        onStageChanged = { stage ->
                            processingStage = stage
                        }
                    )
                    processingStage = null

                    pipelineResult.onSuccess { exec ->
                        runCatching { aiEngine.prewarmLiveStreamingIfNeeded(settings) }
                        undoSnapshot = capturedSnapshot
                        val (newText, newCursor) = SetupStatsHelper.applySandboxInsertionOrReplacement(
                            currentText = capturedSnapshot.text,
                            selectionStart = cMin,
                            selectionEnd = cMax,
                            outputText = exec.finalOutput
                        )
                        sandboxValue = TextFieldValue(
                            text = newText,
                            selection = TextRange(newCursor)
                        )
                        lastDictatedBaseline = newText
                        sandboxDiff = SandboxPreviewDiff(
                            intentMode = capturedIntent,
                            originalSelection = capturedSelection,
                            rawTranscript = exec.rawTranscript,
                            polishedOutput = exec.finalOutput,
                            latencyMs = exec.latencyMs,
                            modeSummary = exec.modeSummary
                        )
                        if (settings.inputStatsEnabled && !settings.manualIncognitoMode) {
                            repository.dailyStatsStore.recordTokenUsage(
                                usage = exec.tokenUsage,
                                modelName = exec.modelName,
                                featureKey = TokenFeatureKeys.fromVoiceIntent(
                                    intent = capturedIntent,
                                    isMultimodalAudio = settings.pipelineMode == PipelineMode.MULTIMODAL_DIRECT
                                ),
                                enabled = true,
                                incognito = false
                            )
                        }
                        val sandboxTrace = VoiceLatencyTraceAssembler.assemble(
                            micInitMs = 0L,
                            recordingDurationMs = recorded.durationMs,
                            firstPartialMs = 0L,
                            hadStreamingSession = exec.usedStreamingAsr,
                            stopIoMs = 12L,
                            commitMs = 4L,
                            measuredPostReleaseMs = exec.latencyMs,
                            exec = exec,
                            hostAppName = "沙盒"
                        )
                        repository.addHistory(
                            HistoryRecord(
                                targetAppName = "TypeFree 沙盒",
                                targetPackage = context.packageName,
                                styleName = resolvedStyle.name,
                                isSpeakToEdit = capturedIntent == VoiceIntentMode.SPEAK_TO_EDIT,
                                intentMode = capturedIntent,
                                translateTargetLanguage = if (capturedIntent == VoiceIntentMode.TRANSLATE) {
                                    settings.activeTranslateTarget
                                } else {
                                    ""
                                },
                                originalSelectedText = capturedSelection,
                                rawTranscript = exec.rawTranscript,
                                polishedText = exec.finalOutput,
                                durationMs = recorded.durationMs,
                                latencyMs = sandboxTrace.postReleaseTotalMs,
                                modeLabel = exec.modeSummary,
                                audioFilePath = recorded.wavFile.absolutePath,
                                executionSource = exec.executionSource.name,
                                voiceTrace = sandboxTrace
                            )
                        )
                    }.onFailure { err ->
                        sandboxError = err.message ?: "语音处理请求失败，请检查网络或 API 配置"
                    }
                }
            },
            onDismiss = { isPlaygroundSheetOpen = false }
        )
    }
}

@Composable
private fun TopBrandBar(
    settings: AppSettings,
    registrySnapshot: LocalModelRegistrySnapshot,
    readiness: ReadinessState,
    onClickApiCapsule: () -> Unit
) {
    val appLang = LocalAppLanguage.current
    val isFullReady = readiness is ReadinessState.Ready
    val capsuleAccent = if (isFullReady) TypeFreeEmerald else TypeFreeAmber
    val capsuleLabel = when (readiness) {
        is ReadinessState.Ready -> SetupStatsHelper.formatActivePipelineBadge(settings, registrySnapshot, appLang)
        is ReadinessState.DegradedRawOnly -> if (appLang == AppLang.EN) "Raw ASR Only" else readiness.badge.shortLabel
        is ReadinessState.NotReady -> tr("配置模型 / API", "Setup AI / Offline", "設定模型 / API")
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = TypeFreeIcons.LogoMark,
                    contentDescription = "TypeFree",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(19.dp)
                )
            }

            Text(
                text = "TypeFree",
                fontSize = 21.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                softWrap = false
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Right Custom API / Offline Engine Status Capsule + Lightweight Search Entry
        Row(
            modifier = Modifier.weight(1f, fill = false),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                onClick = onClickApiCapsule,
                modifier = Modifier.weight(1f, fill = false),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.dp,
                    capsuleAccent.copy(alpha = if (isFullReady) 0.45f else 0.6f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(capsuleAccent)
                    )
                    Text(
                        text = capsuleLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            SettingsSearchIconButton()
        }
    }
}

private data class SevenDayDualPoint(
    val dayLabel: String,
    val keyChars: Int,
    val voiceChars: Int,
    val isToday: Boolean
) {
    val totalChars: Int get() = keyChars + voiceChars
}

@Composable
private fun HeroMetricsCard(
    weekSnapshot: InsightsSnapshot,
    allSnapshot: InsightsSnapshot,
    onClickOpenInsights: () -> Unit,
    onClickOpenHistory: () -> Unit = {}
) {
    val appLang = LocalAppLanguage.current
    val streakDays = allSnapshot.streakDays
    val hasMeasuredWpm = weekSnapshot.hasMeasuredWpm || allSnapshot.hasMeasuredWpm
    val displayWpm = if (weekSnapshot.hasMeasuredWpm) weekSnapshot.averageWpm else allSnapshot.averageWpm
    val displayMultiplier = if (weekSnapshot.hasMeasuredWpm) weekSnapshot.speedMultiplier else allSnapshot.speedMultiplier
    val wpmPillText = when {
        !hasMeasuredWpm -> null
        displayMultiplier > 1.05f -> String.format(
            Locale.US,
            tr("%d 字/分 · %.1fx", "%d cpm · %.1fx", "%d 字/分 · %.1fx"),
            displayWpm,
            displayMultiplier
        )
        else -> tr("$displayWpm 字/分", "$displayWpm cpm", "$displayWpm 字/分")
    }

    val isDark = LocalTypeFreeKeyboardPalette.current.isDark
    val keySeriesColor = MaterialTheme.colorScheme.primary
    val voiceSeriesColor = if (isDark) TypeFreeEmeraldLight else TypeFreeEmerald

    val todayLabel = tr("今天", "Today", "今天")
    val chartPoints = remember(weekSnapshot.heatmapDays, weekSnapshot.mini7DayChars, todayLabel) {
        buildSevenDayDualPoints(
            heatmapDays = weekSnapshot.heatmapDays,
            mini7DayFallback = weekSnapshot.mini7DayChars,
            todayLabel = todayLabel
        )
    }

    MochiGroupedCard(
        modifier = Modifier.settingSearchAnchor(SettingAnchorId.HOME_INSIGHTS_OVERVIEW, cornerRadius = 20.dp),
        cornerRadius = 20.dp
    ) {
        // Header Row: Title + Streak Pill on left; History › & Insights › on right
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = tr("近 7 天输入概览", "7-Day Overview", "近 7 天輸入概覽"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (streakDays > 0) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = TypeFreeAmber.copy(alpha = 0.14f),
                        border = BorderStroke(0.8.dp, TypeFreeAmber.copy(alpha = 0.36f))
                    ) {
                        Text(
                            text = tr("连续 $streakDays 天", "${streakDays}d streak", "連續 $streakDays 天"),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = TypeFreeAmber,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = tr("语音历史 ›", "History ›", "語音歷史 ›"),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onClickOpenHistory)
                        .padding(horizontal = 4.dp, vertical = 3.dp)
                )
                Text(
                    text = tr("统计手账 ›", "Insights ›", "統計手帳 ›"),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = voiceSeriesColor,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onClickOpenInsights)
                        .padding(horizontal = 4.dp, vertical = 3.dp)
                )
            }
        }

        // Real 7-day Keyboard + Voice dual-series Canvas chart (clickable -> InsightsScreen)
        val chartInteraction = remember { MutableInteractionSource() }
        Surface(
            onClick = onClickOpenInsights,
            interactionSource = chartInteraction,
            modifier = Modifier
                .fillMaxWidth()
                .springPressScale(interactionSource = chartInteraction),
            shape = ContinuousRoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Slim Legend + Right-aligned Live WPM / Speed Multiplier
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(keySeriesColor)
                            )
                            Text(
                                text = tr("键盘打字", "Typing", "鍵盤打字"),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(voiceSeriesColor)
                            )
                            Text(
                                text = tr("语音净写", "Voice", "語音淨寫"),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    if (wpmPillText != null) {
                        Text(
                            text = wpmPillText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                SevenDayDualActivityChart(
                    points = chartPoints,
                    keyBarColor = keySeriesColor,
                    voiceBarColor = voiceSeriesColor,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 3-Column Compact Metrics Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HeroMiniStatBox(
                label = tr("键盘字数", "Typed", "鍵盤字數"),
                value = SetupStatsHelper.formatCharCount(weekSnapshot.keyChars, appLang),
                unit = tr("字", "chars", "字"),
                accentDotColor = keySeriesColor,
                modifier = Modifier.weight(1f)
            )
            HeroMiniStatBox(
                label = tr("语音净写", "Voice", "語音淨寫"),
                value = SetupStatsHelper.formatCharCount(weekSnapshot.voiceChars, appLang),
                unit = tr("字", "chars", "字"),
                accentDotColor = voiceSeriesColor,
                modifier = Modifier.weight(1f)
            )
            HeroMiniStatBox(
                label = tr("累计省时", "Time Saved", "累計省時"),
                value = allSnapshot.savedMinutes.toString(),
                unit = tr("分钟", "min", "分鐘"),
                modifier = Modifier.weight(1f)
            )
        }

        val learnedLinks = allSnapshot.personalBigramCount + allSnapshot.personalTrigramCount
        if (allSnapshot.autoLearnedDictCount > 0 || learnedLinks > 0) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = TypeFreeEmerald.copy(alpha = 0.08f)
            ) {
                Text(
                    text = tr(
                        "✦ 已沉淀 ${allSnapshot.autoLearnedDictCount} 条纠错词 · ${SetupStatsHelper.formatCharCount(learnedLinks, appLang)} 条连词记忆",
                        "✦ Learned ${allSnapshot.autoLearnedDictCount} words · ${SetupStatsHelper.formatCharCount(learnedLinks, appLang)} phrase links",
                        "✦ 已沉澱 ${allSnapshot.autoLearnedDictCount} 條糾錯詞 · ${SetupStatsHelper.formatCharCount(learnedLinks, appLang)} 條連詞記憶"
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = TypeFreeEmerald,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

private fun buildSevenDayDualPoints(
    heatmapDays: List<HeatmapDayCell>,
    mini7DayFallback: List<Int>,
    todayLabel: String
): List<SevenDayDualPoint> {
    if (heatmapDays.isNotEmpty()) {
        val tail = heatmapDays.takeLast(7)
        val padCount = (7 - tail.size).coerceAtLeast(0)
        val padded = List(padCount) {
            SevenDayDualPoint(dayLabel = "", keyChars = 0, voiceChars = 0, isToday = false)
        }
        val mapped = tail.mapIndexed { idx, cell ->
            val isLast = idx == tail.lastIndex
            val label = if (isLast) {
                todayLabel
            } else {
                val month = (cell.dateKey % 10000) / 100
                val day = cell.dateKey % 100
                if (month in 1..12 && day in 1..31) "$month/$day" else ""
            }
            SevenDayDualPoint(
                dayLabel = label,
                keyChars = cell.keyChars.coerceAtLeast(0),
                voiceChars = cell.voiceChars.coerceAtLeast(0),
                isToday = isLast
            )
        }
        return padded + mapped
    }

    val tailValues = mini7DayFallback.takeLast(7).map { it.coerceAtLeast(0) }
    val normalized = List((7 - tailValues.size).coerceAtLeast(0)) { 0 } + tailValues
    return normalized.mapIndexed { idx, total ->
        SevenDayDualPoint(
            dayLabel = if (idx == 6) todayLabel else "",
            keyChars = total,
            voiceChars = 0,
            isToday = idx == 6
        )
    }
}

@Composable
private fun SevenDayDualActivityChart(
    points: List<SevenDayDualPoint>,
    keyBarColor: Color,
    voiceBarColor: Color,
    modifier: Modifier = Modifier
) {
    val safePoints = remember(points) {
        val tail = points.takeLast(7)
        if (tail.size == 7) tail
        else List(7 - tail.size) { SevenDayDualPoint("", 0, 0, false) } + tail
    }
    val maxTotal = remember(safePoints) {
        safePoints.maxOfOrNull { it.totalChars }?.coerceAtLeast(1) ?: 1
    }
    val animatedFractions = safePoints.mapIndexed { idx, pt ->
        val target = if (pt.totalChars <= 0) 0f else (pt.totalChars.toFloat() / maxTotal.toFloat()).coerceIn(0.12f, 1f)
        val animated by animateFloatAsState(
            targetValue = target,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 360f),
            label = "dualDayBar_$idx"
        )
        animated
    }

    val baselineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
    val guideLineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f)
    val emptyPillColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
        ) {
            if (size.width <= 1f || size.height <= 1f) return@Canvas
            val count = 7
            val colWidth = size.width / count
            val barWidth = (colWidth * 0.42f).coerceIn(10.dp.toPx(), 18.dp.toPx())
            val baselineY = size.height - 1.dp.toPx()
            val chartTop = 4.dp.toPx()
            val usableHeight = (baselineY - chartTop).coerceAtLeast(12.dp.toPx())
            val minActiveHeight = 8.dp.toPx()
            val emptyBarHeight = 4.dp.toPx()
            val stackGap = 1.5.dp.toPx()
            val minSegmentHeight = 4.dp.toPx()
            val barRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

            // Midpoint subtle reference line & bottom baseline
            drawLine(
                color = guideLineColor,
                start = Offset(0f, chartTop + usableHeight * 0.5f),
                end = Offset(size.width, chartTop + usableHeight * 0.5f),
                strokeWidth = 1.dp.toPx()
            )
            drawLine(
                color = baselineColor,
                start = Offset(0f, baselineY),
                end = Offset(size.width, baselineY),
                strokeWidth = 1.dp.toPx()
            )

            for (i in 0 until count) {
                val pt = safePoints[i]
                val frac = animatedFractions[i]
                val x = i * colWidth + (colWidth - barWidth) / 2f

                if (pt.totalChars <= 0) {
                    drawRoundRect(
                        color = emptyPillColor,
                        topLeft = Offset(x, baselineY - emptyBarHeight),
                        size = Size(barWidth, emptyBarHeight),
                        cornerRadius = CornerRadius(emptyBarHeight / 2f, emptyBarHeight / 2f)
                    )
                    continue
                }

                val totalHeight = (minActiveHeight + (usableHeight - minActiveHeight) * frac)
                    .coerceAtMost(usableHeight)
                val keyColorResolved = keyBarColor.copy(alpha = if (pt.isToday) 0.92f else 0.72f)
                val voiceColorResolved = voiceBarColor.copy(alpha = if (pt.isToday) 1.0f else 0.84f)

                when {
                    pt.keyChars > 0 && pt.voiceChars > 0 -> {
                        val availForTwo = (totalHeight - stackGap).coerceAtLeast(minSegmentHeight * 2f)
                        val keyRatio = pt.keyChars.toFloat() / pt.totalChars.toFloat()
                        val rawKeyH = availForTwo * keyRatio
                        val keyH = rawKeyH.coerceIn(minSegmentHeight, (availForTwo - minSegmentHeight).coerceAtLeast(minSegmentHeight))
                        val voiceH = (availForTwo - keyH).coerceAtLeast(minSegmentHeight)

                        val keyTop = baselineY - keyH
                        drawRoundRect(
                            color = keyColorResolved,
                            topLeft = Offset(x, keyTop),
                            size = Size(barWidth, keyH),
                            cornerRadius = barRadius
                        )
                        val voiceTop = (keyTop - stackGap - voiceH).coerceAtLeast(chartTop)
                        drawRoundRect(
                            color = voiceColorResolved,
                            topLeft = Offset(x, voiceTop),
                            size = Size(barWidth, (keyTop - stackGap - voiceTop).coerceAtLeast(minSegmentHeight)),
                            cornerRadius = barRadius
                        )
                    }
                    pt.voiceChars > 0 -> {
                        drawRoundRect(
                            color = voiceColorResolved,
                            topLeft = Offset(x, baselineY - totalHeight),
                            size = Size(barWidth, totalHeight),
                            cornerRadius = barRadius
                        )
                    }
                    else -> {
                        drawRoundRect(
                            color = keyColorResolved,
                            topLeft = Offset(x, baselineY - totalHeight),
                            size = Size(barWidth, totalHeight),
                            cornerRadius = barRadius
                        )
                    }
                }
            }
        }

        // Day labels perfectly centered under each of the 7 bar columns
        Row(modifier = Modifier.fillMaxWidth()) {
            safePoints.forEach { pt ->
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = pt.dayLabel,
                        fontSize = 10.sp,
                        fontWeight = if (pt.isToday) FontWeight.Bold else FontWeight.Normal,
                        color = if (pt.isToday) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                        },
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroMiniStatBox(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
    accentDotColor: Color? = null
) {
    Surface(
        modifier = modifier,
        shape = ContinuousRoundedCornerShape(13.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.56f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (accentDotColor != null) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(accentDotColor)
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = value,
                    fontSize = if (value.length >= 5) 14.5.sp else 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = unit,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 1.dp)
                )
            }
        }
    }
}

@Composable
private fun HomeQuickTilesGrid(
    schemeSubtitle: String,
    styleSubtitle: String,
    gestureSubtitle: String,
    clipboardSubtitle: String,
    onClickScheme: () -> Unit,
    onClickStyle: () -> Unit,
    onClickGesture: () -> Unit,
    onClickClipboard: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HomeQuickTile(
                icon = TypeFreeIcons.KeyboardGrid,
                title = tr("当前方案", "Input Scheme", "目前方案"),
                subtitle = schemeSubtitle,
                onClick = onClickScheme,
                modifier = Modifier.weight(1f)
            )
            HomeQuickTile(
                icon = TypeFreeIcons.Sparkles,
                title = tr("AI 语气与助手", "AI Tone & Style", "AI 語氣與助手"),
                subtitle = styleSubtitle,
                onClick = onClickStyle,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HomeQuickTile(
                icon = TypeFreeIcons.Tune,
                title = tr("手势与快捷键", "Gestures & Keys", "手勢與快捷鍵"),
                subtitle = gestureSubtitle,
                onClick = onClickGesture,
                modifier = Modifier.weight(1f)
            )
            HomeQuickTile(
                icon = TypeFreeIcons.Clipboard,
                title = tr("常用语 · 剪贴板", "Phrases & Clips", "常用語 · 剪貼簿"),
                subtitle = clipboardSubtitle,
                onClick = onClickClipboard,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun HomeQuickTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    statusDotColor: Color? = null,
    accentHighlight: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val borderColor = if (accentHighlight) {
        TypeFreeEmerald.copy(alpha = 0.50f)
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.42f)
    }
    val iconContainerColor = if (accentHighlight) {
        TypeFreeEmerald.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
    }
    val iconTint = if (accentHighlight) {
        TypeFreeEmerald
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier.springPressScale(interactionSource = interactionSource),
        shape = ContinuousRoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(ContinuousRoundedCornerShape(10.dp))
                        .background(iconContainerColor),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(17.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (statusDotColor != null) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (accentHighlight) TypeFreeEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (accentHighlight) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private data class BubblePermissionItem(
    val label: String,
    val isGranted: Boolean,
    val actionLabel: String,
    val onClick: () -> Unit
)

@Composable
private fun BottomVoiceAndSandboxCard(
    showFloatingBubbleRow: Boolean,
    bubbleEnabled: Boolean,
    forcePreviewVisible: Boolean,
    temporarilyHidden: Boolean,
    hasMicPermission: Boolean,
    hasOverlayPermission: Boolean,
    isAccessibilityReady: Boolean,
    onToggleBubbleEnabled: (Boolean) -> Unit,
    onToggleForcePreview: (Boolean) -> Unit,
    onGrantMic: () -> Unit,
    onGrantOverlay: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onRestoreTemporarilyHidden: () -> Unit,
    onOpenPlayground: () -> Unit
) {
    var quickTrialText by rememberSaveable { mutableStateOf("") }

    MochiGroupedCard(cornerRadius = 20.dp) {
        if (showFloatingBubbleRow) {
            // Top Row: Compact Floating Voice Bubble (1 clean row when OFF; smoothly expands when ON)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .settingSearchAnchor(SettingAnchorId.HOME_FLOATING_BUBBLE, cornerRadius = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(
                                    if (bubbleEnabled) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = TypeFreeIcons.VoiceWaveform,
                                contentDescription = null,
                                tint = if (bubbleEnabled) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = tr("跨应用悬浮语音球", "Floating Voice Bubble", "跨應用懸浮語音球"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tr(
                                    "不切键盘，任意应用点按即可语音输入",
                                    "Dictate in any app without switching keyboards",
                                    "不切鍵盤，任意應用點按即可語音輸入"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    TypeFreeSwitch(
                        checked = bubbleEnabled,
                        onCheckedChange = onToggleBubbleEnabled
                    )
                }

                SmoothDisclosure(expanded = bubbleEnabled) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (temporarilyHidden) {
                            Surface(
                                onClick = onRestoreTemporarilyHidden,
                                modifier = Modifier.fillMaxWidth(),
                                shape = ContinuousRoundedCornerShape(12.dp),
                                color = TypeFreeEmerald.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, TypeFreeEmerald.copy(alpha = 0.40f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = tr("悬浮球已临时隐藏", "Floating bubble is hidden", "懸浮球已臨時隱藏"),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = TypeFreeEmerald
                                    )
                                    Text(
                                        text = tr("立即恢复 ›", "Restore ›", "立即恢復 ›"),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = TypeFreeEmerald
                                    )
                                }
                            }
                        }

                        // Aligned 3-column permission status tiles (Mic / Overlay / A11y)
                        val permissionItems = listOf(
                            BubblePermissionItem(
                                label = tr("麦克风", "Mic", "麥克風"),
                                isGranted = hasMicPermission,
                                actionLabel = tr("去授权", "Grant", "去授權"),
                                onClick = onGrantMic
                            ),
                            BubblePermissionItem(
                                label = tr("悬浮窗", "Overlay", "懸浮窗"),
                                isGranted = hasOverlayPermission,
                                actionLabel = tr("去开启", "Allow", "去開啟"),
                                onClick = onGrantOverlay
                            ),
                            BubblePermissionItem(
                                label = tr("无障碍直插", "Accessibility", "無障礙直插"),
                                isGranted = isAccessibilityReady,
                                actionLabel = tr("去开启", "Enable", "去開啟"),
                                onClick = onOpenAccessibility
                            )
                        )
                        val readyLabel = tr("已就绪", "Ready", "已就緒")
                        AlignedSelectionGrid(
                            items = permissionItems,
                            columns = 3,
                            horizontalSpacing = 8.dp,
                            verticalSpacing = 8.dp
                        ) { perm, itemModifier ->
                            val accent = if (perm.isGranted) TypeFreeEmerald else TypeFreeAmber
                            AlignedOptionTile(
                                label = perm.label,
                                subtitle = if (perm.isGranted) readyLabel else "${perm.actionLabel} ›",
                                selected = true,
                                statusDotColor = accent,
                                accentColor = accent,
                                onClick = { if (!perm.isGranted) perm.onClick() },
                                modifier = itemModifier
                            )
                        }

                        // Force Preview Position toggle
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = ContinuousRoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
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
                                        text = tr("强制预览定位", "Force Preview Position", "強制預覽定位"),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = tr(
                                            "无视焦点立即显示悬浮球，可拖拽吸边",
                                            "Show orb immediately to drag and test placement",
                                            "無視焦點立即顯示懸浮球，可拖曳吸邊"
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TypeFreeSwitch(
                                    checked = forcePreviewVisible,
                                    onCheckedChange = onToggleForcePreview
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
        }

        // Bottom Section: Quick Typing / Voice Sandbox
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tr("快速试打 / 试说沙盒", "Quick Typing & Voice Sandbox", "快速試打 / 試說沙盒"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = tr("展开语音沙盒 ›", "Voice Sandbox ›", "展開語音沙盒 ›"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TypeFreeEmerald,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onOpenPlayground)
                        .padding(horizontal = 4.dp, vertical = 3.dp)
                )
            }

            OutlinedTextField(
                value = quickTrialText,
                onValueChange = { quickTrialText = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = ContinuousRoundedCornerShape(14.dp),
                placeholder = {
                    Text(
                        text = tr(
                            "点此直接调起键盘试打，测试手感与词库…",
                            "Tap here to test keyboard feel & lexicon…",
                            "點此直接叫出鍵盤試打，測試手感與詞庫…"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                trailingIcon = if (quickTrialText.isNotEmpty()) {
                    {
                        Icon(
                            imageVector = TypeFreeIcons.Close,
                            contentDescription = tr("清空", "Clear", "清空"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { quickTrialText = "" }
                        )
                    }
                } else {
                    null
                },
                textStyle = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/**
 * Self-Healing Keyboard Setup Wizard:
 * Only surfaced on Home when a setup/permission/offline-restore issue needs action; completely hidden once all ready.
 */
@Composable
private fun KeyboardSetupWizardCard(
    hasMicPermission: Boolean,
    permissionDeniedOnce: Boolean,
    isImeEnabled: Boolean,
    isImeSelected: Boolean,
    readiness: ReadinessState,
    hasPendingOfflineRestore: Boolean = false,
    isAccessibilityReady: Boolean = false,
    onRequestMic: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenImeSettings: () -> Unit,
    onShowImePicker: () -> Unit,
    onOpenApiConfig: () -> Unit = {},
    onOpenOfflineModels: () -> Unit = onOpenApiConfig,
    onOpenAccessibility: () -> Unit = {}
) {
    val isApiReady = readiness !is ReadinessState.NotReady
    val completedCount = listOf(isImeEnabled, isImeSelected, isApiReady).count { it }
    val allReady = isImeEnabled && isImeSelected && isApiReady && hasMicPermission
    var manualExpanded by rememberSaveable { mutableStateOf(false) }

    if (allReady && !manualExpanded) {
        if (hasPendingOfflineRestore) {
            Surface(
                onClick = onOpenOfflineModels,
                modifier = Modifier.fillMaxWidth(),
                shape = ContinuousRoundedCornerShape(14.dp),
                color = TypeFreeAmber.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, TypeFreeAmber.copy(alpha = 0.40f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = tr(
                            "检测到导入配置启用了离线模型，点击前往下载恢复",
                            "Imported config uses on-device offline models — tap to download",
                            "偵測到匯入設定啟用了離線模型，點擊前往下載復原"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = tr("去恢复 ›", "Restore ›", "去復原 ›"),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = TypeFreeAmber
                    )
                }
            }
        }
        return
    }

    val progress by animateFloatAsState(
        targetValue = completedCount / 3f,
        label = "keyboardWizardProgress"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = ContinuousRoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("完整版语音键盘启用三步向导", "3-Step Keyboard Setup", "完整版語音鍵盤啟用三步精靈"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = tr(
                            "完成输入法启用、默认切换与 AI 配置后自动隐藏",
                            "Auto-hides once TypeFree is enabled, selected, and paired with offline or cloud AI",
                            "完成輸入法啟用、預設切換與 AI 設定後自動隱藏"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (allReady) {
                    TextButton(
                        onClick = { manualExpanded = false },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(tr("收起", "Collapse", "收起"), style = MaterialTheme.typography.labelMedium)
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = "$completedCount / 3",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(50)),
                color = if (allReady) TypeFreeEmerald else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )

            if (!hasMicPermission) {
                WizardStepItem(
                    stepNumber = 0,
                    title = tr("授予麦克风录音权限", "Grant Microphone Permission", "授予麥克風錄音權限"),
                    subtitle = tr("用于键盘语音采集", "Required for voice dictation", "用於鍵盤語音擷取"),
                    isDone = false,
                    buttonLabel = if (permissionDeniedOnce) tr("系统设置", "Settings", "系統設定") else tr("授予权限", "Grant", "授予權限"),
                    onClick = if (permissionDeniedOnce) onOpenAppSettings else onRequestMic
                )
            }

            WizardStepItem(
                stepNumber = 1,
                title = tr("在系统输入法列表中勾选「灵言 TypeFree」", "Enable TypeFree in System Keyboards", "在系統輸入法清單中勾選「TypeFree」"),
                subtitle = if (isImeEnabled) {
                    tr("已在系统虚拟键盘管理中启用", "Enabled in Android on-screen keyboards", "已在系統虛擬鍵盤管理中啟用")
                } else {
                    tr("进入系统设置开启灵言键盘开关", "Open Android keyboard settings and toggle TypeFree on", "進入系統設定開啟 TypeFree 鍵盤開關")
                },
                isDone = isImeEnabled,
                buttonLabel = tr("去启用", "Enable", "去啟用"),
                onClick = onOpenImeSettings
            )

            WizardStepItem(
                stepNumber = 2,
                title = tr("切换默认输入法为「灵言 TypeFree」", "Switch Active Keyboard to TypeFree", "切換預設輸入法為「TypeFree」"),
                subtitle = if (isImeSelected) {
                    tr("当前默认输入法已就绪", "TypeFree is your active keyboard", "目前預設輸入法已就緒")
                } else {
                    tr("调出输入法选择器切换键盘", "Open the input method picker and select TypeFree", "調出輸入法選擇器切換鍵盤")
                },
                isDone = isImeSelected,
                buttonLabel = if (isImeSelected) tr("重选键盘", "Change", "重選鍵盤") else tr("切换键盘", "Select", "切換鍵盤"),
                keepClickableWhenDone = true,
                onClick = onShowImePicker
            )

            WizardStepItem(
                stepNumber = 3,
                title = tr("配置语音识别与润色引擎", "Connect On-Device Offline AI or BYOK API", "設定語音識別與潤飾引擎"),
                subtitle = when (readiness) {
                    is ReadinessState.Ready -> tr("语音识别与润色引擎已就绪", "Voice & AI engine ready", "語音識別與潤飾引擎已就緒")
                    is ReadinessState.DegradedRawOnly -> if (LocalAppLanguage.current == AppLang.EN) {
                        "Local ASR ready · Add Qwen 0.8B or Cloud API for AI polish"
                    } else {
                        readiness.message
                    }
                    is ReadinessState.NotReady -> tr(
                        "配置云端 API 密钥，或免 Key 下载开源离线语音",
                        "Download free on-device offline models or connect Gemini / OpenAI API",
                        "設定雲端 API 金鑰，或免 Key 下載開源離線語音"
                    )
                },
                isDone = isApiReady,
                buttonLabel = if (isApiReady) tr("修改配置", "Edit", "修改設定") else tr("去配置", "Configure", "去設定"),
                keepClickableWhenDone = true,
                onClick = onOpenApiConfig
            )

            if (readiness is ReadinessState.NotReady) {
                OutlinedButton(
                    onClick = onOpenOfflineModels,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(11.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = tr(
                            "免 Key 体验：下载开源离线语音",
                            "Zero-Key Option: Download On-Device Offline Voice",
                            "免 Key 體驗：下載開源離線語音"
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else if (hasPendingOfflineRestore) {
                Surface(
                    onClick = onOpenOfflineModels,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = TypeFreeAmber.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, TypeFreeAmber.copy(alpha = 0.40f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = tr(
                                "检测到导入配置启用了离线模型，点击前往下载恢复",
                                "Imported config uses offline models — tap to download",
                                "偵測到匯入設定啟用了離線模型，點擊前往下載復原"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = tr("去恢复 ›", "Restore ›", "去復原 ›"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = TypeFreeAmber
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

            WizardStepItem(
                stepNumber = 4,
                title = tr(
                    "进阶可选 · 开启无障碍服务（悬浮球直插文本）",
                    "Optional · Accessibility (Floating Voice Bubble)",
                    "進階可選 · 開啟無障礙服務（懸浮球直插文字）"
                ),
                subtitle = if (isAccessibilityReady) {
                    tr("无障碍服务已就绪，悬浮球可将语音识别结果直接插入光标处", "Ready · Floating Voice Bubble can insert text directly at the cursor", "無障礙服務已就緒，懸浮球可將語音識別結果直接插入游標處")
                } else {
                    tr("仅在使用悬浮语音胶囊直插文本时需要开启；使用内置键盘与基础语音可跳过", "Only needed for Floating Voice Bubble direct insertion; optional for keyboard typing & voice dictation", "僅在使用懸浮語音膠囊直插文字時需要開啟；使用內建鍵盤與基礎語音可略過")
                },
                isDone = isAccessibilityReady,
                buttonLabel = if (isAccessibilityReady) tr("已开启", "Enabled", "已開啟") else tr("去开启", "Enable", "去開啟"),
                onClick = onOpenAccessibility
            )
        }
    }
}

@Composable
private fun WizardStepItem(
    stepNumber: Int,
    title: String,
    subtitle: String,
    isDone: Boolean,
    buttonLabel: String,
    keepClickableWhenDone: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (isDone) TypeFreeEmerald else MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (isDone) {
                Canvas(modifier = Modifier.size(12.dp)) {
                    val path = Path().apply {
                        moveTo(size.width * 0.16f, size.height * 0.52f)
                        lineTo(size.width * 0.42f, size.height * 0.78f)
                        lineTo(size.width * 0.85f, size.height * 0.24f)
                    }
                    drawPath(
                        path = path,
                        color = Color.White,
                        style = Stroke(
                            width = 2.2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            } else {
                Text(
                    text = stepNumber.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (!isDone) {
            Button(
                onClick = onClick,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(buttonLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        } else if (keepClickableWhenDone) {
            OutlinedButton(
                onClick = onClick,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(buttonLabel, style = MaterialTheme.typography.labelSmall)
            }
        } else {
            Text(
                text = tr("✓ 已完成", "✓ Done", "✓ 已完成"),
                style = MaterialTheme.typography.labelMedium,
                color = TypeFreeEmerald,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

private fun checkImeEnabled(context: Context): Boolean {
    return try {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.enabledInputMethodList?.any { it.packageName == context.packageName } == true
    } catch (_: Exception) {
        false
    }
}

private fun checkImeSelected(context: Context): Boolean {
    return try {
        val defaultIme = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD
        )
        defaultIme?.startsWith(context.packageName) == true
    } catch (_: Exception) {
        false
    }
}

private fun openSystemImeSettings(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}

private fun openAppPermissionSettings(context: Context) {
    try {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("TypeFree Sandbox", text))
}

private fun formatDurationSec(ms: Long): String {
    val totalTenths = (ms.coerceAtLeast(0L) / 100L)
    val secs = totalTenths / 10L
    val tenths = totalTenths % 10L
    val mins = secs / 60L
    val remSecs = secs % 60L
    return String.format(Locale.US, "%02d:%02d.%d", mins, remSecs, tenths)
}
