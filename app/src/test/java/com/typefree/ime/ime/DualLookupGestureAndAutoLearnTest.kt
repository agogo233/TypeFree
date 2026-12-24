package com.typefree.ime.ime

import com.typefree.core.ime.enhancer.UserEnglishLexiconStore
import com.typefree.core.ime.profile.SchemaArchetype
import com.typefree.core.ime.profile.SchemaProfile
import com.typefree.ime.ime.engine.CodetableEnhancedInputEngine
import com.typefree.ime.ime.engine.EngineResult
import com.typefree.ime.ime.engine.KeyInput
import com.typefree.rime.RimeBridge
import com.typefree.rime.RimeCandidate
import com.typefree.rime.RimeContextSnapshot
import com.typefree.rime.RimeSessionClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DualLookupGestureAndAutoLearnTest {

    private class FakeAndroidRimeClient(
        private val dict: Map<String, List<String>>
    ) : RimeSessionClient {
        override val isNativeLoaded: Boolean = false
        override var isDeployed: Boolean = true
        override var activeSchemaId: String = "tigress"
        override var pageSize: Int = 24
        override var wordCount: Int = dict.size
        private var raw = ""
        private val options = HashMap<String, Boolean>()

        override fun initialize(sharedDir: String, userDir: String): Boolean = true
        override fun deploy(schemaId: String): Boolean {
            activeSchemaId = schemaId
            return true
        }

        override fun selectSchema(schemaId: String): Boolean {
            activeSchemaId = schemaId
            raw = ""
            return true
        }

        override fun setOption(option: String, value: Boolean) {
            options[option] = value
        }

        override fun getOption(option: String): Boolean = options[option] ?: false
        override fun processKey(keyCode: Int, mask: Int): Boolean {
            if (keyCode == RimeBridge.XK_BackSpace) {
                if (raw.isNotEmpty()) raw = raw.dropLast(1)
                return true
            }
            if (keyCode in 0x20..0x7e) {
                raw += keyCode.toChar()
                return true
            }
            return false
        }

        override fun processKeyText(keys: String): RimeContextSnapshot {
            raw = keys
            return getContext(pageSize)
        }

        override fun getContext(maxCandidates: Int): RimeContextSnapshot {
            val cands = dict[raw].orEmpty().take(maxCandidates).map { RimeCandidate(it, "") }
            return RimeContextSnapshot(
                preedit = raw,
                rawInput = raw,
                candidates = cands,
                hasMore = false
            )
        }

        override fun getCommit(): String? = null
        override fun selectCandidate(index: Int): String? {
            val picked = dict[raw].orEmpty().getOrNull(index)
            raw = ""
            return picked
        }

        override fun commitComposition(): String? {
            val out = raw.ifEmpty { null }
            raw = ""
            return out
        }

        override fun clearComposition() {
            raw = ""
        }

        override fun syncUserData(): Boolean = true
        override fun getVersion(): String = "stub"
        override fun probeBatchCandidatesForCodes(codes: List<String>, maxCount: Int): List<List<String>> {
            return codes.map { dict[it].orEmpty().take(maxCount) }
        }
    }

    @Test
    fun dualLookupOculGestureSerializesRoundTripAndPreservesFallbackBadge() {
        val base = KeyGestureConfig.defaultProfile(isChinese = true)
        val updatedSwipe = LinkedHashMap(base.swipeUpMap)
        updatedSwipe['m'] = KeyGestureBinding(
            type = KeyGestureActionType.DUAL_LOOKUP_OCUL,
            text = "@",
            label = "@"
        )
        val custom = base.copy(swipeUpMap = updatedSwipe)
        assertEquals("@", custom.resolveSwipeUp('m')?.compactKeycapBadge())

        val deltaJson = KeyGestureConfig.toDeltaJson(custom, baseline = base)
        assertTrue(deltaJson.contains("DUAL_LOOKUP_OCUL"))
        val parsed = KeyGestureConfig.fromJson(deltaJson, fallback = base)
        val mBinding = parsed.resolveSwipeUp('m')!!
        assertEquals(KeyGestureActionType.DUAL_LOOKUP_OCUL, mBinding.type)
        assertEquals("@", mBinding.text)
        assertEquals("@", mBinding.compactKeycapBadge())
    }

    @Test
    fun androidCodetableEngineSilentlyPromotesPhrasesWithoutPopupAndLearnsShiftEnglish() {
        val tempDir = Files.createTempDirectory("tf_android_autolearn").toFile()
        try {
            File(tempDir, "tigress.dict.yaml").writeText(
                """
                ---
                name: tigress
                version: "1.0"
                columns:
                  - text
                  - weight
                  - code
                  - stem
                encoder:
                  rules:
                    - length_equal: 2
                      formula: "AaAbBaBb"
                ...
                张	100	xtgh	xt
                景	100	jyiu	jy
                """.trimIndent()
            )
            var popupFired: Any? = null
            val enStore = UserEnglishLexiconStore(sharedDir = tempDir)
            val profile = SchemaProfile(
                schemaId = "tigress",
                displayName = "虎码",
                archetype = SchemaArchetype.FIXED_SHAPECODE,
                maxCodeLength = 4,
                autoCommitUniqueFull = true,
                fifthKeyTopCommit = true,
                lockNaturalOrder = true
            )
            val engine = CodetableEnhancedInputEngine(
                rimeClient = FakeAndroidRimeClient(
                    mapOf(
                        "xtgh" to listOf("张"),
                        "jyiu" to listOf("景")
                    )
                ),
                initialProfile = profile,
                reverseLookupMap = mapOf("张" to listOf("xtgh"), "景" to listOf("jyiu")),
                schemaDir = tempDir,
                onPhraseSuggestion = { s -> if (s != null) popupFired = s },
                silentAutoPromotePhrases = true,
                userEnglishLexiconStore = enStore
            ).apply {
                setPhraseSuggestionL2Enabled(true)
                personalEnglishAutoLearnEnabled = true
            }

            // Repeat typing `张` (`xtgh`) + `景` (`jyiu`) 3 times across separate phrases -> silent promotion, 0 popup
            repeat(3) {
                for (c in "xtgh") engine.onKey(KeyInput.CharKey(c))
                for (c in "jyiu") engine.onKey(KeyInput.CharKey(c))
                engine.resetPhraseSuggestionWindow()
            }
            assertNull("Silent 2-tier auto-phrase promotion must not fire popup chip", popupFired)
            assertTrue(File(tempDir, "tigress_user.txt").readText().contains("张景\txtjy"))

            // Leading uppercase `W-o-r-k-B-u-d-d-y` + Space x2 learns `WorkBuddy`, then `W-o-r` recalls it at #2!
            repeat(2) {
                for (c in "WorkBuddy") engine.onKey(KeyInput.CharKey(c))
                val res = engine.onKey(KeyInput.Space)
                assertTrue(res is EngineResult.Commit)
                assertEquals("WorkBuddy", (res as EngineResult.Commit).text)
            }
            assertFalse(engine.state.value.isComposing)
            for (c in "Wor") engine.onKey(KeyInput.CharKey(c))
            assertEquals("WorkBuddy", engine.state.value.candidates[1].text)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
