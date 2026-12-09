package com.typefree.ime.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.unit.sp
import com.typefree.core.ime.importer.SubDictToggleManager
import com.typefree.ime.i18n.AppStrings
import com.typefree.ime.i18n.LocalAppLanguage
import com.typefree.ime.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class CustomDictPreviewSpec(
    val title: String,
    val relativePath: String,
    val isPinyin: Boolean,
    val canDelete: Boolean = false,
    val loadPage: suspend (query: String, limit: Int) -> SubDictToggleManager.DictPreviewPage,
    val onDelete: (suspend () -> Unit)? = null
)

private const val PINYIN_TXT_TEMPLATE = """# TypeFree 自定义拼音词库 (.txt 纯词表样例)
# 一行一个词即可自动注音（全拼/双拼/九键通用）；也可附带权重或指定多音字读音
思维链
提示词
大语言模型	200
长安	chang an	100
"""

private const val PINYIN_YAML_TEMPLATE = """# Rime dictionary
# encoding: utf-8
---
name: my_custom_pinyin
version: "1.0"
sort: by_weight
use_preset_vocabulary: false
...
思维链	si wei lian	100
提示词	ti shi ci	100
大语言模型		200
多模态
"""

private const val CODETABLE_YAML_TEMPLATE = """# Rime dictionary
# encoding: utf-8
---
name: my_xiaohe_ext
version: "1.0"
sort: original
use_preset_vocabulary: false
...
思维链	swlm	100
提示词	tuci	100
智能体	vntt	100
"""

private fun copyTemplateToClipboard(context: Context, label: String, content: String, toastMessage: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText(label, content))
    Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
}

