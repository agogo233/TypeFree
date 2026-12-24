package com.typefree.ime.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.TextButton
import com.typefree.ime.ui.components.ContinuousRoundedCornerShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import com.typefree.core.ai.AiActionPreset
import com.typefree.core.ai.AiActionPresetCatalog
import com.typefree.core.ai.AiPresetScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.typefree.core.offline.AiTask
import com.typefree.core.offline.LocalModelRegistrySnapshot
import com.typefree.core.offline.ReadinessState
import com.typefree.ime.data.AppRepository
import com.typefree.ime.data.AppSettings
import com.typefree.ime.data.DefaultPresets
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.i18n.AppStrings
import com.typefree.ime.i18n.LocalAppLanguage
import com.typefree.ime.i18n.tr
import com.typefree.ime.network.AiPipelineEngine
import com.typefree.ime.ui.AppDestinations
import com.typefree.ime.ui.components.CompletionBackendHint
import com.typefree.ime.ui.components.MochiGroupedCard
import com.typefree.ime.ui.components.SmoothDisclosure
import com.typefree.ime.ui.components.SpringSegmentedControl
import com.typefree.ime.ui.components.rememberLocalModelRegistrySnapshot
import com.typefree.ime.ui.search.LocalSettingsSearchController
import com.typefree.ime.ui.search.SettingAnchorId
import com.typefree.ime.ui.search.SettingsExpandSectionIds
import com.typefree.ime.ui.search.SettingsSearchIconButton
import com.typefree.ime.ui.search.settingSearchAnchor
import com.typefree.ime.ui.theme.TypeFreeAmber
import com.typefree.ime.ui.theme.TypeFreeEmerald

private enum class AiAssistantDetailPage {
    NONE,
    TONE_LIBRARY,
    APP_RULES
}

