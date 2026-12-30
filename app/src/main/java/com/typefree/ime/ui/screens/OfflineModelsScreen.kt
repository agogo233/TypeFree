package com.typefree.ime.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.typefree.core.offline.AiTask
import com.typefree.core.offline.AsrTierGroup
import com.typefree.core.offline.LocalModelDescriptor
import com.typefree.core.offline.LocalModelInstallStatus
import com.typefree.core.offline.LocalModelRecord
import com.typefree.core.offline.LocalModelRegistrySnapshot
import com.typefree.core.offline.LocalModelSlot
import com.typefree.core.offline.OfflineMode
import com.typefree.core.offline.OfflineModelCatalog
import com.typefree.core.offline.OfflineRoutePlanner
import com.typefree.core.offline.RamCompatibility
import com.typefree.core.offline.RamTier
import com.typefree.ime.TypeFreeApp
import com.typefree.ime.data.AppRepository
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.i18n.AppStrings
import com.typefree.ime.i18n.LocalAppLanguage
import com.typefree.ime.i18n.tr
import com.typefree.ime.localai.DeviceRamTierResolver
import com.typefree.ime.localai.LocalModelRegistry
import com.typefree.ime.localai.ModelInstallOutcome
import com.typefree.ime.ui.components.AlignedOptionTile
import com.typefree.ime.ui.components.AlignedSelectionGrid
import com.typefree.ime.ui.components.ContinuousRoundedCornerShape
import com.typefree.ime.ui.components.MochiGroupedCard
import com.typefree.ime.ui.components.SmoothDisclosure
import com.typefree.ime.ui.components.TypeFreeSwitch
import com.typefree.ime.ui.search.SettingAnchorId
import com.typefree.ime.ui.search.settingSearchAnchor
import com.typefree.ime.ui.theme.TypeFreeAmber
import com.typefree.ime.ui.theme.TypeFreeEmerald
import com.typefree.ime.ui.theme.TypeFreeRose
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.Locale

private data class FirstModelReadyPrompt(
    val model: LocalModelDescriptor
)

private data class ImportedSlmReadyPrompt(
    val model: LocalModelDescriptor,
    val hadLora: Boolean
)

private data class LocalSlmImportDialogState(
    val targetModel: LocalModelDescriptor,
    val ggufUri: Uri? = null,
    val ggufName: String = "",
    val loraUri: Uri? = null,
    val loraName: String = ""
)

/**
 * Independent full-screen subpage for managing on-device offline ASR & SLM models.
 */