@Composable
internal fun CustomDictEntriesPreviewDialog(
    spec: CustomDictPreviewSpec,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var searchQuery by rememberSaveable(spec.relativePath) { mutableStateOf("") }
    var page by remember(spec.relativePath) { mutableStateOf<SubDictToggleManager.DictPreviewPage?>(null) }
    var isLoading by remember(spec.relativePath) { mutableStateOf(true) }
    var isDeleting by remember(spec.relativePath) { mutableStateOf(false) }

    LaunchedEffect(spec, searchQuery) {
        isLoading = true
        val loaded = withContext(Dispatchers.IO) {
            runCatching { spec.loadPage(searchQuery, 500) }
                .getOrElse { SubDictToggleManager.DictPreviewPage(0, 0, emptyList()) }
        }
        page = loaded
        isLoading = false
    }

    AlertDialog(
        onDismissRequest = { if (!isDeleting) onDismiss() },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = spec.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    val currentPage = page
                    if (currentPage != null && !currentPage.isBinaryOnly) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                        ) {
                            Text(
                                text = if (searchQuery.isBlank()) {
                                    tr(
                                        "共 ${currentPage.totalCount} 词",
                                        "${currentPage.totalCount} words",
                                        "共 ${currentPage.totalCount} 詞"
                                    )
                                } else {
                                    "${currentPage.matchedCount} / ${currentPage.totalCount}"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = spec.relativePath,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            val currentPage = page
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (currentPage?.isBinaryOnly != true) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = if (spec.isPinyin) {
                                    tr("搜索词条或拼音...", "Search word or Pinyin...", "搜尋詞條或拼音...")
                                } else {
                                    tr("搜索词条或编码...", "Search word or code...", "搜尋詞條或編碼...")
                                },
                                fontSize = 12.sp
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        },
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                when {
                    isLoading && currentPage == null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 140.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                        }
                    }
                    currentPage?.isBinaryOnly == true -> {
                        Text(
                            text = tr(
                                "当前词库为预编译二进制表 (.table.bin)，不含明文源文件；所有自定义导入的 .dict.yaml / .tsv / .txt 词库均可直接浏览与搜索全部词条。",
                                "This built-in lexicon is a precompiled binary (.table.bin) without plain-text source. All user-imported .dict.yaml / .tsv / .txt dictionaries support full word browsing and search.",
                                "目前詞庫為預編譯二進位表 (.table.bin)，不含明文原始檔；所有自訂匯入的 .dict.yaml / .tsv / .txt 詞庫均可直接瀏覽與搜尋全部詞條。"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    currentPage == null || currentPage.entries.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 100.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (searchQuery.isNotBlank()) {
                                    tr("没有匹配的词条", "No matching entries", "沒有符合的詞條")
                                } else {
                                    tr("词库暂无词条", "No entries found", "詞庫暫無詞條")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 140.dp, max = 340.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            itemsIndexed(
                                items = currentPage.entries,
                                key = { idx, item -> "$idx:${item.word}:${item.code}" }
                            ) { _, entry ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = entry.word,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 8.dp)
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (entry.code.isNotEmpty()) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = MaterialTheme.colorScheme.surface
                                                ) {
                                                    Text(
                                                        text = entry.code,
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontFamily = FontFamily.Monospace
                                                        ),
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            } else if (spec.isPinyin) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                                                ) {
                                                    Text(
                                                        text = tr("自动注音", "Auto", "自動注音"),
                                                        fontSize = 10.sp,
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            val entryWeight = entry.weight
                                            if (!entryWeight.isNullOrEmpty()) {
                                                Text(
                                                    text = entryWeight,
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (currentPage.matchedCount > currentPage.entries.size) {
                            Text(
                                text = tr(
                                    "当前显示前 ${currentPage.entries.size} 条，输入关键词可检索全部 ${currentPage.totalCount} 条词条",
                                    "Showing first ${currentPage.entries.size} items · Search to filter all ${currentPage.totalCount} entries",
                                    "目前顯示前 ${currentPage.entries.size} 條，輸入關鍵字可檢索全部 ${currentPage.totalCount} 條詞條"
                                ),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isDeleting
            ) {
                Text(tr("关闭", "Close", "關閉"))
            }
        },
        dismissButton = if (spec.canDelete && spec.onDelete != null) {
            {
                TextButton(
                    onClick = {
                        isDeleting = true
                        scope.launch {
                            try {
                                spec.onDelete.invoke()
                                onDismiss()
                            } finally {
                                isDeleting = false
                            }
                        }
                    },
                    enabled = !isDeleting
                ) {
                    Text(
                        text = if (isDeleting) {
                            tr("移除中...", "Removing...", "移除中...")
                        } else {
                            tr("移除此词库", "Remove Dict", "移除此詞庫")
                        },
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        } else {
            null
        }
    )
}

@Composable
internal fun PinyinCustomDictSampleHelper(
    context: Context,
    modifier: Modifier = Modifier
) {
    val appLang = LocalAppLanguage.current
    var expanded by rememberSaveable { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tr(
                        "📋 词库怎么组织？查看样例与一键复制模板",
                        "📋 Lexicon format guide & copyable templates",
                        "📋 詞庫怎麼組織？查看樣例與一鍵複製範本"
                    ),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = tr(
                            "支持两种方式（全拼 / 双拼 / 九键同步生效）：\n1. 纯词表 .txt（最省事）：一行一个词（如「思维链」），或「词条 + Tab + 权重」，底层自动补齐拼音。\n2. 小鹤同款 .dict.yaml / .tsv：保留 --- 与 ... 表头，第 2 列写空格分隔或连写拼音（如 si wei lian 或 siweilian）用于指定多音字读音，也可留空自动注音。",
                            "Supports two formats (shared across Full/Double/T9 Pinyin):\n1. Plain word-list .txt: one word per line (auto-encoded) or word + Tab + weight.\n2. Rime .dict.yaml / .tsv: same header as Xiaohe, with spaced or concatenated Pinyin in col 2.",
                            "支援兩種方式（全拼 / 雙拼 / 九鍵同步生效）：\n1. 純詞表 .txt（最省事）：一行一個詞（如「思維鏈」），或「詞條 + Tab + 權重」，底層自動補齊拼音。\n2. 小鶴同款 .dict.yaml / .tsv：保留 --- 與 ... 表頭，第 2 列寫空格分隔或連寫拼音。"
                        ),
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Text(
                            text = PINYIN_YAML_TEMPLATE.trim(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                lineHeight = 14.5.sp
                            ),
                            modifier = Modifier.padding(8.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                copyTemplateToClipboard(
                                    context = context,
                                    label = "pinyin_txt_template",
                                    content = PINYIN_TXT_TEMPLATE,
                                    toastMessage = AppStrings.pick(
                                        appLang,
                                        "已复制 .txt 纯词表模板",
                                        "Copied .txt word-list template",
                                        "已複製 .txt 純詞表範本"
                                    )
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(tr("复制 .txt 模板", "Copy .txt", "複製 .txt 範本"), fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                copyTemplateToClipboard(
                                    context = context,
                                    label = "pinyin_yaml_template",
                                    content = PINYIN_YAML_TEMPLATE,
                                    toastMessage = AppStrings.pick(
                                        appLang,
                                        "已复制 .dict.yaml 样例模板",
                                        "Copied .dict.yaml template",
                                        "已複製 .dict.yaml 樣例範本"
                                    )
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(tr("复制 .dict.yaml 模板", "Copy .dict.yaml", "複製 .dict.yaml 範本"), fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CodetableExtDictSampleHelper(
    context: Context,
    modifier: Modifier = Modifier
) {
    val appLang = LocalAppLanguage.current
    var expanded by rememberSaveable { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tr(
                        "📋 扩展词库格式样例与一键复制模板",
                        "📋 Ext lexicon format & copyable template",
                        "📋 擴充詞庫格式樣例與一鍵複製範本"
                    ),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = tr(
                            "支持 .dict.yaml 或制表符分隔的 .tsv / .txt（「词条 + Tab + 编码」，可选第 3 列权重）：",
                            "Supports .dict.yaml or tab-separated .tsv / .txt (word + Tab + code + optional weight):",
                            "支援 .dict.yaml 或 Tab 分隔的 .tsv / .txt（「詞條 + Tab + 編碼」，可選第 3 列權重）："
                        ),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Text(
                            text = CODETABLE_YAML_TEMPLATE.trim(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                lineHeight = 14.5.sp
                            ),
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            copyTemplateToClipboard(
                                context = context,
                                label = "codetable_yaml_template",
                                content = CODETABLE_YAML_TEMPLATE,
                                toastMessage = AppStrings.pick(
                                    appLang,
                                    "已复制形码扩展词库样例模板",
                                    "Copied codetable template",
                                    "已複製形碼擴充詞庫樣例範本"
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(tr("复制 .dict.yaml 样例模板", "Copy .dict.yaml Template", "複製 .dict.yaml 樣例範本"), fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
