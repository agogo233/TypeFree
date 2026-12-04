package com.typefree.core.ime.importer

import com.typefree.core.ime.enhancer.BriefPrefixIndex
import com.typefree.core.ime.enhancer.RimeCodeProber
import com.typefree.core.ime.overlay.OverlaySymbolEntry
import com.typefree.core.ime.overlay.SymbolTrie
import com.typefree.core.ime.profile.SchemaArchetype
import com.typefree.core.ime.profile.SchemaInspector
import com.typefree.core.ime.profile.SchemaProfile
import com.typefree.core.ime.profile.TypeFreeTomlParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipInputStream

enum class ImportMode {
    /** 5.1 明文 `.dict.yaml` 离线 Staging 编译轨 */
    PLAIN_DICT_COMPILE,

    /** 5.2 官方预编译挂接包 `build/<schema>.table.bin` 免源码免重编直通轨 */
    PRECOMPILED_BIN
}

fun interface RimeStagingCompiler {
    /**
     * Compiles plain-text `.schema.yaml` + `.dict.yaml` inside [stagingDir] into `build/<schema>.bin`.
     * NEVER invoked in [ImportMode.PRECOMPILED_BIN] so precompiled `build/<schema>.table.bin` stays untouched.
     */
    fun compilePlainSchema(stagingDir: File, schemaId: String): Boolean
}

data class SchemaImportResult(
    val schemaId: String,
    val displayName: String,
    val importMode: ImportMode,
    val profile: SchemaProfile,
    val installedDir: File,
    val briefIndex: BriefPrefixIndex,
    val briefIndexSnapshotFile: File?,
    val quickSymbolTrie: SymbolTrie,
    val strippedDesktopFiles: List<String>,
    val sanitizedLuaTranslators: List<String>,
    val generatedPlaceholderFiles: List<String>,
    val precompiledTableSha256: String? = null,
    val probeDurationMs: Long = 0L
)

/**
 * Dual-track Rime `.zip` schema package importer implementing Spec Chapter 5:
 * - Track 5.1 (`PLAIN_DICT_COMPILE`): Streaming extraction with path-traversal/zip-bomb defense,
 *   UTF-8/UTF-8-BOM/GB18030 transcoding, `\r\n` & standalone `\r` normalization, `...` separator check,
 *   Lua & desktop config sanitization, `;` quick-symbol extraction, `ok_mode` completion, offline
 *   staging compilation, and `BriefPrefixIndex` `.brief.idx` snapshot serialization.
 * - Track 5.2 (`PRECOMPILED_BIN`): Official Xiaohe Squirrel/Weasel hang-up package (`build/<schema>.table.bin`
 *   without `.dict.yaml`) passthrough — validates `Rime::Table` binary header, preserves `build/<schema>.table.bin`
 *   byte-for-byte without recompiling, generates missing `.txt` stabledb placeholders, and builds
 *   `BriefPrefixIndex` in `< 15ms` via 702-slot (`26 + 676`) dynamic probing.
 */