@Composable
fun OfflineModelsScreen(
    repository: AppRepository,
    registry: LocalModelRegistry? = remember {
        runCatching { TypeFreeApp.instance.localModelRegistry }.getOrNull()
    },
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val appLang = LocalAppLanguage.current
    val coroutineScope = rememberCoroutineScope()
    val settings by repository.settings.collectAsState()
    val registrySnapshot = if (registry != null) {
        val snap by registry.snapshot.collectAsState()
        snap
    } else {
        remember { LocalModelRegistrySnapshot() }
    }

    val memorySnapshot = remember(context) {
        DeviceRamTierResolver.snapshotMemory(context)
    }
    val ramTier = remember(memorySnapshot.totalRamBytes) {
        DeviceRamTierResolver.resolveRamTierFromBytes(memorySnapshot.totalRamBytes)
    }

    var selectedAsrTierGroup by rememberSaveable { mutableStateOf(AsrTierGroup.COMPACT_FAST) }
    var activeOperatingModelId by remember { mutableStateOf<String?>(null) }
    var activeImportJob by remember { mutableStateOf<Job?>(null) }
    var pendingAsrImportModelId by rememberSaveable { mutableStateOf<String?>(null) }
    var firstReadyPrompt by remember { mutableStateOf<FirstModelReadyPrompt?>(null) }
    var importedSlmReadyPrompt by remember { mutableStateOf<ImportedSlmReadyPrompt?>(null) }
    var slmImportDialog by remember { mutableStateOf<LocalSlmImportDialogState?>(null) }
    var uninstallConfirmModel by remember { mutableStateOf<LocalModelDescriptor?>(null) }
    var showClearAllDialog by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showResourcesDialog by remember { mutableStateOf(false) }
    var diskInsufficientMsg by remember { mutableStateOf<String?>(null) }

    val ggufPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fileName = resolveDocumentDisplayName(context, uri, fallback = "model.gguf")
            slmImportDialog = slmImportDialog?.copy(ggufUri = uri, ggufName = fileName)
        }
    }

    val loraPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fileName = resolveDocumentDisplayName(context, uri, fallback = "lora.gguf")
            slmImportDialog = slmImportDialog?.copy(loraUri = uri, loraName = fileName)
        }
    }

    val offlineConfig = settings.offlineConfig
    val pendingRestore = settings.pendingOfflineRestore
    val storageBytes = remember(registry, registrySnapshot) {
        registry?.totalStorageBytes() ?: 0L
    }

    fun unloadLocalSlotAsync(slot: LocalModelSlot) {
        coroutineScope.launch {
            runCatching { TypeFreeApp.instance.localAiClient.unloadSlot(slot) }
        }
    }

    fun unloadAllLocalAsync() {
        coroutineScope.launch {
            runCatching { TypeFreeApp.instance.localAiClient.unloadAll() }
        }
    }

    fun handleInstallSuccess(
        model: LocalModelDescriptor,
        targetRegistry: LocalModelRegistry,
        modeBeforeInstall: OfflineMode,
        autoSelectAndToast: Boolean = true,
        importedWithLora: Boolean? = null
    ) {
        if (autoSelectAndToast) {
            repository.updateOfflineConfig { curr ->
                when (model.slot) {
                    LocalModelSlot.ASR -> curr.copy(selectedAsrModelId = model.id)
                    LocalModelSlot.SLM -> curr.copy(selectedSlmModelId = model.id)
                }
            }
        }

        val latestSnap = targetRegistry.snapshot.value
        val restore = repository.settings.value.pendingOfflineRestore
        val restoreAsrReady = restore?.selectedAsrModelId.isNullOrBlank() ||
            latestSnap.isInstalled(restore?.selectedAsrModelId)
        val restoreSlmReady = restore?.selectedSlmModelId.isNullOrBlank() ||
            latestSnap.isInstalled(restore?.selectedSlmModelId)

        if (restore != null && restore.mode != OfflineMode.OFF && restoreAsrReady && restoreSlmReady) {
            repository.updateOfflineConfig { curr ->
                curr.copy(
                    mode = restore.mode,
                    selectedAsrModelId = restore.selectedAsrModelId ?: curr.selectedAsrModelId,
                    selectedSlmModelId = restore.selectedSlmModelId ?: curr.selectedSlmModelId
                )
            }
            repository.clearPendingOfflineRestore()
            Toast.makeText(
                context,
                AppStrings.pick(
                    appLang,
                    "✓ 离线模型校验完成，已自动恢复导入的离线模式配置",
                    "✓ Offline models verified — restored imported offline mode",
                    "✓ 離線模型校驗完成，已自動恢復匯入的離線模式設定"
                ),
                Toast.LENGTH_LONG
            ).show()
        } else if (modeBeforeInstall == OfflineMode.OFF) {
            firstReadyPrompt = FirstModelReadyPrompt(model = model)
        } else if (importedWithLora != null) {
            importedSlmReadyPrompt = ImportedSlmReadyPrompt(
                model = model,
                hadLora = importedWithLora
            )
        } else {
            val disp = offlineModelDisplayName(model, appLang)
            Toast.makeText(
                context,
                AppStrings.pick(
                    appLang,
                    "✓ 「$disp」已安装并设为启用",
                    "✓ \"$disp\" installed and set active",
                    "✓ 「$disp」已安裝並設為啟用"
                ),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun startImportLocalSlm(dialogState: LocalSlmImportDialogState) {
        val targetRegistry = registry ?: run {
            Toast.makeText(
                context,
                AppStrings.pick(appLang, "本机模型注册表未就绪", "Local model registry is not ready", "本機模型註冊表未就緒"),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val ggufUri = dialogState.ggufUri ?: run {
            Toast.makeText(
                context,
                AppStrings.pick(appLang, "请先选择主模型 .gguf 文件", "Please select the base .gguf file first", "請先選擇主模型 .gguf 檔案"),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val model = dialogState.targetModel
        val modeBeforeImport = repository.settings.value.offlineConfig.mode
        val hadLora = dialogState.loraUri != null
        slmImportDialog = null

        val importJob = coroutineScope.launch {
            activeOperatingModelId = model.id
            val outcome = targetRegistry.importLocalSlmFiles(
                modelId = model.id,
                ggufStreamProvider = {
                    context.contentResolver.openInputStream(ggufUri)
                        ?: throw IOException(
                            AppStrings.pick(
                                appLang,
                                "无法打开所选主模型文件：${dialogState.ggufName}",
                                "Cannot open selected base model file: ${dialogState.ggufName}",
                                "無法開啟所選主模型檔案：${dialogState.ggufName}"
                            )
                        )
                },
                ggufFileName = dialogState.ggufName,
                loraStreamProvider = dialogState.loraUri?.let { loraUri ->
                    {
                        context.contentResolver.openInputStream(loraUri)
                            ?: throw IOException(
                                AppStrings.pick(
                                    appLang,
                                    "无法打开所选 LoRA 文件：${dialogState.loraName}",
                                    "Cannot open selected LoRA file: ${dialogState.loraName}",
                                    "無法開啟所選 LoRA 檔案：${dialogState.loraName}"
                                )
                            )
                    }
                },
                loraFileName = dialogState.loraName.takeIf { it.isNotBlank() },
                estimatedGgufBytes = resolveDocumentSize(context, ggufUri),
                estimatedLoraBytes = dialogState.loraUri?.let { resolveDocumentSize(context, it) } ?: 0L
            )
            activeOperatingModelId = null

            when (outcome) {
                is ModelInstallOutcome.Success -> {
                    handleInstallSuccess(
                        model = model,
                        targetRegistry = targetRegistry,
                        modeBeforeInstall = modeBeforeImport,
                        autoSelectAndToast = false,
                        importedWithLora = hadLora
                    )
                }

                is ModelInstallOutcome.VerificationFailed -> {
                    Toast.makeText(
                        context,
                        AppStrings.pick(
                            appLang,
                            "导入校验失败：${outcome.reason}",
                            "Import verification failed: ${outcome.reason}",
                            "匯入校驗失敗：${outcome.reason}"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }

                is ModelInstallOutcome.DownloadFailed -> {
                    Toast.makeText(
                        context,
                        AppStrings.pick(
                            appLang,
                            "导入失败：${outcome.reason}",
                            "Import failed: ${outcome.reason}",
                            "匯入失敗：${outcome.reason}"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }

                is ModelInstallOutcome.ProbeFailed -> {
                    val rollbackTip = if (outcome.keptOldModelId != null) {
                        AppStrings.pick(
                            appLang,
                            "已保留原模型不受影响。",
                            " Existing model was kept intact.",
                            "已保留原模型不受影響。"
                        )
                    } else {
                        ""
                    }
                    Toast.makeText(
                        context,
                        AppStrings.pick(
                            appLang,
                            "本机探活失败：${outcome.reason}。$rollbackTip",
                            "On-device health check failed: ${outcome.reason}.$rollbackTip",
                            "本機探活失敗：${outcome.reason}。$rollbackTip"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }

                is ModelInstallOutcome.InsufficientDiskSpace -> {
                    val avail = formatByteSize(outcome.availableBytes)
                    diskInsufficientMsg = AppStrings.pick(
                        appLang,
                        "存储空间不足：当前可用 $avail。",
                        "Insufficient storage: $avail currently available.",
                        "儲存空間不足：目前可用 $avail。"
                    )
                }

                is ModelInstallOutcome.NeedsDeleteOldConfirmation -> Unit
            }
        }
        activeImportJob = importJob
        importJob.invokeOnCompletion { _ ->
            activeOperatingModelId = null
            activeImportJob = null
        }
    }

    fun startImportLocalAsr(modelId: String, uri: Uri, archiveName: String) {
        val targetRegistry = registry ?: run {
            Toast.makeText(
                context,
                AppStrings.pick(appLang, "本机模型注册表未就绪", "Local model registry is not ready", "本機模型註冊表未就緒"),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val model = OfflineModelCatalog.findById(modelId) ?: return
        val modeBeforeImport = repository.settings.value.offlineConfig.mode
        val importJob = coroutineScope.launch {
            activeOperatingModelId = model.id
            val outcome = targetRegistry.importLocalAsrArchive(
                modelId = modelId,
                archiveStreamProvider = {
                    context.contentResolver.openInputStream(uri)
                        ?: throw IOException(
                            AppStrings.pick(
                                appLang,
                                "无法打开所选语音模型压缩包：$archiveName",
                                "Cannot open selected speech model archive: $archiveName",
                                "無法開啟所選語音模型壓縮檔：$archiveName"
                            )
                        )
                },
                archiveFileName = archiveName,
                estimatedArchiveBytes = resolveDocumentSize(context, uri)
            )
            activeOperatingModelId = null

            when (outcome) {
                is ModelInstallOutcome.Success -> {
                    handleInstallSuccess(
                        model = model,
                        targetRegistry = targetRegistry,
                        modeBeforeInstall = modeBeforeImport
                    )
                }

                is ModelInstallOutcome.VerificationFailed -> {
                    Toast.makeText(
                        context,
                        AppStrings.pick(
                            appLang,
                            "导入校验失败：${outcome.reason}",
                            "Import verification failed: ${outcome.reason}",
                            "匯入校驗失敗：${outcome.reason}"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }

                is ModelInstallOutcome.DownloadFailed -> {
                    Toast.makeText(
                        context,
                        AppStrings.pick(
                            appLang,
                            "导入失败：${outcome.reason}",
                            "Import failed: ${outcome.reason}",
                            "匯入失敗：${outcome.reason}"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }

                is ModelInstallOutcome.ProbeFailed -> {
                    val rollbackTip = if (outcome.keptOldModelId != null) {
                        AppStrings.pick(
                            appLang,
                            "已保留原模型不受影响。",
                            " Existing model was kept intact.",
                            "已保留原模型不受影響。"
                        )
                    } else {
                        ""
                    }
                    Toast.makeText(
                        context,
                        AppStrings.pick(
                            appLang,
                            "本机探活失败：${outcome.reason}。$rollbackTip",
                            "On-device health check failed: ${outcome.reason}.$rollbackTip",
                            "本機探活失敗：${outcome.reason}。$rollbackTip"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }

                is ModelInstallOutcome.InsufficientDiskSpace -> {
                    val avail = formatByteSize(outcome.availableBytes)
                    diskInsufficientMsg = AppStrings.pick(
                        appLang,
                        "存储空间不足：当前可用 $avail。",
                        "Insufficient storage: $avail currently available.",
                        "儲存空間不足：目前可用 $avail。"
                    )
                }

                is ModelInstallOutcome.NeedsDeleteOldConfirmation -> Unit
            }
        }
        activeImportJob = importJob
        importJob.invokeOnCompletion { _ ->
            activeOperatingModelId = null
            activeImportJob = null
        }
    }

    fun startImportSileroVad(uri: Uri, vadName: String) {
        val targetRegistry = registry ?: run {
            Toast.makeText(
                context,
                AppStrings.pick(appLang, "本机模型注册表未就绪", "Local model registry is not ready", "本機模型註冊表未就緒"),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val importJob = coroutineScope.launch {
            val outcome = targetRegistry.importSileroVad(
                vadStreamProvider = {
                    context.contentResolver.openInputStream(uri)
                        ?: throw IOException(
                            AppStrings.pick(
                                appLang,
                                "无法打开所选 VAD 文件：$vadName",
                                "Cannot open selected VAD file: $vadName",
                                "無法開啟所選 VAD 檔案：$vadName"
                            )
                        )
                },
                vadFileName = vadName
            )
            when (outcome) {
                is ModelInstallOutcome.Success -> {
                    Toast.makeText(
                        context,
                        AppStrings.pick(
                            appLang,
                            "✓ 语音检测模型 (VAD) 已导入",
                            "✓ Voice activity detector (VAD) imported",
                            "✓ 語音檢測模型 (VAD) 已匯入"
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                }

                is ModelInstallOutcome.VerificationFailed -> {
                    Toast.makeText(
                        context,
                        AppStrings.pick(
                            appLang,
                            "VAD 导入校验失败：${outcome.reason}",
                            "VAD import verification failed: ${outcome.reason}",
                            "VAD 匯入校驗失敗：${outcome.reason}"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }

                else -> {
                    val reason = (outcome as? ModelInstallOutcome.DownloadFailed)?.reason ?: ""
                    Toast.makeText(
                        context,
                        AppStrings.pick(
                            appLang,
                            "VAD 导入失败：$reason",
                            "VAD import failed: $reason",
                            "VAD 匯入失敗：$reason"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
        activeImportJob = importJob
        importJob.invokeOnCompletion { _ ->
            activeOperatingModelId = null
            activeImportJob = null
        }
    }

    val asrArchivePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val modelId = pendingAsrImportModelId
        pendingAsrImportModelId = null
        if (uri != null && modelId != null) {
            val fileName = resolveDocumentDisplayName(context, uri, fallback = "model.tar.bz2")
            startImportLocalAsr(modelId, uri, fileName)
        }
    }

    val vadPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fileName = resolveDocumentDisplayName(context, uri, fallback = "silero_vad.onnx")
            startImportSileroVad(uri, fileName)
        }
    }

    // Dialog: Offline resource acquisition guide (GitHub Releases)
    if (showResourcesDialog) {
        AlertDialog(
            onDismissRequest = { showResourcesDialog = false },
            title = { Text(tr("离线资源获取", "Offline Resources", "離線資源取得")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        tr(
                            "本机离线模型与词库不再支持联网下载，请从 GitHub Releases（标签 offline-resources）获取文件后，用模型卡片的导入按钮导入。",
                            "Offline models and dictionaries no longer support in-app downloads. Fetch them from GitHub Releases (tag offline-resources) and import via the card import buttons.",
                            "本機離線模型與詞庫不再支援聯網下載，請從 GitHub Releases（標籤 offline-resources）取得檔案後，用模型卡片的匯入按鈕匯入。"
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        tr("语音 (ASR)：sense-voice-small .tar.bz2", "Speech (ASR): sense-voice-small .tar.bz2", "語音 (ASR)：sense-voice-small .tar.bz2"),
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        tr("LoRA：typefree_slm_0_8b_v3-lora.gguf", "LoRA: typefree_slm_0_8b_v3-lora.gguf", "LoRA：typefree_slm_0_8b_v3-lora.gguf"),
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        tr("词库：rime-ice-full-dicts.zip", "Dictionary: rime-ice-full-dicts.zip", "詞庫：rime-ice-full-dicts.zip"),
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        tr("VAD：silero_vad.int8.onnx", "VAD: silero_vad.int8.onnx", "VAD：silero_vad.int8.onnx"),
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        tr(
                            "0.8B 主模型不托管：推荐 UD-Q4_K_XL，探活失败时改用 Q4_K_M（需自行获取）；2B/4B 需自行寻找。",
                            "The 0.8B base model is not hosted: UD-Q4_K_XL recommended, fall back to Q4_K_M if the health check fails (self-acquired). 2B/4B must be self-sourced.",
                            "0.8B 主模型不託管：推薦 UD-Q4_K_XL，探活失敗時改用 Q4_K_M（需自行取得）；2B/4B 需自行尋找。"
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResourcesDialog = false
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://github.com/agogo233/TypeFree/releases/tag/offline-resources")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TypeFreeEmerald)
                ) {
                    Text(tr("打开 Releases 页面", "Open Releases", "開啟 Releases 頁面"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResourcesDialog = false }) {
                    Text(tr("关闭", "Close", "關閉"))
                }
            }
        )
    }

    // Dialog 2: First model ready while mode == OFF (never silently overwrite user's cloud BYOK)
    firstReadyPrompt?.let { prompt ->
        val disp = offlineModelDisplayName(prompt.model, appLang)
        AlertDialog(
            onDismissRequest = { firstReadyPrompt = null },
            title = {
                Text(tr("模型已就绪，是否立即启用？", "Model Ready — Enable Now?", "模型已就緒，是否立即啟用？"))
            },
            text = {
                val body = if (prompt.model.slot == LocalModelSlot.ASR) {
                    tr(
                        "「$disp」已下载并通过完整性探活。\n\n是否立即开启「混合模式」并用本机听音替代当前云端听音？\n（你原有的云端 API 密钥与配置将完整保留，随时可切回「关闭」。）",
                        "\"$disp\" has been downloaded and passed on-device verification.\n\nSwitch to Hybrid Mode now and use on-device ASR for speech recognition?\n(Your cloud API keys and settings remain untouched and you can switch back to Off anytime.)",
                        "「$disp」已下載並通過完整性探活。\n\n是否立即開啟「混合模式」並用本機聽音替代目前雲端聽音？\n（你原有的雲端 API 金鑰與設定將完整保留，隨時可切回「關閉」。）"
                    )
                } else {
                    tr(
                        "「$disp」已下载并通过完整性探活。\n\n是否立即开启「混合模式」并用本机大脑接管支持的润色与补全任务？\n（你原有的云端 API 密钥与配置将完整保留，随时可切回「关闭」。）",
                        "\"$disp\" has been downloaded and passed on-device verification.\n\nSwitch to Hybrid Mode now and let the local text brain handle supported polish and completion tasks?\n(Your cloud API keys and settings remain untouched and you can switch back to Off anytime.)",
                        "「$disp」已下載並通過完整性探活。\n\n是否立即開啟「混合模式」並用本機大腦接管支援的潤飾與補全任務？\n（你原有的雲端 API 金鑰與設定將完整保留，隨時可切回「關閉」。）"
                    )
                }
                Text(body)
            },
            confirmButton = {
                Button(
                    onClick = {
                        val model = prompt.model
                        firstReadyPrompt = null
                        repository.updateOfflineConfig { curr ->
                            when (model.slot) {
                                LocalModelSlot.ASR -> curr.copy(
                                    mode = OfflineMode.HYBRID,
                                    asrSlotOn = true,
                                    selectedAsrModelId = model.id
                                )
                                LocalModelSlot.SLM -> curr.copy(
                                    mode = OfflineMode.HYBRID,
                                    slmSlotOn = true,
                                    selectedSlmModelId = model.id
                                )
                            }
                        }
                        Toast.makeText(
                            context,
                            AppStrings.pick(
                                appLang,
                                "✓ 已开启混合模式并启用本机模型",
                                "✓ Enabled Hybrid Mode with local model",
                                "✓ 已開啟混合模式並啟用本機模型"
                            ),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                ) {
                    Text(tr("立即开启混合模式", "Enable Hybrid Mode", "立即開啟混合模式"))
                }
            },
            dismissButton = {
                TextButton(onClick = { firstReadyPrompt = null }) {
                    Text(tr("暂不开启", "Not Now", "暫不開啟"))
                }
            }
        )
    }

    // Dialog 3: Uninstall single model
    uninstallConfirmModel?.let { model ->
        val disp = offlineModelDisplayName(model, appLang)
        AlertDialog(
            onDismissRequest = { uninstallConfirmModel = null },
            title = { Text(tr("卸载离线模型", "Uninstall Offline Model", "解除安裝離線模型")) },
            text = {
                Text(
                    tr(
                        "确定卸载「$disp」？卸载将释放本机磁盘空间并卸载对应内存权重，不会影响你的云端 API 配置。",
                        "Uninstall \"$disp\"? This frees local disk space and unloads weights from RAM without affecting your cloud API settings.",
                        "確定解除安裝「$disp」？解除安裝將釋放本機磁碟空間並卸載對應記憶體權重，不會影響你的雲端 API 設定。"
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = model
                        val targetDisp = offlineModelDisplayName(target, appLang)
                        uninstallConfirmModel = null
                        coroutineScope.launch {
                            registry?.deleteModel(target.id)
                            val snapAfter = registry?.snapshot?.value ?: LocalModelRegistrySnapshot()
                            repository.updateOfflineConfig { curr ->
                                when (target.slot) {
                                    LocalModelSlot.ASR -> if (curr.selectedAsrModelId == target.id) {
                                        val fallback = OfflineModelCatalog.asrModels
                                            .firstOrNull { snapAfter.isInstalled(it.id) }?.id
                                        curr.copy(selectedAsrModelId = fallback)
                                    } else {
                                        curr
                                    }
                                    LocalModelSlot.SLM -> if (curr.selectedSlmModelId == target.id) {
                                        val fallback = OfflineModelCatalog.slmModels
                                            .firstOrNull { snapAfter.isInstalled(it.id) }?.id
                                        curr.copy(selectedSlmModelId = fallback)
                                    } else {
                                        curr
                                    }
                                }
                            }
                            Toast.makeText(
                                context,
                                AppStrings.pick(
                                    appLang,
                                    "已卸载「$targetDisp」",
                                    "Uninstalled \"$targetDisp\"",
                                    "已解除安裝「$targetDisp」"
                                ),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TypeFreeRose)
                ) {
                    Text(tr("确认卸载", "Uninstall", "確認解除安裝"))
                }
            },
            dismissButton = {
                TextButton(onClick = { uninstallConfirmModel = null }) {
                    Text(tr("取消", "Cancel", "取消"))
                }
            }
        )
    }

    // Dialog 4: Clear all offline weights
    if (showClearAllDialog) {
        val usedSize = formatByteSize(storageBytes)
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            title = { Text(tr("一键清理全部离线权重", "Clear All Offline Weights", "一鍵清理全部離線權重")) },
            text = {
                Text(
                    tr(
                        "将删除本机所有已下载的离线语音与文本模型文件（当前占用 $usedSize），并清空当前已选模型记录。云端 API 配置不受影响。",
                        "Deletes all downloaded local speech and text model files (currently using $usedSize) and clears active model selections. Your cloud API settings are unaffected.",
                        "將刪除本機所有已下載的離線語音與文字模型檔案（目前佔用 $usedSize），並清空目前已選模型紀錄。雲端 API 設定不受影響。"
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearAllDialog = false
                        coroutineScope.launch {
                            registry?.clearAllModels()
                            repository.updateOfflineConfig { curr ->
                                curr.copy(
                                    selectedAsrModelId = null,
                                    selectedSlmModelId = null
                                )
                            }
                            Toast.makeText(
                                context,
                                AppStrings.pick(
                                    appLang,
                                    "已清理全部离线权重",
                                    "Cleared all offline model weights",
                                    "已清理全部離線權重"
                                ),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TypeFreeRose)
                ) {
                    Text(tr("确认清理", "Clear All", "確認清理"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllDialog = false }) {
                    Text(tr("取消", "Cancel", "取消"))
                }
            }
        )
    }

    // Dialog 5: Disk insufficient notice
    diskInsufficientMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { diskInsufficientMsg = null },
            title = { Text(tr("可用存储空间不足", "Insufficient Storage", "可用儲存空間不足")) },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = { diskInsufficientMsg = null }) {
                    Text(tr("知道了", "Got It", "知道了"))
                }
            }
        )
    }

    // Dialog 6: Local SLM `.gguf` (+ optional LoRA `.gguf`) SAF Import Dialog (Pro Engine Only)
    slmImportDialog?.let { state ->
        val targetDisp = offlineModelDisplayName(state.targetModel, appLang)
        AlertDialog(
            onDismissRequest = { slmImportDialog = null },
            title = { Text(tr("导入本机 .gguf 模型", "Import Local .gguf Model", "匯入本機 .gguf 模型")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = tr(
                            "目标槽位：$targetDisp\n将复制到应用私有不备份目录并执行真实探活。",
                            "Target slot: $targetDisp\nCopied into private non-backup app storage and verified on device.",
                            "目標槽位：$targetDisp\n將複製到應用私有不備份目錄並執行真實探活。"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = tr("主模型权重（必选 .gguf）", "Base Model Weights (Required .gguf)", "主模型權重（必選 .gguf）"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = state.ggufName.ifBlank { tr("尚未选择文件", "No file selected", "尚未選擇檔案") },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (state.ggufUri != null) TypeFreeEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            OutlinedButton(
                                onClick = { ggufPickerLauncher.launch(arrayOf("*/*")) },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (state.ggufUri != null) {
                                        tr("重新选择主模型 .gguf", "Reselect Base .gguf", "重新選擇主模型 .gguf")
                                    } else {
                                        tr("选择主模型 .gguf", "Choose Base .gguf", "選擇主模型 .gguf")
                                    },
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.40f)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = tr("LoRA 适配器（可选 .gguf）", "LoRA Adapter (Optional .gguf)", "LoRA 適配器（可選 .gguf）"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = state.loraName.ifBlank {
                                    tr(
                                        "不附带 LoRA（合并版模型直接留空）",
                                        "No LoRA attached (leave empty for merged GGUF)",
                                        "不附帶 LoRA（合併版模型直接留空）"
                                    )
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (state.loraUri != null) TypeFreeEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { loraPickerLauncher.launch(arrayOf("*/*")) },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = if (state.loraUri != null) {
                                            tr("更换 LoRA", "Change LoRA", "更換 LoRA")
                                        } else {
                                            tr("选择可选 LoRA", "Select Optional LoRA", "選擇可選 LoRA")
                                        },
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                                if (state.loraUri != null) {
                                    TextButton(
                                        onClick = {
                                            slmImportDialog = state.copy(loraUri = null, loraName = "")
                                        }
                                    ) {
                                        Text(tr("清除", "Clear", "清除"), color = TypeFreeRose)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { startImportLocalSlm(state) },
                    enabled = state.ggufUri != null && activeOperatingModelId == null
                ) {
                    Text(tr("开始导入并探活", "Import & Verify", "開始匯入並探活"))
                }
            },
            dismissButton = {
                TextButton(onClick = { slmImportDialog = null }) {
                    Text(tr("取消", "Cancel", "取消"))
                }
            }
        )
    }

    // Dialog 7: Imported local SLM succeeded — one-tap activate prompt
    importedSlmReadyPrompt?.let { prompt ->
        val disp = offlineModelDisplayName(prompt.model, appLang)
        AlertDialog(
            onDismissRequest = { importedSlmReadyPrompt = null },
            title = { Text(tr("本机 GGUF 导入并探活成功", "GGUF Imported & Verified", "本機 GGUF 匯入並探活成功")) },
            text = {
                val loraTip = if (prompt.hadLora) {
                    tr("（已附带 LoRA 权重）", " (with LoRA weights)", "（已附帶 LoRA 權重）")
                } else {
                    ""
                }
                Text(
                    tr(
                        "「$disp」$loraTip 已通过本机真实推理探活。\n\n是否立即将其设为当前启用的离线文本大脑？",
                        "\"$disp\"$loraTip passed on-device inference verification.\n\nSet it as your active local text brain now?",
                        "「$disp」$loraTip 已通過本機真實推理探活。\n\n是否立即將其設為目前啟用的離線文字大腦？"
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val model = prompt.model
                        val modelDisp = offlineModelDisplayName(model, appLang)
                        importedSlmReadyPrompt = null
                        repository.updateOfflineConfig { curr ->
                            curr.copy(
                                slmSlotOn = true,
                                selectedSlmModelId = model.id
                            )
                        }
                        Toast.makeText(
                            context,
                            AppStrings.pick(
                                appLang,
                                "✓ 已将「$modelDisp」设为启用大脑",
                                "✓ Set \"$modelDisp\" as active local brain",
                                "✓ 已將「$modelDisp」設為啟用大腦"
                            ),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                ) {
                    Text(tr("设为启用", "Set Active", "設為啟用"))
                }
            },
            dismissButton = {
                TextButton(onClick = { importedSlmReadyPrompt = null }) {
                    Text(tr("稍后再说", "Later", "稍後再說"))
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Pinned Top Bar (seamless with status bar background)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.background,
            shadowElevation = 0.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.align(Alignment.CenterStart)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = tr("返回", "Back", "返回")
                    )
                }
                Text(
                    text = tr("本机离线模型", "On-Device Models", "本機離線模型"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 64.dp)
                )
                TextButton(onClick = { showResourcesDialog = true }) {
                    Text(tr("获取资源", "Get Resources", "取得資源"), fontWeight = FontWeight.SemiBold)
                }
                if (registrySnapshot.slmEngineAvailable) {
                    Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                        TextButton(
                            onClick = { showOverflowMenu = true },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = tr("更多", "More", "更多"),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            OfflineModelCatalog.slmModels.forEach { slmModel ->
                                val slmDisp = offlineModelDisplayName(slmModel, appLang)
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            tr(
                                                "高级：手动导入 $slmDisp (.gguf)",
                                                "Advanced: Import $slmDisp (.gguf)",
                                                "進階：手動匯入 $slmDisp (.gguf)"
                                            )
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        slmImportDialog = LocalSlmImportDialogState(targetModel = slmModel)
                                    }
                                )
                            }
                        }
                    }
                } else {
                    Spacer(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(48.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Device Physical RAM Tier Badge
            val tierLabel = ramTierLabel(ramTier, appLang)
            val ramRecommendation = when (ramTier) {
                RamTier.LOW_6GB -> tr("推荐 SenseVoice + 0.8B", "Rec: SenseVoice + 0.8B", "推薦 SenseVoice + 0.8B")
                RamTier.MID_8GB -> tr("推荐 SenseVoice + 0.8B / 2B", "Rec: SenseVoice + 0.8B / 2B", "推薦 SenseVoice + 0.8B / 2B")
                RamTier.HIGH_12GB_PLUS -> tr("推荐 SenseVoice + 0.8B / 2B", "Rec: SenseVoice + 0.8B / 2B", "推薦 SenseVoice + 0.8B / 2B")
            }
            val totalRamGb = memorySnapshot.totalRamMb / 1024.0
            val availRamGb = memorySnapshot.availRamMb / 1024.0
            val totalRamStr = String.format(Locale.US, "%.1f", totalRamGb)
            val availRamStr = String.format(Locale.US, "%.1f", availRamGb)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = ContinuousRoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = tr(
                                "本机 $tierLabel · $ramRecommendation",
                                "Device $tierLabel · $ramRecommendation",
                                "本機 $tierLabel · $ramRecommendation"
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = tr(
                                "物理内存 $totalRamStr GB · 当前可用 $availRamStr GB（不含虚拟内存扩展）",
                                "Physical RAM $totalRamStr GB · Available $availRamStr GB (excl. virtual RAM)",
                                "實體記憶體 $totalRamStr GB · 目前可用 $availRamStr GB（不含虛擬記憶體擴充）"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = TypeFreeEmerald.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = tierLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = TypeFreeEmerald,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // 2. Cross-device Migration Pending Restore Banner
            if (pendingRestore != null) {
                val restoreAsrName = OfflineModelCatalog.findById(pendingRestore.selectedAsrModelId)
                    ?.let { offlineModelDisplayName(it, appLang) }
                val restoreSlmName = OfflineModelCatalog.findById(pendingRestore.selectedSlmModelId)
                    ?.let { offlineModelDisplayName(it, appLang) }
                val modelListText = listOfNotNull(restoreAsrName, restoreSlmName).joinToString(" + ")
                val modeName = offlineModeLabel(pendingRestore.mode, appLang)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = ContinuousRoundedCornerShape(20.dp),
                    color = TypeFreeAmber.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, TypeFreeAmber.copy(alpha = 0.50f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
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
                                text = tr(
                                    "检测到导入配置启用了离线模型，下载完成后自动恢复",
                                    "Imported backup uses offline models — will auto-restore once downloaded",
                                    "偵測到匯入設定啟用了離線模型，下載完成後自動恢復"
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (modelListText.isNotBlank()) {
                                Text(
                                    text = tr(
                                        "目标配置（$modeName）：$modelListText",
                                        "Target ($modeName): $modelListText",
                                        "目標設定（$modeName）：$modelListText"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        TextButton(
                            onClick = { repository.clearPendingOfflineRestore() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = tr("忽略", "Dismiss", "忽略"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 3. 3-Segment Mode Switcher Card
            MochiGroupedCard(
                modifier = Modifier.settingSearchAnchor(SettingAnchorId.OFFLINE_ROUTING_MODE, cornerRadius = 20.dp)
            ) {
                Text(
                    text = tr("离线运行模式", "Offline Routing Mode", "離線執行模式"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )

                OfflineModeSegmentedRow(
                    selectedMode = offlineConfig.mode,
                    onSelectMode = { newMode ->
                        repository.updateOfflineConfig { it.copy(mode = newMode) }
                        if (newMode == OfflineMode.OFF) {
                            unloadAllLocalAsync()
                        }
                    },
                    compact = false
                )

                val modeExplanation = when (offlineConfig.mode) {
                    OfflineMode.OFF -> tr(
                        "当前沿用在线模型服务配置；已下载的离线模型仍保留在手机中，随时可一键开启。",
                        "Uses your online model settings exclusively. Downloaded local models stay on disk and can be enabled anytime.",
                        "目前沿用線上模型服務設定；已下載的離線模型仍保留在手機中，隨時可一鍵開啟。"
                    )
                    OfflineMode.HYBRID -> tr(
                        "混合模式（推荐）：主接管任务优先本机执行，超纲任务自动走云端。注意：「本地听音 + 云端润色」仍会将转写文本发送至你配置的云端服务。",
                        "Hybrid (Recommended): Supported tasks run on device first and fall back to cloud for advanced tasks. Note: \"Local ASR + Cloud Polish\" still sends transcripts to your configured cloud API.",
                        "混合模式（推薦）：主接管任務優先本機執行，進階任務自動走雲端。注意：「本地聽音 + 雲端潤飾」仍會將轉寫文字發送至你設定的雲端服務。"
                    )
                    OfflineMode.OFFLINE_ONLY -> tr(
                        "纯离线锁：严格禁止所有语音、文本、补全与端点预热出网（你在本页主动点击下载模型包除外）；当前模型不支持的任务将直接提示并拦截。",
                        "Offline Lock: Strictly blocks all network egress for speech, text, completion, and warmup (except manual model downloads on this screen). Unsupported tasks are blocked with a notice.",
                        "純離線鎖：嚴格禁止所有語音、文字、補全與端點預熱連網（你在本頁主動點擊下載模型包除外）；目前模型不支援的任務將直接提示並攔截。"
                    )
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = when (offlineConfig.mode) {
                        OfflineMode.OFFLINE_ONLY -> TypeFreeEmerald.copy(alpha = 0.10f)
                        OfflineMode.HYBRID -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        OfflineMode.OFF -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    }
                ) {
                    Text(
                        text = modeExplanation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                if (!settings.llmConfig.enabled && offlineConfig.mode != OfflineMode.OFF) {
                    Surface(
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
                                    "听写润色开关当前已关闭，语音听写将仅做转写直出（不影响主动改写/补全）",
                                    "Dictation Polish is off — dictation outputs raw transcripts (Voice Edit & Completion still work)",
                                    "聽寫潤飾開關目前已關閉，語音聽寫將僅做轉寫直出（不影響主動改寫/補全）"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            )
                            TextButton(
                                onClick = {
                                    repository.updateSettings {
                                        it.copy(llmConfig = it.llmConfig.copy(enabled = true))
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text(tr("开启润色", "Enable Polish", "開啟潤飾"), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // 4. Slot A: Offline ASR (All Open-Source Models, Free for All Editions)
            MochiGroupedCard(
                modifier = Modifier.settingSearchAnchor(SettingAnchorId.OFFLINE_LOCAL_MODELS, cornerRadius = 20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = tr("离线语音听写", "On-Device Speech", "離線語音聽寫"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = TypeFreeEmerald.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = tr("开源免费", "Free OSS", "開源免費"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = TypeFreeEmerald,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = if (offlineConfig.asrSlotOn) {
                                tr(
                                    "基于 sherpa-onnx 纯 CPU 引擎 · 关闭槽位开关将释放内存并保留模型文件",
                                    "Powered by sherpa-onnx CPU engine · Turning off unloads RAM while keeping downloaded files",
                                    "基於 sherpa-onnx 純 CPU 引擎 · 關閉槽位開關將釋放記憶體並保留模型檔案"
                                )
                            } else {
                                tr(
                                    "离线听音槽位已关闭 · 当前暂停参与路由，已选模型与磁盘权重已保留",
                                    "Local ASR slot is off · Paused from routing; selected model and disk files are preserved",
                                    "離線聽音槽位已關閉 · 目前暫停參與路由，已選模型與磁碟權重已保留"
                                )
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TypeFreeSwitch(
                        checked = offlineConfig.asrSlotOn,
                        onCheckedChange = { enabled ->
                            repository.updateOfflineConfig { it.copy(asrSlotOn = enabled) }
                            if (!enabled) {
                                unloadLocalSlotAsync(LocalModelSlot.ASR)
                            }
                        }
                    )
                }

                // Two Tier Group Option Tiles: Compact Fast vs Large Accurate (2-line 50/50 grid)
                val compactCount = remember {
                    OfflineModelCatalog.asrModels.count { it.asrTierGroup == AsrTierGroup.COMPACT_FAST }
                }
                val largeCount = remember {
                    OfflineModelCatalog.asrModels.count { it.asrTierGroup == AsrTierGroup.LARGE_ACCURATE }
                }
                val asrTierOptions = listOf(
                    Triple(
                        AsrTierGroup.COMPACT_FAST,
                        tr("小巧极速 ($compactCount)", "Compact ($compactCount)", "小巧極速 ($compactCount)"),
                        "30–230 MB"
                    ),
                    Triple(
                        AsrTierGroup.LARGE_ACCURATE,
                        tr("大体积高精 ($largeCount)", "Accurate ($largeCount)", "大體積高精 ($largeCount)"),
                        "400 MB–1 GB"
                    )
                )
                AlignedSelectionGrid(
                    items = asrTierOptions,
                    columns = 2
                ) { (tierGroup, label, subtitle), itemModifier ->
                    AlignedOptionTile(
                        label = label,
                        subtitle = subtitle,
                        selected = selectedAsrTierGroup == tierGroup,
                        onClick = { selectedAsrTierGroup = tierGroup },
                        modifier = itemModifier,
                        minHeight = 48.dp
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = { vadPickerLauncher.launch(arrayOf("*/*")) },
                        enabled = activeOperatingModelId == null,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = tr(
                                "导入语音检测模型 VAD (.onnx)",
                                "Import VAD (.onnx)",
                                "匯入語音檢測模型 VAD (.onnx)"
                            ),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }


                val visibleAsrModels = remember(selectedAsrTierGroup) {
                    OfflineModelCatalog.asrModels.filter { it.asrTierGroup == selectedAsrTierGroup }
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    visibleAsrModels.forEachIndexed { index, model ->
                        val record = registrySnapshot.records[model.id]
                        val isSelected = offlineConfig.selectedAsrModelId == model.id
                        val isEffective = OfflineRoutePlanner.isModelEffective(
                            config = offlineConfig.toCoreData(),
                            registry = registrySnapshot,
                            slot = LocalModelSlot.ASR,
                            modelId = model.id
                        )
                        val compat = OfflineModelCatalog.compatibilityFor(model, ramTier)

                        OfflineModelCompactRow(
                            model = model,
                            record = record,
                            ramCompatibility = compat,
                            isSelected = isSelected,
                            isEffective = isEffective,
                            isBusy = activeOperatingModelId != null,
                            serialExecutionWarning = null,
                            hasOnlineDownload = false,
                            onDownload = {
                                pendingAsrImportModelId = model.id
                                asrArchivePickerLauncher.launch(arrayOf("*/*"))
                            },
                            onCancelDownload = activeImportJob?.let { job -> { job.cancel() } },
                            onImportLocalGguf = {
                                pendingAsrImportModelId = model.id
                                asrArchivePickerLauncher.launch(arrayOf("*/*"))
                            },
                            onSelectActive = {
                                val prevId = offlineConfig.selectedAsrModelId
                                val disp = offlineModelDisplayName(model, appLang)
                                repository.updateOfflineConfig {
                                    it.copy(
                                        asrSlotOn = true,
                                        selectedAsrModelId = model.id
                                    )
                                }
                                if (prevId != model.id) {
                                    unloadLocalSlotAsync(LocalModelSlot.ASR)
                                }
                                Toast.makeText(
                                    context,
                                    AppStrings.pick(
                                        appLang,
                                        "✓ 已启用「$disp」（其余已下载模型自动保留待用）",
                                        "✓ Enabled \"$disp\" (other downloaded models stay ready on disk)",
                                        "✓ 已啟用「$disp」（其餘已下載模型自動保留待用）"
                                    ),
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onUninstall = { uninstallConfirmModel = model }
                        )

                        if (index < visibleAsrModels.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
                            )
                        }
                    }
                }
            }

            // 5. Slot B: Offline Text Brain (SLM, Self-Finetuned Pro Exclusive)
            val isSlmEngineAvailable = registry?.isSlmEngineAvailable ?: registrySnapshot.slmEngineAvailable
            if (!isSlmEngineAvailable) {
                // Clean Open-Source Edition Info Card (zero dead switches or dead buttons)
                MochiGroupedCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = tr("离线文本润色", "On-Device Polish", "離線文字潤飾"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = tr("端侧微调占位", "Optional Local SLM", "端側微調佔位"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = tr(
                            "当前为 TypeFree 公开开源构建：你可以在上方自由按需下载全部开源离线语音听写模型，搭配任意在线文本模型混搭润色，或免密钥直接输出转写稿。",
                            "You are running the TypeFree Open-Source build: download any open-source local speech model above and pair it with your own online LLM, or output raw transcripts with zero API keys.",
                            "目前為 TypeFree 公開開源建置：你可以在上方自由按需下載全部開源離線語音聽寫模型，搭配任意線上文字模型混搭潤飾，或免金鑰直接輸出轉寫稿。"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 18.sp
                    )
                    Text(
                        text = tr(
                            "自研微调端侧润色/补全/改写大脑（Qwen3.5 0.8B / 2B / 4B）归独立商业 Pro 构建提供。",
                            "Fine-tuned on-device Qwen3.5 (0.8B / 2B / 4B) polish, completion, and rewrite models are provided in the commercial Pro build.",
                            "自研微調端側潤飾/補全/改寫大腦（Qwen3.5 0.8B / 2B / 4B）由獨立商業 Pro 建置提供。"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                // Pro Build: Active SLM Slot with Switch + 0.8B / 2B / 4B Cards
                MochiGroupedCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = tr("离线文本大脑（SLM）", "On-Device Text Brain (SLM)", "離線文字大腦（SLM）"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = tr("端侧微调", "Fine-Tuned", "端側微調"),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (offlineConfig.slmSlotOn) {
                                    tr(
                                        "按主接管 / 断网兜底能力矩阵路由，兼顾端侧隐私速度与云端深度能力",
                                        "Routes by Primary / Offline Fallback capability matrix, balancing local privacy speed with cloud reasoning",
                                        "按主接管 / 斷網兜底能力矩陣路由，兼顧本機隱私速度與雲端深度能力"
                                    )
                                } else {
                                    tr(
                                        "离线大脑槽位已关闭 · 文本任务将交由云端或直出，权重文件保留",
                                        "Local Brain slot is off · Text tasks use Cloud or raw output; model files remain on disk",
                                        "離線大腦槽位已關閉 · 文字任務將交由雲端或直出，權重檔案保留"
                                    )
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TypeFreeSwitch(
                            checked = offlineConfig.slmSlotOn,
                            onCheckedChange = { enabled ->
                                repository.updateOfflineConfig { it.copy(slmSlotOn = enabled) }
                                if (!enabled) {
                                    unloadLocalSlotAsync(LocalModelSlot.SLM)
                                }
                            }
                        )
                    }

                    Column(modifier = Modifier.fillMaxWidth()) {
                        OfflineModelCatalog.slmModels.forEachIndexed { index, model ->
                            val record = registrySnapshot.records[model.id]
                            val isSelected = offlineConfig.selectedSlmModelId == model.id
                            val isEffective = OfflineRoutePlanner.isModelEffective(
                                config = offlineConfig.toCoreData(),
                                registry = registrySnapshot,
                                slot = LocalModelSlot.SLM,
                                modelId = model.id
                            )
                            val compat = OfflineModelCatalog.compatibilityFor(model, ramTier)
                            val serialWarn = if (
                                OfflineModelCatalog.requiresSerialAsrSlmExecution(
                                    asrId = offlineConfig.selectedAsrModelId,
                                    slmId = model.id,
                                    ramTier = ramTier
                                )
                            ) {
                                tr(
                                    "与当前离线听音组合将自动启用串行调度（先卸听音再润色），防止内存峰值过高",
                                    "Uses serial scheduling with your current ASR model (unloads ASR before polishing) to prevent RAM spikes",
                                    "與目前離線聽音組合將自動啟用串列排程（先卸聽音再潤飾），防止記憶體峰值過高"
                                )
                            } else {
                                null
                            }

                            val hasOnlineDownload = false
                            OfflineModelCompactRow(
                                model = model,
                                record = record,
                                ramCompatibility = compat,
                                isSelected = isSelected,
                                isEffective = isEffective,
                                isBusy = activeOperatingModelId != null,
                                serialExecutionWarning = serialWarn,
                                hasOnlineDownload = false,
                                onDownload = {
                                    slmImportDialog = LocalSlmImportDialogState(targetModel = model)
                                },
                                onCancelDownload = activeImportJob?.let { job -> { job.cancel() } },
                                onImportLocalGguf = {
                                    slmImportDialog = LocalSlmImportDialogState(targetModel = model)
                                },
                                onSelectActive = {
                                    val prevId = offlineConfig.selectedSlmModelId
                                    val disp = offlineModelDisplayName(model, appLang)
                                    repository.updateOfflineConfig {
                                        it.copy(
                                            slmSlotOn = true,
                                            selectedSlmModelId = model.id
                                        )
                                    }
                                    if (prevId != model.id) {
                                        unloadLocalSlotAsync(LocalModelSlot.SLM)
                                    }
                                    Toast.makeText(
                                        context,
                                        AppStrings.pick(
                                            appLang,
                                            "✓ 已启用「$disp」（其余已下载大脑自动保留待用）",
                                            "✓ Enabled \"$disp\" (other downloaded models stay ready on disk)",
                                            "✓ 已啟用「$disp」（其餘已下載大腦自動保留待用）"
                                        ),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onUninstall = { uninstallConfirmModel = model }
                            )

                            if (index < OfflineModelCatalog.slmModels.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
                                )
                            }
                        }
                    }
                }
            }

            // 6. Bottom Storage Management Section
            val storageText = formatByteSize(storageBytes)
            MochiGroupedCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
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
                            text = tr("本机离线权重存储", "Local Model Storage", "本機離線權重儲存"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = tr(
                                "当前占用 $storageText · 存放于应用私有不备份目录",
                                "Using $storageText · Stored in private non-backup app directory",
                                "目前佔用 $storageText · 存放於應用私有不備份目錄"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { showClearAllDialog = true },
                        enabled = storageBytes > 0L || registrySnapshot.records.isNotEmpty(),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = tr("一键清理全部", "Clear All", "一鍵清理全部"),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (storageBytes > 0L || registrySnapshot.records.isNotEmpty()) {
                                TypeFreeRose
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun OfflineModeSegmentedRow(
    selectedMode: OfflineMode,
    onSelectMode: (OfflineMode) -> Unit,
    compact: Boolean
) {
    val options = listOf(
        OfflineMode.OFF to tr("关闭", "Off", "關閉"),
        OfflineMode.HYBRID to if (compact) {
            tr("混合", "Hybrid", "混合")
        } else {
            tr("混合（推荐）", "Hybrid (Rec.)", "混合（推薦）")
        },
        OfflineMode.OFFLINE_ONLY to if (compact) {
            tr("纯离线", "Offline", "純離線")
        } else {
            tr("纯离线锁", "Offline Lock", "純離線鎖")
        }
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { (mode, label) ->
                val selected = selectedMode == mode
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { onSelectMode(mode) },
                    shape = RoundedCornerShape(9.dp),
                    color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                    shadowElevation = if (selected) 1.dp else 0.dp
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = if (compact) 7.dp else 9.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineModelCompactRow(
    model: LocalModelDescriptor,
    record: LocalModelRecord?,
    ramCompatibility: RamCompatibility,
    isSelected: Boolean,
    isEffective: Boolean,
    isBusy: Boolean,
    serialExecutionWarning: String?,
    hasOnlineDownload: Boolean = model.downloadUrl.isNotBlank(),
    hasUpdateAvailable: Boolean = false,
    onDownload: () -> Unit,
    onCancelDownload: (() -> Unit)? = null,
    onImportLocalGguf: (() -> Unit)? = null,
    onSelectActive: () -> Unit,
    onUninstall: () -> Unit
) {
    val appLang = LocalAppLanguage.current
    val status = record?.status ?: LocalModelInstallStatus.NOT_INSTALLED
    val isInstalled = status == LocalModelInstallStatus.INSTALLED
    val isDownloading = status == LocalModelInstallStatus.DOWNLOADING || status == LocalModelInstallStatus.VERIFYING
    val isErrorState = status == LocalModelInstallStatus.CORRUPTED || status == LocalModelInstallStatus.UNSUPPORTED_ON_DEVICE

    var expanded by rememberSaveable(model.id) { mutableStateOf(isErrorState) }
    LaunchedEffect(isErrorState) {
        if (isErrorState) {
            expanded = true
        }
    }

    val isActiveHighlight = isInstalled && (isSelected || isEffective)
    val rowShape = remember { ContinuousRoundedCornerShape(12.dp) }
    val rowBackground = if (isActiveHighlight) {
        TypeFreeEmerald.copy(alpha = 0.07f)
    } else {
        Color.Transparent
    }

    // At most 2 crisp inline pills on Line 1 (never wrapping or crowding the title)
    val primaryBadge: Pair<String, Color>? = when {
        model.isDefaultRecommended && ramCompatibility == RamCompatibility.RECOMMENDED ->
            tr("默认推荐", "Default", "預設推薦") to TypeFreeEmerald
        else -> null
    }
    val secondaryBadge: Pair<String, Color>? = when {
        isErrorState ->
            tr("异常", "Error", "異常") to TypeFreeRose
        isInstalled && hasUpdateAvailable ->
            tr("可升 v5", "v5 Update", "可升 v5") to TypeFreeAmber
        ramCompatibility == RamCompatibility.RISK_INSUFFICIENT ->
            tr("内存风险", "RAM Risk", "記憶體風險") to TypeFreeRose
        ramCompatibility == RamCompatibility.TIGHT ->
            tr("偏紧", "Tight", "偏緊") to TypeFreeAmber
        isInstalled && isEffective && !isSelected ->
            tr("自动回退", "Fallback", "自動回退") to TypeFreeEmerald
        serialExecutionWarning != null ->
            tr("串行", "Serial", "串列") to TypeFreeAmber
        model.isDefaultRecommended && model.slot == LocalModelSlot.SLM && ramCompatibility == RamCompatibility.RECOMMENDED ->
            tr("推荐", "Pick", "推薦") to TypeFreeEmerald
        else -> null
    }

    val sizeShortText = formatByteSize(model.sizeBytes)
    val ramShortText = tr(
        "~${model.approxRamMb}MB 内存",
        "~${model.approxRamMb}MB RAM",
        "~${model.approxRamMb}MB 記憶體"
    )
    val specLine = when {
        status == LocalModelInstallStatus.PAUSED -> tr(
            "已暂停 · $sizeShortText · $ramShortText",
            "Paused · $sizeShortText · $ramShortText",
            "已暫停 · $sizeShortText · $ramShortText"
        )
        model.slot == LocalModelSlot.ASR -> {
            val streamShortText = if (model.supportsTrueStreaming) {
                tr("真逐字流式", "Live Stream", "真逐字串流")
            } else {
                tr("准流式 VAD", "Near-Live VAD", "準串流 VAD")
            }
            "$sizeShortText · $ramShortText · $streamShortText"
        }
        else -> {
            val tasksSource = model.primaryTasks.ifEmpty { model.fallbackTasks }
            val primaryTasksShort = tasksSource.joinToString("/") { taskShortName(it, appLang) }
            if (primaryTasksShort.isNotBlank()) {
                "$sizeShortText · $ramShortText · $primaryTasksShort"
            } else {
                "$sizeShortText · $ramShortText"
            }
        }
    }

    // Outer Column intentionally omits verticalArrangement.spacedBy so SmoothDisclosure has zero collapse hitch
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(rowBackground)
            .clickable { expanded = !expanded }
            .padding(horizontal = 8.dp, vertical = 10.dp)
    ) {
        // Default compact row (~64dp height)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = offlineModelDisplayName(model, appLang),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    primaryBadge?.let { (badgeText, badgeColor) ->
                        ModelCompactInlinePill(text = badgeText, accent = badgeColor)
                    }
                    secondaryBadge?.let { (badgeText, badgeColor) ->
                        ModelCompactInlinePill(text = badgeText, accent = badgeColor)
                    }
                    Icon(
                        imageVector = if (expanded) {
                            Icons.Default.KeyboardArrowUp
                        } else {
                            Icons.Default.KeyboardArrowDown
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(14.dp)
                    )
                }

                Text(
                    text = specLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Right compact action pill (32dp height, rounded pill, never heavy black block)
            ModelCompactActionPill(
                status = status,
                record = record,
                isInstalled = isInstalled,
                isSelected = isSelected,
                isEffective = isEffective,
                hasOnlineDownload = hasOnlineDownload,
                isBusy = isBusy,
                onDownload = onDownload,
                onCancelDownload = onCancelDownload,
                onImportLocalGguf = onImportLocalGguf,
                onSelectActive = onSelectActive
            )
        }

        // Inline Download Progress Strip (visible whenever downloading or verifying)
        if (isDownloading && record != null) {
            val total = record.totalBytes.coerceAtLeast(1L)
            val progress = (record.downloadedBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            val dlNow = formatByteSize(record.downloadedBytes)
            val dlTotal = formatByteSize(record.totalBytes)
            val isVerifying = status == LocalModelInstallStatus.VERIFYING
            val isImporting = isVerifying && progress < 1f
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isVerifying && !isImporting) {
                            tr(
                                "正在校验文件并测试运行…",
                                "Verifying files & testing on device…",
                                "正在校驗檔案並測試執行…"
                            )
                        } else if (isVerifying) {
                            tr(
                                "正在导入文件… $dlNow / $dlTotal",
                                "Importing file… $dlNow / $dlTotal",
                                "正在匯入檔案… $dlNow / $dlTotal"
                            )
                        } else {
                            tr(
                                "正在下载… $dlNow / $dlTotal",
                                "Downloading… $dlNow / $dlTotal",
                                "正在下載… $dlNow / $dlTotal"
                            )
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TypeFreeEmerald,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    Text(
                        text = if (isVerifying && !isImporting) {
                            tr("校验中", "Verifying", "校驗中")
                        } else {
                            "${(progress * 100).toInt()}%"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = TypeFreeEmerald,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                LinearProgressIndicator(
                    progress = { if (isVerifying && !isImporting) 1f else progress },
                    color = TypeFreeEmerald,
                    trackColor = TypeFreeEmerald.copy(alpha = 0.16f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                )
            }
        }

        // Expandable Detail Panel (top padding INSIDE SmoothDisclosure -> zero collapse hitch)
        SmoothDisclosure(expanded = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = offlineModelSubtitle(model, appLang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 17.sp
                )

                // Structured feature tags / primary & fallback task matrix (no FlowRow)
                if (model.slot == LocalModelSlot.ASR) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ModelTagChip(
                            text = if (model.supportsTrueStreaming) {
                                tr("真逐字流式", "Live Streaming", "真逐字串流")
                            } else {
                                tr("准流式 · VAD 分句", "Near-Live · VAD", "準串流 · VAD 分句")
                            },
                            accent = if (model.supportsTrueStreaming) TypeFreeEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        ModelTagChip(
                            text = if (model.supportsNativeHotwords) {
                                tr("原生热词偏置", "Native Hotwords", "原生熱詞偏置")
                            } else {
                                tr("词典后处理纠错", "Dict Post-Fix", "詞典後處理糾錯")
                            },
                            accent = if (model.supportsNativeHotwords) TypeFreeEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    if (model.isPendingVerification) {
                        ModelTagChip(
                            text = tr("待真机验证", "Pending Device Test", "待實機驗證"),
                            accent = TypeFreeAmber
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (model.primaryTasks.isNotEmpty()) {
                            val primaryText = model.primaryTasks.joinToString(" / ") { taskShortName(it, appLang) }
                            ModelTagChip(
                                text = tr("主接管：$primaryText", "Primary: $primaryText", "主接管：$primaryText"),
                                accent = TypeFreeEmerald
                            )
                        }
                        if (model.fallbackTasks.isNotEmpty()) {
                            val fallbackText = model.fallbackTasks.joinToString(" / ") { taskShortName(it, appLang) }
                            ModelTagChip(
                                text = tr("断网兜底：$fallbackText", "Offline Fallback: $fallbackText", "斷網兜底：$fallbackText"),
                                accent = TypeFreeAmber
                            )
                        }
                    }
                }

                // Auto-fallback / selection hints
                if (isInstalled && isEffective && !isSelected) {
                    Text(
                        text = tr(
                            "当前正作为自动回退生效中；点击「启用」可设为首选模型",
                            "Currently active via auto-fallback; tap \"Enable\" to pin as primary",
                            "目前正作為自動回退生效中；點擊「啟用」可設為首選模型"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = TypeFreeEmerald
                    )
                } else if (isInstalled && isSelected && !isEffective) {
                    Text(
                        text = tr(
                            "已设为当前槽位首选，开启上方离线模式与槽位开关后立即生效",
                            "Selected for this slot — active once Offline Mode and slot switch are on",
                            "已設為目前槽位首選，開啟上方離線模式與槽位開關後立即生效"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (serialExecutionWarning != null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = TypeFreeAmber.copy(alpha = 0.10f)
                    ) {
                        Text(
                            text = serialExecutionWarning,
                            style = MaterialTheme.typography.labelSmall,
                            color = TypeFreeAmber,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                }

                if (isErrorState && !record?.errorReason.isNullOrBlank()) {
                    val rawErr = record?.errorReason.orEmpty()
                    val localizedErr = when (rawErr) {
                        "SLM 探活超时" -> tr("SLM 探活超时", "SLM health check timed out", "SLM 探活逾時")
                        "ASR 探活超时" -> tr("ASR 探活超时", "ASR health check timed out", "ASR 探活逾時")
                        "模型在本机探活失败" -> tr("模型在本机探活失败", "Model health check failed on device", "模型在本機探活失敗")
                        "离线推理服务无法连接" -> tr("离线推理服务无法连接", "Offline AI service unreachable", "離線推理服務無法連線")
                        else -> rawErr
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = TypeFreeRose.copy(alpha = 0.10f)
                    ) {
                        Text(
                            text = localizedErr,
                            style = MaterialTheme.typography.labelSmall,
                            color = TypeFreeRose,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                }

                // Bottom utility row (when installed or importable)
                if (isInstalled || onImportLocalGguf != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isInstalled && hasUpdateAvailable && hasOnlineDownload) {
                            TextButton(
                                onClick = onDownload,
                                enabled = !isBusy && !isDownloading,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text(
                                    text = if (model.slot == LocalModelSlot.SLM) {
                                        tr("更新至 v5（仅补下 LoRA）", "Update to v5 (LoRA only)", "更新至 v5（僅補下 LoRA）")
                                    } else {
                                        tr("更新至 v5.1 微调版", "Update to v5.1", "更新至 v5.1 微調版")
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = TypeFreeAmber
                                )
                            }
                        }
                        if (isInstalled) {
                            TextButton(
                                onClick = onUninstall,
                                enabled = !isBusy,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text(
                                    text = tr("卸载释放空间", "Uninstall & Free Space", "解除安裝釋放空間"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TypeFreeRose
                                )
                            }
                        }
                        if (onImportLocalGguf != null) {
                            TextButton(
                                onClick = onImportLocalGguf,
                                enabled = !isBusy && !isDownloading,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text(
                                    text = tr("导入本地 .gguf", "Import Local .gguf", "匯入本機 .gguf"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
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

@Composable
private fun ModelCompactInlinePill(
    text: String,
    accent: Color
) {
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = accent.copy(alpha = 0.14f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Bold,
            color = accent,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
        )
    }
}

@Composable
private fun ModelCompactActionPill(
    status: LocalModelInstallStatus,
    record: LocalModelRecord?,
    isInstalled: Boolean,
    isSelected: Boolean,
    isEffective: Boolean,
    hasOnlineDownload: Boolean,
    isBusy: Boolean,
    onDownload: () -> Unit,
    onCancelDownload: (() -> Unit)?,
    onImportLocalGguf: (() -> Unit)?,
    onSelectActive: () -> Unit
) {
    val pillShape = RoundedCornerShape(50)
    when {
        isInstalled && isSelected -> {
            Surface(
                shape = pillShape,
                color = TypeFreeEmerald,
                modifier = Modifier.height(32.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (isEffective) {
                            tr("使用中", "Active", "使用中")
                        } else {
                            tr("已选", "Selected", "已選")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        isInstalled -> {
            Surface(
                onClick = onSelectActive,
                enabled = !isBusy,
                shape = pillShape,
                color = TypeFreeEmerald.copy(alpha = 0.05f),
                border = BorderStroke(1.dp, TypeFreeEmerald.copy(alpha = 0.65f)),
                modifier = Modifier.height(32.dp)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tr("启用", "Enable", "啟用"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = TypeFreeEmerald.copy(alpha = if (isBusy) 0.45f else 1f),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        status == LocalModelInstallStatus.DOWNLOADING -> {
            val progressPct = if (record != null) {
                val total = record.totalBytes.coerceAtLeast(1L)
                ((record.downloadedBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f) * 100).toInt()
            } else {
                0
            }
            if (onCancelDownload != null) {
                Surface(
                    onClick = onCancelDownload,
                    shape = pillShape,
                    color = TypeFreeRose.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, TypeFreeRose.copy(alpha = 0.35f)),
                    modifier = Modifier.height(32.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "$progressPct%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = tr("取消", "Cancel", "取消"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = TypeFreeRose,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            } else {
                Surface(
                    shape = pillShape,
                    color = TypeFreeEmerald.copy(alpha = 0.12f),
                    modifier = Modifier.height(32.dp)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "$progressPct%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = TypeFreeEmerald,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        status == LocalModelInstallStatus.VERIFYING -> {
            if (onCancelDownload != null) {
                Surface(
                    onClick = onCancelDownload,
                    shape = pillShape,
                    color = TypeFreeRose.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, TypeFreeRose.copy(alpha = 0.35f)),
                    modifier = Modifier.height(32.dp)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("取消", "Cancel", "取消"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = TypeFreeRose,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            } else {
                Surface(
                    shape = pillShape,
                    color = TypeFreeEmerald.copy(alpha = 0.12f),
                    modifier = Modifier.height(32.dp)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("校验中", "Verify", "校驗中"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = TypeFreeEmerald,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        !hasOnlineDownload && onImportLocalGguf != null -> {
            Surface(
                onClick = onImportLocalGguf,
                enabled = !isBusy,
                shape = pillShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.height(32.dp)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tr("导入", "Import", "匯入"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isBusy) 0.45f else 1f),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        status == LocalModelInstallStatus.CORRUPTED || status == LocalModelInstallStatus.UNSUPPORTED_ON_DEVICE -> {
            Surface(
                onClick = onDownload,
                enabled = !isBusy,
                shape = pillShape,
                color = TypeFreeRose.copy(alpha = 0.12f),
                modifier = Modifier.height(32.dp)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tr("重试", "Retry", "重試"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = TypeFreeRose.copy(alpha = if (isBusy) 0.45f else 1f),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        else -> {
            Surface(
                onClick = onDownload,
                enabled = !isBusy,
                shape = pillShape,
                color = TypeFreeEmerald.copy(alpha = 0.14f),
                modifier = Modifier.height(32.dp)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (status == LocalModelInstallStatus.PAUSED) {
                            tr("继续", "Resume", "繼續")
                        } else {
                            tr("下载", "Download", "下載")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = TypeFreeEmerald.copy(alpha = if (isBusy) 0.45f else 1f),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun ModelTagChip(
    text: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(0.5.dp, accent.copy(alpha = 0.24f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

internal fun offlineModelDisplayName(model: LocalModelDescriptor, lang: AppLang): String {
    return when (model.id) {
        OfflineModelCatalog.ID_ASR_ZIPFORMER_ZH_14M -> AppStrings.pick(
            lang,
            "极致迷你流式（Zipformer 14M）",
            "Ultra-Mini Streaming (Zipformer 14M)",
            "極致迷你串流（Zipformer 14M）"
        )
        OfflineModelCatalog.ID_ASR_PARAFORMER_ZH_SMALL -> AppStrings.pick(
            lang,
            "超轻中文（Paraformer Small）",
            "Ultra-Light Chinese (Paraformer Small)",
            "超輕中文（Paraformer Small）"
        )
        OfflineModelCatalog.ID_ASR_ZIPFORMER_BILINGUAL -> AppStrings.pick(
            lang,
            "双语流式热词版（Zipformer 中英）",
            "Bilingual Hotwords (Zipformer ZH-EN)",
            "雙語串流熱詞版（Zipformer 中英）"
        )
        OfflineModelCatalog.ID_ASR_SENSEVOICE_SMALL -> AppStrings.pick(
            lang,
            "默认均衡推荐（SenseVoiceSmall）",
            "Balanced Default (SenseVoiceSmall)",
            "預設均衡推薦（SenseVoiceSmall）"
        )
        OfflineModelCatalog.ID_ASR_STREAMING_PARAFORMER_ZH_EN -> AppStrings.pick(
            lang,
            "双语流式（Paraformer 中英）",
            "Bilingual Streaming (Paraformer ZH-EN)",
            "雙語串流（Paraformer 中英）"
        )
        OfflineModelCatalog.ID_ASR_FIRERED2_CTC_ZH_EN -> AppStrings.pick(
            lang,
            "方言口音增强（FireRedASR2-CTC）",
            "Accent & Dialect Boost (FireRedASR2-CTC)",
            "方言口音增強（FireRedASR2-CTC）"
        )
        OfflineModelCatalog.ID_ASR_FUNASR_NANO -> AppStrings.pick(
            lang,
            "精准多方言大模型（Fun-ASR-Nano）",
            "Multi-Dialect Accurate (Fun-ASR-Nano)",
            "精準多方言大模型（Fun-ASR-Nano）"
        )
        OfflineModelCatalog.ID_ASR_QWEN3_ASR_0_6B -> AppStrings.pick(
            lang,
            "千问语音大模型（Qwen3-ASR-0.6B）",
            "Qwen Speech Model (Qwen3-ASR-0.6B)",
            "千問語音大模型（Qwen3-ASR-0.6B）"
        )
        OfflineModelCatalog.ID_SLM_CORE_0_8B -> AppStrings.pick(
            lang,
            "轻巧净写版（0.8B）",
            "Compact Clean-Write (0.8B)",
            "輕巧淨寫版（0.8B）"
        )
        OfflineModelCatalog.ID_SLM_PLUS_2B -> AppStrings.pick(
            lang,
            "均衡三件套版（2B）",
            "Balanced Suite (2B)",
            "均衡三件套版（2B）"
        )
        OfflineModelCatalog.ID_SLM_PRO_4B -> AppStrings.pick(
            lang,
            "旗舰全能版（4B）",
            "Flagship All-Rounder (4B)",
            "旗艦全能版（4B）"
        )
        else -> model.displayName
    }
}

private fun offlineModelSubtitle(model: LocalModelDescriptor, lang: AppLang): String {
    return when (model.id) {
        OfflineModelCatalog.ID_ASR_ZIPFORMER_ZH_14M -> AppStrings.pick(
            lang,
            "体积最小、几乎零内存压力；纯中文真逐字流式与原生热词偏置，适合 4GB 老机",
            "Smallest footprint with near-zero RAM load; live Chinese streaming with native hotword biasing for 4 GB phones",
            "體積最小、幾乎零記憶體壓力；純中文真逐字串流與原生熱詞偏置，適合 4GB 舊機"
        )
        OfflineModelCatalog.ID_ASR_PARAFORMER_ZH_SMALL -> AppStrings.pick(
            lang,
            "单文件约 78MB、中文准流式转写稳健，4–6GB 机型极低负担",
            "~78 MB single-archive model with reliable Chinese near-live transcription for 4–6 GB devices",
            "單檔案約 78MB、中文準串流轉寫穩健，4–6GB 機型極低負擔"
        )
        OfflineModelCatalog.ID_ASR_ZIPFORMER_BILINGUAL -> AppStrings.pick(
            lang,
            "原生支持解码期热词偏置的中英双语真流式模型，边说边出字、术语命中高",
            "True streaming Chinese-English model with decoding-time hotword biasing and strong technical term accuracy",
            "原生支援解碼期熱詞偏置的中英雙語真串流模型，邊說邊出字、術語命中高"
        )
        OfflineModelCatalog.ID_ASR_SENSEVOICE_SMALL -> AppStrings.pick(
            lang,
            "6GB/8GB 默认推荐：非自回归极速，支持中/粤/英/日/韩多语与自动标点",
            "Default pick for 6/8 GB RAM: ultra-fast non-autoregressive ASR supporting ZH/YUE/EN/JA/KO with auto punctuation",
            "6GB/8GB 預設推薦：非自迴歸極速，支援中/粵/英/日/韓多語與自動標點"
        )
        OfflineModelCatalog.ID_ASR_STREAMING_PARAFORMER_ZH_EN -> AppStrings.pick(
            lang,
            "中英混读真逐字流式体验顺滑（官方完整流式包，含中英双语权重）",
            "Smooth token-by-token live streaming for mixed Chinese-English speech (full bilingual package)",
            "中英混讀真逐字串流體驗順滑（官方完整串流包，含中英雙語權重）"
        )
        OfflineModelCatalog.ID_ASR_FIRERED2_CTC_ZH_EN -> AppStrings.pick(
            lang,
            "非自回归 CTC 架构，中英与方言口音识别强，适合 8GB+ 机型",
            "Non-autoregressive CTC architecture with strong Chinese-English & regional accent recognition for 8 GB+ devices",
            "非自迴歸 CTC 架構，中英與方言口音識別強，適合 8GB+ 機型"
        )
        OfflineModelCatalog.ID_ASR_FUNASR_NANO -> AppStrings.pick(
            lang,
            "12GB+ 旗舰推荐（8GB 偏紧）：覆盖 7 大方言组与 26 种口音及上下文标点",
            "Recommended for 12 GB+ flagships (tight on 8 GB): covers 7 dialect groups, 26 accents, and context punctuation",
            "12GB+ 旗艦推薦（8GB 偏緊）：涵蓋 7 大方言組與 26 種口音及上下文標點"
        )
        OfflineModelCatalog.ID_ASR_QWEN3_ASR_0_6B -> AppStrings.pick(
            lang,
            "复杂长句与中英混读语义理解强，仅推荐 12GB+ 旗舰机尝鲜",
            "Strong semantic understanding on complex long sentences and mixed ZH-EN speech; for 12 GB+ flagships",
            "複雜長句與中英混讀語義理解強，僅推薦 12GB+ 旗艦機嚐鮮"
        )
        OfflineModelCatalog.ID_SLM_CORE_0_8B -> AppStrings.pick(
            lang,
            "Qwen3.5-0.8B Q4_K_M：免费端侧净写与整句补全，断网兜底选中改写与润色，6GB 机型友好",
            "Qwen3.5-0.8B Q4_K_M: Free on-device dictation cleanup & sentence completion, offline fallback for edit/polish (6 GB+ friendly)",
            "Qwen3.5-0.8B Q4_K_M：免費端側淨寫與整句補全，斷網兜底選取改寫與潤飾，6GB 機型友善"
        )
        OfflineModelCatalog.ID_SLM_PLUS_2B -> AppStrings.pick(
            lang,
            "Qwen3.5-2B Q4_K_M：主接管净写/补全/选中改写，断网兜底翻译与帮写",
            "Qwen3.5-2B Q4_K_M: Primary engine for clean dictate, completion & voice edit; offline fallback for translate & help write",
            "Qwen3.5-2B Q4_K_M：主接管淨寫/補全/選取改寫，斷網兜底翻譯與幫寫"
        )
        OfflineModelCatalog.ID_SLM_PRO_4B -> AppStrings.pick(
            lang,
            "Qwen3.5-4B Q4_K_M：全能离线大脑，断网兜底翻译、帮我写与问 AI",
            "Qwen3.5-4B Q4_K_M: Full-power local brain with offline fallback for translate, help write & Ask AI",
            "Qwen3.5-4B Q4_K_M：全能離線大腦，斷網兜底翻譯、幫我寫與問 AI"
        )
        else -> model.subtitle
    }
}

private fun ramTierLabel(tier: RamTier, lang: AppLang): String = when (tier) {
    RamTier.LOW_6GB -> AppStrings.pick(lang, "4–6GB 档", "4–6 GB Tier", "4–6GB 檔")
    RamTier.MID_8GB -> AppStrings.pick(lang, "8GB 档", "8 GB Tier", "8GB 檔")
    RamTier.HIGH_12GB_PLUS -> AppStrings.pick(lang, "12GB+ 档", "12 GB+ Tier", "12GB+ 檔")
}

private fun taskShortName(task: AiTask, lang: AppLang): String = when (task) {
    AiTask.DICTATE -> AppStrings.pick(lang, "净写", "Clean Dictate", "淨寫")
    AiTask.SENTENCE_COMPLETION -> AppStrings.pick(lang, "整句补全", "Completion", "整句補全")
    AiTask.SPEAK_TO_EDIT -> AppStrings.pick(lang, "选中改写", "Voice Edit", "選取改寫")
    AiTask.TEXT_TRANSFORM -> AppStrings.pick(lang, "文本润色", "Polish", "文本潤飾")
    AiTask.TRANSLATE -> AppStrings.pick(lang, "翻译", "Translate", "翻譯")
    AiTask.HELP_ME_WRITE -> AppStrings.pick(lang, "帮我写", "Help Write", "幫我寫")
    AiTask.ASK_AI_CARD -> AppStrings.pick(lang, "问AI", "Ask AI", "問AI")
    AiTask.NOTE_TRANSCRIBE -> AppStrings.pick(lang, "笔记转写", "Note ASR", "筆記轉寫")
}

private fun offlineModeLabel(mode: OfflineMode, lang: AppLang): String = when (mode) {
    OfflineMode.OFF -> AppStrings.pick(lang, "关闭", "Off", "關閉")
    OfflineMode.HYBRID -> AppStrings.pick(lang, "混合模式", "Hybrid", "混合模式")
    OfflineMode.OFFLINE_ONLY -> AppStrings.pick(lang, "纯离线锁", "Offline Lock", "純離線鎖")
}

private fun resolveDocumentDisplayName(
    context: Context,
    uri: Uri,
    fallback: String
): String {
    runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                val name = cursor.getString(idx)?.trim()
                if (!name.isNullOrEmpty()) return name
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: fallback
}

/**
 * 查询 SAF 文档的字节大小；无法查询时返回 0L（调用方据此跳过磁盘预检查）。
 */
private fun resolveDocumentSize(context: Context, uri: Uri): Long {
    return runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (idx >= 0 && cursor.moveToFirst()) {
                val size = cursor.getLong(idx)
                if (size > 0L) size else 0L
            } else {
                0L
            }
        } ?: 0L
    }.getOrDefault(0L)
}

private fun formatByteSize(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        safe >= gb -> String.format(Locale.US, "%.2f GB", safe / gb)
        safe >= mb -> String.format(Locale.US, "%.0f MB", safe / mb)
        safe >= kb -> String.format(Locale.US, "%.0f KB", safe / kb)
        else -> "$safe B"
    }
}
