package com.typefree.core.ime

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.CoordinatorKeyOutcome
import com.typefree.core.ime.coordinator.RimeCoreSessionPort
import com.typefree.core.ime.coordinator.RimeDecodeFrame
import com.typefree.core.ime.coordinator.SlashSnippetEntry
import com.typefree.core.ime.coordinator.TypeFreeKeyCoordinator
import com.typefree.core.ime.enhancer.BriefPrefixIndex
import com.typefree.core.ime.enhancer.CodetableAutoPhraseCollisionPolicy
import com.typefree.core.ime.enhancer.CodetableCodeDeriver
import com.typefree.core.ime.enhancer.ContextTriggerDictManager
import com.typefree.core.ime.enhancer.DirectCommandEngine
import com.typefree.core.ime.enhancer.PersistentCodetablePhraseLearner
import com.typefree.core.ime.enhancer.ReverseSplitEngine
import com.typefree.core.ime.enhancer.RimeDictTableParser
import com.typefree.core.ime.enhancer.RimeEncoderRule
import com.typefree.core.ime.enhancer.UserEnglishLexiconStore
import com.typefree.core.ime.overlay.OverlaySymbolController
import com.typefree.core.ime.overlay.SymbolTrie
import com.typefree.core.ime.profile.SchemaArchetype
import com.typefree.core.ime.profile.SchemaProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AutoLearnEnglishAndTempPhraseTest {

    private class FakeTableRimePort(
        private val dict: Map<String, List<String>>
    ) : RimeCoreSessionPort {
        private var buf = ""
        private val options = HashMap<String, Boolean>()

        override fun sendChar(ch: Char): RimeDecodeFrame {
            buf += ch
            return currentFrame(24)
        }

        override fun sendBackspace(): RimeDecodeFrame {
            if (buf.isNotEmpty()) buf = buf.dropLast(1)
            return currentFrame(24)
        }

        override fun selectCandidate(index: Int): Pair<String?, RimeDecodeFrame> {
            val cands = dict[buf].orEmpty()
            val picked = cands.getOrNull(index)
            buf = ""
            return picked to currentFrame(24)
        }

        override fun commitCurrentComposition(): String? {
            val raw = buf
            buf = ""
            return raw.ifEmpty { null }
        }

        override fun clearComposition() {
            buf = ""
        }

        override fun currentFrame(maxCandidates: Int): RimeDecodeFrame {
            val cands = dict[buf].orEmpty().take(maxCandidates).map { it to "" }
            return RimeDecodeFrame(
                rawInput = buf,
                preedit = buf,
                candidates = cands,
                hasMore = false
            )
        }

        override fun setOption(option: String, value: Boolean) {
            options[option] = value
        }

        override fun getOption(option: String): Boolean = options[option] ?: false
    }

    @Test
    fun rimeDictTableParserParsesDynamicColumnsStemAndEncoderRules() {
        val tempDir = Files.createTempDirectory("tf_dict_parser").toFile()
        try {
            File(tempDir, "tigress_chars.dict.yaml").writeText(
                """
                ---
                name: tigress_chars
                version: "1.0"
                columns:
                  - text
                  - weight
                  - code
                  - stem
                ...
                的	865120829	u	un
                是	750000000	k	kv
                张	120000	xt	xt
                景	90000	jy	jy
                川	80000	nd	nd
                """.trimIndent()
            )
            File(tempDir, "tigress.dict.yaml").writeText(
                """
                ---
                name: tigress
                version: "1.0"
                columns:
                  - text
                  - weight
                  - code
                encoder:
                  rules:
                    - length_equal: 2
                      formula: "AaAbBaBb"
                    - length_equal: 3
                      formula: "AaBaCaCb"
                    - length_in_range: [4, 10]
                      formula: "AaBaCaZa"
                import_tables:
                  - tigress_chars
                ...
                需要	50000	tlvb
                得对	30000	work
                """.trimIndent()
            )

            val parsed = RimeDictTableParser.loadSchemaDictMetadataFromDir(tempDir, "tigress")
            assertNotNull(parsed)
            parsed!!
            assertEquals(listOf("u"), parsed.reverseLookupMap["的"])
            assertEquals("un", parsed.stemByChar["的"])
            assertEquals("kv", parsed.stemByChar["是"])
            assertEquals(1, parsed.existingCodeCounts["tlvb"])
            assertEquals(1, parsed.existingCodeCounts["work"])

            // `是的` uses stem `kv` + `un` -> `kvun` instead of 1-char brief `k` + `u` failing!
            val derivedShiDe = CodetableCodeDeriver.derivePhraseCode(
                phrase = "是的",
                reverseLookupMap = parsed.reverseLookupMap,
                stemByChar = parsed.stemByChar,
                encoderRules = parsed.encoderRules
            )
            assertEquals("kvun", derivedShiDe)

            // Wubi86 `以` brief `c` vs construction stem `ny` -> `所以` (`rn` + `ny` = `rnny`)
            val wubiReverse = mapOf("所" to listOf("rn"), "以" to listOf("c"))
            val wubiStems = mapOf("以" to "ny")
            assertEquals(
                "rnny",
                CodetableCodeDeriver.derivePhraseCode(
                    phrase = "所以",
                    reverseLookupMap = wubiReverse,
                    stemByChar = wubiStems,
                    encoderRules = parsed.encoderRules
                )
            )

            // Tiger 2-letter full-code non-stem char (`入 -> ju`) filtered out of `*_reverse_auto`
            // must be seamlessly resolved via `fallbackReverseLookupMap` (`tigress.dict.yaml`) -> `输入法 -> yjkg`
            val reverseAutoOnly3To4 = mapOf("输" to listOf("yjv", "yjvp"), "法" to listOf("kgk", "kgks"))
            val fullDictReverse = mapOf("输" to listOf("yjv", "yjvp"), "入" to listOf("ju"), "法" to listOf("kg", "kgk", "kgks"))
            assertEquals(
                "yjkg",
                CodetableCodeDeriver.derivePhraseCode(
                    phrase = "输入法",
                    reverseLookupMap = reverseAutoOnly3To4,
                    encoderRules = parsed.encoderRules,
                    fallbackReverseLookupMap = fullDictReverse
                )
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun persistentPhraseLearnerCutsParticlesProtectsUniqueFullAndPromotesSilentlyOn3rdHit() {
        val tempDir = Files.createTempDirectory("tf_temp_phrases").toFile()
        try {
            val mutations = ArrayList<String>()
            val reverseMap = mapOf(
                "了" to listOf("le"),
                "张" to listOf("xtgh"),
                "景" to listOf("jyiu"),
                "川" to listOf("ndii"),
                "需" to listOf("tlfd"),
                "要" to listOf("vbff")
            )
            val rules = listOf(
                RimeEncoderRule(exactLength = 2, formula = "AaAbBaBb"),
                RimeEncoderRule(exactLength = 3, formula = "AaBaCaCb")
            )
            val learner = PersistentCodetablePhraseLearner(
                schemaDir = tempDir,
                schemaId = "tigress",
                promoteCount = 3,
                onPhraseMutated = { fileName, code, word, added ->
                    mutations.add("$fileName|$code|$word|$added")
                }
            )

            // 1. Particle `了` acts as a hard boundary: `了` + `张` + `景` + `川` must NEVER coin `了张...`
            val stepParticle = learner.recordCommittedUnit(
                text = "了",
                code = "le",
                nowMs = 1_000L,
                reverseLookupMap = reverseMap,
                encoderRules = rules
            )
            assertTrue(stepParticle.newlyStaged.isEmpty())

            learner.recordCommittedUnit(
                text = "张",
                code = "xtgh",
                nowMs = 1_200L,
                reverseLookupMap = reverseMap,
                encoderRules = rules
            )
            val step2 = learner.recordCommittedUnit(
                text = "景",
                code = "jyiu",
                nowMs = 1_400L,
                reverseLookupMap = reverseMap,
                encoderRules = rules
            )
            assertTrue(step2.newlyStaged.any { it.word == "张景" && it.code == "xtjy" })
            assertTrue(step2.promoted.isEmpty())

            val step3 = learner.recordCommittedUnit(
                text = "川",
                code = "ndii",
                nowMs = 1_600L,
                reverseLookupMap = reverseMap,
                encoderRules = rules
            )
            assertTrue(step3.newlyStaged.any { it.word == "张景川" && it.code == "xjnd" })
            assertTrue(step3.promoted.isEmpty())
            assertFalse(
                "Temp phrases must not contain particle prefix 了",
                learner.snapshotTempWordsByCode().values.flatten().any { it.startsWith("了") }
            )

            // 2. PROTECT_UNIQUE_FULL: existing unique 4-code word (`tlvb -> 需要`, existingCount == 1) is protected!
            learner.resetWindow()
            learner.recordCommittedUnit("需", "tlfd", nowMs = 2_000L, reverseLookupMap = reverseMap, encoderRules = rules)
            val blockedCollision = learner.recordCommittedUnit(
                text = "要",
                code = "vbff",
                nowMs = 2_200L,
                autoCommitUniqueFull = true,
                collisionPolicy = CodetableAutoPhraseCollisionPolicy.PROTECT_UNIQUE_FULL,
                reverseLookupMap = reverseMap,
                encoderRules = rules,
                existingMainCandidateCount = { code -> if (code == "tlvb") 1 else 0 }
            )
            assertTrue("Unique 4-code main-dict entry must be protected from auto-phrase collision", blockedCollision.newlyStaged.isEmpty())

            // 3. Reload from disk: temp phrase `张景川` (`xjnd`) survives restart, shows as candidate WITHOUT
            // triggering 4th-key auto-commit on empty code, and silently promotes to `tigress_user.txt` on 3rd hit!
            val reloaded = PersistentCodetablePhraseLearner(
                schemaDir = tempDir,
                schemaId = "tigress",
                promoteCount = 3,
                onPhraseMutated = { fileName, code, word, added ->
                    mutations.add("$fileName|$code|$word|$added")
                }
            )
            assertEquals(listOf("张景川"), reloaded.snapshotTempWordsByCode()["xjnd"])

            val tigerProfile = SchemaProfile(
                schemaId = "tigress",
                displayName = "虎码",
                archetype = SchemaArchetype.FIXED_SHAPECODE,
                maxCodeLength = 4,
                autoCommitUniqueFull = true,
                fifthKeyTopCommit = true,
                lockNaturalOrder = true,
                directCommandsEnabled = false,
                reverseSplitEnabled = false
            )
            val port = FakeTableRimePort(mapOf("work" to listOf("得对")))
            val coordinator = TypeFreeKeyCoordinator(
                profile = tigerProfile,
                rimePort = port,
                overlayController = OverlaySymbolController(SymbolTrie.defaultXiaohe()),
                reverseSplitEngine = ReverseSplitEngine(BriefPrefixIndex.empty()),
                directCommandEngine = DirectCommandEngine()
            )
            coordinator.updateTempUserWordsByCode(reloaded.snapshotTempWordsByCode())

            // Type `xjnd` (an empty code in main dict, holding only temp phrase `张景川`):
            // Must NOT auto-commit on 4th key `d`!
            assertTrue(coordinator.onCharKey('x') is CoordinatorKeyOutcome.Consumed)
            assertTrue(coordinator.onCharKey('j') is CoordinatorKeyOutcome.Consumed)
            assertTrue(coordinator.onCharKey('n') is CoordinatorKeyOutcome.Consumed)
            val fourthOutcome = coordinator.onCharKey('d')
            assertTrue("Empty-code temp phrase must wait for Space instead of 4th-key auto-committing", fourthOutcome is CoordinatorKeyOutcome.Consumed)
            assertEquals("张景川", coordinator.snapshotUi().candidates.first().commitText)

            // Hit #2 (explicit Space selection of temp candidate) + Hit #3 -> silent promotion to `tigress_user.txt`
            assertNull(reloaded.recordTempCandidateCommitted("张景川", "xjnd", nowMs = 3_000L))
            val promoted = reloaded.recordTempCandidateCommitted("张景川", "xjnd", nowMs = 4_000L)
            assertNotNull(promoted)
            assertEquals("张景川", promoted!!.word)
            assertTrue(File(tempDir, "tigress_user.txt").readText().contains("张景川\txjnd"))
            assertTrue(mutations.contains("tigress_user.txt|xjnd|张景川|true"))
            assertNull(reloaded.snapshotTempWordsByCode()["xjnd"])
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun englishAutoLearnRespectsPinyinGuardCamelCaseAndStrictArchetypeIsolation() {
        val tempDir = Files.createTempDirectory("tf_en_store").toFile()
        try {
            val mutations = ArrayList<String>()
            val enStore = UserEnglishLexiconStore(
                sharedDir = tempDir,
                onPhraseMutated = { fileName, code, word, added ->
                    mutations.add("$fileName|$code|$word|$added")
                }
            )

            // 1. Pure lowercase Mandarin Pinyin committed via Chinese raw Enter (`nihao`, `ceshi`) is rejected
            assertTrue(enStore.observeCommittedText("nihao", fromChineseRawEnter = true).isEmpty())
            assertTrue(enStore.observeCommittedText("ceshi", fromChineseRawEnter = true).isEmpty())
            assertEquals(0, enStore.stagingWordCount())

            // 2. CamelCase brand words (`WorkBuddy`, `ZCode`) promote on 2nd hit preserving exact CamelCase!
            assertTrue(enStore.observeCommittedText("WorkBuddy", fromChineseRawEnter = false).isEmpty())
            assertEquals(listOf("WorkBuddy"), enStore.observeCommittedText("WorkBuddy", fromChineseRawEnter = false))
            assertTrue(enStore.observeCommittedText("ZCode", fromChineseRawEnter = true).isEmpty())
            assertEquals(listOf("ZCode"), enStore.observeCommittedText("ZCode", fromChineseRawEnter = true))
            assertTrue(File(tempDir, "en_personal_user.txt").readText().contains("WorkBuddy\tworkbuddy"))
            assertTrue(mutations.contains("en_personal_user.txt|workbuddy|WorkBuddy|true"))

            // 3. Pure lowercase non-dict word (`xuezhaodev`) promotes on 3rd hit
            assertTrue(enStore.observeCommittedText("xuezhaodev", fromChineseRawEnter = false).isEmpty())
            assertTrue(enStore.observeCommittedText("xuezhaodev", fromChineseRawEnter = false).isEmpty())
            assertEquals(listOf("xuezhaodev"), enStore.observeCommittedText("xuezhaodev", fromChineseRawEnter = false))
            assertEquals(listOf("WorkBuddy"), enStore.suggestWords("wor"))
            assertEquals(listOf("ZCode"), enStore.suggestWords("zco"))

            // 4. Archetype Isolation A: Fixed-length Tiger Code (`work -> 得对`) MUST 4th-key auto-commit `得对`!
            val tigerProfile = SchemaProfile(
                schemaId = "tigress",
                displayName = "虎码",
                archetype = SchemaArchetype.FIXED_SHAPECODE,
                maxCodeLength = 4,
                autoCommitUniqueFull = true,
                fifthKeyTopCommit = true,
                lockNaturalOrder = true,
                directCommandsEnabled = false,
                reverseSplitEnabled = false
            )
            val tigerCoord = TypeFreeKeyCoordinator(
                profile = tigerProfile,
                rimePort = FakeTableRimePort(mapOf("w" to listOf("人"), "wo" to listOf("得"), "wor" to listOf("得"), "work" to listOf("得对"))),
                overlayController = OverlaySymbolController(SymbolTrie.defaultXiaohe()),
                reverseSplitEngine = ReverseSplitEngine(BriefPrefixIndex.empty()),
                directCommandEngine = DirectCommandEngine()
            )
            tigerCoord.setUserEnglishLexiconStore(enStore)
            tigerCoord.onCharKey('w')
            tigerCoord.onCharKey('o')
            tigerCoord.onCharKey('r')
            assertFalse(
                "3rd lowercase key in Tiger Code must NOT inject English candidates",
                tigerCoord.snapshotUi().candidates.any { it.commitText == "WorkBuddy" }
            )
            val tiger4th = tigerCoord.onCharKey('k')
            assertTrue("4th lowercase key `work` in Tiger Code must still auto-commit 得对", tiger4th is CoordinatorKeyOutcome.Commit)
            assertEquals("得对", ((tiger4th as CoordinatorKeyOutcome.Commit).action as CommitAction.PlainText).text)

            // Meanwhile on Tiger Code, `'wor` (QuoteGuideMode) and `Shift + W` (`Wor`) DO recall `WorkBuddy`!
            tigerCoord.onCharKey('\'')
            tigerCoord.onCharKey('w')
            tigerCoord.onCharKey('o')
            tigerCoord.onCharKey('r')
            assertEquals("WorkBuddy", tigerCoord.snapshotUi().candidates[1].commitText)
            tigerCoord.reset()

            tigerCoord.onCharKey('W')
            tigerCoord.onCharKey('o')
            tigerCoord.onCharKey('r')
            assertEquals("Wor", tigerCoord.snapshotUi().preedit)
            assertEquals("WorkBuddy", tigerCoord.snapshotUi().candidates[1].commitText)
            val semiPick = tigerCoord.onCharKey(';')
            assertTrue(semiPick is CoordinatorKeyOutcome.Commit)
            assertEquals(
                "WorkBuddy",
                ((semiPick as CoordinatorKeyOutcome.Commit).action as CommitAction.PlainText).text
            )
            assertFalse("After temporary English commit, coordinator returns to idle Chinese mode", tigerCoord.isComposing)

            // 5. Archetype Isolation B: Full Pinyin (`SENTENCE_PINYIN`) injects `WorkBuddy` at candidate #2 on `work`
            val pinyinCoord = TypeFreeKeyCoordinator(
                profile = SchemaProfile.defaultSentencePinyin(),
                rimePort = FakeTableRimePort(mapOf("work" to listOf("我认可", "沃尔克"))),
                overlayController = OverlaySymbolController(SymbolTrie.defaultXiaohe()),
                reverseSplitEngine = ReverseSplitEngine(BriefPrefixIndex.empty()),
                directCommandEngine = DirectCommandEngine()
            )
            pinyinCoord.setUserEnglishLexiconStore(enStore)
            pinyinCoord.onCharKey('w')
            pinyinCoord.onCharKey('o')
            pinyinCoord.onCharKey('r')
            pinyinCoord.onCharKey('k')
            val pyCands = pinyinCoord.snapshotUi().candidates.map { it.commitText }
            assertEquals("我认可", pyCands[0])
            assertEquals("WorkBuddy", pyCands[1])

            // 6. Tombstone deletion blocks future recall and re-learning
            assertTrue(enStore.removeAndTombstoneWord("WorkBuddy"))
            assertTrue(enStore.suggestWords("wor").isEmpty())
            assertTrue(enStore.observeCommittedText("WorkBuddy", fromChineseRawEnter = false).isEmpty())
            assertTrue(enStore.observeCommittedText("WorkBuddy", fromChineseRawEnter = false).isEmpty())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun longInlineSnippetExemptsFifthKeyPushCommitAndDualLookupProbeMatchesContext() {
        val tempDir = Files.createTempDirectory("tf_snippet_duallookup").toFile()
        try {
            File(tempDir, "flypy.context_triggers.txt").writeText("阿莫西林#[胶囊|片]#ocul#1#1\n")
            val triggerMgr = ContextTriggerDictManager(tempDir, "flypy")
            val coord = TypeFreeKeyCoordinator(
                profile = SchemaProfile.defaultXiaoheFlypy(),
                rimePort = FakeTableRimePort(mapOf("emai" to listOf("俄迈"))),
                overlayController = OverlaySymbolController(SymbolTrie.defaultXiaohe()),
                reverseSplitEngine = ReverseSplitEngine(BriefPrefixIndex.empty()),
                directCommandEngine = DirectCommandEngine(),
                contextTriggerManager = triggerMgr
            )
            coord.setInlineSnippetCandidatesEnabled(true)
            coord.updateSlashSnippets(
                listOf(SlashSnippetEntry(code = "email", title = "邮箱", content = "dev@typefree.space"))
            )

            // Typing 5-letter inline snippet `email` on 4-code Xiaohe must NOT push-commit `俄迈` on 5th key `l`!
            assertTrue(coord.onCharKey('e') is CoordinatorKeyOutcome.Consumed)
            assertTrue(coord.onCharKey('m') is CoordinatorKeyOutcome.Consumed)
            assertTrue(coord.onCharKey('a') is CoordinatorKeyOutcome.Consumed)
            assertTrue(coord.onCharKey('i') is CoordinatorKeyOutcome.Consumed)
            val fifth = coord.onCharKey('l')
            assertTrue("5th key matching inline snippet prefix `email` must not push-commit 4-code candidate", fifth is CoordinatorKeyOutcome.Consumed)
            assertEquals("dev@typefree.space", coord.snapshotUi().candidates.first().commitText)
            coord.reset()

            // Dual-lookup probe `hasMatchingDualLookup("ocul")`
            coord.syncExternalCursorContext("请开具阿莫西林", nowMillis = 5_000L)
            assertTrue(coord.hasMatchingDualLookup("ocul", nowMillis = 5_000L))
            coord.clearContextHistory()
            coord.syncExternalCursorContext("普通文本没有药品", nowMillis = 7_000L)
            assertFalse(coord.hasMatchingDualLookup("ocul", nowMillis = 7_000L))
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
