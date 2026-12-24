package com.typefree.ime.storage

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.webkit.MimeTypeMap
import com.typefree.core.ime.enhancer.ContextTriggerDictManager
import java.io.File
import java.io.FileNotFoundException
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Exposes TypeFree's plain-text lexicon workspace (`files/rime/shared`) to Android's system Files app
 * and third-party editors (such as MT Manager -> "添加本地存储" -> "TypeFree 词库", Markor, QuickEdit)
 * via Storage Access Framework (`DocumentsProvider`), while shielding compiled `.bin` / `build/` tables.
 *
 * When an external editor saves and closes a file descriptor, GBK/BOM encodings are normalized to UTF-8
 * and [externalWriteEpochMs] is updated so `TypeFreeInputMethodService.onStartInput` hot-reloads
 * modified rules and lexicons automatically without manual redeployment.
 */
class TypeFreeLexiconDocumentsProvider : DocumentsProvider() {

    private val handler = Handler(Looper.getMainLooper())

    private fun sharedRootDir(): File {
        val ctx = checkNotNull(context) { "DocumentsProvider context unavailable" }
        return File(ctx.filesDir, "rime/shared").apply { mkdirs() }
    }

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val ctx = checkNotNull(context)
        val rootDir = sharedRootDir()
        val appLabel = ctx.applicationInfo.loadLabel(ctx.packageManager)?.toString()?.trim()
            .takeUnless { it.isNullOrEmpty() } ?: "TypeFree"

