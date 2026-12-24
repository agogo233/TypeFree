package com.typefree.ime.ui.screens

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.typefree.core.ime.enhancer.CodetableCodeDeriver
import com.typefree.core.ime.enhancer.ContextTriggerDictManager
import com.typefree.core.ime.enhancer.ContextTriggerRule
import com.typefree.ime.i18n.tr
import com.typefree.ime.ime.engine.RimeDataManager
import com.typefree.ime.ime.engine.RimeDeploymentState
import com.typefree.ime.ui.theme.TypeFreeEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object XiaohePhraseCodeHelper {
    fun deriveXiaohe4Code(
        phrase: String,
        reverseLookupMap: Map<String, List<String>>
    ): String? = CodetableCodeDeriver.deriveXiaohe4Code(phrase, reverseLookupMap)
}

@Composable
private fun CodetableBadgePill(
    text: String,
    highlight: Boolean,
    monospace: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (highlight) {
            TypeFreeEmerald.copy(alpha = 0.14f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        }
    ) {
        Text(
            text = text,
            style = if (monospace) {
                MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
            } else {
                MaterialTheme.typography.labelSmall
            },
            fontWeight = FontWeight.SemiBold,
            color = if (highlight) TypeFreeEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}


@Composable
internal fun ContextTriggerRulesSection(
    context: Context,
    rimeDataManager: RimeDataManager,
    schemaId: String,
    deployState: RimeDeploymentState,
    metadataVersion: Long,
    isBusy: Boolean,
    onFeedback: (Boolean, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var rules by remember { mutableStateOf<List<ContextTriggerRule>>(emptyList()) }
    var searchQuery by rememberSaveable(schemaId) { mutableStateOf("") }
    var displayLimit by remember(schemaId, searchQuery) { mutableIntStateOf(50) }
    var overwriteOnImport by rememberSaveable { mutableStateOf(false) }
    var showPasteDialog by remember { mutableStateOf(false) }
    var pasteBuffer by remember { mutableStateOf("") }
    var editingRule by remember { mutableStateOf<ContextTriggerRule?>(null) }
    var showSourceEditor by remember { mutableStateOf(false) }

    fun refreshRules() {
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    rimeDataManager.getContextTriggerManager(schemaId).listRules()
                }.getOrDefault(emptyList())
            }
            rules = loaded
        }
    }

    LaunchedEffect(schemaId, deployState, metadataVersion) {
        refreshRules()
    }

    fun runPangImport(rawText: String, overwrite: Boolean) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val r = rimeDataManager.importPangMixedDictSync(
                        rawText = rawText,
                        schemaId = schemaId,
                        overwriteContextRules = overwrite
                    )
                    if (r.ok && (r.userPhrasesAdded > 0 || r.pinnedPhrasesAdded > 0) && rimeDataManager.isReady) {
                        runCatching { rimeDataManager.reloadActiveEnhancedSchema(schemaId) }
                    }
                    r
                }
            }
            val (ok, message) = result.fold(
                onSuccess = { it.ok to it.summaryMessage },
                onFailure = { err ->
                    val detail = err.message?.takeIf { it.isNotBlank() } ?: err.javaClass.simpleName
                    false to "导入失败：$detail"
                }
            )
            refreshRules()
            onFeedback(ok, message)
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    val txtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        ContextTriggerDictManager.decodeTextAutoCharset(stream.readBytes())
                    }
                }.getOrNull()
            }
            if (text.isNullOrBlank()) {
                onFeedback(false, "读取词库文件为空或编码不支持")
            } else {
                runPangImport(text, overwrite = overwriteOnImport)
            }
        }
    }

    if (showPasteDialog) {
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            title = {
                Text(
                    tr(
                        "粘贴小胖暗词库 / 双检用户编码",
                        "Paste PangIME Context & Dual-Lookup Rules",
                        "貼上小胖暗詞庫 / 雙檢使用者編碼"
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        tr(
                            "支持混合粘贴五段式暗词库（前缀#后缀#编码#1#1 / &ocul&1&1）、\$cmd(正文,标签)、明词库及 #删 / #固 规则。",
                            "Supports mixed 5-segment context triggers (# / &), \$cmd(body,label), user phrases, and #删 / #固 modifiers.",
                            "支援混合貼上五段式暗詞庫、\$cmd(正文,標籤)、明詞庫及 #刪 / #固 規則。"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = { overwriteOnImport = false },
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(
                                width = if (!overwriteOnImport) 1.5.dp else 0.8.dp,
                                color = if (!overwriteOnImport) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            )
                        ) {
                            Text(tr("追加合并", "Merge", "追加合併"), style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = { overwriteOnImport = true },
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(
                                width = if (overwriteOnImport) 1.5.dp else 0.8.dp,
                                color = if (overwriteOnImport) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            )
                        ) {
                            Text(tr("覆盖替换双检库", "Replace All", "覆蓋替換雙檢庫"), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    OutlinedTextField(
                        value = pasteBuffer,
                        onValueChange = { pasteBuffer = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 6,
                        maxLines = 12,
                        placeholder = {
                            Text("阿莫西林#[阿莫西林胶囊|阿莫西林片]##1#1\n检测#监测血压#xtya#1#1")
                        }
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = pasteBuffer.isNotBlank(),
                    onClick = {
                        val content = pasteBuffer
                        pasteBuffer = ""
                        showPasteDialog = false
                        runPangImport(content, overwrite = overwriteOnImport)
                    }
                ) {
                    Text(tr("导入并生效", "Import", "匯入並生效"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteDialog = false }) {
                    Text(tr("取消", "Cancel", "取消"))
                }
            }
        )
    }

    editingRule?.let { targetRule ->
        var rawDraft by rememberSaveable(targetRule.orderIndex, targetRule.rawLine) { mutableStateOf(targetRule.rawLine) }
        var editError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { editingRule = null },
            title = { Text(tr("编辑双检 / 暗词库规则", "Edit Dual-Lookup Rule", "編輯雙檢 / 暗詞庫規則")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = tr(
                            "直接修改五段式规则原文（格式：前缀#展开内容#编码#序号#是否替换前缀），保存后毫秒级生效。",
                            "Edit 5-segment rule text directly (prefix#target#code#rank#replace).",
                            "直接修改五段式規則原文，儲存後即時生效。"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = rawDraft,
                        onValueChange = { rawDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                    )
                    if (!editError.isNullOrBlank()) {
                        Text(editError.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = rawDraft.isNotBlank(),
                    onClick = {
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                runCatching {
                                    rimeDataManager.updateContextTriggerRuleSync(
                                        schemaId = schemaId,
                                        orderIndex = targetRule.orderIndex,
                                        expectedRawLine = targetRule.rawLine,
                                        newRawLine = rawDraft
                                    )
                                }
                            }
                            res.fold(
                                onSuccess = {
                                    editingRule = null
                                    refreshRules()
                                    onFeedback(true, "✓ 已修改双检规则并立即生效")
                                },
                                onFailure = { err ->
                                    editError = err.message ?: "语法格式有误"
                                }
                            )
                        }
                    }
                ) {
                    Text(tr("保存并生效", "Save", "儲存並生效"))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingRule = null }) {
                    Text(tr("取消", "Cancel", "取消"))
                }
            }
        )
    }

    if (showSourceEditor) {
        LexiconSourceEditorDialog(
            title = "$schemaId.context_triggers.txt",
            loadPayload = {
                val text = rimeDataManager.exportContextTriggerSourceSync(schemaId)
                val cnt = if (text.isEmpty()) 0 else text.lines().size
                com.typefree.core.ime.importer.SubDictToggleManager.EditableDictSourcePayload(
                    ok = true,
                    content = text,
                    lineCount = cnt,
                    tooLarge = false
                )
            },
            savePayload = { raw ->
                val res = rimeDataManager.saveContextTriggerSourceSync(schemaId, raw)
                if (res.ok) {
                    true to "✓ 已保存双检源码并生效（当前共 ${res.activeRuleCount} 条规则）"
                } else {
                    false to (res.errorMessage ?: "语法校验未通过")
                }
            },
            onDismiss = { showSourceEditor = false },
            onSaved = { msg ->
                showSourceEditor = false
                refreshRules()
                onFeedback(true, msg)
            }
        )
    }

    val normalizedQuery = remember(searchQuery) { searchQuery.trim().lowercase() }
    val filteredRules = remember(rules, normalizedQuery) {
        if (normalizedQuery.isEmpty()) {
            rules
        } else {
            rules.filter { rule ->
                rule.rawLine.lowercase().contains(normalizedQuery) ||
                    rule.triggerCode.lowercase().contains(normalizedQuery) ||
                    rule.prefixSpecs.any { it.lowercase().contains(normalizedQuery) } ||
                    rule.targets.any { it.displayLabel.lowercase().contains(normalizedQuery) || it.commitText.lowercase().contains(normalizedQuery) }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = tr(
                "支持上下文暗首选/纠错、上屏无码自动展开（##1#1）及 ocul / /ul 双检模板；支持在下方搜改单条、源码直编，或在 MT 管理器「添加本地存储 → TypeFree 词库」直接改源文件（切回键盘自动热生效）。",
                "Supports context-aware overrides, post-commit auto menus (##1#1), ocul / /ul dual-lookup, in-app raw editor, and Android DocumentsProvider external editing.",
                "支援上下文暗首選、無碼自動展開及 ocul 雙檢範本；支援單條搜改、原始碼直編與外部檔案管理直改自動熱生效。"
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                enabled = !isBusy,
                onClick = {
                    overwriteOnImport = false
                    txtLauncher.launch("text/*")
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(tr("导入 .txt", "Import .txt", "匯入 .txt"), style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                enabled = !isBusy,
                onClick = { showPasteDialog = true },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(tr("粘贴导入", "Paste", "貼上匯入"), style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                enabled = !isBusy,
                onClick = { showSourceEditor = true },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(tr("源码直编", "Edit Text", "原始碼直編"), style = MaterialTheme.typography.labelMedium)
            }
            Spacer(modifier = Modifier.weight(1f))
            if (rules.isNotEmpty()) {
                TextButton(
                    enabled = !isBusy,
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                rimeDataManager.clearContextTriggerRulesSync(schemaId)
                            }
                            refreshRules()
                            onFeedback(true, "✓ 已清空暗词库与双检规则并立即生效")
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    Text(
                        tr("清空 (${rules.size})", "Clear (${rules.size})", "清空 (${rules.size})"),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        if (rules.isNotEmpty()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Search, contentDescription = null, modifier = Modifier.size(17.dp))
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                },
                placeholder = {
                    Text(
                        text = tr("搜索双检前缀、编码或展开词条…", "Search prefix, code, or target…", "搜尋雙檢前綴、編碼或展開詞條…"),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            )

            Text(
                text = if (normalizedQuery.isEmpty()) {
                    tr("当前生效 ${rules.size} 条暗词库/双检规则：", "Active rules: ${rules.size}:", "目前生效 ${rules.size} 條暗詞庫/雙檢規則：")
                } else {
                    tr("匹配 ${filteredRules.size} / ${rules.size} 条规则：", "Matched ${filteredRules.size} / ${rules.size}:", "符合 ${filteredRules.size} / ${rules.size} 條：")
                },
                style = MaterialTheme.typography.labelMedium,
                color = TypeFreeEmerald,
                fontWeight = FontWeight.SemiBold
            )

            val visibleRules = filteredRules.take(displayLimit)
            visibleRules.forEach { rule ->
                val codeTag = rule.triggerCode.ifEmpty { "自动" }
                val modeTag = if (rule.replacePrefix) "替换" else "追加"
                val prefixSummary = rule.prefixSpecs.joinToString("|")
                val targetSummary = rule.targets.joinToString(" / ") { it.displayLabel }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CodetableBadgePill(text = "$codeTag·$modeTag", highlight = rule.replacePrefix, monospace = true)
                        Text(
                            text = "$prefixSummary → $targetSummary",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { editingRule = rule },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = tr("编辑规则", "Edit", "編輯規則"),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    val removed = withContext(Dispatchers.IO) {
                                        rimeDataManager.removeContextTriggerRuleSync(
                                            schemaId = schemaId,
                                            orderIndex = rule.orderIndex,
                                            expectedRawLine = rule.rawLine
                                        )
                                    }
                                    if (removed) {
                                        refreshRules()
                                        onFeedback(true, "✓ 已删除该条双检规则并立即生效")
                                    }
                                }
                            },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = tr("删除规则", "Delete", "刪除規則"),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
            if (filteredRules.size > visibleRules.size) {
                TextButton(
                    onClick = { displayLimit += 50 },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(tr("显示更多（剩余 ${filteredRules.size - visibleRules.size} 条）", "Show More", "顯示更多"))
                }
            }
        }
    }
}
