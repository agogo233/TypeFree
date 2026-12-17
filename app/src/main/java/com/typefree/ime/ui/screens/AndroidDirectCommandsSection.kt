package com.typefree.ime.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.typefree.core.ime.coordinator.DirectCommandType
import com.typefree.core.ime.coordinator.SafeEditorAction
import com.typefree.core.ime.enhancer.CommandScope
import com.typefree.core.ime.enhancer.DirectCommandActionType
import com.typefree.core.ime.enhancer.DirectCommandSafety
import com.typefree.core.ime.enhancer.UserDirectCommand
import com.typefree.core.ime.enhancer.UserDirectCommandRegistry
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.i18n.tr
import com.typefree.ime.ime.engine.AndroidDirectCommandImporter
import com.typefree.ime.ime.engine.AndroidDirectCommandPolicy
import com.typefree.ime.ui.components.AlignedOptionTile
import com.typefree.ime.ui.components.AlignedSelectionGrid
import com.typefree.ime.ui.components.ContinuousRoundedCornerShape
import com.typefree.ime.ui.components.SmoothDisclosure
import com.typefree.ime.ui.components.SpringSegmentedControl
import com.typefree.ime.ui.components.TypeFreeIcons
import com.typefree.ime.ui.components.TypeFreeSwitch
import com.typefree.ime.ui.theme.TypeFreeAmber
import com.typefree.ime.ui.theme.TypeFreeEmerald
import com.typefree.ime.ui.theme.TypeFreeRose
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AndroidDirectCommandsCard(
    allCommands: List<UserDirectCommand>,
    searchQuery: String,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    appLang: AppLang,
    onCreateNew: () -> Unit,
    onOpenImport: () -> Unit,
    onEdit: (UserDirectCommand) -> Unit,
    onToggleEnabled: (UserDirectCommand, Boolean) -> Unit,
    onDelete: (UserDirectCommand) -> Unit,
    embeddedInGroupCard: Boolean = false
) {
    val q = searchQuery.trim().lowercase(Locale.ROOT)
    val matchingAll = remember(allCommands, q) {
        if (q.isEmpty()) {
            allCommands
        } else {
            allCommands.filter { cmd ->
                cmd.code.lowercase(Locale.ROOT).contains(q) ||
                    "/${cmd.code.lowercase(Locale.ROOT)}".contains(q) ||
                    cmd.label.lowercase(Locale.ROOT).contains(q) ||
                    cmd.payload.lowercase(Locale.ROOT).contains(q)
            }
        }
    }
    val mobileCommands = remember(matchingAll) {
        matchingAll.filter { AndroidDirectCommandPolicy.isMobileExecutable(it) }
    }
    val desktopOnlyCommands = remember(matchingAll) {
        matchingAll.filter { AndroidDirectCommandPolicy.isDesktopOnly(it) }
    }
    val totalMobileCount = remember(allCommands) {
        allCommands.count { AndroidDirectCommandPolicy.isMobileExecutable(it) }
    }
    val enabledMobileCount = remember(allCommands) {
        allCommands.count { it.enabled && AndroidDirectCommandPolicy.isMobileExecutable(it) }
    }
    var desktopOnlyExpanded by rememberSaveable { mutableStateOf(false) }

    // Auto-expand while user is actively searching and a direct command matched.
    val effectiveExpanded = expanded || (q.isNotEmpty() && matchingAll.isNotEmpty())
    val chevronRotation by animateFloatAsState(
        targetValue = if (effectiveExpanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "directCommandsChevronRotation"
    )
    val desktopOnlyChevronRotation by animateFloatAsState(
        targetValue = if (desktopOnlyExpanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "desktopOnlyChevronRotation"
    )

    val cardContent: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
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
                        imageVector = TypeFreeIcons.Sparkles,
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
                        text = tr("自定义直通车", "Custom Direct Commands", "自訂直通車"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = tr(
                            "全方案 / 触发 · 跨端同步",
                            "Global / triggers · Cloud-synced",
                            "全方案 / 觸發 · 跨端同步"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = TypeFreeEmerald.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = if (totalMobileCount > 0) {
                            "$enabledMobileCount/$totalMobileCount"
                        } else {
                            tr("0 条", "0", "0 條")
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TypeFreeEmerald,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Icon(
                    imageVector = TypeFreeIcons.ChevronDown,
                    contentDescription = if (effectiveExpanded) {
                        tr("收起直通车", "Collapse direct commands", "收起直通車")
                    } else {
                        tr("展开直通车", "Expand direct commands", "展開直通車")
                    },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(16.dp)
                        .rotate(chevronRotation)
                )
            }

            SmoothDisclosure(expanded = effectiveExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))

                    // Action buttons row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onCreateNew,
                            modifier = Modifier.weight(1f),
                            shape = ContinuousRoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = TypeFreeEmerald),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = TypeFreeIcons.Plus,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.size(5.dp))
                            Text(
                                text = tr("新建直通车", "New Command", "新增直通車"),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenImport,
                            modifier = Modifier.weight(1f),
                            shape = ContinuousRoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = TypeFreeIcons.TrayImport,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.size(5.dp))
                            Text(
                                text = tr("\$cmd 导入", "Import \$cmd", "\$cmd 匯入"),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // Built-in quick reference strip
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = ContinuousRoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    ) {
                        Text(
                            text = tr(
                                "内置命令：/rq 日期 · /nl 农历 · /sj 时间 · /xq 星期 · /fi 查码 · /ai 问AI · /jc 录词",
                                "Built-in: /rq date · /nl lunar · /sj time · /xq weekday · /fi lookup · /ai AI · /jc add word",
                                "內建命令：/rq 日期 · /nl 農曆 · /sj 時間 · /xq 星期 · /fi 查碼 · /ai 問AI · /jc 錄詞"
                            ),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }

                    if (mobileCommands.isEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = ContinuousRoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
                        ) {
                            Text(
                                text = if (q.isNotEmpty()) {
                                    tr(
                                        "未找到匹配「$searchQuery」的手机端直通车命令",
                                        "No mobile direct commands match \"$searchQuery\"",
                                        "找不到符合「$searchQuery」的手機端直通車命令"
                                    )
                                } else {
                                    tr(
                                        "暂无手机端自定义直通车。可点上方「新建直通车」或「\$cmd 导入」（在常用语批量导入中粘贴 \$cmd 也会自动识别并归档到这里）。",
                                        "No custom mobile commands yet. Tap \"New Command\" or \"Import \$cmd\" above (pasting \$cmd in Phrase Batch Import also routes here automatically).",
                                        "暫無手機端自訂直通車。可點上方「新增直通車」或「\$cmd 匯入」（在常用語批次匯入中貼上 \$cmd 也會自動識別並歸檔到這裡）。"
                                    )
                                },
                                modifier = Modifier.padding(12.dp),
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 17.sp
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            mobileCommands.forEach { cmd ->
                                MobileDirectCommandRow(
                                    command = cmd,
                                    appLang = appLang,
                                    onEdit = { onEdit(cmd) },
                                    onToggleEnabled = { onToggleEnabled(cmd, it) },
                                    onDelete = { onDelete(cmd) }
                                )
                            }
                        }
                    }

                    // Folded read-only desktop-only rules preserved via WebDAV sync
                    if (desktopOnlyCommands.isNotEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = ContinuousRoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f))
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { desktopOnlyExpanded = !desktopOnlyExpanded }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = TypeFreeIcons.LaptopBolt,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = tr(
                                            "仅桌面生效 (${desktopOnlyCommands.size}) · 云同步已无损保留",
                                            "Desktop-only (${desktopOnlyCommands.size}) · Preserved in sync",
                                            "僅桌面生效 (${desktopOnlyCommands.size}) · 雲同步已無損保留"
                                        ),
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        imageVector = TypeFreeIcons.ChevronDown,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .size(14.dp)
                                            .rotate(desktopOnlyChevronRotation)
                                    )
                                }
                                SmoothDisclosure(expanded = desktopOnlyExpanded) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 10.dp, end = 10.dp, bottom = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        desktopOnlyCommands.forEach { cmd ->
                                            val displayCode = if (cmd.scope == CommandScope.SLASH_GLOBAL) {
                                                "/${cmd.code}"
                                            } else {
                                                cmd.code
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = displayCode,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = cmd.label.ifBlank { cmd.payload.ifBlank { cmd.systemTool?.name.orEmpty() } },
                                                    modifier = Modifier.weight(1f),
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Surface(
                                                    shape = ContinuousRoundedCornerShape(6.dp),
                                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
                                                ) {
                                                    Text(
                                                        text = AndroidDirectCommandPolicy.actionTypeBadge(cmd.actionType, appLang),
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                        fontSize = 10.5.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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

    if (embeddedInGroupCard) {
        cardContent()
    } else {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = ContinuousRoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                1.dp,
                if (effectiveExpanded) {
                    TypeFreeEmerald.copy(alpha = 0.34f)
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.34f)
                }
            )
        ) {
            cardContent()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MobileDirectCommandRow(
    command: UserDirectCommand,
    appLang: AppLang,
    onEdit: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val displayCode = if (command.scope == CommandScope.SLASH_GLOBAL) "/${command.code}" else command.code
    val preview = remember(command) {
        when (command.actionType) {
            DirectCommandActionType.TEXT_TEMPLATE ->
                command.payload.replace("\n", " ↵ ").trim()
            DirectCommandActionType.OPEN_URL -> command.payload.trim()
            DirectCommandActionType.IME_TOGGLE ->
                AndroidDirectCommandPolicy.MOBILE_IME_TOGGLE_PRESETS
                    .firstOrNull { it.first == command.imeToggle }?.second
                    ?: command.imeToggle?.name.orEmpty()
            DirectCommandActionType.EDITOR_ACTION ->
                AndroidDirectCommandPolicy.MOBILE_EDITOR_ACTION_PRESETS
                    .firstOrNull { it.first == command.editorAction }?.second
                    ?: command.editorAction?.name
                    ?: command.payload.trim()
            else -> command.payload.trim()
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = ContinuousRoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (command.enabled) 0.34f else 0.18f),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = command.label.ifBlank { displayCode },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (command.enabled) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = ContinuousRoundedCornerShape(6.dp),
                            color = TypeFreeEmerald.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = displayCode,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TypeFreeEmerald
                            )
                        }
                        Surface(
                            shape = ContinuousRoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = AndroidDirectCommandPolicy.actionTypeBadge(command.actionType, appLang),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = ContinuousRoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.10f)
                        ) {
                            Text(
                                text = AndroidDirectCommandPolicy.scopeBadge(command.scope, command.boundSchemaId, appLang),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                TypeFreeSwitch(
                    checked = command.enabled,
                    onCheckedChange = onToggleEnabled
                )
            }

            if (preview.isNotEmpty()) {
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = tr("编辑", "Edit", "編輯"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = TypeFreeIcons.Trash,
                        contentDescription = tr("删除", "Delete", "刪除"),
                        tint = TypeFreeRose.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AndroidDirectCommandEditorDialog(
    initialCommand: UserDirectCommand?,
    onDismiss: () -> Unit,
    onSave: (UserDirectCommand) -> Unit
) {
    var codeText by remember(initialCommand) {
        mutableStateOf(initialCommand?.code.orEmpty())
    }
    var labelText by remember(initialCommand) {
        mutableStateOf(initialCommand?.label.orEmpty())
    }
    var scope by remember(initialCommand) {
        mutableStateOf(initialCommand?.scope ?: CommandScope.SLASH_GLOBAL)
    }
    var actionType by remember(initialCommand) {
        val initType = initialCommand?.actionType
        mutableStateOf(
            if (initType != null && initType in setOf(
                    DirectCommandActionType.TEXT_TEMPLATE,
                    DirectCommandActionType.OPEN_URL,
                    DirectCommandActionType.IME_TOGGLE,
                    DirectCommandActionType.EDITOR_ACTION
                )
            ) initType else DirectCommandActionType.TEXT_TEMPLATE
        )
    }
    var payloadText by remember(initialCommand) {
        mutableStateOf(initialCommand?.payload.orEmpty())
    }
    var selectedToggle by remember(initialCommand) {
        mutableStateOf(initialCommand?.imeToggle ?: DirectCommandType.TOGGLE_SIMPLIFICATION)
    }
    var selectedEditorAction by remember(initialCommand) {
        mutableStateOf(initialCommand?.editorAction ?: SafeEditorAction.MOD_A)
    }

    val normalizedCode = remember(codeText) { UserDirectCommandRegistry.normalizeCode(codeText) }
    val errorEmptyCode = tr(
        "请填写触发编码（字母/数字，如 jysi、gg）",
        "Enter a trigger code (letters/digits, e.g. jysi, gg)",
        "請填寫觸發編碼（字母/數字，如 jysi、gg）"
    )
    val errorEmptyTemplate = tr(
        "请填写要输出的文本模板内容",
        "Enter the template text to insert",
        "請填寫要輸出的文字範本內容"
    )
    val errorUnsafeUrl = tr(
        "仅支持安全的 http:// 或 https:// 网址",
        "Only safe http:// or https:// URLs are supported",
        "僅支援安全的 http:// 或 https:// 網址"
    )
    val validationError: String? = remember(
        normalizedCode,
        actionType,
        payloadText,
        errorEmptyCode,
        errorEmptyTemplate,
        errorUnsafeUrl
    ) {
        when {
            normalizedCode.isEmpty() -> errorEmptyCode
            actionType == DirectCommandActionType.TEXT_TEMPLATE && payloadText.isEmpty() -> errorEmptyTemplate
            actionType == DirectCommandActionType.OPEN_URL && !DirectCommandSafety.isSafeHttpUrl(payloadText) ->
                errorUnsafeUrl
            else -> null
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fieldShape = remember { ContinuousRoundedCornerShape(12.dp) }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = TypeFreeEmerald,
        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.42f),
        focusedLabelColor = TypeFreeEmerald,
        cursorColor = TypeFreeEmerald,
        focusedContainerColor = MaterialTheme.colorScheme.surface,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f)
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
        ) {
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
                        text = if (initialCommand == null) {
                            tr("新建自定义直通车", "New Direct Command", "新增自訂直通車")
                        } else {
                            tr("编辑自定义直通车", "Edit Direct Command", "編輯自訂直通車")
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = tr(
                            "自定义 / 触发指令 · 跨端同步",
                            "Custom / trigger · Cloud-synced",
                            "自訂 / 觸發指令 · 跨端同步"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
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

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))

            // Scrollable Form Body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = codeText,
                        onValueChange = { codeText = it.take(24) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = fieldShape,
                        colors = fieldColors,
                        label = { Text(tr("触发编码（不含 /）", "Trigger Code (without /)", "觸發編碼（不含 /）")) },
                        placeholder = { Text(tr("例如 jysi、gg、sa", "e.g. jysi, gg, sa", "例如 jysi、gg、sa")) },
                        prefix = if (scope == CommandScope.SLASH_GLOBAL) {
                            { Text("/", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = TypeFreeEmerald) }
                        } else null
                    )

                    OutlinedTextField(
                        value = labelText,
                        onValueChange = { labelText = it.take(40) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = fieldShape,
                        colors = fieldColors,
                        label = { Text(tr("候选展示名称（选填）", "Candidate Label (optional)", "候選顯示名稱（選填）")) },
                        placeholder = { Text(tr("例如：静夜思、打开搜索", "e.g. Quick Reply, Open Search", "例如：靜夜思、開啟搜尋")) }
                    )
                }

                // Scope selector (full-width SpringSegmentedControl — zero truncation)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = tr("生效范围", "Scope", "生效範圍"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = tr("推荐全方案", "Global recommended", "推薦全方案"),
                            style = MaterialTheme.typography.labelSmall,
                            color = TypeFreeEmerald.copy(alpha = 0.9f),
                            fontWeight = FontWeight.Medium
                        )
                    }
                    val scopeOptions = listOf(
                        tr("全方案 / 触发", "Global / Trigger", "全方案 / 觸發"),
                        tr("仅小鹤直通", "Flypy Only", "僅小鶴直通")
                    )
                    SpringSegmentedControl(
                        options = scopeOptions,
                        selectedIndex = if (scope == CommandScope.FLYPY_DIRECT) 1 else 0,
                        onSelect = { idx ->
                            scope = if (idx == 1) CommandScope.FLYPY_DIRECT else CommandScope.SLASH_GLOBAL
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Action type selector (symmetrical 2x2 aligned grid)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = tr("动作类型", "Action Type", "動作類型"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = tr("手机端安全子集", "Mobile-safe subset", "手機端安全子集"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                        )
                    }
                    val typeOptions = listOf(
                        DirectCommandActionType.TEXT_TEMPLATE to tr("文本模板", "Template", "文字範本"),
                        DirectCommandActionType.OPEN_URL to tr("网页直达", "Open URL", "網頁直達"),
                        DirectCommandActionType.IME_TOGGLE to tr("输入开关", "IME Toggle", "輸入開關"),
                        DirectCommandActionType.EDITOR_ACTION to tr("编辑动作", "Editor Key", "編輯動作")
                    )
                    AlignedSelectionGrid(
                        items = typeOptions,
                        columns = 2,
                        horizontalSpacing = 8.dp,
                        verticalSpacing = 8.dp
                    ) { (type, title), itemModifier ->
                        AlignedOptionTile(
                            label = title,
                            selected = actionType == type,
                            onClick = { actionType = type },
                            modifier = itemModifier,
                            minHeight = 40.dp
                        )
                    }
                }

                when (actionType) {
                    DirectCommandActionType.TEXT_TEMPLATE -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = payloadText,
                                onValueChange = { payloadText = it },
                                modifier = Modifier.fillMaxWidth(),
                                minLines = 3,
                                maxLines = 6,
                                shape = fieldShape,
                                colors = fieldColors,
                                label = { Text(tr("模板内容（支持多行与变量）", "Template Content", "範本內容（支援多行與變數）")) },
                                placeholder = { Text(tr("支持换行、{{date}}、{{time}}、{{clipboard}}、\$|", "Supports newlines, {{date}}, {{time}}, {{clipboard}}, \$|", "支援換行、{{date}}、{{time}}、{{clipboard}}、\$|")) }
                            )
                            val templateTokens = remember {
                                listOf("{{date}}", "{{time}}", "{{lunar}}", "{{clipboard}}", "\$|")
                            }
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(templateTokens, key = { it }) { token ->
                                    Surface(
                                        onClick = { payloadText += token },
                                        shape = ContinuousRoundedCornerShape(8.dp),
                                        color = TypeFreeEmerald.copy(alpha = 0.10f),
                                        border = BorderStroke(0.8.dp, TypeFreeEmerald.copy(alpha = 0.34f))
                                    ) {
                                        Text(
                                            text = "+ $token",
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = TypeFreeEmerald,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }

                    DirectCommandActionType.OPEN_URL -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = payloadText,
                                onValueChange = { payloadText = it },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                shape = fieldShape,
                                colors = fieldColors,
                                label = { Text(tr("目标网址 (https://)", "Target URL (https://)", "目標網址 (https://)")) },
                                placeholder = { Text("https://www.google.com/search?q={{clipboard}}") }
                            )
                            Text(
                                text = tr(
                                    "支持 {{clipboard}} 占位符（无痕模式下自动脱敏置空）；若部分系统拦截输入法后台拉起浏览器，会自动复制链接。",
                                    "Supports {{clipboard}} (redacted in incognito). Copies URL automatically if OEM ROM blocks background launch.",
                                    "支援 {{clipboard}} 預留位置（無痕模式下自動去識別置空）；若系統攔截背景開啟瀏覽器會自動複製連結。"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 16.sp
                            )
                        }
                    }

                    DirectCommandActionType.IME_TOGGLE -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text(
                                text = tr("选择输入开关动作", "Choose IME Toggle", "選擇輸入開關動作"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            AlignedSelectionGrid(
                                items = AndroidDirectCommandPolicy.MOBILE_IME_TOGGLE_PRESETS,
                                columns = 2,
                                horizontalSpacing = 8.dp,
                                verticalSpacing = 8.dp
                            ) { (toggle, title), itemModifier ->
                                AlignedOptionTile(
                                    label = title,
                                    selected = selectedToggle == toggle,
                                    onClick = { selectedToggle = toggle },
                                    modifier = itemModifier,
                                    minHeight = 40.dp
                                )
                            }
                        }
                    }

                    DirectCommandActionType.EDITOR_ACTION -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text(
                                text = tr("选择编辑动作", "Choose Editor Action", "選擇編輯動作"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            AlignedSelectionGrid(
                                items = AndroidDirectCommandPolicy.MOBILE_EDITOR_ACTION_PRESETS,
                                columns = 2,
                                horizontalSpacing = 8.dp,
                                verticalSpacing = 8.dp
                            ) { (editorAct, title), itemModifier ->
                                AlignedOptionTile(
                                    label = title,
                                    selected = selectedEditorAction == editorAct,
                                    onClick = { selectedEditorAction = editorAct },
                                    modifier = itemModifier,
                                    minHeight = 40.dp
                                )
                            }
                        }
                    }

                    else -> Unit
                }

                if (validationError != null && (codeText.isNotEmpty() || payloadText.isNotEmpty())) {
                    Text(
                        text = validationError,
                        style = MaterialTheme.typography.labelSmall,
                        color = TypeFreeRose
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))

            // Fixed Bottom Action Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = ContinuousRoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.42f))
                ) {
                    Text(
                        text = tr("取消", "Cancel", "取消"),
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Button(
                    enabled = validationError == null,
                    onClick = {
                        val normalizedPayload = when (actionType) {
                            DirectCommandActionType.TEXT_TEMPLATE ->
                                payloadText.replace("\r\n", "\n").replace("\r", "\n")
                            DirectCommandActionType.OPEN_URL -> payloadText.trim()
                            else -> ""
                        }
                        val finalLabel = labelText.trim().ifEmpty {
                            when (actionType) {
                                DirectCommandActionType.IME_TOGGLE ->
                                    AndroidDirectCommandPolicy.MOBILE_IME_TOGGLE_PRESETS
                                        .firstOrNull { it.first == selectedToggle }?.second ?: normalizedCode
                                DirectCommandActionType.EDITOR_ACTION ->
                                    AndroidDirectCommandPolicy.MOBILE_EDITOR_ACTION_PRESETS
                                        .firstOrNull { it.first == selectedEditorAction }?.second ?: normalizedCode
                                else -> normalizedCode
                            }
                        }
                        val built = UserDirectCommand(
                            id = initialCommand?.id.orEmpty(),
                            code = normalizedCode,
                            label = finalLabel,
                            scope = scope,
                            actionType = actionType,
                            payload = normalizedPayload,
                            boundSchemaId = if (scope == CommandScope.SCHEMA_BOUND) initialCommand?.boundSchemaId else null,
                            imeToggle = if (actionType == DirectCommandActionType.IME_TOGGLE) selectedToggle else null,
                            editorAction = if (actionType == DirectCommandActionType.EDITOR_ACTION) selectedEditorAction else null,
                            enabled = initialCommand?.enabled ?: true
                        )
                        onSave(built)
                    },
                    modifier = Modifier
                        .weight(1.35f)
                        .height(44.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TypeFreeEmerald,
                        contentColor = Color.White
                    ),
                    shape = ContinuousRoundedCornerShape(12.dp)
                ) {
                    Text(tr("保存", "Save", "儲存"), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
internal fun AndroidDirectCommandImportDialog(
    draftText: String,
    appLang: AppLang,
    onDraftChange: (String) -> Unit,
    onPasteClipboard: () -> Unit,
    onDismiss: () -> Unit,
    onConfirmImport: (String) -> Unit
) {
    val preview = remember(draftText) {
        if (draftText.isBlank()) null else AndroidDirectCommandImporter.previewMixedBatch(draftText)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = ContinuousRoundedCornerShape(22.dp),
        title = {
            Text(
                text = tr("导入 \$cmd / \$ddcmd 直通车", "Import \$cmd / \$ddcmd Commands", "匯入 \$cmd / \$ddcmd 直通車"),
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
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = tr(
                                "支持粘贴多多 / 桌面端 \$cmd 与 \$ddcmd 规则（自动过滤仅桌面命令）：",
                                "Paste \$cmd / \$ddcmd lines (desktop-only actions skipped automatically):",
                                "支援貼上多多 / 桌面端 \$cmd 與 \$ddcmd 規則（自動過濾僅桌面命令）："
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "\$cmd(　　　静夜思\\n床前明月光,『静夜思』)\\t/jysi",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "\$ddcmd(run(https://www.google.com),Google)\\t/gg",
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
                    shape = ContinuousRoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TypeFreeEmerald,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.42f),
                        cursorColor = TypeFreeEmerald,
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f)
                    ),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    placeholder = {
                        Text(
                            text = tr("在此粘贴 \$cmd(...) / \$ddcmd(...) 规则…", "Paste \$cmd(...) / \$ddcmd(...) lines…", "在此貼上 \$cmd(...) / \$ddcmd(...) 規則…"),
                            fontSize = 12.sp
                        )
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onPasteClipboard,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(tr("粘贴剪贴板", "Paste Clipboard", "貼上剪貼簿"), fontSize = 12.sp)
                    }
                }

                if (preview != null) {
                    Text(
                        text = preview.formatPreview(appLang),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (preview.mobileDirectCount > 0) TypeFreeEmerald else TypeFreeAmber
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
