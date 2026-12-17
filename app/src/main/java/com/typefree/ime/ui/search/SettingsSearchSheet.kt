package com.typefree.ime.ui.search

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.typefree.ime.TypeFreeApp
import com.typefree.ime.data.AppRepository
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.i18n.AppStrings
import com.typefree.ime.i18n.LocalAppLanguage
import com.typefree.ime.i18n.tr
import com.typefree.ime.ui.components.ContinuousRoundedCornerShape
import com.typefree.ime.ui.components.TypeFreeSwitch
import com.typefree.ime.ui.theme.TypeFreeAmber
import com.typefree.ime.ui.theme.TypeFreeEmerald
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsSearchOverlayHost(
    repository: AppRepository,
    controller: SettingsSearchController
) {
    AnimatedVisibility(
        visible = controller.isSheetOpen,
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 18 }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 18 })
    ) {
        SettingsSearchSheetContent(
            repository = repository,
            controller = controller
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsSearchSheetContent(
    repository: AppRepository,
    controller: SettingsSearchController
) {
    val context = LocalContext.current
    val appLang = LocalAppLanguage.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val settings by repository.settings.collectAsState()

    var query by remember { mutableStateOf("") }
    var inlineFeedbackMessage by remember { mutableStateOf<String?>(null) }
    var inlineFeedbackToken by remember { mutableIntStateOf(0) }
    val focusRequester = remember { FocusRequester() }

    BackHandler(enabled = controller.isSheetOpen) {
        keyboardController?.hide()
        controller.close()
    }

    LaunchedEffect(Unit) {
        delay(60L)
        runCatching { focusRequester.requestFocus() }
        keyboardController?.show()
    }

    LaunchedEffect(inlineFeedbackToken) {
        if (inlineFeedbackToken > 0 && inlineFeedbackMessage != null) {
            delay(1800L)
            inlineFeedbackMessage = null
        }
    }

    val searchResults = remember(query, settings.inputScheme) {
        SettingsSearchCatalog.search(
            rawQuery = query,
            activeScheme = settings.inputScheme,
            includeLanSynergy = false,
            includeAccessibility = true
        )
    }
    val quickChips = remember {
        SettingsSearchCatalog.visibleQuickAccessChips(
            includeLanSynergy = false,
            includeAccessibility = true
        )
    }

    fun showInlineToast(message: String) {
        inlineFeedbackMessage = message
        inlineFeedbackToken += 1
    }

    fun handleSelectEntry(entry: SettingsSearchEntry, recordSearchQuery: String) {
        keyboardController?.hide()
        val mismatchBadge = if (!entry.schemeScope.isMatchedBy(settings.inputScheme)) {
            entry.schemeScope.mismatchBadgeLabel(appLang)
        } else {
            null
        }
        controller.navigateTo(entry, searchQueryToRemember = recordSearchQuery)
        if (mismatchBadge != null) {
            Toast.makeText(
                context,
                AppStrings.pick(
                    appLang,
                    "已跳转（提示：$mismatchBadge）",
                    "Opened ($mismatchBadge)",
                    "已跳轉（提示：$mismatchBadge）"
                ),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 760.dp)
                .fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Search Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = ContinuousRoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.32f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (query.isEmpty()) {
                                    Text(
                                        text = tr(
                                            "搜索设置、拼音简拼（如 mhy / nkbm）或同义词…",
                                            "Search settings, initials (mhy), or keywords…",
                                            "搜尋設定、拼音簡拼（如 mhy / nkbm）或同義詞…"
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(focusRequester),
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    cursorBrush = SolidColor(TypeFreeEmerald),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(
                                        onSearch = {
                                            val first = searchResults.firstOrNull()?.entry
                                            if (first != null) {
                                                handleSelectEntry(first, query)
                                            } else {
                                                keyboardController?.hide()
                                            }
                                        }
                                    )
                                )
                            }
                            if (query.isNotEmpty()) {
                                IconButton(
                                    onClick = { query = "" },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = tr("清除", "Clear", "清除"),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    TextButton(
                        onClick = {
                            keyboardController?.hide()
                            controller.close()
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = tr("取消", "Cancel", "取消"),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                )

                if (query.isBlank()) {
                    // Empty State: Recent Searches + Quick-Access Chips
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        if (controller.recentQueries.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = tr("最近搜索", "Recent Searches", "最近搜尋"),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = tr("清空", "Clear", "清空"),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { controller.clearRecentQueries() }
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    controller.recentQueries.forEach { recent ->
                                        Surface(
                                            onClick = { query = recent },
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                            border = BorderStroke(
                                                0.8.dp,
                                                MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)
                                            )
                                        ) {
                                            Text(
                                                text = recent,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = tr("常用直达", "Quick Access", "常用直達"),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                quickChips.forEach { chip ->
                                    val targetEntry = SettingsSearchCatalog.findByAnchor(chip.anchorId)
                                    if (targetEntry != null) {
                                        Surface(
                                            onClick = { handleSelectEntry(targetEntry, "") },
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(
                                                1.dp,
                                                MaterialTheme.colorScheme.outline.copy(alpha = 0.38f)
                                            )
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(TypeFreeEmerald.copy(alpha = 0.85f))
                                                )
                                                Text(
                                                    text = chip.labelFor(appLang),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = ContinuousRoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
                        ) {
                            Text(
                                text = tr(
                                    "小提示：支持拼音首字母简拼（mhy / nkbm / jc / jtb / wh / kf）、同义词（万象 / 离线 / QQ / ;）搜索，带开关的结果可直接原位切换。",
                                    "Tip: Search by name, synonyms (Wanxiang / Offline / ; / fuzzy), or Pinyin initials (mhy / nkbm). Entries with switches can be toggled right here.",
                                    "小提示：支援拼音首字母簡拼（mhy / nkbm / jc / jtb / wh / kf）、同義詞（萬象 / 離線 / QQ / ;）搜尋，帶開關的結果可直接原位切換。"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 18.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                } else if (searchResults.isEmpty()) {
                    // No Matches State
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(horizontal = 24.dp, vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = tr("未找到匹配的设置项", "No matching settings found", "未找到符合的設定項"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = tr(
                                "试试更换关键词，如「模糊音」「内嵌编码」「离线模型」或「分号快符」",
                                "Try another keyword such as Fuzzy Pinyin, Inline Preedit, Offline, or Quick Symbols",
                                "試試更換關鍵詞，如「模糊音」「內嵌編碼」「離線模型」或「分號快符」"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                tr("模糊音", "Fuzzy Pinyin", "模糊音"),
                                tr("内嵌编码", "Inline Preedit", "內嵌編碼"),
                                tr("分号快符", "; Symbols", "分號快符"),
                                tr("离线模型", "Offline", "離線模型")
                            ).forEach { suggestion ->
                                Surface(
                                    onClick = { query = suggestion },
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                ) {
                                    Text(
                                        text = suggestion,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // Results List
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 72.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item(key = "result_count_header") {
                            Text(
                                text = tr(
                                    "找到 ${searchResults.size} 项设置",
                                    "${searchResults.size} setting(s) found",
                                    "找到 ${searchResults.size} 項設定"
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                            )
                        }

                        items(
                            items = searchResults,
                            key = { it.entry.id }
                        ) { match ->
                            val entry = match.entry
                            val schemeMatches = entry.schemeScope.isMatchedBy(settings.inputScheme)
                            val mismatchLabel = if (!schemeMatches) {
                                entry.schemeScope.mismatchBadgeLabel(appLang)
                            } else {
                                null
                            }

                            val inlineToggle = entry.inlineToggle
                            val toggleChecked = inlineToggle?.read(settings)

                            SettingsSearchResultRow(
                                entry = entry,
                                query = query,
                                lang = appLang,
                                mismatchBadge = mismatchLabel,
                                toggleChecked = toggleChecked,
                                onToggleChecked = if (inlineToggle != null) {
                                    { newChecked ->
                                        repository.updateSettings { prev ->
                                            inlineToggle.write(prev, newChecked)
                                        }
                                        if (entry.target.anchorId == SettingAnchorId.KB_FUZZY_PINYIN ||
                                            entry.target.anchorId == SettingAnchorId.KB_PINYIN_TYPO_CORRECTION
                                        ) {
                                            val updated = repository.settings.value
                                            runCatching {
                                                TypeFreeApp.instance.scheduleFuzzyPinyinRebuild(
                                                    config = updated.fuzzyPinyinConfig,
                                                    pinyinTypoCorrectionEnabled = updated.pinyinTypoCorrectionEnabled,
                                                    pinyinTypoDisabledRuleIds = updated.safePinyinTypoDisabledRuleIds()
                                                )
                                            }
                                        }
                                        val title = entry.titleFor(appLang)
                                        val suffix = if (mismatchLabel != null) "（$mismatchLabel）" else ""
                                        showInlineToast(
                                            if (newChecked) {
                                                AppStrings.pick(
                                                    appLang,
                                                    "✓ 已开启「$title」$suffix",
                                                    "✓ Enabled \"$title\"",
                                                    "✓ 已開啟「$title」$suffix"
                                                )
                                            } else {
                                                AppStrings.pick(
                                                    appLang,
                                                    "已关闭「$title」",
                                                    "Disabled \"$title\"",
                                                    "已關閉「$title」"
                                                )
                                            }
                                        )
                                    }
                                } else {
                                    null
                                },
                                onClickBody = { handleSelectEntry(entry, query) }
                            )
                        }
                    }
                }
            }

            // Floating Inline-Toggle Confirmation Toast Pill (keeps search overlay open)
            AnimatedVisibility(
                visible = inlineFeedbackMessage != null,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                inlineFeedbackMessage?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.inverseSurface,
                        shadowElevation = 4.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(TypeFreeEmerald)
                            )
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.inverseOnSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsSearchResultRow(
    entry: SettingsSearchEntry,
    query: String,
    lang: AppLang,
    mismatchBadge: String?,
    toggleChecked: Boolean?,
    onToggleChecked: ((Boolean) -> Unit)?,
    onClickBody: () -> Unit
) {
    val highlightColor = TypeFreeEmerald
    val highlightBg = TypeFreeEmerald.copy(alpha = 0.14f)
    val titleText = entry.titleFor(lang)
    val subtitleText = entry.subtitleFor(lang)
    val breadcrumbText = entry.breadcrumbFor(lang)

    val highlightedTitle = remember(titleText, query) {
        buildSearchHighlightedString(titleText, query, highlightColor, highlightBg)
    }
    val highlightedSubtitle = remember(subtitleText, query) {
        buildSearchHighlightedString(subtitleText, query, highlightColor, highlightBg)
    }

    Surface(
        onClick = onClickBody,
        modifier = Modifier.fillMaxWidth(),
        shape = ContinuousRoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.38f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = highlightedTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = highlightedSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 17.sp
                )
                Spacer(modifier = Modifier.height(1.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                    ) {
                        Text(
                            text = breadcrumbText,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    if (mismatchBadge != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = TypeFreeAmber.copy(alpha = 0.14f),
                            border = BorderStroke(0.7.dp, TypeFreeAmber.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = mismatchBadge,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = TypeFreeAmber,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            if (toggleChecked != null && onToggleChecked != null) {
                TypeFreeSwitch(
                    checked = toggleChecked,
                    onCheckedChange = onToggleChecked
                )
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

internal fun buildSearchHighlightedString(
    text: String,
    rawQuery: String,
    highlightColor: Color,
    highlightBackground: Color
): AnnotatedString {
    val normalizedQuery = SettingsSearchCatalog.normalizeQuery(rawQuery)
    if (normalizedQuery.isEmpty() || text.isEmpty()) {
        return AnnotatedString(text)
    }
    val tokens = normalizedQuery.split(' ').filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return AnnotatedString(text)

    val normalizedText = buildString(text.length) {
        for (ch in text) {
            append(
                when (ch) {
                    '；' -> ';'
                    '／' -> '/'
                    '，' -> ','
                    '。' -> '.'
                    '：' -> ':'
                    '　' -> ' '
                    else -> ch.lowercaseChar()
                }
            )
        }
    }

    val matchedMask = BooleanArray(text.length)
    for (token in tokens) {
        var searchStart = 0
        while (searchStart < normalizedText.length) {
            val found = normalizedText.indexOf(token, startIndex = searchStart)
            if (found < 0) break
            val end = (found + token.length).coerceAtMost(text.length)
            for (i in found until end) {
                matchedMask[i] = true
            }
            searchStart = found + token.length.coerceAtLeast(1)
        }
    }

    return buildAnnotatedString {
        append(text)
        var i = 0
        while (i < matchedMask.size) {
            if (!matchedMask[i]) {
                i++
                continue
            }
            val start = i
            while (i < matchedMask.size && matchedMask[i]) i++
            addStyle(
                style = SpanStyle(
                    color = highlightColor,
                    background = highlightBackground,
                    fontWeight = FontWeight.Bold
                ),
                start = start,
                end = i
            )
        }
    }
}