class SchemaPackageImporter(
    private val stagingParentDir: File,
    private val targetSchemasRootDir: File,
    private val stagingCompiler: RimeStagingCompiler = RimeStagingCompiler { _, _ -> true },
    private val codeProberFactory: ((installedDir: File, schemaId: String) -> RimeCodeProber?)? = null
) {
    fun importZip(
        zipInputStream: InputStream,
        overrideProber: RimeCodeProber? = null
    ): SchemaImportResult {
        val stagingRaw = File(stagingParentDir, "schema_staging_${UUID.randomUUID()}")
        stagingRaw.mkdirs()

        try {
            val strippedDesktopFiles = ArrayList<String>()
            extractZipSafely(zipInputStream, stagingRaw, strippedDesktopFiles)

            // Step 1: Locate real schema root (auto-stripping outer `rime/`, `Squirrel/`, `Weasel/` shells)
            val realRoot = locateSchemaRoot(stagingRaw)
                ?: throw IllegalArgumentException("压缩包内未检测到有效的 *.schema.yaml 或 build/*.table.bin")

            // Remove desktop-only config files if any remained in nested folders
            realRoot.walkTopDown().filter { it.isFile }.forEach { f ->
                if (isDesktopFrontendFile(f.name)) {
                    strippedDesktopFiles.add(f.name)
                    f.delete()
                }
            }

            // Normalize encoding (UTF-8 / BOM / GB18030 -> UTF-8 without BOM) & line endings (\r\n, \r -> \n)
            normalizeAllTextFiles(realRoot)

            // Validate all `.dict.yaml` files contain standalone `...` body separator & heal missing essay.txt preset vocab
            val hasEssayVocab = findFileRecursive(realRoot, "essay.txt") != null
            validateAndHealDictYamlFiles(realRoot, hasEssayVocab = hasEssayVocab)

            val schemaFile = selectPrimarySchemaFile(realRoot)
                ?: throw IllegalArgumentException("未找到主方案 *.schema.yaml")
            val rawSchemaText = schemaFile.readText(StandardCharsets.UTF_8)
            val initialMeta = SchemaInspector.parseSchemaYaml(rawSchemaText)
            val schemaId = initialMeta.schemaId
            val isXiaohe = schemaId == "flypy" || initialMeta.displayName.contains("小鹤音形")
            val mainDictName = initialMeta.mainDictionary ?: schemaId

            if (isXiaohe) {
                val rimeLua = File(realRoot, "rime.lua")
                if (rimeLua.exists() && rimeLua.delete()) {
                    strippedDesktopFiles.add(rimeLua.name)
                }
                val luaDir = File(realRoot, "lua")
                if (luaDir.isDirectory) {
                    luaDir.walkTopDown().filter { it.isFile }.forEach { f ->
                        strippedDesktopFiles.add("lua/${f.name}")
                    }
                    luaDir.deleteRecursively()
                }
            }

            val mainDictFile = findFileRecursive(realRoot, "$mainDictName.dict.yaml")
            val precompiledTableBin = File(realRoot, "build/$schemaId.table.bin")
                .takeIf { it.exists() }
                ?: File(realRoot, "build/$mainDictName.table.bin").takeIf { it.exists() }

            if (mainDictFile == null &&
                precompiledTableBin == null &&
                initialMeta.customPhraseUserDicts.isEmpty() &&
                mainDictName.isNotBlank()
            ) {
                throw IllegalArgumentException(
                    "方案 $schemaId 缺少主词库文件 $mainDictName.dict.yaml（请确认压缩包内包含完整词库或 build/*.table.bin）"
                )
            }

            val importMode = if (mainDictFile == null && precompiledTableBin != null) {
                ImportMode.PRECOMPILED_BIN
            } else {
                ImportMode.PLAIN_DICT_COMPILE
            }

            if (importMode == ImportMode.PRECOMPILED_BIN) {
                validateRimeTableBinaryHeader(precompiledTableBin!!)
            }

            val sanitizedLua = ArrayList<String>()
            val generatedPlaceholders = ArrayList<String>()

            // Sanitize schema YAML (comment out lua_translator@..., strip `;` for Xiaohe plain compile or non-coupled overlay, add ok_mode if missing, heal missing external reverse_lookup / symbols.yaml)
            val quickSymbolsFile = File(realRoot, "quick_symbols.yaml")
            val extractedQuickEntries = ArrayList<OverlaySymbolEntry>()
            if (mainDictFile != null && initialMeta.spellerAlphabet.contains(';')) {
                stripSemicolonEntriesFromDict(mainDictFile, extractedQuickEntries)
            }

            val revDictName = initialMeta.reverseLookupDict
            val hasReverseLookupInPack = revDictName == null ||
                findFileRecursive(realRoot, "$revDictName.dict.yaml") != null ||
                File(realRoot, "build/$revDictName.table.bin").exists()
            val hasSymbolsYamlInPack = findFileRecursive(realRoot, "symbols.yaml") != null

            val sanitizedSchemaText = sanitizeSchemaYaml(
                rawYaml = rawSchemaText,
                meta = initialMeta,
                sanitizedLuaOut = sanitizedLua,
                stripMissingReverseLookup = !hasReverseLookupInPack,
                replaceMissingSymbolsPreset = !hasSymbolsYamlInPack
            )
            schemaFile.writeText(sanitizedSchemaText, StandardCharsets.UTF_8)
            if (importMode == ImportMode.PRECOMPILED_BIN) {
                val prebuiltSchema = File(realRoot, "build/${schemaFile.name}")
                if (prebuiltSchema.exists()) {
                    prebuiltSchema.writeText(sanitizedSchemaText, StandardCharsets.UTF_8)
                }
            }

            // Ensure all referenced custom_phrase user_dict .txt files exist so librime never warns
            val updatedMeta = SchemaInspector.parseSchemaYaml(sanitizedSchemaText)
            for (userDictName in updatedMeta.customPhraseUserDicts) {
                val txtFile = File(realRoot, "$userDictName.txt")
                if (!txtFile.exists()) {
                    // Official Xiaohe packages ship `flypy_full全码字.txt` while schema references `user_dict: flypy_full`
                    val suffixedMatch = realRoot.listFiles().orEmpty().firstOrNull { candidate ->
                        candidate.isFile &&
                            candidate.name.startsWith(userDictName) &&
                            candidate.name.endsWith(".txt") &&
                            candidate.name != txtFile.name
                    }
                    if (suffixedMatch != null) {
                        suffixedMatch.copyTo(txtFile, overwrite = true)
                    } else {
                        txtFile.writeText(
                            "# Rime table\n# coding: utf-8\n#@/db_name\t$userDictName\n#@/db_type\tstabledb\n",
                            StandardCharsets.UTF_8
                        )
                        generatedPlaceholders.add(txtFile.name)
                    }
                }
                // Official precompiled Xiaohe packages define `;q`/`;w` quick symbols inside `flypy_sys.txt`
                if (isXiaohe && txtFile.isFile) {
                    collectSemicolonEntriesFromCustomPhraseTxt(txtFile, extractedQuickEntries)
                }
            }

            // Build or load quick_symbols.yaml (persisting any `;` entries extracted from `.dict.yaml`)
            val baseTrie = if (quickSymbolsFile.exists()) {
                SymbolTrie.parseQuickSymbolsYaml(quickSymbolsFile.readText(StandardCharsets.UTF_8))
            } else {
                SymbolTrie.defaultXiaohe()
            }
            val quickTrie = if (extractedQuickEntries.isNotEmpty()) {
                baseTrie.mergeExtractedEntries(extractedQuickEntries).also { merged ->
                    quickSymbolsFile.writeText(merged.serializeQuickSymbolsYaml(), StandardCharsets.UTF_8)
                }
            } else {
                baseTrie
            }

            val tomlFile = File(realRoot, "typefree.toml")
            val existingToml = if (tomlFile.exists()) tomlFile.readText(StandardCharsets.UTF_8) else null

            val targetDir = File(targetSchemasRootDir, schemaId)
            var precompiledSha256: String? = null
            var probeElapsedMs = 0L
            val profile: SchemaProfile
            val briefIndex: BriefPrefixIndex

            if (importMode == ImportMode.PLAIN_DICT_COMPILE) {
                val inspected = mainDictFile?.let { dictFile ->
                    dictFile.bufferedReader(StandardCharsets.UTF_8).useLines { seq ->
                        SchemaInspector.inspectWithLazyDictLines(
                            schemaYaml = sanitizedSchemaText,
                            dictLinesProvider = { seq },
                            tomlOverrideContent = existingToml
                        )
                    }
                } ?: SchemaInspector.inspectWithLazyDictLines(
                    schemaYaml = sanitizedSchemaText,
                    dictLinesProvider = null,
                    tomlOverrideContent = existingToml
                )
                profile = if (sanitizedLua.isNotEmpty() && inspected.schemaId == "flypy") {
                    inspected.copy(directCommandsEnabled = true)
                } else {
                    inspected
                }
                tomlFile.writeText(TypeFreeTomlParser.serialize(profile), StandardCharsets.UTF_8)

                // Stage 5.1.4: Offline staging compilation
                // Strip any stale desktop-compiled `build/` outputs when compiling from plain `.dict.yaml`
                val staleBuildDir = File(realRoot, "build")
                if (staleBuildDir.exists()) {
                    staleBuildDir.deleteRecursively()
                }
                val tempDefaultYaml = File(realRoot, "default.yaml")
                val wroteTempDefault = if (!tempDefaultYaml.exists()) {
                    tempDefaultYaml.writeText(
                        """
                        config_version: "2026-11-18"
                        schema_list:
                          - schema: $schemaId
                        punctuator:
                          half_shape: {}
                          full_shape: {}
                        key_binder:
                          bindings: []
                        recognizer:
                          patterns: {}
                        """.trimIndent() + "\n",
                        StandardCharsets.UTF_8
                    )
                    true
                } else {
                    false
                }
                val compiledOk = try {
                    stagingCompiler.compilePlainSchema(realRoot, schemaId)
                } finally {
                    if (wroteTempDefault) {
                        tempDefaultYaml.delete()
                    }
                }
                if (!compiledOk) {
                    throw IllegalStateException("离线编译方案 $schemaId 失败")
                }

                // Stage 5.1.5: Pre-build BriefPrefixIndex (streaming without whole-dict readLines)
                briefIndex = if (profile.reverseSplitEnabled && mainDictFile != null) {
                    val topLines = File(realRoot, "${schemaId}_top.txt")
                        .takeIf { it.exists() }
                        ?.readLines(StandardCharsets.UTF_8)
                        .orEmpty()
                    val userLines = File(realRoot, "${schemaId}_user.txt")
                        .takeIf { it.exists() }
                        ?.readLines(StandardCharsets.UTF_8)
                        .orEmpty()
                    mainDictFile.bufferedReader(StandardCharsets.UTF_8).useLines { mainSeq ->
                        BriefPrefixIndex.buildFromDictLines(
                            mainDictLines = mainSeq,
                            topDictLines = topLines.asSequence(),
                            userDictLines = userLines.asSequence(),
                            gt4GuardTwoPrefixes = profile.gt4GuardPrefixes
                        )
                    }
                } else {
                    BriefPrefixIndex.empty()
                }

                atomicReplaceDirectory(realRoot, targetDir)
            } else {
                // Track 5.2: Precompiled-Bin Passthrough (`build/<schema>.table.bin` kept byte-identical!)
                val binBeforeSha = sha256Hex(precompiledTableBin!!)
                atomicReplaceDirectory(realRoot, targetDir)
                val installedBin = File(targetDir, "build/${precompiledTableBin.name}")
                precompiledSha256 = sha256Hex(installedBin)
                check(binBeforeSha == precompiledSha256) {
                    "Precompiled table.bin hash changed unexpectedly during passthrough!"
                }

                val prober = overrideProber ?: codeProberFactory?.invoke(targetDir, schemaId)
                val topLines = File(targetDir, "${schemaId}_top.txt")
                    .takeIf { it.exists() }
                    ?.readLines(StandardCharsets.UTF_8)
                    .orEmpty()
                    .asSequence()
                val userLines = File(targetDir, "${schemaId}_user.txt")
                    .takeIf { it.exists() }
                    ?.readLines(StandardCharsets.UTF_8)
                    .orEmpty()
                    .asSequence()

                val okLines = File(targetDir, "${schemaId}_ok.txt")
                    .takeIf { it.exists() }
                    ?.readLines(StandardCharsets.UTF_8)
                    .orEmpty()
                    .asSequence()

                val t0 = System.nanoTime()
                briefIndex = if (prober != null) {
                    BriefPrefixIndex.buildFrom702SlotProbing(
                        prober = prober,
                        topDictLines = topLines,
                        userDictLines = userLines,
                        affixGuardPrefixes = updatedMeta.affixPrefixes.ifEmpty {
                            if (schemaId == "flypy") setOf("ok", "os") else emptySet()
                        },
                        extraContinuationLines = okLines
                    )
                } else {
                    BriefPrefixIndex.empty()
                }
                probeElapsedMs = (System.nanoTime() - t0) / 1_000_000L

                val probedRatio = if (prober != null) briefIndex.twoBriefMultiCharTop1Ratio else null
                val inspected = SchemaInspector.inspect(
                    schemaYaml = sanitizedSchemaText,
                    probedTwoBriefMultiCharRatio = probedRatio,
                    tomlOverrideContent = existingToml
                )
                profile = if (sanitizedLua.isNotEmpty() && inspected.schemaId == "flypy") {
                    inspected.copy(directCommandsEnabled = true)
                } else {
                    inspected
                }
                File(targetDir, "typefree.toml").writeText(
                    TypeFreeTomlParser.serialize(profile),
                    StandardCharsets.UTF_8
                )
            }

            val snapshotFile = if (profile.reverseSplitEnabled) {
                File(targetDir, "${profile.schemaId}.brief.idx").also { idxFile ->
                    briefIndex.writeSnapshot(idxFile)
                }
            } else {
                null
            }

            return SchemaImportResult(
                schemaId = profile.schemaId,
                displayName = profile.displayName,
                importMode = importMode,
                profile = profile,
                installedDir = targetDir,
                briefIndex = briefIndex,
                briefIndexSnapshotFile = snapshotFile,
                quickSymbolTrie = quickTrie,
                strippedDesktopFiles = strippedDesktopFiles,
                sanitizedLuaTranslators = sanitizedLua,
                generatedPlaceholderFiles = generatedPlaceholders,
                precompiledTableSha256 = precompiledSha256,
                probeDurationMs = probeElapsedMs
            )
        } finally {
            stagingRaw.deleteRecursively()
        }
    }

    private fun extractZipSafely(
        zipInputStream: InputStream,
        destRoot: File,
        strippedDesktopFiles: MutableList<String>
    ) {
        val tempZipFile = File(stagingParentDir, "schema_upload_${UUID.randomUUID()}.zip")
        tempZipFile.parentFile?.mkdirs()
        try {
            val copyBuf = ByteArray(16 * 1024)
            var compressedBytes = 0L
            FileOutputStream(tempZipFile).use { fos ->
                var n = zipInputStream.read(copyBuf)
                while (n > 0) {
                    compressedBytes += n
                    if (compressedBytes > MAX_ZIP_FILE_BYTES) {
                        throw SecurityException("方案包压缩体积超过 150MB 安全上限")
                    }
                    fos.write(copyBuf, 0, n)
                    n = zipInputStream.read(copyBuf)
                }
            }

            val utf8Ok = try {
                extractZipWithCharset(tempZipFile, destRoot, StandardCharsets.UTF_8, strippedDesktopFiles)
            } catch (e: java.util.zip.ZipException) {
                if (e.message?.contains("encrypted", ignoreCase = true) == true) {
                    throw IllegalArgumentException("该压缩包已设置解压密码，请先解压并去除密码后重新打包为 .zip 再导入", e)
                }
                throw e
            } catch (_: IllegalArgumentException) {
                false
            } catch (_: CharacterCodingException) {
                false
            }

            if (!utf8Ok) {
                destRoot.listFiles().orEmpty().forEach { it.deleteRecursively() }
                strippedDesktopFiles.clear()
                try {
                    extractZipWithCharset(tempZipFile, destRoot, Charset.forName("GB18030"), strippedDesktopFiles)
                } catch (e: java.util.zip.ZipException) {
                    if (e.message?.contains("encrypted", ignoreCase = true) == true) {
                        throw IllegalArgumentException("该压缩包已设置解压密码，请先解压并去除密码后重新打包为 .zip 再导入", e)
                    }
                    throw e
                }
            }
        } finally {
            tempZipFile.delete()
        }
    }

    private fun extractZipWithCharset(
        zipFile: File,
        destRoot: File,
        charset: Charset,
        strippedDesktopFiles: MutableList<String>
    ): Boolean {
        val canonicalRoot = destRoot.canonicalPath + File.separator
        var totalExtractedBytes = 0L
        var entryCount = 0
        val buffer = ByteArray(16 * 1024)

        ZipInputStream(FileInputStream(zipFile), charset).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryCount++
                if (entryCount > MAX_ZIP_ENTRIES) {
                    throw SecurityException("压缩包内文件条目数超过 $MAX_ZIP_ENTRIES 安全上限")
                }
                val entryName = entry.name
                if (charset == StandardCharsets.UTF_8 && entryName.contains('\uFFFD')) {
                    return false
                }
                val rawName = entryName.replace('\\', '/').trimStart('/')
                if (rawName.startsWith("/") || rawName.split('/').any { it == ".." }) {
                    throw SecurityException("拒绝路径穿越压缩包条目: $entryName")
                }
                if (!entry.isDirectory && rawName.isNotEmpty()) {
                    val baseName = rawName.substringAfterLast('/')
                    if (!baseName.startsWith("._") && baseName != ".DS_Store") {
                        if (isDesktopFrontendFile(baseName)) {
                            strippedDesktopFiles.add(baseName)
                        } else {
                            val outFile = File(destRoot, rawName)
                            val canonicalOut = outFile.canonicalPath
                            if (!canonicalOut.startsWith(canonicalRoot)) {
                                throw SecurityException("拒绝越界解压路径: $entryName")
                            }
                            outFile.parentFile?.mkdirs()
                            if (Files.isSymbolicLink(outFile.toPath())) {
                                throw SecurityException("拒绝符号链接条目: $entryName")
                            }
                            FileOutputStream(outFile).use { fos ->
                                var n = zis.read(buffer)
                                while (n > 0) {
                                    totalExtractedBytes += n
                                    if (totalExtractedBytes > MAX_UNZIPPED_BYTES) {
                                        throw SecurityException("方案包解压体积超过 ${MAX_UNZIPPED_BYTES / (1024 * 1024)}MB 安全上限")
                                    }
                                    fos.write(buffer, 0, n)
                                    n = zis.read(buffer)
                                }
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return true
    }

    private fun locateSchemaRoot(stagingDir: File): File? {
        fun hasSchemaOrPrecompiledBin(dir: File): Boolean {
            val files = dir.listFiles().orEmpty()
            if (files.any { it.isFile && it.name.endsWith(".schema.yaml") }) return true
            val buildDir = File(dir, "build")
            if (buildDir.isDirectory && buildDir.listFiles().orEmpty().any { it.name.endsWith(".table.bin") }) {
                return true
            }
            return false
        }

        if (hasSchemaOrPrecompiledBin(stagingDir)) return stagingDir
        return stagingDir.walkTopDown()
            .filter { it.isDirectory && hasSchemaOrPrecompiledBin(it) }
            .minByOrNull { it.absolutePath.length }
    }

    private fun selectPrimarySchemaFile(root: File): File? {
        val schemas = root.listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".schema.yaml") }
            .sortedBy { it.name }
        if (schemas.isEmpty()) return null

        val tomlFile = File(root, "typefree.toml")
        if (tomlFile.isFile) {
            val explicitId = runCatching {
                TypeFreeTomlParser.parse(tomlFile.readText(StandardCharsets.UTF_8)).schemaId
            }.getOrNull()?.takeIf { it.isNotBlank() && it != "custom" }
            if (explicitId != null) {
                schemas.firstOrNull { it.name == "$explicitId.schema.yaml" }?.let { return it }
            }
        }

        fun isAuxiliarySchemaName(name: String): Boolean {
            val lower = name.removeSuffix(".schema.yaml").lowercase()
            return lower.endsWith("dz") ||
                lower.endsWith("_english") ||
                lower.endsWith("_en") ||
                lower.endsWith("_radical") ||
                lower == "melt_eng" ||
                lower == "radical_pinyin"
        }

        return schemas.firstOrNull { !isAuxiliarySchemaName(it.name) } ?: schemas.first()
    }

    private fun findFileRecursive(root: File, fileName: String): File? {
        val direct = File(root, fileName)
        if (direct.exists()) return direct
        return root.walkTopDown().firstOrNull { it.isFile && it.name == fileName }
    }

    /**
     * Streaming text normalization:
     * 1. Inspects the file in 16KB chunks; if already valid UTF-8 without BOM and without `\r`,
     *    skips rewriting completely (0 extra RAM, 0 disk churn).
     * 2. Otherwise streams line-by-line from UTF-8 or GB18030 into a `.norm.tmp` file and atomically
     *    replaces the original, keeping peak heap `< 64KB` even on 50MB+ dictionaries.
     */
    private fun normalizeAllTextFiles(root: File) {
        root.walkTopDown().filter { it.isFile }.forEach { file ->
            val lower = file.name.lowercase()
            if (lower.endsWith(".yaml") || lower.endsWith(".txt") || lower.endsWith(".toml") || lower.endsWith(".tsv") || lower.endsWith(".lua")) {
                normalizeSingleTextFileStreaming(file)
            }
        }
    }

    private fun normalizeSingleTextFileStreaming(file: File) {
        if (file.length() == 0L) return
        var hasBom = false
        var hasCr = false
        var validUtf8 = true

        FileInputStream(file).use { fis ->
            val decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val inBuf = ByteBuffer.allocate(16 * 1024)
            val outChars = java.nio.CharBuffer.allocate(16 * 1024)
            var firstChunk = true
            while (true) {
                val n = fis.channel.read(inBuf)
                val eof = (n < 0)
                inBuf.flip()
                if (firstChunk && inBuf.remaining() >= 3) {
                    val p = inBuf.position()
                    if (inBuf.get(p) == 0xEF.toByte() &&
                        inBuf.get(p + 1) == 0xBB.toByte() &&
                        inBuf.get(p + 2) == 0xBF.toByte()
                    ) {
                        hasBom = true
                        inBuf.position(p + 3)
                    }
                    firstChunk = false
                } else if (firstChunk && inBuf.remaining() > 0) {
                    firstChunk = false
                }
                for (i in inBuf.position() until inBuf.limit()) {
                    if (inBuf.get(i) == '\r'.code.toByte()) {
                        hasCr = true
                    }
                }
                if (validUtf8) {
                    var res = decoder.decode(inBuf, outChars, eof)
                    while (res.isOverflow) {
                        outChars.clear()
                        res = decoder.decode(inBuf, outChars, eof)
                    }
                    if (res.isError) {
                        validUtf8 = false
                        break
                    }
                    if (eof) {
                        var flushRes = decoder.flush(outChars)
                        while (flushRes.isOverflow) {
                            outChars.clear()
                            flushRes = decoder.flush(outChars)
                        }
                        if (flushRes.isError) validUtf8 = false
                    }
                }
                outChars.clear()
                inBuf.compact()
                if (eof) break
            }
        }

        if (validUtf8 && !hasBom && !hasCr) {
            return
        }

        val sourceCharset = if (validUtf8) StandardCharsets.UTF_8 else Charset.forName("GB18030")
        val tmpFile = File(file.parentFile, "${file.name}.norm.tmp")
        try {
            FileInputStream(file).use { fis ->
                if (validUtf8 && hasBom) {
                    val bomSkip = ByteArray(3)
                    fis.read(bomSkip)
                }
                java.io.BufferedReader(java.io.InputStreamReader(fis, sourceCharset), 16 * 1024).use { reader ->
                    java.io.BufferedWriter(
                        java.io.OutputStreamWriter(FileOutputStream(tmpFile), StandardCharsets.UTF_8),
                        16 * 1024
                    ).use { writer ->
                        val cbuf = CharArray(8192)
                        var prevWasCr = false
                        var firstChar = true
                        var read = reader.read(cbuf)
                        while (read > 0) {
                            var startIdx = 0
                            if (firstChar) {
                                firstChar = false
                                if (cbuf[0] == '\uFEFF') startIdx = 1
                            }
                            for (i in startIdx until read) {
                                val ch = cbuf[i]
                                when {
                                    ch == '\r' -> {
                                        writer.write('\n'.code)
                                        prevWasCr = true
                                    }
                                    ch == '\n' && prevWasCr -> {
                                        prevWasCr = false
                                    }
                                    else -> {
                                        writer.write(ch.code)
                                        prevWasCr = false
                                    }
                                }
                            }
                            read = reader.read(cbuf)
                        }
                    }
                }
            }
            if (!tmpFile.renameTo(file)) {
                tmpFile.copyTo(file, overwrite = true)
                tmpFile.delete()
            }
        } finally {
            tmpFile.delete()
        }
    }

    private fun validateAndHealDictYamlFiles(root: File, hasEssayVocab: Boolean) {
        root.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".dict.yaml") }
            .forEach { dictFile ->
                var hasEllipsis = false
                var needsVocabDisable = false
                var lineCount = 0
                dictFile.bufferedReader(StandardCharsets.UTF_8).useLines { seq ->
                    for (line in seq) {
                        lineCount++
                        val trimmed = line.trim()
                        if (!hasEllipsis && !hasEssayVocab && trimmed.startsWith("use_preset_vocabulary:") &&
                            trimmed.substringAfter("use_preset_vocabulary:").trim().startsWith("true")
                        ) {
                            needsVocabDisable = true
                        }
                        if (trimmed == "...") {
                            hasEllipsis = true
                        }
                    }
                }
                if (!hasEllipsis) {
                    throw IllegalArgumentException(
                        "词库语法错误：${dictFile.name}（共 $lineCount 行）缺失独立的 `...` 表头结束分隔行"
                    )
                }
                if (needsVocabDisable) {
                    val tmpFile = File(dictFile.parentFile, "${dictFile.name}.vocab.tmp")
                    try {
                        dictFile.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                            tmpFile.bufferedWriter(StandardCharsets.UTF_8).use { writer ->
                                var inHeader = true
                                var line = reader.readLine()
                                while (line != null) {
                                    if (inHeader && line.trim() == "...") {
                                        inHeader = false
                                    }
                                    if (inHeader && line.trim().startsWith("use_preset_vocabulary:")) {
                                        writer.write("use_preset_vocabulary: false")
                                    } else {
                                        writer.write(line)
                                    }
                                    writer.newLine()
                                    line = reader.readLine()
                                }
                            }
                        }
                        if (!tmpFile.renameTo(dictFile)) {
                            tmpFile.copyTo(dictFile, overwrite = true)
                            tmpFile.delete()
                        }
                    } finally {
                        tmpFile.delete()
                    }
                }
            }
    }

    private fun validateRimeTableBinaryHeader(binFile: File) {
        if (binFile.length() < 32L) {
            throw IllegalArgumentException("预编译二进制码表体积异常 (${binFile.name}: ${binFile.length()} bytes)")
        }
        val header = ByteArray(32)
        FileInputStream(binFile).use { fis ->
            val n = fis.read(header)
            if (n < 16) throw IllegalArgumentException("无法读取预编译码表魔数头: ${binFile.name}")
        }
        val magicPrefix = String(header, 0, 11, StandardCharsets.US_ASCII)
        if (!magicPrefix.startsWith("Rime::Table")) {
            throw IllegalArgumentException(
                "预编译码表魔数头校验失败 (${binFile.name}): expected 'Rime::Table*', got '$magicPrefix'"
            )
        }
    }

    private fun collectSemicolonEntriesFromCustomPhraseTxt(
        txtFile: File,
        extractedOut: MutableList<OverlaySymbolEntry>
    ) {
        val seenKeys = extractedOut.map { it.key }.toHashSet()
        txtFile.forEachLine(StandardCharsets.UTF_8) { rawLine ->
            val line = rawLine.trimEnd()
            if (line.isBlank() || line.startsWith("#")) return@forEachLine
            val tab1 = line.indexOf('\t')
            if (tab1 <= 0) return@forEachLine
            val word = line.substring(0, tab1)
            val code = line.substring(tab1 + 1).substringBefore('\t').trim()
            if (code.startsWith(";") && code.length in 2..3) {
                val key = code.removePrefix(";")
                if (key.isNotEmpty() && key !in seenKeys) {
                    seenKeys.add(key)
                    extractedOut.add(
                        OverlaySymbolEntry(
                            key = key,
                            displayText = word,
                            action = com.typefree.core.ime.coordinator.CommitAction.PlainText(word)
                        )
                    )
                }
            }
        }
    }

    private fun stripSemicolonEntriesFromDict(
        dictFile: File,
        extractedOut: MutableList<OverlaySymbolEntry>
    ) {
        val lines = dictFile.readLines(StandardCharsets.UTF_8)
        val kept = ArrayList<String>(lines.size)
        var inBody = false
        for (line in lines) {
            if (!inBody) {
                kept.add(line)
                if (line.trim() == "...") inBody = true
                continue
            }
            val tab1 = line.indexOf('\t')
            if (tab1 > 0) {
                val word = line.substring(0, tab1)
                val code = line.substring(tab1 + 1).substringBefore('\t').trim()
                if (code.startsWith(";") && code.length in 2..3) {
                    val key = code.removePrefix(";")
                    extractedOut.add(
                        OverlaySymbolEntry(
                            key = key,
                            displayText = word,
                            action = com.typefree.core.ime.coordinator.CommitAction.PlainText(word)
                        )
                    )
                    continue
                }
            }
            kept.add(line)
        }
        if (kept.size != lines.size) {
            dictFile.writeText(kept.joinToString("\n") + "\n", StandardCharsets.UTF_8)
        }
    }

    private fun sanitizeSchemaYaml(
        rawYaml: String,
        meta: SchemaInspector.ParsedSchemaMetadata,
        sanitizedLuaOut: MutableList<String>,
        stripMissingReverseLookup: Boolean = false,
        replaceMissingSymbolsPreset: Boolean = false
    ): String {
        val isXiaohe = meta.schemaId == "flypy" || meta.displayName.contains("小鹤音形")
        val outLines = ArrayList<String>()
        var currentTopSection = ""
        var inSpeller = false
        var inOkMode = false
        var inDependencies = false
        var hasOkModeBlock = false

        for (line in rawYaml.lines()) {
            val trimmed = line.trim()
            val indent = line.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) 0 else it }
            if (indent == 0 && trimmed.endsWith(":") && !trimmed.startsWith("#") && !trimmed.startsWith("-")) {
                val sec = trimmed.removeSuffix(":").trim()
                currentTopSection = sec
                inSpeller = (sec == "speller")
                inOkMode = (sec == "ok_mode")
                inDependencies = false
                if (inOkMode) hasOkModeBlock = true
            } else if (currentTopSection == "schema" && indent in 1..3 && trimmed == "dependencies:") {
                inDependencies = true
                if (stripMissingReverseLookup) {
                    outLines.add("  # [TypeFree Auto-Skip Missing Dependency] dependencies:")
                    continue
                }
            } else if (inDependencies && indent <= 2 && !trimmed.startsWith("-") && trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                inDependencies = false
            }

            if (stripMissingReverseLookup) {
                if (inDependencies && trimmed.startsWith("-")) {
                    outLines.add("    # [TypeFree Auto-Skip] $trimmed")
                    continue
                }
                if (currentTopSection == "reverse_lookup") {
                    outLines.add("# [TypeFree Auto-Skip Missing ReverseLookup] $line")
                    continue
                }
                if (currentTopSection == "engine" && (trimmed == "- reverse_lookup_translator" || trimmed.startsWith("- reverse_lookup_translator@"))) {
                    outLines.add("    # [TypeFree Auto-Skip] $trimmed")
                    continue
                }
                if (currentTopSection == "abc_segmentor" && trimmed.startsWith("- reverse_lookup")) {
                    outLines.add("    # [TypeFree Auto-Skip] $trimmed")
                    continue
                }
                if (currentTopSection == "recognizer" && trimmed.startsWith("reverse_lookup:")) {
                    outLines.add("    # [TypeFree Auto-Skip] $trimmed")
                    continue
                }
            }

            if (replaceMissingSymbolsPreset && currentTopSection == "punctuator" &&
                trimmed.startsWith("import_preset:") && trimmed.substringAfter("import_preset:").trim() == "symbols"
            ) {
                outLines.add("  import_preset: default")
                continue
            }

            if (isXiaohe && isLuaPluginLine(trimmed)) {
                val luaName = trimmed.removePrefix("-").trim()
                sanitizedLuaOut.add(luaName)
                outLines.add(line.replaceFirst("- lua_", "# [TypeFree DirectCommand] - lua_"))
                continue
            }

            if (isXiaohe && inOkMode && trimmed.startsWith("prefix:")) {
                // `ok*`/`os*` entries in flypy.dict.yaml store full `ok...`/`os...` keys;
                // keeping `prefix: "o"` in affix_segmentor strips leading `o` and breaks lookup.
                continue
            }

            if (isXiaohe && inSpeller) {
                if (trimmed.startsWith("alphabet:")) {
                    val keepBacktick = trimmed.contains('`')
                    outLines.add(
                        if (keepBacktick) "  alphabet: \"abcdefghijklmnopqrstuvwxyz'`\""
                        else "  alphabet: \"abcdefghijklmnopqrstuvwxyz'\""
                    )
                    continue
                }
                if (trimmed.startsWith("initials:")) {
                    outLines.add("  initials: \"abcdefghijklmnopqrstuvwxyz\"")
                    continue
                }
                if (trimmed.startsWith("auto_select_pattern:") && trimmed.contains(";")) {
                    outLines.add("  auto_select_pattern: \"^(?!o[ks])[a-z]{4}$|^o[ks][a-z]{6,8}$\"")
                    continue
                }
            }

            outLines.add(line)
        }

        if (isXiaohe && !hasOkModeBlock && rawYaml.contains("affix_segmentor@ok_mode")) {
            outLines.add("")
            outLines.add("ok_mode:")
            outLines.add("  tag: ok_mode")
            outLines.add("  tags: [ expression ]")
            outLines.add("  dictionary: flypy")
            outLines.add("  enable_charset_filter: false")
            outLines.add("  enable_sentence: false")
            outLines.add("  enable_completion: true")
            outLines.add("  enable_encoder: false")
            outLines.add("  enable_user_dict: false")
        }

        return outLines.joinToString("\n")
    }

    private fun atomicReplaceDirectory(srcDir: File, dstDir: File) {
        dstDir.parentFile?.mkdirs()
        val backupDir = File(dstDir.parentFile, "${dstDir.name}.bak_${UUID.randomUUID()}")
        if (dstDir.exists()) {
            if (!dstDir.renameTo(backupDir)) {
                dstDir.copyRecursively(backupDir, overwrite = true)
                dstDir.deleteRecursively()
            }
        }
        try {
            if (!srcDir.renameTo(dstDir)) {
                srcDir.copyRecursively(dstDir, overwrite = true)
            }
            backupDir.deleteRecursively()
        } catch (e: Exception) {
            if (backupDir.exists() && !dstDir.exists()) {
                backupDir.renameTo(dstDir)
            }
            throw e
        }
    }

    companion object {
        private fun isLuaPluginLine(trimmed: String): Boolean {
            return trimmed.startsWith("- lua_processor") ||
                trimmed.startsWith("- lua_segmentor") ||
                trimmed.startsWith("- lua_translator") ||
                trimmed.startsWith("- lua_filter")
        }

        const val MAX_ZIP_FILE_BYTES = 150L * 1024L * 1024L
        const val MAX_UNZIPPED_BYTES = 350L * 1024L * 1024L
        const val MAX_ZIP_ENTRIES = 6000
        val DESKTOP_FRONTEND_FILES = setOf(
            "default.yaml",
            "default.custom.yaml",
            "installation.yaml",
            "user.yaml",
            "squirrel.yaml",
            "squirrel.custom.yaml",
            "weasel.yaml",
            "weasel.custom.yaml"
        )

        fun isDesktopFrontendFile(fileName: String): Boolean {
            val lower = fileName.lowercase()
            return lower in DESKTOP_FRONTEND_FILES ||
                lower.startsWith("squirrel.") ||
                lower.startsWith("weasel.") ||
                lower.endsWith(".trime.yaml")
        }

        fun sha256Hex(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buf = ByteArray(16 * 1024)
                var n = fis.read(buf)
                while (n > 0) {
                    md.update(buf, 0, n)
                    n = fis.read(buf)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
