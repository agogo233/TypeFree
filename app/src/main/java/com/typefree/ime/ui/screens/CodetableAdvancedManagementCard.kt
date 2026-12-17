package com.typefree.ime.ui.screens

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
    var showPasteDialog by remember { mutableStateOf(false) }
    var pasteBuffer by remember { mutableStateOf("") }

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

    fun runPangImport(rawText: String) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val r = rimeDataManager.importPangMixedDictSync(rawText, schemaId)
                    if (r.ok && rimeDataManager.isReady) {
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
                onFeedback(false, "读取词库文件为空或编码不支持（请使用 UTF-8 文本）")
            } else {
                runPangImport(text)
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
                            "支持混合粘贴五段式暗词库（前缀#后缀#编码#1#1 / &ocul&1&1）、\$cmd(正文,标签)、明词库及 #删 / #固 规则，自动分类导入。",
                            "Supports mixed 5-segment context triggers (# / &), \$cmd(body,label), user phrases, and #删 / #固 modifiers.",
                            "支援混合貼上五段式暗詞庫、\$cmd(正文,標籤)、明詞庫及 #刪 / #固 規則。"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                        runPangImport(content)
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

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = tr(
                "支持上下文暗首选/纠错、上屏无码自动展开（##1#1）及 ocul / /ul 双检多级模板与配液循环切换。",
                "Supports context-aware top-1 overrides, post-commit auto menus (##1#1), and ocul / /ul dual-lookup templates.",
                "支援上下文暗首選/糾錯、上屏無碼自動展開（##1#1）及 ocul / /ul 雙檢多級範本。"
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                enabled = !isBusy,
                onClick = { txtLauncher.launch("text/*") },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(tr("导入 .txt 文件", "Import .txt", "匯入 .txt 檔案"), style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                enabled = !isBusy,
                onClick = { showPasteDialog = true },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(tr("粘贴文本导入", "Paste Rules", "貼上文字匯入"), style = MaterialTheme.typography.labelMedium)
            }
            Spacer(modifier = Modifier.weight(1f))
            if (rules.isNotEmpty()) {
                TextButton(
                    enabled = !isBusy,
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                rimeDataManager.clearContextTriggerRulesSync(schemaId)
                                if (rimeDataManager.isReady) {
                                    runCatching { rimeDataManager.reloadActiveEnhancedSchema(schemaId) }
                                }
                            }
                            refreshRules()
                            onFeedback(true, "✓ 已清空暗词库与双检规则")
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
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
            Text(
                text = tr(
                    "当前生效 ${rules.size} 条暗词库/双检规则（预览前 ${minOf(12, rules.size)} 条）：",
                    "Active rules: ${rules.size} (showing first ${minOf(12, rules.size)}):",
                    "目前生效 ${rules.size} 條暗詞庫/雙檢規則："
                ),
                style = MaterialTheme.typography.labelMedium,
                color = TypeFreeEmerald,
                fontWeight = FontWeight.SemiBold
            )
            rules.take(12).forEach { rule ->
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
                    }
                }
            }
        }
    }
}
