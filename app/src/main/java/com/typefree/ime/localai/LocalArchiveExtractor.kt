package com.typefree.ime.localai

import kotlinx.coroutines.CancellationException
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * 当本地导入的模型/归档未通过 SHA-256 完整性校验或归档安全校验时抛出。
 */
class ModelIntegrityException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * 本地离线资源归档解压工具，供模型下载与本地文件导入共用。
 *
 * 安全保障：
 * - 通过 canonical path 约束防止 Zip-Slip（含 Windows 风格 `..\`）。
 * - 拒绝符号链接 / 硬链接归档条目。
 * - 展平唯一的顶层包装目录，使 `.onnx` / `tokens.txt` 直接位于目标目录下。
 */
object LocalArchiveExtractor {

    private const val IO_BUFFER_SIZE = 32 * 1024

    /**
     * 解压总量上限（8GB），用于防护解压炸弹（压缩比异常高的归档把磁盘撑满）。
     */
    private const val MAX_TOTAL_UNCOMPRESSED_BYTES: Long = 8L * 1024L * 1024L * 1024L

    /**
     * 将 `.tar.bz2` 归档安全解压到 [targetDir]。
     */
    fun extractTarBz2Safely(
        archiveFile: File,
        targetDir: File,
        isCancelled: () -> Boolean = { false }
    ) {
        if (!archiveFile.isFile) {
            throw IOException("待解压的压缩包不存在: ${archiveFile.absolutePath}")
        }
        // 校验 bzip2 魔数（"BZh" + 级别号），尽早拒绝非 tar.bz2 文件
        FileInputStream(archiveFile).use { head ->
            val magic = ByteArray(3)
            val read = head.read(magic)
            if (read < 3 ||
                magic[0] != 'B'.code.toByte() ||
                magic[1] != 'Z'.code.toByte() ||
                magic[2] != 'h'.code.toByte()
            ) {
                throw ModelIntegrityException("不是有效的 .tar.bz2 压缩包（缺少 BZh 魔数）")
            }
        }
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            throw IOException("无法创建解压目标目录: ${targetDir.absolutePath}")
        }
        val canonicalTargetDir = targetDir.canonicalFile
        val targetPrefix = canonicalTargetDir.path + File.separator
        val buffer = ByteArray(IO_BUFFER_SIZE)
        var totalUncompressedBytes = 0L

        FileInputStream(archiveFile).use { fis ->
            BufferedInputStream(fis, IO_BUFFER_SIZE).use { bis ->
                BZip2CompressorInputStream(bis, true).use { bz2 ->
                    TarArchiveInputStream(bz2).use { tar ->
                        while (true) {
                            if (isCancelled()) {
                                throw CancellationException("解压已取消")
                            }
                            val entry = tar.nextEntry ?: break
                            val rawName = entry.name.orEmpty()
                            if (rawName.isBlank()) continue

                            if (entry.isSymbolicLink || entry.isLink) {
                                throw SecurityException("拒绝解压含符号链接/硬链接的归档条目: $rawName")
                            }

                            val normalizedName = rawName.replace('\\', '/')
                            if (normalizedName.startsWith("/")) {
                                throw SecurityException("检测到绝对路径归档条目（Zip-Slip）: $rawName")
                            }

                            val destFile = File(canonicalTargetDir, normalizedName)
                            val canonicalDest = destFile.canonicalFile
                            val destPath = canonicalDest.path
                            if (destPath != canonicalTargetDir.path && !destPath.startsWith(targetPrefix)) {
                                throw SecurityException("检测到路径穿越（Zip-Slip）条目: $rawName")
                            }

                            if (entry.isDirectory) {
                                if (!canonicalDest.exists() && !canonicalDest.mkdirs()) {
                                    throw IOException("无法创建解压子目录: ${canonicalDest.absolutePath}")
                                }
                            } else if (entry.isFile) {
                                if (totalUncompressedBytes + entry.size.coerceAtLeast(0L) > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                                    throw ModelIntegrityException("压缩包解压总量超出安全上限，已中止: $rawName")
                                }
                                val parent = canonicalDest.parentFile
                                if (parent != null && !parent.exists() && !parent.mkdirs()) {
                                    throw IOException("无法创建父目录: ${parent.absolutePath}")
                                }
                                FileOutputStream(canonicalDest).use { fos ->
                                    while (true) {
                                        if (isCancelled()) {
                                            throw CancellationException("解压已取消")
                                        }
                                        val read = tar.read(buffer)
                                        if (read <= 0) break
                                        fos.write(buffer, 0, read)
                                        totalUncompressedBytes += read
                                        if (totalUncompressedBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                                            throw ModelIntegrityException("压缩包解压总量超出安全上限，已中止")
                                        }
                                    }
                                    fos.flush()
                                }
                            }
                        }
                    }
                }
            }
        }

        flattenSingleTopLevelDirectory(canonicalTargetDir)
    }

    private fun flattenSingleTopLevelDirectory(targetDir: File) {
        val entries = targetDir.listFiles().orEmpty()
            .filter { it.name != ".DS_Store" && !it.name.startsWith("._") }
        if (entries.size != 1 || !entries[0].isDirectory) {
            return
        }
        val singleDir = entries[0]
        val wrapperTmp = File(targetDir, ".__flatten_wrapper_${System.nanoTime()}")
        if (!singleDir.renameTo(wrapperTmp)) {
            throw IOException("无法重命名顶层目录以展平归档: ${singleDir.name}")
        }
        try {
            wrapperTmp.listFiles().orEmpty().forEach { child ->
                val destination = File(targetDir, child.name)
                if (destination.exists()) {
                    destination.deleteRecursively()
                }
                if (!child.renameTo(destination)) {
                    child.copyRecursively(destination, overwrite = true)
                    child.deleteRecursively()
                }
            }
        } finally {
            wrapperTmp.deleteRecursively()
        }
    }
}
