package com.typefree.ime.ime

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.typefree.ime.data.ClipboardEntry
import com.typefree.ime.ime.engine.RimeDataManager
import com.typefree.ime.ime.engine.RimeDeploymentState
import com.typefree.rime.RimeContextSnapshot
import com.typefree.rime.RimeSessionClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RimeGrammarTaskIdAndModelSchemaTest {

    @Test
    fun `grammar model install and remove emit gram-prefixed taskIds on Deploying and Error`() {
        val tempRoot = Files.createTempDirectory("rime_gram_task_id").toFile()
        try {
            val observedDuringDeploy = mutableListOf<RimeDeploymentState>()
            lateinit var dm: RimeDataManager
            val fakeBridge = CapturingRimeSession {
                observedDuringDeploy += dm.deploymentState.value
            }
            dm = RimeDataManager(
                sharedDir = File(tempRoot, "shared"),
                userDir = File(tempRoot, "user"),
                rimeBridge = fakeBridge
            )

            // Default deploy uses null taskId (owned by lexicon card)
            val initReady = dm.deployDefaultSync()
            assertTrue(initReady is RimeDeploymentState.Ready)
            val initDeploying = observedDuringDeploy.last() as RimeDeploymentState.Deploying
            assertNull(initDeploying.taskId)

            // Successful grammar install emits taskId = "gram:<cleanId>" both mid-stream and during enable/deploy
            val modelId = "zh-hans-t-essay-bgc-compact"
            val payload = (RimeDataManager.GRAM_FORMAT_PREFIX + "mock-octagram-payload").toByteArray(Charsets.UTF_8)
            var midStreamState: RimeDeploymentState? = null
            val observingStream = object : InputStream() {
                private val delegate = ByteArrayInputStream(payload)
                private var readCalls = 0
                override fun read(): Int = delegate.read()
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    val n = delegate.read(b, off, len)
                    if (readCalls == 1) {
                        // After first chunk was processed by installGrammarModelFromStreamSync
                        midStreamState = dm.deploymentState.value
                    }
                    readCalls++
                    return n
                }
            }
            observedDuringDeploy.clear()
            val afterInstall = dm.installGrammarModelFromStreamSync(
                modelId = "$modelId.gram",
                inputStream = observingStream,
                expectedBytes = payload.size.toLong(),
                label = "八股文轻量模型",
                requireGrammarHeader = true
            )
            assertTrue(afterInstall is RimeDeploymentState.Ready)
            assertEquals(modelId, (afterInstall as RimeDeploymentState.Ready).activeGrammarModelId)
            val streamDeploying = midStreamState as? RimeDeploymentState.Deploying
            assertEquals("gram:$modelId", streamDeploying?.taskId)
            val deployDuringInstall = observedDuringDeploy.last() as RimeDeploymentState.Deploying
            assertEquals("gram:$modelId", deployDuringInstall.taskId)

            // Removing grammar model emits taskId = "gram:remove"
            observedDuringDeploy.clear()
            val afterRemove = dm.removeGrammarModelSync()
            assertTrue(afterRemove is RimeDeploymentState.Ready)
            assertNull((afterRemove as RimeDeploymentState.Ready).activeGrammarModelId)
            val deployDuringRemove = observedDuringDeploy.last() as RimeDeploymentState.Deploying
            assertEquals("gram:remove", deployDuringRemove.taskId)

            // Failed grammar install emits Error with taskId = "gram:<cleanId>"
            var threw = false
            try {
                dm.installGrammarModelFromStreamSync(
                    modelId = "wanxiang-lts-zh-hans",
                    inputStream = ByteArrayInputStream("<html>not a gram file</html>".toByteArray()),
                    expectedBytes = -1L,
                    requireGrammarHeader = true
                )
            } catch (_: IllegalStateException) {
                threw = true
            }
            assertTrue(threw)
            val errState = dm.deploymentState.value as? RimeDeploymentState.Error
            assertEquals("gram:wanxiang-lts-zh-hans", errState?.taskId)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `lexicon packs and schema zip emit pack and schema prefixed taskIds`() {
        val tempRoot = Files.createTempDirectory("rime_pack_schema_task_id").toFile()
        try {
            val observedDuringDeploy = mutableListOf<RimeDeploymentState>()
            lateinit var dm: RimeDataManager
            val fakeBridge = CapturingRimeSession {
                observedDuringDeploy += dm.deploymentState.value
            }
            dm = RimeDataManager(
                sharedDir = File(tempRoot, "shared"),
                userDir = File(tempRoot, "user"),
                rimeBridge = fakeBridge
            )

            val dictContent = "---\nname: test\n...\n你好\tni hao\t100\n".toByteArray(Charsets.UTF_8)
            val dictSha = sha256Hex(dictContent)

            // Full rime_ice pack -> pack:rime_ice
            observedDuringDeploy.clear()
            val fullReady = dm.installFullRimeIceFromStreamSync(
                inputStream = ByteArrayInputStream(dictContent),
                expectedSha256 = dictSha
            )
            assertTrue(fullReady is RimeDeploymentState.Ready)
            assertEquals("pack:rime_ice", (observedDuringDeploy.last() as RimeDeploymentState.Deploying).taskId)

            // Full rime_ice SHA failure -> Error(taskId = "pack:rime_ice")
            runCatching {
                dm.installFullRimeIceFromStreamSync(
                    inputStream = ByteArrayInputStream(dictContent),
                    expectedSha256 = "0".repeat(64)
                )
            }
            assertEquals("pack:rime_ice", (dm.deploymentState.value as RimeDeploymentState.Error).taskId)

            // 41448 big charset -> pack:41448
            observedDuringDeploy.clear()
            val charsetReady = dm.installBigCharset41448FromStreamSync(
                inputStream = ByteArrayInputStream(dictContent),
                expectedSha256 = dictSha
            )
            assertTrue(charsetReady is RimeDeploymentState.Ready)
            assertEquals("pack:41448", (observedDuringDeploy.last() as RimeDeploymentState.Deploying).taskId)

            // Schema zip import -> schema:zip
            val zipBytes = ByteArrayOutputStream().apply {
                ZipOutputStream(this).use { zos ->
                    zos.putNextEntry(ZipEntry("demo.schema.yaml"))
                    zos.write("schema:\n  schema_id: demo\n  name: Demo\n".toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            }.toByteArray()
            observedDuringDeploy.clear()
            val zipReady = dm.importRimeSchemaZipSync(ByteArrayInputStream(zipBytes))
            assertTrue(zipReady is RimeDeploymentState.Ready)
            assertEquals("schema:zip", (observedDuringDeploy.last() as RimeDeploymentState.Deploying).taskId)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `ClipboardEntry symmetric fields preserve defaults and legacy Gson compatibility`() {
        val defaultClip = ClipboardEntry(text = "hello")
        assertEquals("TEXT", defaultClip.kind)
        assertNull(defaultClip.imagePath)
        assertNull(defaultClip.imageSha256)
        assertEquals(0, defaultClip.imageWidth)
        assertEquals(0, defaultClip.imageHeight)
        assertEquals(0L, defaultClip.imageByteSize)

        // Legacy JSON missing all new fields must deserialize and support .copy() cleanly under Gson
        val gson = Gson()
        val legacyClipJson = """[{"id":"c1","text":"legacy text","timestamp":123456,"isPinned":true,"pinOrder":2}]"""
        val clipType = object : TypeToken<List<ClipboardEntry>>() {}.type
        val parsedClips = gson.fromJson<List<ClipboardEntry>>(legacyClipJson, clipType)
        assertEquals(1, parsedClips.size)
        val copied = parsedClips.first().copy(text = "legacy text")
        assertEquals("TEXT", copied.kind)
        assertNull(copied.imagePath)
        assertNull(copied.imageSha256)
        assertEquals(0, copied.imageWidth)
        assertEquals(0, copied.imageHeight)
        assertEquals(0L, copied.imageByteSize)
    }

    private fun sha256Hex(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
    }

    private class CapturingRimeSession(
        private val onDeploy: () -> Unit
    ) : RimeSessionClient {
        override var activeSchemaId: String = "rime_ice"
            private set
        override var pageSize: Int = 24
        override val isNativeLoaded: Boolean = true
        override var isDeployed: Boolean = false
            private set
        override val wordCount: Int = 8105

        override fun initialize(sharedDir: String, userDir: String): Boolean = true
        override fun deploy(schemaId: String): Boolean {
            onDeploy()
            if (schemaId.isNotBlank()) activeSchemaId = schemaId
            isDeployed = true
            return true
        }
        override fun selectSchema(schemaId: String): Boolean {
            activeSchemaId = schemaId
            return true
        }
        override fun processKey(keyCode: Int, mask: Int): Boolean = true
        override fun processKeyText(keys: String): RimeContextSnapshot = RimeContextSnapshot()
        override fun getContext(maxCandidates: Int): RimeContextSnapshot = RimeContextSnapshot()
        override fun selectCandidate(index: Int): String? = null
        override fun commitComposition(): String? = null
        override fun getCommit(): String? = null
        override fun clearComposition() {}
        override fun setOption(option: String, value: Boolean) {}
        override fun getOption(option: String): Boolean = false
        override fun syncUserData(): Boolean = true
        override fun getVersion(): String = "1.17.0-test"
    }
}