        val result = MatrixCursor(projection ?: DEFAULT_ROOT_PROJECTION)
        result.newRow().apply {
            add(Root.COLUMN_ROOT_ID, ROOT_ID)
            add(Root.COLUMN_SUMMARY, "个人词库、双检规则与扩展码表（保存自动热生效）")
            add(
                Root.COLUMN_FLAGS,
                Root.FLAG_SUPPORTS_CREATE or
                    Root.FLAG_LOCAL_ONLY or
                    Root.FLAG_SUPPORTS_IS_CHILD
            )
            add(Root.COLUMN_TITLE, "$appLabel 词库")
            add(Root.COLUMN_DOCUMENT_ID, getDocIdForFile(rootDir))
            add(Root.COLUMN_MIME_TYPES, "*/*")
            add(Root.COLUMN_AVAILABLE_BYTES, rootDir.usableSpace)
            add(Root.COLUMN_ICON, ctx.applicationInfo.icon)
        }
        return result
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        includeFile(result, documentId = documentId, file = null)
        return result
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        val parent = getFileForDocId(parentDocumentId)
        val children = parent.listFiles().orEmpty()
            .filter { shouldExposeFile(it) }
            .sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
        for (child in children) {
            includeFile(result, documentId = null, file = child)
        }
        return result
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        return try {
            val parent = getFileForDocId(parentDocumentId).canonicalFile
            val child = getFileForDocId(documentId).canonicalFile
            val parentPrefix = if (parent.path.endsWith(File.separator)) parent.path else parent.path + File.separator
            child.path == parent.path || child.path.startsWith(parentPrefix)
        } catch (_: Exception) {
            false
        }
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?
    ): ParcelFileDescriptor {
        val file = getFileForDocId(documentId)
        val accessMode = ParcelFileDescriptor.parseMode(mode)
        val isWrite = mode.contains('w') || mode.contains('a')
        return if (isWrite) {
            ParcelFileDescriptor.open(file, accessMode, handler) {
                normalizePlainTextEncodingIfNeeded(file)
                markExternalWriteObserved()
            }
        } else {
            ParcelFileDescriptor.open(file, accessMode)
        }
    }

    override fun createDocument(
        parentDocumentId: String,
        mimeType: String,
        displayName: String
    ): String {
        val parent = getFileForDocId(parentDocumentId)
        if (!parent.isDirectory) {
            throw FileNotFoundException("父级路径不是目录：$parentDocumentId")
        }
        val cleanName = sanitizeDisplayName(displayName)
        var target = File(parent, cleanName)
        var suffix = 1
        while (target.exists()) {
            val dot = cleanName.lastIndexOf('.')
            val candidateName = if (dot > 0 && mimeType != Document.MIME_TYPE_DIR) {
                "${cleanName.substring(0, dot)} ($suffix)${cleanName.substring(dot)}"
            } else {
                "$cleanName ($suffix)"
            }
            target = File(parent, candidateName)
            suffix++
        }
        assertInsideRoot(target)
        val created = if (mimeType == Document.MIME_TYPE_DIR) {
            target.mkdirs()
        } else {
            target.createNewFile()
        }
        if (!created && !target.exists()) {
            throw FileNotFoundException("无法创建文件：${target.name}")
        }
        markExternalWriteObserved()
        return getDocIdForFile(target)
    }

    override fun deleteDocument(documentId: String) {
        val file = getFileForDocId(documentId)
        val root = sharedRootDir().canonicalFile
        if (file.canonicalFile == root) {
            throw SecurityException("不允许删除词库根目录")
        }
        val deleted = if (file.isDirectory) file.deleteRecursively() else file.delete()
        if (!deleted && file.exists()) {
            throw FileNotFoundException("删除失败：${file.name}")
        }
        markExternalWriteObserved()
    }

    override fun renameDocument(documentId: String, displayName: String): String {
        val source = getFileForDocId(documentId)
        val root = sharedRootDir().canonicalFile
        if (source.canonicalFile == root) {
            throw SecurityException("不允许重命名词库根目录")
        }
        val cleanName = sanitizeDisplayName(displayName)
        val dest = File(source.parentFile ?: root, cleanName)
        assertInsideRoot(dest)
        if (!source.renameTo(dest)) {
            throw FileNotFoundException("重命名失败：${source.name} -> $cleanName")
        }
        markExternalWriteObserved()
        return getDocIdForFile(dest)
    }

    private fun includeFile(result: MatrixCursor, documentId: String?, file: File?) {
        val resolvedId: String
        val resolvedFile: File
        if (documentId != null) {
            resolvedId = documentId
            resolvedFile = getFileForDocId(documentId)
        } else {
            resolvedFile = checkNotNull(file)
            resolvedId = getDocIdForFile(resolvedFile)
        }

        val root = sharedRootDir().canonicalFile
        val isRoot = resolvedFile.canonicalFile == root
        var flags = 0
        if (resolvedFile.isDirectory) {
            if (resolvedFile.canWrite()) {
                flags = flags or Document.FLAG_DIR_SUPPORTS_CREATE
                if (!isRoot) {
                    flags = flags or Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME
                }
            }
        } else if (resolvedFile.canWrite()) {
            flags = flags or Document.FLAG_SUPPORTS_WRITE or Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME
        }

        val displayName = if (isRoot) "TypeFree 词库" else resolvedFile.name
        val mimeType = getMimeType(resolvedFile)
        result.newRow().apply {
            add(Document.COLUMN_DOCUMENT_ID, resolvedId)
            add(Document.COLUMN_DISPLAY_NAME, displayName)
            add(Document.COLUMN_SIZE, if (resolvedFile.isFile) resolvedFile.length() else 0L)
            add(Document.COLUMN_MIME_TYPE, mimeType)
            add(Document.COLUMN_LAST_MODIFIED, resolvedFile.lastModified())
            add(Document.COLUMN_FLAGS, flags)
        }
    }

    private fun getDocIdForFile(file: File): String {
        val rootPath = sharedRootDir().canonicalPath
        val filePath = file.canonicalPath
        return when {
            filePath == rootPath -> DOC_ID_ROOT
            filePath.startsWith("$rootPath${File.separator}") -> {
                val rel = filePath.substring(rootPath.length + 1).replace(File.separatorChar, '/')
                "$DOC_ID_ROOT/$rel"
            }
            else -> throw SecurityException("越界路径访问已被拦截")
        }
    }

    private fun getFileForDocId(docId: String): File {
        val root = sharedRootDir().canonicalFile
        if (docId == DOC_ID_ROOT || docId == "$DOC_ID_ROOT/") {
            return root
        }
        if (!docId.startsWith("$DOC_ID_ROOT/")) {
            throw FileNotFoundException("未知文档标识：$docId")
        }
        val rel = docId.removePrefix("$DOC_ID_ROOT/").trim('/')
        if (rel.contains("..")) {
            throw SecurityException("非法相对路径：$docId")
        }
        val target = File(root, rel)
        assertInsideRoot(target)
        if (!target.exists()) {
            throw FileNotFoundException("文件不存在：$rel")
        }
        if (!shouldExposeFile(target) && target.canonicalFile != root) {
            throw FileNotFoundException("受保护的二进制编译缓存不可直接访问：$rel")
        }
        return target
    }

    private fun assertInsideRoot(target: File) {
        val rootPath = sharedRootDir().canonicalPath
        val canonical = target.canonicalPath
        if (canonical != rootPath && !canonical.startsWith("$rootPath${File.separator}")) {
            throw SecurityException("禁止访问词库沙盒以外的路径")
        }
    }

    private fun shouldExposeFile(file: File): Boolean {
        val name = file.name
        if (name.startsWith(".")) return false
        if (file.isDirectory) {
            val lower = name.lowercase(Locale.ROOT)
            if (lower == "build" || lower.endsWith(".userdb")) return false
            return true
        }
        val lower = name.lowercase(Locale.ROOT)
        if (lower.endsWith(".bin") ||
            lower.endsWith(".idx") ||
            lower.contains(".tmp.") ||
            lower.endsWith(".ldb") ||
            lower.endsWith(".log")
        ) {
            return false
        }
        return lower.endsWith(".txt") ||
            lower.endsWith(".tsv") ||
            lower.endsWith(".yaml") ||
            lower.endsWith(".yml") ||
            lower.endsWith(".json") ||
            lower.endsWith(".toml")
    }

    private fun getMimeType(file: File): String {
        if (file.isDirectory) return Document.MIME_TYPE_DIR
        val ext = file.extension.lowercase(Locale.ROOT)
        if (ext in setOf("txt", "tsv", "yaml", "yml", "toml")) {
            return "text/plain"
        }
        if (ext == "json") {
            return "application/json"
        }
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun sanitizeDisplayName(raw: String): String {
        val trimmed = raw.trim().replace('/', '_').replace('\\', '_')
        require(trimmed.isNotEmpty() && trimmed != "." && trimmed != ".." && !trimmed.contains("..")) {
            "无效的文件名"
        }
        return trimmed
    }

    private fun normalizePlainTextEncodingIfNeeded(file: File) {
        if (!file.isFile) return
        val ext = file.extension.lowercase(Locale.ROOT)
        if (ext !in setOf("txt", "tsv", "yaml", "yml")) return
        if (file.length() > 8L * 1024L * 1024L) return
        runCatching {
            val bytes = file.readBytes()
            val decoded = ContextTriggerDictManager.decodeTextAutoCharset(bytes)
                .removePrefix("\uFEFF")
                .replace("\r\n", "\n")
            val utf8 = decoded.toByteArray(StandardCharsets.UTF_8)
            if (!bytes.contentEquals(utf8)) {
                file.writeBytes(utf8)
            }
        }
    }

    companion object {
        private const val ROOT_ID = "typefree-lexicon"
        private const val DOC_ID_ROOT = "rime-shared"

        private val DEFAULT_ROOT_PROJECTION = arrayOf(
            Root.COLUMN_ROOT_ID,
            Root.COLUMN_MIME_TYPES,
            Root.COLUMN_FLAGS,
            Root.COLUMN_ICON,
            Root.COLUMN_TITLE,
            Root.COLUMN_SUMMARY,
            Root.COLUMN_DOCUMENT_ID,
            Root.COLUMN_AVAILABLE_BYTES
        )

        private val DEFAULT_DOCUMENT_PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS,
            Document.COLUMN_SIZE
        )

        private val lastExternalWriteMs = AtomicLong(0L)

        fun markExternalWriteObserved() {
            lastExternalWriteMs.set(System.currentTimeMillis())
        }

        fun lastExternalWriteTimestampMs(): Long = lastExternalWriteMs.get()
    }
}
