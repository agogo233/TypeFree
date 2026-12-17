package com.typefree.core.ime

import com.typefree.core.ime.coordinator.CoordinatorKeyOutcome
import com.typefree.core.ime.coordinator.RimeCoreSessionPort
import com.typefree.core.ime.coordinator.RimeDecodeFrame
import com.typefree.core.ime.coordinator.SlashSnippetEntry
import com.typefree.core.ime.coordinator.TypeFreeKeyCoordinator
import com.typefree.core.ime.enhancer.CodetableAutoEncoder
import com.typefree.core.ime.enhancer.ShadowDictManager
import com.typefree.core.ime.enhancer.ShadowRuleMutationEvent
import com.typefree.core.ime.enhancer.ShadowRuleMutationKind
import com.typefree.core.ime.enhancer.UserDbPruneScanner
import com.typefree.core.ime.importer.CustomUserPhraseFileEditor
import com.typefree.core.ime.policy.DesktopAppCompatPolicy
import com.typefree.core.ime.policy.DesktopHostCategory
import com.typefree.core.ime.profile.SchemaProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.StandardCharsets

class UserDbPruneAndListenersTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class NoOpRimePort : RimeCoreSessionPort {
        override fun sendChar(ch: Char): RimeDecodeFrame = RimeDecodeFrame()
        override fun sendBackspace(): RimeDecodeFrame = RimeDecodeFrame()
        override fun selectCandidate(index: Int): Pair<String?, RimeDecodeFrame> = null to RimeDecodeFrame()
        override fun commitCurrentComposition(): String? = null
        override fun clearComposition() {}
        override fun currentFrame(maxCandidates: Int): RimeDecodeFrame = RimeDecodeFrame()
        override fun setOption(option: String, value: Boolean) {}
        override fun getOption(option: String): Boolean = false
    }

    @Test
    fun `UserDbPruneScanner preserves rare user words high-freq entries and negative tombstones while pruning stale built-in c=1 entries`() {
        val dictFile = File(tempFolder.root, "base.dict.yaml")
        dictFile.writeText(
            """
            # Rime dictionary
            ---
            name: base
            version: "2026-06-30"
            sort: by_weight
            ...
            苹果	ping guo	1143881
            公司	gong si	1321922
            经济	jing ji	1396619
            """.trimIndent() + "\n",
            StandardCharsets.UTF_8
        )

        val userDbRaw = """
            # Rime user dictionary
            #@/db_name	rime_ice
            #@/db_type	userdb
            #@/tick	5000
            ping guo 	苹果	c=1 d=0.0001 t=10
            gong si 	公司	c=2 d=0.0001 t=12
            jing ji 	经济	c=1 d=0.025 t=4800
            deng xue zhao 	邓学钊	c=1 d=0.0001 t=15
            cuo ci 	错词	c=-1 d=0 t=3000
            ni 	你	c=0 d=0 t=100
        """.trimIndent() + "\n"

        val userDbFile = File(tempFolder.root, "rime_ice.userdb.txt")
        userDbFile.writeText(userDbRaw, StandardCharsets.UTF_8)

        val preview = UserDbPruneScanner.scanFiles(
            userDbFiles = listOf(userDbFile),
            builtInDictFiles = listOf(dictFile)
        )

        assertEquals(1, preview.totalFiles)
        assertEquals(4, preview.totalActiveEntries)
        assertEquals(1, preview.removableCount)
        assertEquals(1, preview.preservedUniqueWordsCount)
        assertEquals(1, preview.negativeTombstoneCount)
        assertEquals(1, preview.zeroCommitPrefixCount)
        assertEquals(listOf("苹果"), preview.sampleRemovableWords)
        assertEquals(mapOf("rime_ice.userdb.txt" to 1), preview.perFileCounts)
        assertTrue(preview.estimatedSavedBytes > 0L)
        assertEquals(setOf("苹果"), preview.matchedBuiltInWords)

        val pruned = UserDbPruneScanner.pruneUserDbText(userDbRaw, preview.matchedBuiltInWords)
        assertEquals(1, pruned.removedCount)
        assertEquals(3, pruned.keptActiveCount)
        assertTrue(pruned.savedBytes > 0L)
        assertFalse("Stale built-in c=1 d<1e-3 row must be pruned", pruned.prunedText.contains("苹果"))
        assertTrue("Rare user-unique word with c=1 d<1e-3 MUST be preserved", pruned.prunedText.contains("邓学钊"))
        assertTrue("Built-in word with c>=2 MUST be preserved", pruned.prunedText.contains("公司"))
        assertTrue("Built-in word with d>=1e-3 MUST be preserved", pruned.prunedText.contains("经济"))
        assertTrue("Negative tombstone c=-1 MUST be preserved", pruned.prunedText.contains("错词\tc=-1"))
        assertTrue("Header lines MUST be preserved", pruned.prunedText.contains("#@/db_name\trime_ice"))
    }

    @Test
    fun `CustomUserPhraseFileEditor and CodetableAutoEncoder emit local phrase mutation callbacks`() {
        val dir = tempFolder.newFolder("schema")
        val events = ArrayList<String>()
        val editor = CustomUserPhraseFileEditor(
            schemaDir = dir,
            schemaId = "flypy",
            onPhraseMutated = { fileName, code, word, added ->
                events.add("$fileName|$code|$word|$added")
            }
        )

        editor.addPhrase("天下", "tmxx", isTopPinned = false)
        // Duplicate add must not re-fire listener
        editor.addPhrase("天下", "tmxx", isTopPinned = false)
        val batchAdded = editor.addPhrasesBatch(
            listOf("天下" to "tmxx", "神州" to "ufvz", "九州" to "jqvz", "神州" to "ufvz"),
            isTopPinned = false
        )
        assertEquals(2, batchAdded)
        editor.addPhrase("置顶词", "vdci", isTopPinned = true)
        assertTrue(editor.removePhrase("天下", "tmxx", isTopPinned = false))
        assertFalse(editor.removePhrase("不存在", "bcz", isTopPinned = false))

        assertEquals(
            listOf(
                "flypy_user.txt|tmxx|天下|true",
                "flypy_user.txt|ufvz|神州|true",
                "flypy_user.txt|jqvz|九州|true",
                "flypy_top.txt|vdci|置顶词|true",
                "flypy_user.txt|tmxx|天下|false"
            ),
            events
        )

        val autoEvents = ArrayList<String>()
        val autoFile = File(dir, "flypy_auto_user.txt")
        val encoder = CodetableAutoEncoder(
            userDictFile = autoFile,
            schemaId = "flypy",
            onPhraseMutated = { fileName, code, word, added ->
                autoEvents.add("$fileName|$code|$word|$added")
            }
        )
        encoder.recordCommittedUnit("天", "tm")
        val encoded = encoder.recordCommittedUnit("下", "xx")
        assertEquals("天下", encoded?.word)
        assertEquals("tmxx", encoded?.code)
        assertTrue(encoder.removePhrase("天下", "tmxx"))
        assertEquals(
            listOf(
                "flypy_auto_user.txt|tmxx|天下|true",
                "flypy_auto_user.txt|tmxx|天下|false"
            ),
            autoEvents
        )
    }

    @Test
    fun `ShadowDictManager exposes companion YAML codec and fires local mutation callbacks on all mutations`() {
        val dir = tempFolder.newFolder("shadow")
        val events = ArrayList<ShadowRuleMutationEvent>()
        val mgr = ShadowDictManager(dir, "flypy") { events.add(it) }

        mgr.pinWord("aq", "安全")
        mgr.blockWord("安全") // blocking a pinned word also unpins it
        mgr.unblockWord("安全")
        mgr.applyBatchMutations(
            pinsWordToCode = listOf("天下" to "tmxx"),
            blocks = listOf("错词")
        )
        mgr.clearAll()

        assertTrue(events.any { it.kind == ShadowRuleMutationKind.PIN && it.code == "aq" && it.word == "安全" && it.added })
        assertTrue(events.any { it.kind == ShadowRuleMutationKind.BLOCK && it.word == "安全" && it.added })
        assertTrue(events.any { it.kind == ShadowRuleMutationKind.PIN && it.code == "aq" && it.word == "安全" && !it.added })
        assertTrue(events.any { it.kind == ShadowRuleMutationKind.BLOCK && it.word == "安全" && !it.added })
        assertTrue(events.any { it.kind == ShadowRuleMutationKind.PIN && it.code == "tmxx" && it.word == "天下" && it.added })
        assertTrue(events.any { it.kind == ShadowRuleMutationKind.BLOCK && it.word == "错词" && it.added })
        assertTrue(events.any { it.kind == ShadowRuleMutationKind.PIN && it.code == "tmxx" && it.word == "天下" && !it.added })
        assertTrue(events.any { it.kind == ShadowRuleMutationKind.BLOCK && it.word == "错词" && !it.added })

        val sampleState = ShadowDictManager.ShadowRuleState(
            pinnedByCode = mapOf("aq" to listOf("安全", "按期")),
            blockedWords = setOf("错词")
        )
        val yaml = ShadowDictManager.serializeYaml(sampleState)
        val reparsed = ShadowDictManager.parseYaml(yaml.lines())
        assertEquals(sampleState, reparsed)
    }

    @Test
    fun `TypeFreeKeyCoordinator Delete key deletes trailing slash char and exits slash mode cleanly`() {
        val coord = TypeFreeKeyCoordinator(
            profile = SchemaProfile.defaultSentencePinyin("rime_ice", "雾凇全拼"),
            rimePort = NoOpRimePort()
        )
        coord.updateSlashSnippets(listOf(SlashSnippetEntry("/yx", "邮箱", "a@b.com")))

        val entered = coord.onCharKey('/', 1000L) as CoordinatorKeyOutcome.Consumed
        assertTrue(coord.isComposing)
        assertEquals("/", entered.ui.preedit)

        val typedY = coord.onCharKey('y', 1010L) as CoordinatorKeyOutcome.Consumed
        assertEquals("/y", typedY.ui.preedit)

        // Forward Delete (0xFFFF) removes 'y' instead of being silently swallowed
        val afterDel1 = coord.onEditNavigationKey(0xFFFF, 0, 1020L) as CoordinatorKeyOutcome.Consumed
        assertTrue(coord.isComposing)
        assertEquals("/", afterDel1.ui.preedit)

        // Forward Delete on bare '/' exits slash mode cleanly
        val afterDel2 = coord.onEditNavigationKey(0xFFFF, 0, 1030L) as CoordinatorKeyOutcome.Consumed
        assertFalse(coord.isComposing)
        assertEquals("", afterDel2.ui.preedit)
    }

    @Test
    fun `DesktopAppCompatPolicy classifies codex desktop hosts as CHROMIUM_WEBVIEW without forcing English mode`() {
        val policy = DesktopAppCompatPolicy.default()
        for (host in listOf("codex.exe", "Codex.EXE", "com.openai.codex", "com.openai.Codex")) {
            val rule = policy.resolve(host)
            assertEquals("Expected CHROMIUM_WEBVIEW for $host", DesktopHostCategory.CHROMIUM_WEBVIEW, rule.category)
            assertFalse("defaultEnglishMode must remain false for $host", rule.defaultEnglishMode)
        }
    }
}