@Composable
fun VoiceAiStudioScreen(
    repository: AppRepository,
    aiEngine: AiPipelineEngine,
    initialSubTab: Int = AppDestinations.SUBTAB_VOICE_MAIN,
    openOfflineModels: Boolean = false,
    onConsumeOpenOfflineModels: () -> Unit = {},
    onOpenInsights: () -> Unit = {},
    onSubTabChanged: ((Int) -> Unit)? = null
) {
    val appLang = LocalAppLanguage.current
    val settings by repository.settings.collectAsState()
    val registrySnapshot = rememberLocalModelRegistrySnapshot()
    val readiness = remember(settings, registrySnapshot) {
        SetupStatsHelper.resolveReadiness(settings, registrySnapshot)
    }
    val isFullReady = readiness is ReadinessState.Ready

    var activeSubTab by rememberSaveable {
        mutableIntStateOf(
            initialSubTab.coerceIn(AppDestinations.SUBTAB_VOICE_MAIN, AppDestinations.SUBTAB_VOICE_API)
        )
    }
    var showOfflineModelsScreen by rememberSaveable { mutableStateOf(openOfflineModels) }

    LaunchedEffect(initialSubTab) {
        val coerced = initialSubTab.coerceIn(AppDestinations.SUBTAB_VOICE_MAIN, AppDestinations.SUBTAB_VOICE_API)
        if (activeSubTab != coerced) {
            activeSubTab = coerced
        }
    }

    LaunchedEffect(openOfflineModels) {
        if (openOfflineModels) {
            activeSubTab = AppDestinations.SUBTAB_VOICE_API
            showOfflineModelsScreen = true
            onSubTabChanged?.invoke(AppDestinations.SUBTAB_VOICE_API)
            onConsumeOpenOfflineModels()
        }
    }

    if (showOfflineModelsScreen) {
        OfflineModelsScreen(
            repository = repository,
            onBack = { showOfflineModelsScreen = false }
        )
        return
    }

    fun selectSubTab(idx: Int) {
        val coerced = idx.coerceIn(AppDestinations.SUBTAB_VOICE_MAIN, AppDestinations.SUBTAB_VOICE_API)
        activeSubTab = coerced
        onSubTabChanged?.invoke(coerced)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Pinned Header + Spring 3-Segment Switcher
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tr("语音与 AI", "Voice & AI", "語音與 AI"),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = { selectSubTab(AppDestinations.SUBTAB_VOICE_API) },
                        modifier = Modifier.weight(1f, fill = false),
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (isFullReady) TypeFreeEmerald.copy(alpha = 0.45f) else TypeFreeAmber.copy(alpha = 0.55f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isFullReady) TypeFreeEmerald else TypeFreeAmber)
                            )
                            Text(
                                text = when (readiness) {
                                    is ReadinessState.Ready ->
                                        SetupStatsHelper.formatActivePipelineBadge(settings, registrySnapshot, appLang)
                                            .removePrefix("⚡ ").removePrefix("📱 ").removePrefix("☁️ ").trim()
                                    is ReadinessState.DegradedRawOnly ->
                                        if (appLang == AppLang.EN) {
                                            "Local ASR Only"
                                        } else {
                                            readiness.badge.shortLabel
                                                .removePrefix("⚡ ").removePrefix("📱 ").removePrefix("☁️ ").trim()
                                        }
                                    is ReadinessState.NotReady ->
                                        tr("未配置引擎", "Setup Required", "未設定引擎")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    SettingsSearchIconButton()
                }
            }

            SpringSegmentedControl(
                options = listOf(
                    tr("语音与热词", "Voice & Hotwords", "語音與熱詞"),
                    tr("AI 助手", "AI Assist", "AI 助手"),
                    tr("模型与 API", "Models", "模型與 API")
                ),
                selectedIndex = activeSubTab,
                onSelect = ::selectSubTab,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            when (activeSubTab) {
                AppDestinations.SUBTAB_VOICE_MAIN -> {
                    VoiceAndHotwordsPane(
                        repository = repository,
                        settings = settings
                    )
                }

                AppDestinations.SUBTAB_VOICE_AI_STYLE -> {
                    AiAssistantAndTonePane(
                        repository = repository,
                        settings = settings,
                        registrySnapshot = registrySnapshot
                    )
                }

                AppDestinations.SUBTAB_VOICE_API -> {
                    ApiSettingsScreen(
                        repository = repository,
                        aiEngine = aiEngine,
                        showScreenHeader = false,
                        initialOpenOfflineModels = false,
                        onConsumeOpenOfflineModels = onConsumeOpenOfflineModels,
                        onOpenOfflineModels = { showOfflineModelsScreen = true },
                        onOpenInsights = onOpenInsights
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceAndHotwordsPane(
    repository: AppRepository,
    settings: AppSettings
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MochiGroupedCard {
            Text(
                text = tr("语音收音偏好", "Voice Recording Preferences", "語音收音偏好"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            PreferenceSwitchRow(
                title = tr("实时写入输入框", "Live Streaming into Text Box", "即時寫入輸入框"),
                subtitle = tr(
                    "边说边上屏，不支持的应用自动回退",
                    "Stream words live into the editor with automatic fallback",
                    "邊說邊上屏，不支援的應用自動回退"
                ),
                checked = settings.liveWriteToEditor,
                onCheckedChange = { enabled ->
                    repository.updateSettings { it.copy(liveWriteToEditor = enabled) }
                },
                modifier = Modifier.settingSearchAnchor(SettingAnchorId.VOICE_LIVE_WRITE)
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

            PreferenceSwitchRow(
                title = tr("录音时自动暂停外放媒体", "Pause Media While Recording", "錄音時自動暫停外放媒體"),
                subtitle = tr(
                    "按住说话暂停音乐视频，松手自动恢复",
                    "Pause background music or video while speaking and resume on release",
                    "按住說話暫停音樂影片，放開自動恢復"
                ),
                checked = settings.pauseMediaWhileRecording,
                onCheckedChange = { enabled ->
                    repository.updateSettings { it.copy(pauseMediaWhileRecording = enabled) }
                },
                modifier = Modifier.settingSearchAnchor(SettingAnchorId.VOICE_PAUSE_MEDIA)
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

            PreferenceSwitchRow(
                title = tr("轻声高灵敏收音", "Whisper High-Sensitivity Mode", "輕聲高靈敏收音"),
                subtitle = tr(
                    "安静环境轻声口述，语音面板可随时切换",
                    "Boost mic gain for quiet speaking; toggleable in the voice panel",
                    "安靜環境輕聲口述，語音面板可隨時切換"
                ),
                checked = settings.whisperModeEnabled,
                onCheckedChange = { enabled ->
                    repository.updateSettings { it.copy(whisperModeEnabled = enabled) }
                },
                modifier = Modifier.settingSearchAnchor(SettingAnchorId.VOICE_WHISPER_MODE)
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

            PreferenceSwitchRow(
                title = tr("光标上文语境感知", "Surrounding Cursor Context", "游標上文語境感知"),
                subtitle = tr(
                    "参考光标前文，让标点衔接与代词更自然",
                    "Read preceding text before the cursor for natural punctuation and flow",
                    "參考游標前文，讓標點銜接與代名詞更自然"
                ),
                checked = settings.useSurroundingContext,
                onCheckedChange = { enabled ->
                    repository.updateSettings { it.copy(useSurroundingContext = enabled) }
                },
                modifier = Modifier.settingSearchAnchor(SettingAnchorId.VOICE_SURROUNDING_CONTEXT)
            )
        }

        val searchController = LocalSettingsSearchController.current
        var hotwordsExpanded by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(searchController?.expandRequestToken) {
            if (searchController?.isExpandRequestActive(SettingsExpandSectionIds.VOICE_HOTWORDS) == true) {
                hotwordsExpanded = true
            }
        }
        val activeHotwordCount = remember(settings.dictionary) {
            settings.dictionary.count { it.enabled && it.term.isNotBlank() }
        }
        val hotwordSummary = tr(
            "已启用 $activeHotwordCount 条",
            "$activeHotwordCount active",
            "已啟用 $activeHotwordCount 筆"
        )
        SummaryCollapsibleCard(
            title = tr("语音专属热词", "Voice Hotwords", "語音專屬熱詞"),
            leadingBadge = null,
            summary = hotwordSummary,
            expanded = hotwordsExpanded,
            onToggle = { hotwordsExpanded = !hotwordsExpanded },
            modifier = Modifier.settingSearchAnchor(SettingAnchorId.VOICE_HOTWORDS, cornerRadius = 20.dp)
        ) {
            VoiceHotwordsManagementSection(repository = repository)
        }

        Spacer(modifier = Modifier.height(10.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiAssistantAndTonePane(
    repository: AppRepository,
    settings: AppSettings,
    registrySnapshot: LocalModelRegistrySnapshot
) {
    val appLang = LocalAppLanguage.current
    var detailPage by rememberSaveable { mutableStateOf(AiAssistantDetailPage.NONE) }
    var showTranslateSheet by rememberSaveable { mutableStateOf(false) }
    var showActionPresetsSheet by rememberSaveable { mutableStateOf(false) }

    when (detailPage) {
        AiAssistantDetailPage.TONE_LIBRARY -> {
            StylesAppAwareScreen(
                repository = repository,
                showScreenHeader = false,
                fixedSubTab = 0,
                onBack = { detailPage = AiAssistantDetailPage.NONE }
            )
            return
        }
        AiAssistantDetailPage.APP_RULES -> {
            StylesAppAwareScreen(
                repository = repository,
                showScreenHeader = false,
                fixedSubTab = 1,
                onBack = { detailPage = AiAssistantDetailPage.NONE }
            )
            return
        }
        AiAssistantDetailPage.NONE -> Unit
    }

    val styles = settings.styles.ifEmpty { DefaultPresets.defaultStyles() }
    val enabledRuleCount = settings.appRules.count { it.enabled }
    val targets = settings.translationTargets.ifEmpty { DefaultPresets.defaultTranslationTargets() }
    val activeTarget = settings.activeTranslateTarget.ifBlank { targets.first() }
    val lockedStyle = styles.firstOrNull { it.id == settings.selectedManualStyleId }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Card 1: Keyboard Quick AI (Ask AI + Sentence Completion unified here)
        MochiGroupedCard {
            Text(
                text = tr("键盘随手 AI", "Keyboard Quick AI", "鍵盤隨手 AI"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            PreferenceSwitchRow(
                title = tr("顶栏「问 AI」胶囊", "Top-Bar \"Ask AI\" Pill", "頂欄「問 AI」膠囊"),
                subtitle = tr(
                    "输入满 2 字浮现入口，键盘内直接解答",
                    "Shows an Ask AI pill after 2+ chars right inside the keyboard",
                    "輸入滿 2 字浮現入口，鍵盤內直接解答"
                ),
                checked = settings.equalEqualAskAiEnabled,
                onCheckedChange = { enabled ->
                    repository.updateSettings { it.copy(equalEqualAskAiEnabled = enabled) }
                },
                modifier = Modifier.settingSearchAnchor(SettingAnchorId.AI_ASK_PILL)
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

            PreferenceSwitchRow(
                title = tr("AI 整句补全", "AI Sentence Completion", "AI 整句補全"),
                subtitle = tr(
                    "停顿后自动续写，密码与无痕模式不触发",
                    "Suggest inline continuations on pause (never in passwords or Incognito)",
                    "停頓後自動續寫，密碼與無痕模式不觸發"
                ),
                checked = settings.aiCompletionEnabled,
                onCheckedChange = { enabled ->
                    repository.updateSettings { it.copy(aiCompletionEnabled = enabled) }
                },
                modifier = Modifier.settingSearchAnchor(SettingAnchorId.AI_SENTENCE_COMPLETION)
            )

            SmoothDisclosure(expanded = settings.aiCompletionEnabled) {
                CompletionBackendHint(
                    settings = settings,
                    registrySnapshot = registrySnapshot
                )
            }
        }

        // Card 2: Tone Style & Quick Translate Summary Hub
        MochiGroupedCard(
            modifier = Modifier.settingSearchAnchor(SettingAnchorId.AI_TONE_STYLES, cornerRadius = 20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = tr("润色语气与快译语言", "Tone Styles & Quick Translate", "潤飾語氣與快譯語言"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = when {
                        lockedStyle != null -> {
                            val lockedName = AppStrings.toneStyleName(lockedStyle, appLang)
                            tr(
                                "已全局锁定「${lockedStyle.emoji} $lockedName」",
                                "Pinned globally: ${lockedStyle.emoji} $lockedName",
                                "已全域鎖定「${lockedStyle.emoji} $lockedName」"
                            )
                        }
                        settings.appAwareToneEnabled -> tr(
                            "自动匹配宿主应用（已启用 $enabledRuleCount 条规则）",
                            "Auto-matching host apps ($enabledRuleCount rules active)",
                            "自動比對宿主應用（已啟用 $enabledRuleCount 條規則）"
                        )
                        else -> tr(
                            "当前使用「通用灵动」默认风格",
                            "Using default 'Smart Default' tone",
                            "目前使用「通用靈動」預設風格"
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    val isAutoMatched = settings.selectedManualStyleId == "auto" && settings.appAwareToneEnabled
                    FilterChip(
                        selected = isAutoMatched,
                        onClick = {
                            repository.updateSettings {
                                it.copy(
                                    selectedManualStyleId = "auto",
                                    appAwareToneEnabled = true
                                )
                            }
                        },
                        label = { Text(tr("自动匹配应用", "Auto-Match App", "自動比對應用")) },
                        leadingIcon = if (isAutoMatched) {
                            {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        } else null
                    )
                }

                items(styles, key = { "quick_lock_${it.id}" }) { style ->
                    val isLocked = settings.selectedManualStyleId == style.id
                    val sName = AppStrings.toneStyleName(style, appLang)
                    FilterChip(
                        selected = isLocked,
                        onClick = {
                            repository.updateSettings {
                                it.copy(selectedManualStyleId = style.id)
                            }
                        },
                        label = { Text("${style.emoji} $sName") },
                        leadingIcon = if (isLocked) {
                            {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        } else null
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

            MochiSummaryNavRow(
                title = tr("语气风格库", "Tone Style Library", "語氣風格庫"),
                trailingValue = tr("${styles.size} 种预设", "${styles.size} presets", "${styles.size} 種預設"),
                onClick = { detailPage = AiAssistantDetailPage.TONE_LIBRARY }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

            MochiSummaryNavRow(
                title = tr("应用自动匹配规则", "App-Aware Tone Rules", "應用自動比對規則"),
                trailingValue = tr("已启用 $enabledRuleCount 条", "$enabledRuleCount active", "已啟用 $enabledRuleCount 條"),
                onClick = { detailPage = AiAssistantDetailPage.APP_RULES }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

            MochiSummaryNavRow(
                title = tr("弧形快译目标语言", "Quick Translate Languages", "弧形快譯目標語言"),
                trailingValue = tr(
                    "默认：$activeTarget（共 ${targets.size} 种）",
                    "Default: $activeTarget (${targets.size})",
                    "預設：$activeTarget（共 ${targets.size} 種）"
                ),
                onClick = { showTranslateSheet = true }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

            val enabledPresetCount = settings.safeAiActionPresets().count { it.enabled }
            MochiSummaryNavRow(
                title = tr("自定义 AI 动作胶囊", "Custom AI Action Capsules", "自訂 AI 動作膠囊"),
                trailingValue = tr(
                    "已启用 $enabledPresetCount 个（帮写/改写/底牌）",
                    "$enabledPresetCount active",
                    "已啟用 $enabledPresetCount 個"
                ),
                onClick = { showActionPresetsSheet = true }
            )
        }

        // Card 4: Deterministic Micro-Typography Habits
        val micro = settings.safeMicroTypography()
        MochiGroupedCard {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = tr("确定性微排版习惯", "Deterministic Micro-Typography", "確定性微排版習慣"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = tr(
                        "100% 规则可控、零模型幻觉的版式后处理开关",
                        "100% deterministic, zero-hallucination formatting rules",
                        "100% 規則可控、零模型幻覺的版式後處理開關"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            PreferenceSwitchRow(
                title = tr("聊天单句短消息省去句末句号", "Omit Period in Short IM Replies", "聊天單句短訊息省去句末句號"),
                subtitle = tr(
                    "仅在微信/飞书/QQ 等聊天应用且为单句短消息时省去末尾「。」，邮件与文档保留",
                    "Drops trailing '。' only on short single-sentence IM messages; keeps punctuation in mail/docs",
                    "僅在微信/飛書/QQ 等聊天應用且為單句短訊息時省去末尾「。」，郵件與文件保留"
                ),
                checked = micro.imDropSingleSentencePeriod,
                onCheckedChange = { enabled ->
                    repository.updateSettings {
                        it.copy(microTypography = it.safeMicroTypography().copy(imDropSingleSentencePeriod = enabled))
                    }
                }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

            PreferenceSwitchRow(
                title = tr("中文与英文/数字之间自动留白", "Auto-Space CJK & Latin/Digits", "中文與英文/數字之間自動留白"),
                subtitle = tr(
                    "复用打字引擎盘古留白规则，自动保护网址、邮箱与代码块",
                    "Applies CJK-Latin spacing while preserving URLs, emails, and code blocks",
                    "複用打字引擎盤古留白規則，自動保護網址、信箱與程式碼區塊"
                ),
                checked = micro.cjkLatinAutoSpace,
                onCheckedChange = { enabled ->
                    repository.updateSettings {
                        it.copy(microTypography = it.safeMicroTypography().copy(cjkLatinAutoSpace = enabled))
                    }
                }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

            PreferenceSwitchRow(
                title = tr("数量与百分比优先使用阿拉伯数字", "Prefer Arabic Numerals", "數量與百分比優先使用阿拉伯數字"),
                subtitle = tr(
                    "将「三个方案」「百分之八十」转为「3个方案」「80%」，自动避开成语与固定词",
                    "Formats spoken quantities into Arabic digits while skipping fixed idioms",
                    "將「三個方案」「百分之八十」轉為「3個方案」「80%」，自動避開成語與固定詞"
                ),
                checked = micro.preferArabicNumerals,
                onCheckedChange = { enabled ->
                    repository.updateSettings {
                        it.copy(microTypography = it.safeMicroTypography().copy(preferArabicNumerals = enabled))
                    }
                }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

            PreferenceSwitchRow(
                title = tr("长语音多要点自适应分点换行", "Adaptive Multi-Point Line Breaks", "長語音多要點自適應分點換行"),
                subtitle = tr(
                    "并列多要点在聊天软件内自动换行，在 Markdown 笔记内自动规范列表前缀",
                    "Splits inline enumerated points cleanly for IM or Markdown notes",
                    "並列多要點在聊天軟體內自動換行，在 Markdown 筆記內自動規範清單前綴"
                ),
                checked = micro.adaptiveBulletLineBreaks,
                onCheckedChange = { enabled ->
                    repository.updateSettings {
                        it.copy(microTypography = it.safeMicroTypography().copy(adaptiveBulletLineBreaks = enabled))
                    }
                }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
    }

    if (showTranslateSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showTranslateSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                SharedTranslationTargetsCard(repository = repository)
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showActionPresetsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showActionPresetsSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            AiActionPresetsManagerSheet(
                repository = repository,
                settings = settings
            )
        }
    }
}

@Composable
private fun AiActionPresetsManagerSheet(
    repository: AppRepository,
    settings: AppSettings
) {
    val scopes = remember {
        listOf(
            AiPresetScope.REWRITE,
            AiPresetScope.HELP_WRITE
        )
    }
    var activeScope by rememberSaveable { mutableStateOf(AiPresetScope.REWRITE) }
    var showEditorDialog by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf("") }
    var editingIsBuiltIn by rememberSaveable { mutableStateOf(false) }
    var emojiInput by rememberSaveable { mutableStateOf("✨") }
    var titleInput by rememberSaveable { mutableStateOf("") }
    var targetLangInput by rememberSaveable { mutableStateOf("") }
    var instructionInput by rememberSaveable { mutableStateOf("") }

    fun openNewEditor() {
        editingId = ""
        editingIsBuiltIn = false
        emojiInput = when (activeScope) {
            AiPresetScope.REWRITE -> "✨"
            AiPresetScope.HELP_WRITE -> "✍️"
        }
        titleInput = ""
        targetLangInput = ""
        instructionInput = ""
        showEditorDialog = true
    }

    fun openEditDialog(preset: AiActionPreset) {
        editingId = preset.id
        editingIsBuiltIn = preset.isBuiltIn
        emojiInput = preset.emoji.ifBlank { "✨" }
        titleInput = preset.title
        targetLangInput = preset.targetLanguage.orEmpty()
        instructionInput = preset.instruction
        showEditorDialog = true
    }

    val allPresets = remember(settings.aiActionPresets) { settings.safeAiActionPresets() }
    val scopedPresets = remember(allPresets, activeScope) {
        allPresets.filter { it.scope == activeScope }.sortedBy { it.sortOrder }
    }
    val selectedScopeIdx = scopes.indexOf(activeScope).coerceAtLeast(0)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = tr("自定义 AI 动作胶囊", "Custom AI Action Capsules", "自訂 AI 動作膠囊"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = tr(
                        "点按条目即可修改指令；快译目标语言已自动挂载至改写与帮写末尾",
                        "Tap any item to edit; quick translate targets mount automatically",
                        "點按條目即可修改指令；快譯目標語言已自動掛載至改寫與幫寫末尾"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 17.sp
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TextButton(
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    onClick = {
                        repository.updateSettings { curr ->
                            val defaults = AiActionPresetCatalog.defaultPresets()
                            val next = curr.safeAiActionPresets().filterNot { it.scope == activeScope } +
                                defaults.filter { it.scope == activeScope }
                            curr.copy(aiActionPresets = AiActionPresetCatalog.sanitizeList(next))
                        }
                    }
                ) {
                    Text(
                        text = tr("恢复默认", "Reset", "恢復預設"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    onClick = ::openNewEditor,
                    shape = ContinuousRoundedCornerShape(10.dp),
                    color = TypeFreeEmerald,
                    contentColor = Color.White
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = tr("新增", "New", "新增"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        SpringSegmentedControl(
            options = listOf(
                tr("语音改写", "Rewrite", "語音改寫"),
                tr("帮我写", "Help Write", "幫我寫")
            ),
            selectedIndex = selectedScopeIdx,
            onSelect = { idx ->
                activeScope = scopes.getOrElse(idx) { AiPresetScope.REWRITE }
            },
            modifier = Modifier.fillMaxWidth()
        )

        MochiGroupedCard {
            scopedPresets.forEachIndexed { idx, preset ->
                if (idx > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
                }
                val contentAlpha = if (preset.enabled) 1f else 0.52f
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ContinuousRoundedCornerShape(12.dp))
                        .clickable { openEditDialog(preset) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        modifier = Modifier.size(38.dp),
                        shape = ContinuousRoundedCornerShape(11.dp),
                        color = if (preset.enabled) {
                            TypeFreeEmerald.copy(alpha = 0.12f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = preset.emoji.ifBlank { "✨" },
                                fontSize = 17.sp
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = preset.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (!preset.targetLanguage.isNullOrBlank()) {
                                Surface(
                                    shape = ContinuousRoundedCornerShape(6.dp),
                                    color = TypeFreeEmerald.copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        text = "→ ${preset.targetLanguage}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TypeFreeEmerald,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            } else if (!preset.isBuiltIn) {
                                Surface(
                                    shape = ContinuousRoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                ) {
                                    Text(
                                        text = tr("自定义", "Custom", "自訂"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.sp,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = preset.instruction,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                            maxLines = 2,
                            lineHeight = 16.sp,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(0.dp)
                    ) {
                        if (scopedPresets.size > 1) {
                            IconButton(
                                enabled = idx > 0,
                                modifier = Modifier.size(28.dp),
                                onClick = {
                                    repository.updateSettings { curr ->
                                        val all = curr.safeAiActionPresets()
                                        val items = all.filter { it.scope == activeScope }.sortedBy { it.sortOrder }.toMutableList()
                                        if (idx in 1 until items.size) {
                                            val tmp = items[idx]
                                            items[idx] = items[idx - 1]
                                            items[idx - 1] = tmp
                                            val base = activeScope.ordinal * 100
                                            val reindexed = items.mapIndexed { i, it ->
                                                it.id to it.copy(sortOrder = base + (i + 1) * 10)
                                            }.toMap()
                                            curr.copy(aiActionPresets = AiActionPresetCatalog.sanitizeList(all.map { reindexed[it.id] ?: it }))
                                        } else curr
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowUp,
                                    contentDescription = tr("上移", "Move up", "上移"),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                enabled = idx < scopedPresets.size - 1,
                                modifier = Modifier.size(28.dp),
                                onClick = {
                                    repository.updateSettings { curr ->
                                        val all = curr.safeAiActionPresets()
                                        val items = all.filter { it.scope == activeScope }.sortedBy { it.sortOrder }.toMutableList()
                                        if (idx in 0 until items.size - 1) {
                                            val tmp = items[idx]
                                            items[idx] = items[idx + 1]
                                            items[idx + 1] = tmp
                                            val base = activeScope.ordinal * 100
                                            val reindexed = items.mapIndexed { i, it ->
                                                it.id to it.copy(sortOrder = base + (i + 1) * 10)
                                            }.toMap()
                                            curr.copy(aiActionPresets = AiActionPresetCatalog.sanitizeList(all.map { reindexed[it.id] ?: it }))
                                        } else curr
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = tr("下移", "Move down", "下移"),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier.width(44.dp),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Switch(
                                checked = preset.enabled,
                                modifier = Modifier.scale(0.80f),
                                onCheckedChange = { next ->
                                    repository.updateSettings { curr ->
                                        curr.copy(
                                            aiActionPresets = curr.safeAiActionPresets().map {
                                                if (it.id == preset.id) it.copy(enabled = next) else it
                                            }
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }

    if (showEditorDialog) {
        val fieldColors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = TypeFreeEmerald,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.42f),
            focusedLabelColor = TypeFreeEmerald,
            cursorColor = TypeFreeEmerald
        )
        val isJevScope = false
        val canSave = titleInput.isNotBlank() || (!isJevScope && targetLangInput.isNotBlank())

        AlertDialog(
            onDismissRequest = { showEditorDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = ContinuousRoundedCornerShape(22.dp),
            title = {
                Text(
                    text = if (editingId.isEmpty()) {
                        tr("新增动作胶囊", "New Action Capsule", "新增動作膠囊")
                    } else {
                        tr("编辑动作胶囊", "Edit Action Capsule", "編輯動作膠囊")
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = emojiInput,
                            onValueChange = { emojiInput = it.take(8) },
                            label = { Text("Emoji") },
                            singleLine = true,
                            shape = ContinuousRoundedCornerShape(12.dp),
                            colors = fieldColors,
                            modifier = Modifier.width(82.dp)
                        )
                        OutlinedTextField(
                            value = titleInput,
                            onValueChange = { titleInput = it.take(32) },
                            label = { Text(tr("胶囊名称", "Capsule Name", "膠囊名稱")) },
                            placeholder = {
                                Text(
                                    if (isJevScope) {
                                        tr("如：婉拒延期", "e.g. Hold Deadline", "如：婉拒延期")
                                    } else {
                                        tr("如：小红书口吻", "e.g. Social Post", "如：小紅書口吻")
                                    }
                                )
                            },
                            singleLine = true,
                            shape = ContinuousRoundedCornerShape(12.dp),
                            colors = fieldColors,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (!isJevScope) {
                        OutlinedTextField(
                            value = targetLangInput,
                            onValueChange = { targetLangInput = it.take(48) },
                            label = { Text(tr("绑定翻译语言（选填）", "Target Language (optional)", "綁定翻譯語言（選填）")) },
                            placeholder = { Text(tr("如：日本語 / Deutsch，留空为普通指令", "e.g. Deutsch / 日本語", "如：日本語 / Deutsch")) },
                            singleLine = true,
                            shape = ContinuousRoundedCornerShape(12.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    OutlinedTextField(
                        value = instructionInput,
                        onValueChange = { instructionInput = it.take(600) },
                        label = {
                            Text(
                                if (isJevScope) {
                                    tr("底牌策略指令", "Stance Prompt", "底牌策略指令")
                                } else {
                                    tr("动作 Prompt 指令", "Action Prompt", "動作 Prompt 指令")
                                }
                            )
                        },
                        placeholder = {
                            Text(
                                if (isJevScope) {
                                    tr("如：态度客气但明确拒绝改期，要求按原节点推进", "Describe your tactical stance", "如：態度客氣但明確拒絕改期")
                                } else {
                                    tr("填了上方翻译语言可留空自动生成", "Optional if target language is set", "填了上方翻譯語言可留空自動生成")
                                }
                            )
                        },
                        minLines = 3,
                        maxLines = 5,
                        shape = ContinuousRoundedCornerShape(12.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (editingId.isNotEmpty() && !editingIsBuiltIn) {
                        TextButton(
                            onClick = {
                                val delId = editingId
                                showEditorDialog = false
                                repository.updateSettings { curr ->
                                    curr.copy(
                                        aiActionPresets = AiActionPresetCatalog.sanitizeList(
                                            curr.safeAiActionPresets().filterNot { it.id == delId }
                                        )
                                    )
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = tr("删除此自定义胶囊", "Delete Custom Capsule", "刪除此自訂膠囊"),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = canSave,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TypeFreeEmerald,
                        contentColor = Color.White
                    ),
                    shape = ContinuousRoundedCornerShape(10.dp),
                    onClick = {
                        val cleanLang = if (isJevScope) {
                            null
                        } else {
                            targetLangInput.trim().takeIf { it.isNotEmpty() }
                        }
                        repository.updateSettings { curr ->
                            val list = curr.safeAiActionPresets().toMutableList()
                            val idx = if (editingId.isNotEmpty()) list.indexOfFirst { it.id == editingId } else -1
                            if (idx >= 0) {
                                val prev = list[idx]
                                list[idx] = prev.copy(
                                    scope = activeScope,
                                    emoji = emojiInput.trim(),
                                    title = titleInput.trim(),
                                    instruction = instructionInput.trim(),
                                    targetLanguage = cleanLang,
                                    enabled = true
                                ).sanitized(fallbackOrder = prev.sortOrder)
                            } else {
                                val maxOrder = list
                                    .filter { it.scope == activeScope }
                                    .maxOfOrNull { it.sortOrder } ?: (activeScope.ordinal * 100)
                                val newId = "custom_${activeScope.name.lowercase()}_${System.currentTimeMillis()}"
                                list.add(
                                    AiActionPreset(
                                        id = newId,
                                        scope = activeScope,
                                        emoji = emojiInput.trim(),
                                        title = titleInput.trim(),
                                        instruction = instructionInput.trim(),
                                        targetLanguage = cleanLang,
                                        isBuiltIn = false,
                                        enabled = true,
                                        sortOrder = maxOrder + 10
                                    ).sanitized(fallbackOrder = maxOrder + 10)
                                )
                            }
                            curr.copy(aiActionPresets = AiActionPresetCatalog.sanitizeList(list))
                        }
                        showEditorDialog = false
                    }
                ) {
                    Text(
                        text = if (editingId.isEmpty()) tr("添加胶囊", "Add", "新增") else tr("保存修改", "Save", "儲存"),
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditorDialog = false }) {
                    Text(tr("取消", "Cancel", "取消"))
                }
            }
        )
    }
}

@Composable
private fun MochiSummaryNavRow(
    title: String,
    trailingValue: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = trailingValue,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
