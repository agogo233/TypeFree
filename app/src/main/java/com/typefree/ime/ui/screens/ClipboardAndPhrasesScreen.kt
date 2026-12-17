package com.typefree.ime.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.typefree.ime.MainActivity
import com.typefree.core.ime.enhancer.ContextTriggerDictManager
import com.typefree.core.ime.enhancer.PhraseBatchCodec
import com.typefree.core.ime.enhancer.StarterPresetCatalog
import com.typefree.core.ime.enhancer.StarterPresetPack
import com.typefree.core.ime.enhancer.UserDirectCommand
import com.typefree.ime.TypeFreeApp
import com.typefree.ime.ime.engine.AndroidDirectCommandImporter
import com.typefree.ime.ime.engine.AndroidDirectCommandPolicy
import com.typefree.ime.data.AppRepository
import com.typefree.ime.data.ClipboardBottomSymbols
import com.typefree.ime.data.ClipboardEntry
import com.typefree.ime.data.DefaultPresets
import com.typefree.ime.data.HistoryRetention
import com.typefree.ime.data.SnippetEntry
import com.typefree.ime.data.SnippetMatcher
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.i18n.AppStrings
import com.typefree.ime.i18n.LocalAppLanguage
import com.typefree.ime.i18n.tr
import com.typefree.ime.ime.clipboard.ClipboardSmartExtractor
import com.typefree.ime.ime.clipboard.SmartClipKind
import com.typefree.ime.ime.engine.T9PinyinHelper
import com.typefree.ime.ui.AppDestinations
import com.typefree.ime.ui.components.AlignedOptionTile
import com.typefree.ime.ui.components.AlignedSelectionGrid
import com.typefree.ime.ui.components.ContinuousRoundedCornerShape
import com.typefree.ime.ui.components.MochiGroupedCard
import com.typefree.ime.ui.components.SmoothDisclosure
import com.typefree.ime.ui.components.SpringSegmentedControl
import com.typefree.ime.ui.components.TypeFreeIcons
import com.typefree.ime.ui.components.TypeFreeSwitch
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
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

private enum class ClipHistoryCategoryFilter {
    ALL,
    CODES,
    LINKS,
    CONTACTS
}

internal object CommonPhrasesUiHelper {
    /**
     * Keep starter preset packs collapsed by default whenever the user already has phrases
     * or has already imported any starter pack, returning first-screen space to user phrases.
     */
    fun shouldExpandStarterPacksByDefault(
        totalPhraseCount: Int,
        appliedPackCount: Int
    ): Boolean = totalPhraseCount == 0 && appliedPackCount == 0

    /**
     * Compact shortcut badge label, e.g. "/tf · 九键 83".
     */
    fun formatShortcutBadge(
        normalizedCode: String,
        t9Digits: String,
        appLang: AppLang
    ): String {
        val code = normalizedCode.trim()
        if (code.isEmpty()) return ""
        val digits = t9Digits.trim().removePrefix("/")
        if (digits.isEmpty()) return code
        return when (appLang) {
            AppLang.EN -> "$code · T9 $digits"
            AppLang.ZH_TW -> "$code · 九鍵 $digits"
            AppLang.ZH_CN -> "$code · 九键 $digits"
        }
    }

    /**
     * Plain text voice trigger chip label (paired with vector [TypeFreeIcons.Mic], never color emoji).
     */
    fun formatVoiceTriggerBadge(triggers: List<String>): String {
        if (triggers.isEmpty()) return ""
        val first = triggers.first().trim()
        if (first.isEmpty()) return ""
        return if (triggers.size > 1) "$first +${triggers.size - 1}" else first
    }
}

object ClipboardAndPhrasesNavigator {
    const val EDIT_ID_NEW = "__new__"

    fun openInHostApp(
        context: Context,
        editPhraseId: String? = null,
        fromBackgroundService: Boolean = false
    ) {
        runCatching {
            val intent = Intent(context, MainActivity::class.java).apply {
                if (fromBackgroundService) {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                } else {
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                putExtra(AppDestinations.EXTRA_OPEN_TAB, AppDestinations.TAB_GENERAL)
                putExtra(AppDestinations.EXTRA_OPEN_CLIPBOARD_MANAGER, true)
                if (!editPhraseId.isNullOrBlank()) {
                    putExtra(AppDestinations.EXTRA_EDIT_PHRASE_ID, editPhraseId)
                }
            }
            context.startActivity(intent)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClipboardAndPhrasesScreen(
    repository: AppRepository,
    initialEditPhraseId: String? = null,
    onConsumeEditPhraseId: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val appLang = LocalAppLanguage.current
    val settings by repository.settings.collectAsState()
    val clipboardItems by repository.clipboardItems.collectAsState()
    val phrases = remember(settings.snippets) {
        settings.snippets.filterNot { SnippetMatcher.isDesktopOnlySnippetContent(it.content) }
    }
    val starterPacks = remember { StarterPresetCatalog.allPacks(includeDesktopOnly = false) }

    val searchController = LocalSettingsSearchController.current
    var activeSubTab by rememberSaveable { mutableIntStateOf(0) } // 0: 常用语, 1: 剪贴板, 2: 规则与清理
    LaunchedEffect(searchController?.expandRequestToken) {
        when {
            searchController?.isExpandRequestActive(SettingsExpandSectionIds.CLIPBOARD_TAB_PHRASES) == true -> {
                activeSubTab = 0
            }
            searchController?.isExpandRequestActive(SettingsExpandSectionIds.CLIPBOARD_TAB_RULES) == true -> {
                activeSubTab = 2
            }
        }
    }
    var phraseQuery by rememberSaveable { mutableStateOf("") }
    var phraseFilter by rememberSaveable { mutableIntStateOf(0) } // 0: 全部, 1: /快捷码, 2: 语音口令, 3: 已停用
    var phraseBatchMode by remember { mutableStateOf(false) }
    var selectedPhraseIds by remember { mutableStateOf(setOf<String>()) }
    var clipQuery by rememberSaveable { mutableStateOf("") }
    var clipCategory by rememberSaveable { mutableStateOf(ClipHistoryCategoryFilter.ALL) }

    var showPhraseEditor by remember { mutableStateOf(false) }
    var editingPhrase by remember { mutableStateOf<SnippetEntry?>(null) }
    var showBatchImportDialog by remember { mutableStateOf(false) }
    var batchImportDraft by rememberSaveable { mutableStateOf("") }
    var showExportDialog by remember { mutableStateOf(false) }
    val directCommandRegistry = remember {
        runCatching { TypeFreeApp.instance.userDirectCommandRegistry }.getOrNull()
    }
    var directCommandsVersion by remember { mutableIntStateOf(0) }
    val allDirectCommands = remember(directCommandRegistry, directCommandsVersion) {
        directCommandRegistry?.allCommands().orEmpty()
    }
    var directCommandsExpanded by rememberSaveable {
        mutableStateOf(allDirectCommands.any { AndroidDirectCommandPolicy.isMobileExecutable(it) })
    }
    var showDirectCommandEditor by remember { mutableStateOf(false) }
    var editingDirectCommand by remember { mutableStateOf<UserDirectCommand?>(null) }
    var showDirectCommandImportDialog by remember { mutableStateOf(false) }
    var directCommandImportDraft by rememberSaveable { mutableStateOf("") }
    val coroutineScope = rememberCoroutineScope()

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        while (total < MAX_BATCH_IMPORT_FILE_BYTES) {
                            val n = stream.read(buf, 0, minOf(buf.size, MAX_BATCH_IMPORT_FILE_BYTES - total))
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            total += n
                        }
                        ContextTriggerDictManager.decodeTextAutoCharset(out.toByteArray())
                    } ?: error("无法读取所选文件")
                }
            }
            loaded.fold(
                onSuccess = { text ->
                    batchImportDraft = text
                    val preview = AndroidDirectCommandImporter.previewMixedBatch(text)
                    Toast.makeText(
                        context,
                        preview.formatPreview(appLang),
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onFailure = { err ->
                    Toast.makeText(
                        context,
                        AppStrings.pick(
                            appLang,
                            "读取文件失败：${err.message ?: "请检查文件格式"}",
                            "Failed to read file: ${err.message ?: "invalid file"}",
                            "讀取檔案失敗：${err.message ?: "請檢查檔案格式"}"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }
            )
        }
    }

    val exportFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val exportPayload = SnippetMatcher.exportBatchPhrases(phrases)
        val exportCount = phrases.size
        coroutineScope.launch {
            val writeResult = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(exportPayload.toByteArray(StandardCharsets.UTF_8))
                        out.flush()
                    } ?: error("无法写入目标文件")
                }
            }
            writeResult.fold(
                onSuccess = {
                    Toast.makeText(
                        context,
                        AppStrings.pick(
                            appLang,
                            "✓ 已导出 $exportCount 条常用语到文件",
                            "✓ Exported $exportCount phrase(s) to file",
                            "✓ 已匯出 $exportCount 條常用語至檔案"
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onFailure = { err ->
                    Toast.makeText(
                        context,
                        AppStrings.pick(
                            appLang,
                            "导出失败：${err.message ?: "无法写入文件"}",
                            "Export failed: ${err.message ?: "write error"}",
                            "匯出失敗：${err.message ?: "無法寫入檔案"}"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }
            )
        }
    }

    var batchSelectMode by remember { mutableStateOf(false) }
    var selectedClipIds by remember { mutableStateOf(setOf<String>()) }

    LaunchedEffect(initialEditPhraseId) {
        val target = initialEditPhraseId?.trim().orEmpty()
        if (target.isNotEmpty()) {
            activeSubTab = 0
            editingPhrase = if (target == ClipboardAndPhrasesNavigator.EDIT_ID_NEW) {
                null
            } else {
                phrases.firstOrNull { it.id == target }
            }
            showPhraseEditor = true
            onConsumeEditPhraseId()
        }
    }

    LaunchedEffect(phrases) {
        if (phrases.isEmpty()) {
            phraseBatchMode = false
            selectedPhraseIds = emptySet()
        } else if (selectedPhraseIds.isNotEmpty()) {
            val validIds = phrases.map { it.id }.toSet()
            val pruned = selectedPhraseIds.intersect(validIds)
            if (pruned.size != selectedPhraseIds.size) {
                selectedPhraseIds = pruned
            }
        }
    }

    val savedPhraseSet = remember(phrases) {
        phrases.map { it.content.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    val filteredPhrases = remember(phrases, phraseQuery, phraseFilter) {
        val q = phraseQuery.trim()
        phrases.filter { p ->
            val matchesFilter = when (phraseFilter) {
                1 -> SnippetMatcher.normalizeFlypyCode(p.flypyCode).isNotEmpty()
                2 -> SnippetMatcher.parseTriggerList(p.voiceTriggers).isNotEmpty()
                3 -> !p.enabled
                else -> true
            }
            if (!matchesFilter) return@filter false
            if (q.isEmpty()) {
                true
            } else {
                p.content.contains(q, ignoreCase = true) ||
                    p.title.contains(q, ignoreCase = true) ||
                    p.flypyCode.contains(q, ignoreCase = true) ||
                    p.voiceTriggers.contains(q, ignoreCase = true)
            }
        }
    }

    val filteredClips = remember(clipboardItems, clipQuery, clipCategory, appLang) {
        val q = clipQuery.trim()
        clipboardItems.filter { item ->
            val matchesQuery = q.isEmpty() || item.text.contains(q, ignoreCase = true)
            if (!matchesQuery) return@filter false
            when (clipCategory) {
                ClipHistoryCategoryFilter.ALL -> true
                ClipHistoryCategoryFilter.CODES -> {
                    val ex = ClipboardSmartExtractor.extractAll(item.text, appLang)
                    ex.any {
                        it.kind == SmartClipKind.OTP_CODE ||
                            it.kind == SmartClipKind.PICKUP_CODE ||
                            it.kind == SmartClipKind.TRACKING_NUMBER
                    }
                }
                ClipHistoryCategoryFilter.LINKS -> {
                    ClipboardSmartExtractor.extractAll(item.text, appLang)
                        .any { it.kind == SmartClipKind.URL }
                }
                ClipHistoryCategoryFilter.CONTACTS -> {
                    val ex = ClipboardSmartExtractor.extractAll(item.text, appLang)
                    ex.any {
                        it.kind == SmartClipKind.PHONE ||
                            it.kind == SmartClipKind.EMAIL ||
                            it.kind == SmartClipKind.ADDRESS
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Top Header Bar (seamless edge-to-edge background matching status bar)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.background,
            shadowElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = tr("返回", "Back", "返回")
                            )
                        }
                        Text(
                            text = tr("剪贴板与常用语", "Clipboard & Common Phrases", "剪貼簿與常用語"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (activeSubTab == 0) {
                        Button(
                            onClick = {
                                editingPhrase = null
                                showPhraseEditor = true
                            },
                            modifier = Modifier.height(36.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            shape = ContinuousRoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = TypeFreeEmerald)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = tr("新建常用语", "New Phrase", "新增常用語"),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    } else if (activeSubTab == 1 && clipboardItems.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                batchSelectMode = !batchSelectMode
                                selectedClipIds = emptySet()
                            }
                        ) {
                            Text(
                                text = if (batchSelectMode) tr("完成", "Done", "完成") else tr("批量管理", "Select", "批次管理"),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // 3-Segment Tab Bar
                val tabs = listOf(
                    tr("常用语 (${phrases.size})", "Phrases (${phrases.size})", "常用語 (${phrases.size})"),
                    tr("剪贴板 (${clipboardItems.size})", "Clipboard (${clipboardItems.size})", "剪貼簿 (${clipboardItems.size})"),
                    tr("规则与清理", "Rules", "規則與清理")
                )
                SpringSegmentedControl(
                    options = tabs,
                    selectedIndex = activeSubTab,
                    onSelect = { idx ->
                        activeSubTab = idx
                        if (idx != 0) {
                            phraseBatchMode = false
                            selectedPhraseIds = emptySet()
                        }
                        if (idx != 1) {
                            batchSelectMode = false
                            selectedClipIds = emptySet()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                )
            }
        }

        when (activeSubTab) {
            0 -> CommonPhrasesSubPage(
                phrases = filteredPhrases,
                allPhrases = settings.snippets,
                starterPacks = starterPacks,
                directCommands = allDirectCommands,
                directCommandsExpanded = directCommandsExpanded,
                onToggleDirectCommandsExpanded = { directCommandsExpanded = !directCommandsExpanded },
                onCreateDirectCommand = {
                    editingDirectCommand = null
                    showDirectCommandEditor = true
                },
                onOpenDirectCommandImport = {
                    showDirectCommandImportDialog = true
                },
                onEditDirectCommand = { cmd ->
                    editingDirectCommand = cmd
                    showDirectCommandEditor = true
                },
                onToggleDirectCommandEnabled = { cmd, enabled ->
                    directCommandRegistry?.let { reg ->
                        reg.upsert(cmd.copy(enabled = enabled), persist = true)
                        directCommandsVersion++
                    }
                },
                onDeleteDirectCommand = { cmd ->
                    directCommandRegistry?.let { reg ->
                        reg.removeById(cmd.id, persist = true)
                        directCommandsVersion++
                        Toast.makeText(
                            context,
                            AppStrings.pick(appLang, "已删除直通车「${cmd.label.ifBlank { cmd.code }}」", "Deleted direct command", "已刪除直通車"),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                totalCount = phrases.size,
                canReorder = phraseQuery.isBlank() && phraseFilter == 0 && !phraseBatchMode && phrases.size > 1,
                searchQuery = phraseQuery,
                onSearchChange = { phraseQuery = it },
                phraseFilter = phraseFilter,
                onPhraseFilterChange = { phraseFilter = it },
                phraseBatchMode = phraseBatchMode,
                selectedPhraseIds = selectedPhraseIds,
                onToggleBatchMode = {
                    phraseBatchMode = !phraseBatchMode
                    selectedPhraseIds = emptySet()
                },
                onToggleSelectPhrase = { id ->
                    selectedPhraseIds = if (id in selectedPhraseIds) {
                        selectedPhraseIds - id
                    } else {
                        selectedPhraseIds + id
                    }
                },
                onSelectAllVisiblePhrases = {
                    val visibleIds = filteredPhrases.map { it.id }.toSet()
                    selectedPhraseIds = if (visibleIds.isNotEmpty() && visibleIds.all { it in selectedPhraseIds }) {
                        selectedPhraseIds - visibleIds
                    } else {
                        selectedPhraseIds + visibleIds
                    }
                },
                onBatchSetEnabled = { enabled ->
                    val ids = selectedPhraseIds
                    if (ids.isNotEmpty()) {
                        repository.updateSettings { curr ->
                            curr.copy(
                                snippets = curr.snippets.map { snippet ->
                                    if (snippet.id in ids) snippet.copy(enabled = enabled) else snippet
                                }
                            )
                        }
                        val count = ids.size
                        selectedPhraseIds = emptySet()
                        phraseBatchMode = false
                        Toast.makeText(
                            context,
                            if (enabled) {
                                AppStrings.pick(appLang, "✓ 已启用 $count 条常用语", "✓ Enabled $count phrase(s)", "✓ 已啟用 $count 條常用語")
                            } else {
                                AppStrings.pick(appLang, "已停用 $count 条常用语", "Disabled $count phrase(s)", "已停用 $count 條常用語")
                            },
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onBatchDeletePhrases = {
                    val ids = selectedPhraseIds
                    if (ids.isNotEmpty()) {
                        repository.updateSettings { curr ->
                            curr.copy(snippets = curr.snippets.filterNot { it.id in ids })
                        }
                        val count = ids.size
                        selectedPhraseIds = emptySet()
                        phraseBatchMode = false
                        Toast.makeText(
                            context,
                            AppStrings.pick(appLang, "已删除 $count 条常用语", "Deleted $count phrase(s)", "已刪除 $count 條常用語"),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onCreateNew = {
                    editingPhrase = null
                    showPhraseEditor = true
                },
                onOpenBatchImport = {
                    showBatchImportDialog = true
                },
                onOpenExport = {
                    if (phrases.isEmpty()) {
                        Toast.makeText(
                            context,
                            AppStrings.pick(appLang, "暂无可导出的常用语", "No phrases to export", "暫無可匯出的常用語"),
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        showExportDialog = true
                    }
                },
                onImportStarterPack = { pack ->
                    var addedCount = 0
                    repository.updateSettings { curr ->
                        val (merged, added) = SnippetMatcher.importStarterPresetPack(curr.snippets, pack)
                        addedCount = added
                        if (added > 0) curr.copy(snippets = merged) else curr
                    }
                    val packName = if (appLang == AppLang.EN) pack.titleEn else pack.titleZh
                    val msg = if (addedCount > 0) {
                        AppStrings.pick(
                            appLang,
                            "已导入「$packName」新增 $addedCount 条常用语",
                            "Imported $addedCount phrase(s) from \"$packName\"",
                            "已匯入「$packName」新增 $addedCount 條常用語"
                        )
                    } else {
                        AppStrings.pick(
                            appLang,
                            "「$packName」中的常用语均已存在，未覆盖已有编码",
                            "All phrases in \"$packName\" already exist (existing codes kept)",
                            "「$packName」中的常用語均已存在，未覆蓋已有編碼"
                        )
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                },
                onLoadPresets = {
                    val existingContents = phrases.map { it.content.trim() }.toSet()
                    val defaults = DefaultPresets.defaultSnippets()
                        .filter { it.content.trim() !in existingContents }
                        .map { it.copy(enabled = true) }
                    if (defaults.isNotEmpty()) {
                        repository.updateSettings { curr -> curr.copy(snippets = curr.snippets + defaults) }
                    }
                    Toast.makeText(
                        context,
                        AppStrings.pick(appLang, "已载入示例常用语", "Sample phrases loaded", "已載入範例常用語"),
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onToggleEnabled = { id, enabled ->
                    repository.updateSettings { curr ->
                        curr.copy(snippets = curr.snippets.map { if (it.id == id) it.copy(enabled = enabled) else it })
                    }
                },
                onMove = { id, delta -> repository.moveCommonPhrase(id, delta) },
                onEdit = { entry ->
                    editingPhrase = entry
                    showPhraseEditor = true
                },
                onDelete = { entry ->
                    repository.deleteCommonPhrase(entry.id)
                    Toast.makeText(
                        context,
                        AppStrings.pick(appLang, "已删除常用语", "Deleted phrase", "已刪除常用語"),
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onCopy = { text ->
                    copyTextToSystemClipboard(context, text)
                    Toast.makeText(
                        context,
                        AppStrings.pick(appLang, "已复制到剪贴板", "Copied to clipboard", "已複製到剪貼簿"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            )

            1 -> ClipboardHistorySubPage(
                items = filteredClips,
                totalCount = clipboardItems.size,
                savedPhraseSet = savedPhraseSet,
                searchQuery = clipQuery,
                onSearchChange = { clipQuery = it },
                category = clipCategory,
                onCategoryChange = { clipCategory = it },
                batchSelectMode = batchSelectMode,
                selectedIds = selectedClipIds,
                onToggleSelectId = { id ->
                    selectedClipIds = if (id in selectedClipIds) selectedClipIds - id else selectedClipIds + id
                },
                onSelectAllVisible = {
                    selectedClipIds = if (selectedClipIds.size == filteredClips.size) {
                        emptySet()
                    } else {
                        filteredClips.map { it.id }.toSet()
                    }
                },
                onDeleteSelected = {
                    val count = selectedClipIds.size
                    if (count > 0) {
                        repository.deleteClipboardItems(selectedClipIds)
                        selectedClipIds = emptySet()
                        batchSelectMode = false
                        Toast.makeText(
                            context,
                            AppStrings.pick(appLang, "已删除 $count 条记录", "Deleted $count items", "已刪除 $count 筆紀錄"),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onClearAllHistory = {
                    repository.clearUnpinnedClipboardItems()
                    val remaining = repository.clipboardItems.value.map { it.id }.toSet()
                    if (remaining.isNotEmpty()) {
                        repository.deleteClipboardItems(remaining)
                    }
                    Toast.makeText(
                        context,
                        AppStrings.pick(appLang, "已清空临时剪贴板记录（常用语不受影响）", "Cleared clipboard records", "已清空臨時剪貼簿紀錄"),
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onToggleSaveAsPhrase = { text ->
                    val added = repository.toggleCommonPhraseFromClipboard(text)
                    Toast.makeText(
                        context,
                        if (added) {
                            AppStrings.pick(appLang, "✓ 已存入常用语", "✓ Saved to Common Phrases", "✓ 已存入常用語")
                        } else {
                            AppStrings.pick(appLang, "已从常用语移除", "Removed from Common Phrases", "已從常用語移除")
                        },
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onCopy = { text ->
                    copyTextToSystemClipboard(context, text)
                    Toast.makeText(
                        context,
                        AppStrings.pick(appLang, "已复制", "Copied", "已複製"),
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onDeleteSingle = { id ->
                    repository.deleteClipboardItem(id)
                }
            )

            else -> ClipboardRulesSubPage(repository = repository)
        }
    }

    if (showPhraseEditor) {
        SharedSnippetEditorDialog(
            initialSnippet = editingPhrase,
            onDismiss = { showPhraseEditor = false },
            onSave = { saved ->
                repository.upsertCommonPhrase(saved)
                showPhraseEditor = false
                Toast.makeText(
                    context,
                    if (editingPhrase == null) {
                        AppStrings.pick(appLang, "✓ 已保存常用语", "✓ Phrase saved", "✓ 已儲存常用語")
                    } else {
                        AppStrings.pick(appLang, "✓ 已更新常用语", "✓ Phrase updated", "✓ 已更新常用語")
                    },
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    if (showBatchImportDialog) {
        BatchImportPhrasesDialog(
            draftText = batchImportDraft,
            onDraftChange = { batchImportDraft = it },
            onPickFile = {
                importFileLauncher.launch(
                    arrayOf("text/plain", "text/tab-separated-values", "text/*", "application/octet-stream")
                )
            },
            onPasteClipboard = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                if (clip.isBlank()) {
                    Toast.makeText(
                        context,
                        AppStrings.pick(appLang, "剪贴板为空", "Clipboard is empty", "剪貼簿為空"),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    batchImportDraft = clip
                }
            },
            onDismiss = { showBatchImportDialog = false },
            onConfirmImport = { raw ->
                val reg = directCommandRegistry
                val msg = if (reg != null && AndroidDirectCommandImporter.containsDirectCommandLine(raw)) {
                    var mixedReport: com.typefree.ime.ime.engine.MixedPhraseAndDirectImportReport? = null
                    repository.updateSettings { curr ->
                        val report = AndroidDirectCommandImporter.importMixedBatch(
                            existingSnippets = curr.snippets,
                            registry = reg,
                            rawText = raw
                        )
                        mixedReport = report
                        if (report.snippetResult.addedCount > 0) {
                            curr.copy(snippets = report.snippetResult.snippets)
                        } else {
                            curr
                        }
                    }
                    val finalReport = mixedReport
                    if (finalReport != null && finalReport.directResult.importedCount > 0) {
                        directCommandsVersion++
                        directCommandsExpanded = true
                    }
                    finalReport?.formatSummary(appLang)
                        ?: AppStrings.pick(appLang, "导入完成", "Import complete", "匯入完成")
                } else {
                    var importRes = SnippetMatcher.batchImportPhrases(emptyList(), "")
                    repository.updateSettings { curr ->
                        importRes = SnippetMatcher.batchImportPhrases(curr.snippets, raw)
                        if (importRes.addedCount > 0) curr.copy(snippets = importRes.snippets) else curr
                    }
                    if (importRes.addedCount > 0) {
                        if (importRes.skippedCount > 0) {
                            AppStrings.pick(
                                appLang,
                                "✓ 已批量导入 ${importRes.addedCount} 条常用语，跳过 ${importRes.skippedCount} 条重复或无效项",
                                "✓ Imported ${importRes.addedCount} phrase(s), skipped ${importRes.skippedCount}",
                                "✓ 已批次匯入 ${importRes.addedCount} 條常用語，略過 ${importRes.skippedCount} 條重複或無效項"
                            )
                        } else {
                            AppStrings.pick(
                                appLang,
                                "✓ 已批量导入 ${importRes.addedCount} 条常用语",
                                "✓ Imported ${importRes.addedCount} phrase(s)",
                                "✓ 已批次匯入 ${importRes.addedCount} 條常用語"
                            )
                        }
                    } else {
                        AppStrings.pick(
                            appLang,
                            "未新增常用语（已跳过 ${importRes.skippedCount} 条重复或无效项，原有短码未覆盖）",
                            "No new phrases added (skipped ${importRes.skippedCount}; existing codes kept)",
                            "未新增常用語（已略過 ${importRes.skippedCount} 條重複或無效項，原有短碼未覆蓋）"
                        )
                    }
                }
                showBatchImportDialog = false
                batchImportDraft = ""
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        )
    }

    if (showDirectCommandEditor) {
        AndroidDirectCommandEditorDialog(
            initialCommand = editingDirectCommand,
            onDismiss = { showDirectCommandEditor = false },
            onSave = { updated ->
                val saved = directCommandRegistry?.upsert(updated, persist = true) == true
                showDirectCommandEditor = false
                if (saved) {
                    directCommandsVersion++
                    directCommandsExpanded = true
                    val codeHint = if (updated.scope == com.typefree.core.ime.enhancer.CommandScope.SLASH_GLOBAL) {
                        "/${updated.code}"
                    } else {
                        updated.code
                    }
                    Toast.makeText(
                        context,
                        AppStrings.pick(
                            appLang,
                            "✓ 已保存直通车 $codeHint",
                            "✓ Saved direct command $codeHint",
                            "✓ 已儲存直通車 $codeHint"
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    if (showDirectCommandImportDialog) {
        AndroidDirectCommandImportDialog(
            draftText = directCommandImportDraft,
            appLang = appLang,
            onDraftChange = { directCommandImportDraft = it },
            onPasteClipboard = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                if (clip.isBlank()) {
                    Toast.makeText(
                        context,
                        AppStrings.pick(appLang, "剪贴板为空", "Clipboard is empty", "剪貼簿為空"),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    directCommandImportDraft = clip
                }
            },
            onDismiss = { showDirectCommandImportDialog = false },
            onConfirmImport = { raw ->
                val reg = directCommandRegistry
                if (reg != null) {
                    val report = AndroidDirectCommandImporter.importDirectCommands(
                        registry = reg,
                        rawText = raw
                    )
                    if (report.importedCount > 0) {
                        directCommandsVersion++
                        directCommandsExpanded = true
                    }
                    val mixed = com.typefree.ime.ime.engine.MixedPhraseAndDirectImportReport(
                        snippetResult = com.typefree.ime.data.BatchSnippetImportResult(emptyList(), 0, 0),
                        directResult = report
                    )
                    Toast.makeText(context, mixed.formatSummary(appLang), Toast.LENGTH_LONG).show()
                }
                showDirectCommandImportDialog = false
                directCommandImportDraft = ""
            }
        )
    }

    if (showExportDialog) {
        ExportPhrasesDialog(
            phraseCount = phrases.size,
            onDismiss = { showExportDialog = false },
            onCopyAll = {
                val exported = SnippetMatcher.exportBatchPhrases(phrases)
                copyTextToSystemClipboard(context, exported)
                showExportDialog = false
                Toast.makeText(
                    context,
                    AppStrings.pick(
                        appLang,
                        "✓ 已复制 ${phrases.size} 条常用语到剪贴板",
                        "✓ Copied ${phrases.size} phrase(s) to clipboard",
                        "✓ 已複製 ${phrases.size} 條常用語至剪貼簿"
                    ),
                    Toast.LENGTH_SHORT
                ).show()
            },
            onSaveToFile = {
                showExportDialog = false
                exportFileLauncher.launch("typefree-phrases.txt")
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommonPhrasesSubPage(
    phrases: List<SnippetEntry>,
    allPhrases: List<SnippetEntry>,
    starterPacks: List<StarterPresetPack>,
    directCommands: List<UserDirectCommand>,
    directCommandsExpanded: Boolean,
    onToggleDirectCommandsExpanded: () -> Unit,
    onCreateDirectCommand: () -> Unit,
    onOpenDirectCommandImport: () -> Unit,
    onEditDirectCommand: (UserDirectCommand) -> Unit,
    onToggleDirectCommandEnabled: (UserDirectCommand, Boolean) -> Unit,
    onDeleteDirectCommand: (UserDirectCommand) -> Unit,
    totalCount: Int,
    canReorder: Boolean,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    phraseFilter: Int,
    onPhraseFilterChange: (Int) -> Unit,
    phraseBatchMode: Boolean,
    selectedPhraseIds: Set<String>,
    onToggleBatchMode: () -> Unit,
    onToggleSelectPhrase: (String) -> Unit,
    onSelectAllVisiblePhrases: () -> Unit,
    onBatchSetEnabled: (Boolean) -> Unit,
    onBatchDeletePhrases: () -> Unit,
    onCreateNew: () -> Unit,
    onOpenBatchImport: () -> Unit,
    onOpenExport: () -> Unit,
    onImportStarterPack: (StarterPresetPack) -> Unit,
    onLoadPresets: () -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onMove: (String, Int) -> Unit,
    onEdit: (SnippetEntry) -> Unit,
    onDelete: (SnippetEntry) -> Unit,
    onCopy: (String) -> Unit
) {
    val appLang = LocalAppLanguage.current
    val appliedStarterPackCount = remember(allPhrases, starterPacks) {
        starterPacks.count { SnippetMatcher.isStarterPackApplied(allPhrases, it) }
    }
    var starterPacksExpanded by rememberSaveable {
        mutableStateOf(
            CommonPhrasesUiHelper.shouldExpandStarterPacksByDefault(
                totalPhraseCount = totalCount,
                appliedPackCount = appliedStarterPackCount
            )
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "phrases_search_and_tools") {
            // Outer Column has no spacedBy so SmoothDisclosure for batch bar collapses with zero vertical jump
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .settingSearchAnchor(SettingAnchorId.CLIPBOARD_COMMON_PHRASES, cornerRadius = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Single-line compact search bar placed right below the 3-segment switcher
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp),
                        shape = ContinuousRoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (searchQuery.isNotEmpty()) {
                                TypeFreeEmerald.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.36f)
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = TypeFreeIcons.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = tr(
                                            "搜索常用语或 /编码",
                                            "Search phrases or /code",
                                            "搜尋常用語或 /編碼"
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = onSearchChange,
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(TypeFreeEmerald),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .clickable { onSearchChange("") },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = tr("清除", "Clear", "清除"),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Compact secondary pill: Import
                    Surface(
                        onClick = onOpenBatchImport,
                        modifier = Modifier.height(38.dp),
                        shape = ContinuousRoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.36f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = TypeFreeIcons.TrayImport,
                                contentDescription = tr("批量导入", "Batch Import", "批次匯入"),
                                tint = TypeFreeEmerald,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = tr("导入", "Import", "匯入"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // Compact secondary pill: Export
                    val exportEnabled = totalCount > 0
                    Surface(
                        onClick = onOpenExport,
                        enabled = exportEnabled,
                        modifier = Modifier.height(38.dp),
                        shape = ContinuousRoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = if (exportEnabled) 0.36f else 0.2f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = TypeFreeIcons.TrayExport,
                                contentDescription = tr("导出", "Export", "匯出"),
                                tint = if (exportEnabled) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                },
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = tr("导出", "Export", "匯出"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (exportEnabled) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                                },
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                // Compact quick-filter pills + right-aligned batch toggle
                if (totalCount > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val filterOptions = listOf(
                            0 to tr("全部", "All", "全部"),
                            1 to tr("快捷码", "/Code", "快捷碼"),
                            2 to tr("语音", "Voice", "語音"),
                            3 to tr("已停用", "Disabled", "已停用")
                        )
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            filterOptions.forEach { (idx, label) ->
                                val selected = phraseFilter == idx
                                Surface(
                                    onClick = { onPhraseFilterChange(idx) },
                                    modifier = Modifier.height(28.dp),
                                    shape = ContinuousRoundedCornerShape(9.dp),
                                    color = if (selected) {
                                        TypeFreeEmerald.copy(alpha = 0.14f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) {
                                            TypeFreeEmerald.copy(alpha = 0.58f)
                                        } else {
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
                                        }
                                    )
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (selected) {
                                                TypeFreeEmerald
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }

                        Surface(
                            onClick = onToggleBatchMode,
                            modifier = Modifier.height(28.dp),
                            shape = ContinuousRoundedCornerShape(9.dp),
                            color = if (phraseBatchMode) {
                                TypeFreeEmerald
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                1.dp,
                                if (phraseBatchMode) {
                                    TypeFreeEmerald
                                } else {
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.34f)
                                }
                            )
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (phraseBatchMode) {
                                        tr("完成", "Done", "完成")
                                    } else {
                                        tr("批量", "Batch", "批次")
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (phraseBatchMode) {
                                        Color.White
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    // Compact emerald-tinted batch action bar (zero spacedBy jump)
                    SmoothDisclosure(expanded = phraseBatchMode) {
                        val hasSelection = selectedPhraseIds.isNotEmpty()
                        val allVisibleSelected = phrases.isNotEmpty() && phrases.all { it.id in selectedPhraseIds }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = ContinuousRoundedCornerShape(12.dp),
                                color = TypeFreeEmerald.copy(alpha = 0.10f),
                                border = BorderStroke(1.dp, TypeFreeEmerald.copy(alpha = 0.32f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = tr(
                                            "已选 ${selectedPhraseIds.size} 条",
                                            "${selectedPhraseIds.size} sel",
                                            "已選 ${selectedPhraseIds.size} 條"
                                        ),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TypeFreeEmerald,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        BatchActionPill(
                                            label = if (allVisibleSelected) {
                                                tr("取消", "None", "取消")
                                            } else {
                                                tr("全选", "All", "全選")
                                            },
                                            enabled = phrases.isNotEmpty(),
                                            containerColor = MaterialTheme.colorScheme.surface,
                                            contentColor = MaterialTheme.colorScheme.onSurface,
                                            borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.30f),
                                            onClick = onSelectAllVisiblePhrases
                                        )
                                        BatchActionPill(
                                            label = tr("启用", "Enable", "啟用"),
                                            enabled = hasSelection,
                                            containerColor = TypeFreeEmerald.copy(alpha = 0.16f),
                                            contentColor = TypeFreeEmerald,
                                            borderColor = TypeFreeEmerald.copy(alpha = 0.42f),
                                            onClick = { onBatchSetEnabled(true) }
                                        )
                                        BatchActionPill(
                                            label = tr("停用", "Disable", "停用"),
                                            enabled = hasSelection,
                                            containerColor = MaterialTheme.colorScheme.surface,
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.30f),
                                            onClick = { onBatchSetEnabled(false) }
                                        )
                                        BatchActionPill(
                                            label = tr("删除", "Delete", "刪除"),
                                            enabled = hasSelection,
                                            containerColor = TypeFreeRose,
                                            contentColor = Color.White,
                                            borderColor = TypeFreeRose,
                                            onClick = onBatchDeletePhrases
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!phraseBatchMode && phraseFilter == 0) {
            val showStarterPacks = starterPacks.isNotEmpty() && searchQuery.isBlank()
            item(key = "phrases_tools_group_card") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = ContinuousRoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (starterPacksExpanded || directCommandsExpanded) {
                            TypeFreeEmerald.copy(alpha = 0.34f)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.34f)
                        }
                    )
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (showStarterPacks) {
                            StarterPresetPacksStrip(
                                packs = starterPacks,
                                existingPhrases = allPhrases,
                                appliedCount = appliedStarterPackCount,
                                expanded = starterPacksExpanded,
                                onToggleExpanded = { starterPacksExpanded = !starterPacksExpanded },
                                appLang = appLang,
                                onImportPack = onImportStarterPack,
                                embeddedInGroupCard = true
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
                            )
                        }
                        AndroidDirectCommandsCard(
                            allCommands = directCommands,
                            searchQuery = searchQuery,
                            expanded = directCommandsExpanded,
                            onToggleExpanded = onToggleDirectCommandsExpanded,
                            appLang = appLang,
                            onCreateNew = onCreateDirectCommand,
                            onOpenImport = onOpenDirectCommandImport,
                            onEdit = onEditDirectCommand,
                            onToggleEnabled = onToggleDirectCommandEnabled,
                            onDelete = onDeleteDirectCommand,
                            embeddedInGroupCard = true
                        )
                    }
                }
            }
        }

        if (phrases.isEmpty()) {
            item(key = "phrases_empty") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = ContinuousRoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.36f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = when {
                                searchQuery.isNotBlank() -> tr(
                                    "未找到匹配「$searchQuery」的常用语",
                                    "No phrases matching \"$searchQuery\"",
                                    "找不到符合「$searchQuery」的常用語"
                                )
                                phraseFilter != 0 -> tr(
                                    "当前筛选条件下暂无常用语",
                                    "No phrases in this filter",
                                    "目前篩選條件下暫無常用語"
                                )
                                else -> tr("暂无常用语", "No Common Phrases Yet", "暫無常用語")
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (searchQuery.isBlank() && phraseFilter != 0) {
                            OutlinedButton(
                                onClick = { onPhraseFilterChange(0) },
                                shape = ContinuousRoundedCornerShape(10.dp)
                            ) {
                                Text(tr("查看全部常用语", "Show All Phrases", "檢視全部常用語"))
                            }
                        } else if (searchQuery.isBlank()) {
                            Text(
                                text = tr(
                                    "可将常用邮箱、收货地址、发票抬头或高频回复保存在这里，支持面板点选、/快捷码与语音口令。",
                                    "Save your email, shipping address, billing info, or frequent replies for 1-tap paste, /codes, or voice triggers.",
                                    "可將常用信箱、收件地址、發票抬頭或高頻回覆儲存在這裡，支援面板點選、/快捷碼與語音口令。"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                lineHeight = 19.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = onCreateNew,
                                    shape = ContinuousRoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = TypeFreeEmerald)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(tr("新建常用语", "New Phrase", "新增常用語"), fontWeight = FontWeight.SemiBold)
                                }
                                OutlinedButton(
                                    onClick = onLoadPresets,
                                    shape = ContinuousRoundedCornerShape(10.dp)
                                ) {
                                    Text(tr("载入示例", "Load Samples", "載入範例"))
                                }
                            }
                        }
                    }
                }
            }
        } else {
            itemsIndexed(phrases, key = { _, item -> "phrase_${item.id}" }) { idx, phrase ->
                CommonPhraseEntryCard(
                    phrase = phrase,
                    batchMode = phraseBatchMode,
                    selected = phrase.id in selectedPhraseIds,
                    canMoveUp = canReorder && idx > 0,
                    canMoveDown = canReorder && idx < phrases.lastIndex,
                    appLang = appLang,
                    onToggleSelect = { onToggleSelectPhrase(phrase.id) },
                    onToggleEnabled = { enabled -> onToggleEnabled(phrase.id, enabled) },
                    onMoveUp = { onMove(phrase.id, -1) },
                    onMoveDown = { onMove(phrase.id, 1) },
                    onCopy = { onCopy(phrase.content) },
                    onEdit = { onEdit(phrase) },
                    onDelete = { onDelete(phrase) }
                )
            }
        }
    }
}

@Composable
private fun BatchActionPill(
    label: String,
    enabled: Boolean,
    containerColor: Color,
    contentColor: Color,
    borderColor: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.height(26.dp),
        shape = ContinuousRoundedCornerShape(7.dp),
        color = if (enabled) containerColor else containerColor.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, if (enabled) borderColor else borderColor.copy(alpha = 0.25f))
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) contentColor else contentColor.copy(alpha = 0.42f),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun CommonPhraseEntryCard(
    phrase: SnippetEntry,
    batchMode: Boolean,
    selected: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    appLang: AppLang,
    onToggleSelect: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val normCode = remember(phrase.flypyCode) { SnippetMatcher.normalizeFlypyCode(phrase.flypyCode) }
    val t9Digits = remember(normCode) {
        if (normCode.startsWith("/") && normCode.length > 1) {
            T9PinyinHelper.syllableToDigits(normCode.removePrefix("/"))
        } else {
            ""
        }
    }
    val shortcutBadge = remember(normCode, t9Digits, appLang) {
        CommonPhrasesUiHelper.formatShortcutBadge(normCode, t9Digits, appLang)
    }
    val triggers = remember(phrase.voiceTriggers) { SnippetMatcher.parseTriggerList(phrase.voiceTriggers) }
    val voiceBadge = remember(triggers) { CommonPhrasesUiHelper.formatVoiceTriggerBadge(triggers) }

    val contentLines = remember(phrase.content) {
        phrase.content.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    }
    val firstContentLine = contentLines.firstOrNull().orEmpty()
    val singleLineContent = remember(contentLines) { contentLines.joinToString(" ") }
    val hasDistinctTitle = phrase.title.isNotBlank() && phrase.title.trim() != phrase.content.trim()
    val displayTitle = if (phrase.title.isNotBlank()) phrase.title.trim() else firstContentLine
    val bodyPreview = remember(hasDistinctTitle, contentLines, singleLineContent, firstContentLine) {
        when {
            hasDistinctTitle -> singleLineContent
            contentLines.size > 1 -> contentLines.drop(1).joinToString(" ")
            firstContentLine.length > 16 -> singleLineContent
            else -> ""
        }
    }
    val showBadgesRow = shortcutBadge.isNotEmpty() || voiceBadge.isNotEmpty() || !phrase.enabled
    var overflowMenuExpanded by remember { mutableStateOf(false) }

    Surface(
        onClick = if (batchMode) onToggleSelect else onEdit,
        modifier = Modifier.fillMaxWidth(),
        shape = ContinuousRoundedCornerShape(14.dp),
        color = if (batchMode && selected) {
            TypeFreeEmerald.copy(alpha = 0.08f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            1.dp,
            when {
                batchMode && selected -> TypeFreeEmerald.copy(alpha = 0.65f)
                phrase.enabled -> MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            // Line 1: optional batch checkbox + bold title + inline Copy / Switch / Overflow menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (batchMode) {
                    Checkbox(
                        checked = selected,
                        onCheckedChange = null,
                        modifier = Modifier
                            .size(24.dp)
                            .scale(0.86f),
                        colors = CheckboxDefaults.colors(
                            checkedColor = TypeFreeEmerald,
                            uncheckedColor = MaterialTheme.colorScheme.outline
                        )
                    )
                }

                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (phrase.enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.68f)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (!batchMode) {
                    IconButton(
                        onClick = onCopy,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = TypeFreeIcons.Copy,
                            contentDescription = tr("复制", "Copy", "複製"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .width(42.dp)
                            .height(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TypeFreeSwitch(
                            checked = phrase.enabled,
                            onCheckedChange = onToggleEnabled,
                            modifier = Modifier.scale(0.76f)
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { overflowMenuExpanded = true },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = TypeFreeIcons.MoreHoriz,
                                contentDescription = tr("更多操作", "More actions", "更多操作"),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(16.dp)
                                    .rotate(90f)
                            )
                        }

                        DropdownMenu(
                            expanded = overflowMenuExpanded,
                            onDismissRequest = { overflowMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(tr("编辑", "Edit", "編輯"), fontSize = 13.sp) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                onClick = {
                                    overflowMenuExpanded = false
                                    onEdit()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(tr("复制", "Copy", "複製"), fontSize = 13.sp) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = TypeFreeIcons.Copy,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                },
                                onClick = {
                                    overflowMenuExpanded = false
                                    onCopy()
                                }
                            )
                            if (canMoveUp || canMoveDown) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                                DropdownMenuItem(
                                    text = { Text(tr("上移", "Move Up", "上移"), fontSize = 13.sp) },
                                    enabled = canMoveUp,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.KeyboardArrowUp,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        overflowMenuExpanded = false
                                        onMoveUp()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(tr("下移", "Move Down", "下移"), fontSize = 13.sp) },
                                    enabled = canMoveDown,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.KeyboardArrowDown,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        overflowMenuExpanded = false
                                        onMoveDown()
                                    }
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = tr("删除", "Delete", "刪除"),
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = TypeFreeIcons.Trash,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                onClick = {
                                    overflowMenuExpanded = false
                                    onDelete()
                                }
                            )
                        }
                    }
                }
            }

            // Line 2: clean 1-line body preview
            if (bodyPreview.isNotEmpty()) {
                Text(
                    text = bodyPreview,
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = if (phrase.enabled) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.56f)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                )
            }

            // Line 3: compact single-row badges (ONLY rendered if shortcut / voice trigger / disabled)
            if (showBadgesRow) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 3.dp)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (shortcutBadge.isNotEmpty()) {
                        Surface(
                            modifier = Modifier.height(20.dp),
                            shape = RoundedCornerShape(6.dp),
                            color = TypeFreeEmerald.copy(alpha = if (phrase.enabled) 0.12f else 0.06f)
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = shortcutBadge,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (phrase.enabled) {
                                        TypeFreeEmerald
                                    } else {
                                        TypeFreeEmerald.copy(alpha = 0.55f)
                                    },
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    if (voiceBadge.isNotEmpty()) {
                        Surface(
                            modifier = Modifier.height(20.dp),
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(
                                alpha = if (phrase.enabled) 0.78f else 0.42f
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = TypeFreeIcons.Mic,
                                    contentDescription = null,
                                    tint = if (phrase.enabled) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    },
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = voiceBadge,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (phrase.enabled) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    },
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    if (!phrase.enabled) {
                        Surface(
                            modifier = Modifier.height(20.dp),
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tr("已停用", "Disabled", "已停用"),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StarterPresetPacksStrip(
    packs: List<StarterPresetPack>,
    existingPhrases: List<SnippetEntry>,
    appliedCount: Int,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    appLang: AppLang,
    onImportPack: (StarterPresetPack) -> Unit,
    embeddedInGroupCard: Boolean = false
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "starterPacksChevronRotation"
    )

    val content: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Compact collapsible banner header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(ContinuousRoundedCornerShape(8.dp))
                        .background(TypeFreeEmerald.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = TypeFreeIcons.PackageBox,
                        contentDescription = null,
                        tint = TypeFreeEmerald,
                        modifier = Modifier.size(15.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = tr("开箱常用语预置包", "Starter Phrase Packs", "開箱常用語預置包"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = tr("一键补充模板 · 不覆盖已有编码", "One-tap templates · Keeps existing codes", "一鍵補充範本 · 不覆蓋已有編碼"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (appliedCount > 0) {
                    Surface(
                        shape = CircleShape,
                        color = TypeFreeEmerald.copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = tr("已导入 $appliedCount/${packs.size}", "$appliedCount/${packs.size} added", "已匯入 $appliedCount/${packs.size}"),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TypeFreeEmerald,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp)
                        )
                    }
                }

                Icon(
                    imageVector = TypeFreeIcons.ChevronDown,
                    contentDescription = if (expanded) {
                        tr("收起预置包", "Collapse packs", "收起預置包")
                    } else {
                        tr("展开预置包", "Expand packs", "展開預置包")
                    },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(16.dp)
                        .rotate(chevronRotation)
                )
            }

            SmoothDisclosure(expanded = expanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
                    )
                    // Full-bleed LazyRow with horizontal contentPadding avoids hard clipping at inner box padding
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(packs, key = { it.id }) { pack ->
                            val alreadyApplied = remember(existingPhrases, pack) {
                                SnippetMatcher.isStarterPackApplied(existingPhrases, pack)
                            }
                            Surface(
                                modifier = Modifier.width(236.dp),
                                shape = ContinuousRoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
                                border = BorderStroke(
                                    1.dp,
                                    if (alreadyApplied) {
                                        TypeFreeEmerald.copy(alpha = 0.42f)
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)
                                    }
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (appLang == AppLang.EN) pack.titleEn else pack.titleZh,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = tr("${pack.phrases.size} 条", "${pack.phrases.size} items", "${pack.phrases.size} 條"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(start = 6.dp)
                                        )
                                    }
                                    Text(
                                        text = if (appLang == AppLang.EN) pack.subtitleEn else pack.subtitleZh,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        minLines = 2,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        lineHeight = 16.sp
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        pack.previewCodes.forEach { code ->
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
                                            ) {
                                                Text(
                                                    text = code,
                                                    fontSize = 11.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(30.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        if (alreadyApplied) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = TypeFreeEmerald,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = tr("已导入", "Imported", "已匯入"),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = TypeFreeEmerald
                                                )
                                            }
                                        } else {
                                            Button(
                                                onClick = { onImportPack(pack) },
                                                modifier = Modifier.height(30.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = TypeFreeEmerald)
                                            ) {
                                                Text(
                                                    text = tr("一键导入", "Import", "一鍵匯入"),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold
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
        }
    }

    if (embeddedInGroupCard) {
        content()
    } else {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = ContinuousRoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.34f))
        ) {
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClipboardHistorySubPage(
    items: List<ClipboardEntry>,
    totalCount: Int,
    savedPhraseSet: Set<String>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    category: ClipHistoryCategoryFilter,
    onCategoryChange: (ClipHistoryCategoryFilter) -> Unit,
    batchSelectMode: Boolean,
    selectedIds: Set<String>,
    onToggleSelectId: (String) -> Unit,
    onSelectAllVisible: () -> Unit,
    onDeleteSelected: () -> Unit,
    onClearAllHistory: () -> Unit,
    onToggleSaveAsPhrase: (String) -> Unit,
    onCopy: (String) -> Unit,
    onDeleteSingle: (String) -> Unit
) {
    val appLang = LocalAppLanguage.current
    val nowMs = remember(items) { System.currentTimeMillis() }
    var confirmClearAll by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        if (batchSelectMode && items.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = onSelectAllVisible) {
                        Text(
                            if (selectedIds.size == items.size) tr("取消全选", "Deselect All", "取消全選")
                            else tr("全选当前 (${items.size})", "Select All (${items.size})", "全選目前 (${items.size})")
                        )
                    }
                    Button(
                        enabled = selectedIds.isNotEmpty(),
                        onClick = onDeleteSelected,
                        colors = ButtonDefaults.buttonColors(containerColor = TypeFreeRose),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(tr("删除已选 (${selectedIds.size})", "Delete (${selectedIds.size})", "刪除已選 (${selectedIds.size})"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "clip_search_and_filters") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (totalCount > 0 || searchQuery.isNotBlank()) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = onSearchChange,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            placeholder = {
                                Text(tr("搜索剪贴板记录…", "Search clipboard records…", "搜尋剪貼簿紀錄…"), fontSize = 13.sp)
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    IconButton(onClick = { onSearchChange("") }) {
                                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                    }
                                }
                            } else null
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val filters = listOf(
                            ClipHistoryCategoryFilter.ALL to tr("全部", "All", "全部"),
                            ClipHistoryCategoryFilter.CODES to tr("验证码/单号", "Codes", "驗證碼/單號"),
                            ClipHistoryCategoryFilter.LINKS to tr("链接", "Links", "連結"),
                            ClipHistoryCategoryFilter.CONTACTS to tr("号码/邮箱/地址", "Contacts", "號碼/信箱/地址")
                        )
                        filters.forEach { (cat, label) ->
                            val sel = category == cat
                            FilterChip(
                                selected = sel,
                                onClick = { onCategoryChange(cat) },
                                label = { Text(label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = TypeFreeEmerald,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }

                        if (totalCount > 0) {
                            Spacer(modifier = Modifier.width(4.dp))
                            TextButton(
                                onClick = {
                                    if (confirmClearAll) {
                                        confirmClearAll = false
                                        onClearAllHistory()
                                    } else {
                                        confirmClearAll = true
                                    }
                                }
                            ) {
                                Text(
                                    text = if (confirmClearAll) tr("再点一次确认清空", "Tap again to confirm", "再點一次確認清空")
                                    else tr("清空剪贴板 ($totalCount)", "Clear ($totalCount)", "清空剪貼簿 ($totalCount)"),
                                    color = TypeFreeRose,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            if (items.isEmpty()) {
                item(key = "clip_history_empty") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (totalCount == 0) tr("暂无剪贴板记录", "No Clipboard Records", "暫無剪貼簿紀錄")
                                else tr("没有符合筛选条件的剪贴板记录", "No Matching Clips", "沒有符合篩選條件的剪貼簿紀錄"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = tr(
                                    "日常复制的文本会自动暂存在本机（自动跳过密码管理器敏感内容），点「存常用」可永久收入常用语库。",
                                    "Copied text is stored locally (skipping password manager items). Tap \"Save Phrase\" to keep items permanently.",
                                    "日常複製的文字會自動暫存在本機（自動跳過密碼管理器敏感內容），點「存常用」可永久收入常用語庫。"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(items, key = { "clip_${it.id}" }) { entry ->
                    val isSaved = entry.text.trim() in savedPhraseSet
                    val extractions = remember(entry.text, appLang) {
                        ClipboardSmartExtractor.extractAll(entry.text, appLang)
                    }
                    val relTime = remember(entry.timestamp, nowMs, appLang) {
                        ClipboardSmartExtractor.formatRelativeTime(entry.timestamp, nowMs, appLang)
                    }
                    val isChecked = entry.id in selectedIds

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (batchSelectMode) onToggleSelectId(entry.id) else onCopy(entry.text)
                            },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(
                            1.dp,
                            if (isSaved) TypeFreeAmber.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.42f)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (batchSelectMode) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { onToggleSelectId(entry.id) }
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = relTime,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (!batchSelectMode) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            TextButton(
                                                onClick = { onToggleSaveAsPhrase(entry.text) },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                            ) {
                                                Icon(
                                                    imageVector = TypeFreeIcons.Pin,
                                                    contentDescription = null,
                                                    tint = if (isSaved) TypeFreeAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(3.dp))
                                                Text(
                                                    text = if (isSaved) tr("已存常用", "Saved", "已存常用")
                                                    else tr("存常用", "Save Phrase", "存常用"),
                                                    fontSize = 12.sp,
                                                    color = if (isSaved) TypeFreeAmber else MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            TextButton(
                                                onClick = { onCopy(entry.text) },
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(tr("复制", "Copy", "複製"), fontSize = 12.sp)
                                            }
                                            IconButton(
                                                onClick = { onDeleteSingle(entry.id) },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Delete,
                                                    contentDescription = tr("删除", "Delete", "刪除"),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                Text(
                                    text = entry.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis
                                )

                                if (extractions.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        extractions.forEach { ex ->
                                            Surface(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { onCopy(ex.extractedValue) },
                                                shape = RoundedCornerShape(8.dp),
                                                color = TypeFreeEmerald.copy(alpha = 0.12f),
                                                border = BorderStroke(0.8.dp, TypeFreeEmerald.copy(alpha = 0.4f))
                                            ) {
                                                Text(
                                                    text = ex.chipLabel,
                                                    fontSize = 11.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = TypeFreeEmerald,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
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
        }
    }
}

@Composable
private fun ClipboardRulesSubPage(
    repository: AppRepository
) {
    val context = LocalContext.current
    val appLang = LocalAppLanguage.current
    val settings by repository.settings.collectAsState()
    val resolvedBottomSyms = remember(settings.clipboardBottomSymbols) {
        settings.resolvedClipboardBottomSymbols()
    }
    var selectedSlotIdx by remember { mutableStateOf<Int?>(null) }
    var lastSelectedSlotIdx by remember { mutableIntStateOf(0) }
    var paletteCategoryIdx by rememberSaveable { mutableIntStateOf(0) }
    var customSymbolDraft by remember { mutableStateOf("") }

    val activeSlotIdx = selectedSlotIdx?.takeIf { it in resolvedBottomSyms.indices }
    LaunchedEffect(activeSlotIdx) {
        if (activeSlotIdx != null) {
            lastSelectedSlotIdx = activeSlotIdx
        }
    }

    val cnPunctuation = remember {
        listOf("，", "。", "：", "；", "？", "！", "、", "·", "～", "（", "）", "【", "】", "《", "》")
    }
    val enSymbols = remember {
        listOf(":", ",", ".", ";", "?", "!", "/", "\\", "|", "\"", "'", "(", ")", "[", "]", "<", ">", "~")
    }
    val commonExtended = remember {
        listOf("@", "#", "&", "=", "-", "_", "+", "*", "%", "$", "¥", "->", "\n")
    }
    val activeSymbolSet = remember(resolvedBottomSyms) { resolvedBottomSyms.toSet() }

    fun commitSymbols(next: List<String>) {
        val sanitized = ClipboardBottomSymbols.sanitizeList(next)
        val stored = if (sanitized == ClipboardBottomSymbols.DEFAULT_SYMBOLS) null else sanitized
        repository.updateSettings { it.copy(clipboardBottomSymbols = stored) }
    }

    fun submitCustomSymbol() {
        val raw = customSymbolDraft.trim { it == ' ' || it == '\r' || it == '\t' }
        val normalized = when {
            raw == "\\n" || raw == "↵" || raw == "\n" -> "\n"
            else -> raw.take(ClipboardBottomSymbols.MAX_TOKEN_LENGTH)
        }
        if (normalized.isEmpty()) {
            customSymbolDraft = ""
            return
        }
        if (normalized in activeSymbolSet) {
            Toast.makeText(
                context,
                AppStrings.pick(appLang, "该符号已在底栏中", "Symbol already in bottom bar", "該符號已在底欄中"),
                Toast.LENGTH_SHORT
            ).show()
            customSymbolDraft = ""
            return
        }
        if (resolvedBottomSyms.size >= ClipboardBottomSymbols.MAX_SYMBOLS) {
            Toast.makeText(
                context,
                AppStrings.pick(
                    appLang,
                    "最多可配置 ${ClipboardBottomSymbols.MAX_SYMBOLS} 个符号",
                    "Up to ${ClipboardBottomSymbols.MAX_SYMBOLS} symbols allowed",
                    "最多可設定 ${ClipboardBottomSymbols.MAX_SYMBOLS} 個符號"
                ),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        commitSymbols(resolvedBottomSyms + normalized)
        customSymbolDraft = ""
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "rules_switches") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .settingSearchAnchor(SettingAnchorId.CLIPBOARD_HISTORY_RULES, cornerRadius = 16.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PreferenceSwitchRow(
                        title = tr("自动记录剪贴板历史", "Save Clipboard History", "自動記錄剪貼簿歷史"),
                        subtitle = tr(
                            "自动收纳最近 200 条复制文本，自动过滤密码框与密码管理器敏感内容",
                            "Store up to 200 recent clips locally while skipping password fields & password managers",
                            "自動收納最近 200 筆複製文字，自動過濾密碼框與密碼管理器敏感內容"
                        ),
                        checked = settings.clipboardEnabled,
                        onCheckedChange = { enabled ->
                            repository.updateSettings { it.copy(clipboardEnabled = enabled) }
                        }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = tr("临时剪贴板保留期限", "Clipboard History Retention", "臨時剪貼簿保留期限"),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = tr(
                                "仅自动清理未存入「常用语」的临时复制记录，常用语永久保留",
                                "Only expires temporary copied items; Common Phrases are kept permanently",
                                "僅自動清理未存入「常用語」的臨時複製紀錄，常用語永久保留"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        AlignedSelectionGrid(
                            items = HistoryRetention.entries,
                            columns = 3,
                            horizontalSpacing = 8.dp,
                            verticalSpacing = 8.dp
                        ) { option, tileMod ->
                            val selected = settings.clipboardRetention == option
                            AlignedOptionTile(
                                label = AppStrings.historyRetentionLabel(option, appLang),
                                selected = selected,
                                onClick = {
                                    repository.updateSettings { it.copy(clipboardRetention = option) }
                                },
                                modifier = tileMod
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    PreferenceSwitchRow(
                        title = tr("顶栏刚复制内容一键粘贴提示", "Top-Bar Smart Paste Chip", "頂欄剛複製內容一鍵貼上提示"),
                        subtitle = tr(
                            "复制短信验证码、取件码、链接或文本后在键盘顶栏浮现快捷胶囊",
                            "Surface newly copied OTP codes, pickup codes, links, or text in the keyboard top bar",
                            "複製驗證碼、取件碼、連結或文字後在鍵盤頂欄浮現快捷膠囊"
                        ),
                        checked = settings.clipboardQuickPasteSuggestion,
                        onCheckedChange = { enabled ->
                            repository.updateSettings { it.copy(clipboardQuickPasteSuggestion = enabled) }
                        }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    PreferenceSwitchRow(
                        title = tr("在键盘「全部」列表中隐藏已存常用语", "Hide Saved Phrases in 'All' Tab", "在鍵盤「全部」清單中隱藏已存常用語"),
                        subtitle = tr(
                            "开启后已收入「常用」标签的文本不再重复出现在键盘「全部」历史里",
                            "Avoid showing items already in Common Phrases inside the temporary All list",
                            "開啟後已收入「常用」分頁的文字不再重複出現在鍵盤「全部」歷史裡"
                        ),
                        checked = settings.clipboardHidePinnedInAll,
                        onCheckedChange = { hide ->
                            repository.updateSettings { it.copy(clipboardHidePinnedInAll = hide) }
                        }
                    )
                }
            }
        }

        item(key = "rules_bottom_symbols") {
            MochiGroupedCard(cornerRadius = 18.dp) {
                // Header row: title + count badge + Reset button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = tr("剪贴板底部快捷符号", "Clipboard Bottom Quick Symbols", "剪貼簿底部快捷符號"),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            shape = CircleShape,
                            color = TypeFreeEmerald.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = "${resolvedBottomSyms.size}/${ClipboardBottomSymbols.MAX_SYMBOLS}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = TypeFreeEmerald,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    TextButton(
                        onClick = {
                            selectedSlotIdx = null
                            repository.updateSettings { it.copy(clipboardBottomSymbols = null) }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = tr("恢复默认", "Reset", "恢復預設"),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                // Section A: Visual current bottom-bar preview + zero-spacedBy-jump slot toolbar
                Column(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = ContinuousRoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            resolvedBottomSyms.forEachIndexed { idx, sym ->
                                val isSlotSelected = activeSlotIdx == idx
                                Surface(
                                    onClick = {
                                        selectedSlotIdx = if (isSlotSelected) null else idx
                                    },
                                    modifier = Modifier
                                        .height(34.dp)
                                        .widthIn(min = 34.dp),
                                    shape = ContinuousRoundedCornerShape(9.dp),
                                    color = if (isSlotSelected) {
                                        TypeFreeEmerald.copy(alpha = 0.16f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                    border = BorderStroke(
                                        width = if (isSlotSelected) 1.4.dp else 1.dp,
                                        color = if (isSlotSelected) {
                                            TypeFreeEmerald
                                        } else {
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)
                                        }
                                    )
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 9.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = ClipboardBottomSymbols.displayLabel(sym),
                                            fontSize = 14.sp,
                                            fontWeight = if (isSlotSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSlotSelected) {
                                                TypeFreeEmerald
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Compact 1-line edit toolbar revealed smoothly below preview (padding inside SmoothDisclosure)
                    SmoothDisclosure(expanded = activeSlotIdx != null) {
                        val safeIdx = lastSelectedSlotIdx.coerceIn(0, (resolvedBottomSyms.size - 1).coerceAtLeast(0))
                        val safeSym = resolvedBottomSyms.getOrNull(safeIdx).orEmpty()
                        val canMoveLeft = activeSlotIdx != null && safeIdx > 0
                        val canMoveRight = activeSlotIdx != null && safeIdx < resolvedBottomSyms.lastIndex
                        val canRemove = activeSlotIdx != null && resolvedBottomSyms.size > 1

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = ContinuousRoundedCornerShape(10.dp),
                                color = TypeFreeEmerald.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, TypeFreeEmerald.copy(alpha = 0.28f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${ClipboardBottomSymbols.displayLabel(safeSym)}  #${safeIdx + 1}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace,
                                        color = TypeFreeEmerald,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        BatchActionPill(
                                            label = tr("← 左移", "← Left", "← 左移"),
                                            enabled = canMoveLeft,
                                            containerColor = MaterialTheme.colorScheme.surface,
                                            contentColor = MaterialTheme.colorScheme.onSurface,
                                            borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.30f),
                                            onClick = {
                                                if (safeIdx > 0) {
                                                    val updated = resolvedBottomSyms.toMutableList()
                                                    val tmp = updated[safeIdx - 1]
                                                    updated[safeIdx - 1] = updated[safeIdx]
                                                    updated[safeIdx] = tmp
                                                    selectedSlotIdx = safeIdx - 1
                                                    commitSymbols(updated)
                                                }
                                            }
                                        )
                                        BatchActionPill(
                                            label = tr("右移 →", "Right →", "右移 →"),
                                            enabled = canMoveRight,
                                            containerColor = MaterialTheme.colorScheme.surface,
                                            contentColor = MaterialTheme.colorScheme.onSurface,
                                            borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.30f),
                                            onClick = {
                                                if (safeIdx < resolvedBottomSyms.lastIndex) {
                                                    val updated = resolvedBottomSyms.toMutableList()
                                                    val tmp = updated[safeIdx + 1]
                                                    updated[safeIdx + 1] = updated[safeIdx]
                                                    updated[safeIdx] = tmp
                                                    selectedSlotIdx = safeIdx + 1
                                                    commitSymbols(updated)
                                                }
                                            }
                                        )
                                        BatchActionPill(
                                            label = tr("✕ 移除", "✕ Remove", "✕ 移除"),
                                            enabled = canRemove,
                                            containerColor = TypeFreeRose.copy(alpha = 0.14f),
                                            contentColor = TypeFreeRose,
                                            borderColor = TypeFreeRose.copy(alpha = 0.42f),
                                            onClick = {
                                                if (resolvedBottomSyms.size > 1) {
                                                    val updated = resolvedBottomSyms.toMutableList()
                                                    updated.removeAt(safeIdx)
                                                    selectedSlotIdx = null
                                                    commitSymbols(updated)
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    SmoothDisclosure(expanded = activeSlotIdx == null) {
                        Text(
                            text = tr(
                                "点按上方任意符号可调整顺序或移除",
                                "Tap any symbol above to reorder or remove it",
                                "點按上方任意符號可調整順序或移除"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))

                // Section B: Categorized one-tap preset palette
                val paletteTabs = listOf(
                    tr("中文标点", "CN Punct", "中文標點"),
                    tr("英文符号", "EN Marks", "英文符號"),
                    tr("常用扩展", "Extended", "常用擴充")
                )
                SpringSegmentedControl(
                    options = paletteTabs,
                    selectedIndex = paletteCategoryIdx,
                    onSelect = { paletteCategoryIdx = it },
                    compact = true,
                    modifier = Modifier.fillMaxWidth()
                )

                val activePalette = when (paletteCategoryIdx) {
                    1 -> enSymbols
                    2 -> commonExtended
                    else -> cnPunctuation
                }
                AlignedSelectionGrid(
                    items = activePalette,
                    columns = 6,
                    horizontalSpacing = 6.dp,
                    verticalSpacing = 6.dp
                ) { sym, tileMod ->
                    val isSelected = sym in activeSymbolSet
                    AlignedOptionTile(
                        label = ClipboardBottomSymbols.displayLabel(sym),
                        selected = isSelected,
                        minHeight = 36.dp,
                        onClick = {
                            if (isSelected) {
                                if (resolvedBottomSyms.size <= 1) {
                                    Toast.makeText(
                                        context,
                                        AppStrings.pick(
                                            appLang,
                                            "至少保留 1 个快捷符号",
                                            "Keep at least 1 quick symbol",
                                            "至少保留 1 個快捷符號"
                                        ),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    selectedSlotIdx = null
                                    commitSymbols(resolvedBottomSyms.filterNot { it == sym })
                                }
                            } else {
                                if (resolvedBottomSyms.size >= ClipboardBottomSymbols.MAX_SYMBOLS) {
                                    Toast.makeText(
                                        context,
                                        AppStrings.pick(
                                            appLang,
                                            "最多可配置 ${ClipboardBottomSymbols.MAX_SYMBOLS} 个符号",
                                            "Up to ${ClipboardBottomSymbols.MAX_SYMBOLS} symbols allowed",
                                            "最多可設定 ${ClipboardBottomSymbols.MAX_SYMBOLS} 個符號"
                                        ),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    commitSymbols(resolvedBottomSyms + sym)
                                }
                            }
                        },
                        modifier = tileMod
                    )
                }

                // Section C: Compact + custom symbol input row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp),
                        shape = ContinuousRoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                        border = BorderStroke(
                            1.dp,
                            if (customSymbolDraft.isNotBlank()) {
                                TypeFreeEmerald.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (customSymbolDraft.isEmpty()) {
                                    Text(
                                        text = tr(
                                            "输入自定义符号或短词，如 →、¥、↵",
                                            "Custom symbol or token, e.g. →, ¥, ↵",
                                            "輸入自訂符號或短詞，如 →、¥、↵"
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontSize = 12.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = customSymbolDraft,
                                    onValueChange = { next ->
                                        customSymbolDraft = next.take(ClipboardBottomSymbols.MAX_TOKEN_LENGTH + 2)
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { submitCustomSymbol() }),
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(TypeFreeEmerald),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    val canAdd = customSymbolDraft.isNotBlank()
                    Surface(
                        onClick = { submitCustomSymbol() },
                        enabled = canAdd,
                        modifier = Modifier.height(38.dp),
                        shape = ContinuousRoundedCornerShape(10.dp),
                        color = if (canAdd) TypeFreeEmerald else TypeFreeEmerald.copy(alpha = 0.35f)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tr("添加", "Add", "新增"),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val MAX_BATCH_IMPORT_FILE_BYTES = 2 * 1024 * 1024

@Composable
private fun BatchImportPhrasesDialog(
    draftText: String,
    onDraftChange: (String) -> Unit,
    onPickFile: () -> Unit,
    onPasteClipboard: () -> Unit,
    onDismiss: () -> Unit,
    onConfirmImport: (String) -> Unit
) {
    val appLang = LocalAppLanguage.current
    val mixedPreview = remember(draftText) {
        if (draftText.isBlank()) null else AndroidDirectCommandImporter.previewMixedBatch(draftText)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = ContinuousRoundedCornerShape(22.dp),
        title = {
            Text(
                text = tr("批量导入常用语", "Batch Import Common Phrases", "批次匯入常用語"),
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
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.30f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = tr("自动识别常见短语格式（不覆盖已有短码）：", "Auto-detects common formats (keeps existing codes):", "自動識別常見短語格式（不覆蓋已有短碼）："),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "• 搜狗 / 微信短语：yx,1=name@example.com",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "• Rime / 制表符：短语\\t编码  或  /编码\\t标题\\t内容",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = tr("• 纯文本：每行一条常用语", "• Plain text: one phrase per line", "• 純文字：每行一條常用語"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = tr(
                                "• 直通车：\$cmd(内容,标题)\\t/编码（自动归入直通车，过滤仅桌面命令）",
                                "• Direct Cmd: \$cmd(body,label)\\t/code (auto-routed; desktop-only skipped)",
                                "• 直通車：\$cmd(內容,標題)\\t/編碼（自動歸入直通車，過濾僅桌面命令）"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = draftText,
                    onValueChange = onDraftChange,
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 5,
                    maxLines = 9,
                    shape = RoundedCornerShape(10.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    placeholder = {
                        Text(
                            text = tr(
                                "在此粘贴多行短语文本，或点击下方按钮选择 .txt / .tsv 文件…",
                                "Paste multi-line phrases here, or pick a .txt / .tsv file below…",
                                "在此貼上多行短語文字，或點選下方按鈕選擇 .txt / .tsv 檔案…"
                            ),
                            fontSize = 12.sp
                        )
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onPickFile,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = tr("选择 .txt/.tsv 文件", "Pick .txt/.tsv File", "選擇 .txt/.tsv 檔案"),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(
                        onClick = onPasteClipboard,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(tr("粘贴剪贴板", "Paste", "貼上剪貼簿"), fontSize = 12.sp)
                    }
                }

                if (mixedPreview != null) {
                    Text(
                        text = mixedPreview.formatPreview(appLang),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (mixedPreview.totalRecognized > 0) TypeFreeEmerald else TypeFreeAmber
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = draftText.isNotBlank(),
                onClick = { onConfirmImport(draftText) },
                colors = ButtonDefaults.buttonColors(containerColor = TypeFreeEmerald),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(tr("开始导入", "Import", "開始匯入"), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("取消", "Cancel", "取消"))
            }
        }
    )
}

@Composable
private fun ExportPhrasesDialog(
    phraseCount: Int,
    onDismiss: () -> Unit,
    onCopyAll: () -> Unit,
    onSaveToFile: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = ContinuousRoundedCornerShape(22.dp),
        title = {
            Text(
                text = tr("导出全部常用语", "Export Common Phrases", "匯出全部常用語"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = tr(
                        "当前共 $phraseCount 条常用语。导出内容采用 TypeFree 标准制表符格式（/快捷码、标题、正文与语音口令），支持在手机或电脑端无损重新导入。",
                        "Exporting $phraseCount phrase(s) in lossless TypeFree TSV format (/code, title, content, voice triggers) ready for re-import on any device.",
                        "目前共 $phraseCount 條常用語。匯出內容採用 TypeFree 標準定位字元格式，支援在手機或電腦端無損重新匯入。"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )
                Button(
                    onClick = onCopyAll,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TypeFreeEmerald)
                ) {
                    Text(tr("一键复制到剪贴板", "Copy All to Clipboard", "一鍵複製至剪貼簿"), fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onSaveToFile,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(tr("导出为 typefree-phrases.txt 文件", "Save as typefree-phrases.txt", "匯出為 typefree-phrases.txt 檔案"))
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("关闭", "Close", "關閉"))
            }
        }
    )
}

private fun copyTextToSystemClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    runCatching {
        cm.setPrimaryClip(ClipData.newPlainText("TypeFree", text))
    }
}
