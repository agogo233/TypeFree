package com.typefree.core.ime

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.CoordinatorKeyOutcome
import com.typefree.core.ime.coordinator.CoordinatorModeBadge
import com.typefree.core.ime.coordinator.RimeCoreSessionPort
import com.typefree.core.ime.coordinator.RimeDecodeFrame
import com.typefree.core.ime.coordinator.TypeFreeKeyCoordinator
import com.typefree.core.ime.enhancer.ContextTriggerDictManager
import com.typefree.core.ime.enhancer.DirectCommandEngine
import com.typefree.core.ime.enhancer.ShadowDictManager
import com.typefree.core.ime.enhancer.UserDirectCommandRegistry
import com.typefree.core.ime.importer.CustomUserPhraseFileEditor
import com.typefree.core.ime.overlay.OverlaySymbolController
import com.typefree.core.ime.overlay.SymbolTrie
import com.typefree.core.ime.profile.SchemaProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.nio.file.Files

class PangContextTriggerAndDualLookupTest {

    private class FakeXiaoheRimePort(
        private val baseDict: Map<String, List<String>>
    ) : RimeCoreSessionPort {
        private val buf = StringBuilder()
        private val options = HashMap<String, Boolean>()

        override fun sendChar(ch: Char): RimeDecodeFrame {
            buf.append(ch)
            return currentFrame()
        }

        override fun sendBackspace(): RimeDecodeFrame {
            if (buf.isNotEmpty()) buf.deleteCharAt(buf.length - 1)
            return currentFrame()
        }

        override fun selectCandidate(index: Int): Pair<String?, RimeDecodeFrame> {
            val cands = currentFrame().candidates
            val picked = cands.getOrNull(index)?.first
            buf.clear()
            return picked to currentFrame()
        }

        override fun commitCurrentComposition(): String? {
            val top = currentFrame().candidates.firstOrNull()?.first ?: buf.toString().takeIf { it.isNotEmpty() }
            buf.clear()
            return top
        }

        override fun clearComposition() {
            buf.clear()
        }

        override fun currentFrame(maxCandidates: Int): RimeDecodeFrame {
            val code = buf.toString()
            val cands = if (code.isEmpty()) emptyList() else baseDict[code].orEmpty().map { it to "" }
            return RimeDecodeFrame(
                rawInput = code,
                preedit = code,
                candidates = cands,
                hasMore = false
            )
        }

        override fun setOption(option: String, value: Boolean) {
            options[option] = value
        }

        override fun getOption(option: String): Boolean = options[option] ?: false
    }

    /**
     * Simulates a real UTF-16 host editor buffer applying `PlainText`, `PairedText`, `ReplacePrefix`,
     * `UndoLastCommit`, and `Composite` actions identically to `AndroidCommitExecutor` / `MacRimeEngineCoordinator`.
     */
    private class SimpleEditorBuffer {
        private val sb = StringBuilder()
        var caret: Int = 0
        private var lastLen: Int = 0

        val text: String get() = sb.toString()

        fun apply(action: CommitAction) {
            when (action) {
                is CommitAction.PlainText -> {
                    if (action.text.isNotEmpty()) {
                        sb.insert(caret, action.text)
                        caret += action.text.length
                        lastLen = action.text.length
                    }
                }
                is CommitAction.PairedText -> {
                    val combined = action.left + action.right
                    sb.insert(caret, combined)
                    caret += action.left.length
                    lastLen = combined.length
                }
                is CommitAction.ReplacePrefix -> {
                    val del = minOf(action.deleteCodeUnits.coerceAtLeast(0), caret)
                    if (del > 0) {
                        sb.delete(caret - del, caret)
                        caret -= del
                    }
                    apply(action.replacement)
                    if (action.logicalFullText.isNotEmpty()) {
                        lastLen = action.logicalFullText.length
                    }
                }
                CommitAction.UndoLastCommit -> {
                    val del = minOf(lastLen, caret)
                    if (del > 0) {
                        sb.delete(caret - del, caret)
                        caret -= del
                    }
                    lastLen = 0
                }
                is CommitAction.Composite -> {
                    for (step in action.steps) apply(step)
                }
                else -> {}
            }
        }
    }

    private fun typeIntoEditor(
        coordinator: TypeFreeKeyCoordinator,
        editor: SimpleEditorBuffer,
        keys: String
    ) {
        for (ch in keys) {
            val out = when (ch) {
                ' ' -> coordinator.onSpace()
                '\b' -> {
                    val bs = coordinator.onBackspace()
                    if (bs is CoordinatorKeyOutcome.PassThrough && editor.caret > 0) {
                        editor.apply(CommitAction.ReplacePrefix(1, CommitAction.PlainText("")))
                    }
                    bs
                }
                '\n' -> {
                    val ent = coordinator.onEnter()
                    if (ent is CoordinatorKeyOutcome.PassThrough) {
                        editor.apply(CommitAction.PlainText("\n"))
                    }
                    ent
                }
                else -> coordinator.onCharKey(ch)
            }
            if (out is CoordinatorKeyOutcome.Commit) {
                editor.apply(out.action)
            }
        }
    }

    private val REAL_MEDICAL_PANG_SAMPLE = """
        ﻿--------------------------------------------------------疝	
        疝&${'$'}cmd(左侧腹股沟可复性包块伴疼痛1年,『主诉』)&ocul&1&1
        [疝|股疝主诉]&${'$'}cmd(右侧大腿根部包块1年，不能还纳2月,『股疝主诉』)&ocul&1&1
        [疝|嵌顿疝主诉]&${'$'}cmd(右侧腹股沟可复性包块1年不能还纳3小时,『嵌顿疝主诉』)&ocul&1&1
        [疝查体|斜疝查体]&${'$'}cmd(腹平坦，指压内环口包块不再突出。,『斜疝查体』)&ocul&1&1
        [疝查体|直疝查体]&${'$'}cmd(腹平坦，指压内环口包块再次突出。,『直疝查体』)&ocul&1&1
        [疝手术|腹膜前手术]&${'$'}cmd(麻醉成功后平卧位, 超过Cooper,s韧带，术后安返病房。,『腹膜前』)&ocul&1&1
        --  病历
        辅助检查	fvji
        高高在上	ggzu#删
        梗阻	ggzu
        重点置顶词	zdzd#固
        对乙酰氨 dyxa
        -- 暗首选修改（前缀）
        检测#监测血压#xtya#1#1
        检测#监测血糖#xtth#1#1
        血_[糖|压]#监测#jmce#1#0
        前列腺#等离子电切#dlz#1#0
        [慢|急]性_#胃炎#wwyj#1#0
        现#既往#病史#bkui#1#
        表#腹部#背部#局部#部#肿物#vswu#1#0
        [单|左|右|双]侧#腹股沟#fggz#1#0
        [一|二|三]#级#ji#1#0
        [外][内][骨][科][一][二][三][级]#护理#huli#1#0
        -- 补全替换联想句子（前缀）
        混合痔#痔上粘膜套扎术+内痔硬化剂注射术+混合痔外剥内扎术治疗+肛周药物封闭#ocul#1#1
        肝#、胰、脾、双肾、膀胱：未见明显异常。双侧输尿管：未见明显扩张。#ocul#1#0
        --  药品
        阿莫西林	amxl
        阿莫西林#[阿莫西林胶囊|阿莫西林克拉维酸钾片|注射用阿莫西林克拉维酸钾]##1#1
        阿莫西林胶囊#阿莫西林胶囊 1.0g 口服 一天两次#ocul#1#1
        阿莫西林克拉维酸钾片#阿莫西林克拉维酸钾片 1片 口服 一天三次#ocul#1#1
        吡拉西坦	blxt
        吡拉西坦#吡拉西坦注射液##1#1
        倍他司汀	btst
        倍他司汀#[盐酸倍他司汀注射液]##1#1
        盐酸倍他司汀注射液#盐酸倍他司汀注射液20mg+0.9%氯化钠注射液100ml 静滴，每日1次#ocul#1#1
        盐酸倍他司汀注射液20mg+0.9%氯化钠注射液100ml 静滴，每日1次#盐酸倍他司汀注射液20mg+5%葡萄糖注射液100ml 静滴，每日1次#ocul#1#1
        盐酸倍他司汀注射液20mg+5%葡萄糖注射液100ml 静滴，每日1次#盐酸倍他司汀注射液20mg+0.9%氯化钠注射液100ml 静滴，每日1次#ocul#1#1
        ${'$'}cmd(newkey(ocul),双检)	;u
    """.trimIndent()

    @Test
    fun `workspace import distributes mixed PangIME medical dict across context triggers user phrases shadow rules and overlay`() {
        val tempDir = Files.createTempDirectory("tf_pang_import_").toFile()
        try {
            val ctxMgr = ContextTriggerDictManager(tempDir, "flypy")
            val cmdReg = UserDirectCommandRegistry(tempDir)
            val report = ContextTriggerDictManager.importMixedDictIntoWorkspace(
                rawText = REAL_MEDICAL_PANG_SAMPLE,
                schemaDir = tempDir,
                schemaId = "flypy",
                contextManager = ctxMgr,
                directCommandRegistry = cmdReg,
                currentSymbolTrie = SymbolTrie.defaultXiaohe()
            )
            assertTrue("Expected import success, got: ${report.summaryMessage}", report.ok)
            assertEquals(0, report.rejectedCount)
            assertTrue("Context rules should be >= 24, got ${report.contextRulesImported}", report.contextRulesImported >= 24)
            assertEquals(6, report.userPhrasesAdded) // fvji, ggzu, dyxa, amxl, blxt, btst
            assertEquals(1, report.pinnedPhrasesAdded) // zdzd#固
            assertEquals(1, report.blockedWordsAdded) // 高高在上#删
            assertEquals(1, report.overlaySymbolsUpdated) // ;u -> newkey(ocul)

            val shadow = ShadowDictManager(tempDir, "flypy").loadRules()
            assertTrue("高高在上" in shadow.blockedWords)
            assertEquals(listOf("重点置顶词"), shadow.pinnedByCode["zdzd"])

            val userPhrases = CustomUserPhraseFileEditor(tempDir, "flypy").listPhrases(isTopPinned = false)
            assertTrue("Space-separated `对乙酰氨 dyxa` must be parsed", userPhrases.any { it.word == "对乙酰氨" && it.code == "dyxa" })

            // Verify English comma inside `$cmd(body, label)` is preserved intact without splitting body!
            val reloaded = ContextTriggerDictManager(tempDir, "flypy")
            val fmqMatches = reloaded.matchCandidates("疝手术", "ocul")
            assertEquals(1, fmqMatches.size)
            assertEquals("『腹膜前』", fmqMatches[0].candidate.displayText)
            assertEquals("麻醉成功后平卧位, 超过Cooper,s韧带，术后安返病房。", fmqMatches[0].candidate.commitText)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `end to end multi-stage drug expansion cyclic solvent switching and non-blocking post-commit menu`() {
        val tempDir = Files.createTempDirectory("tf_pang_e2e_").toFile()
        try {
            val ctxMgr = ContextTriggerDictManager(tempDir, "flypy")
            val report = ContextTriggerDictManager.importMixedDictIntoWorkspace(
                rawText = REAL_MEDICAL_PANG_SAMPLE,
                schemaDir = tempDir,
                schemaId = "flypy",
                contextManager = ctxMgr,
                currentSymbolTrie = SymbolTrie.defaultXiaohe()
            )
            val updatedTrie = report.updatedSymbolTrie ?: SymbolTrie.defaultXiaohe()

            val rimePort = FakeXiaoheRimePort(
                mapOf(
                    "amxl" to listOf("阿莫西林"),
                    "blxt" to listOf("吡拉西坦"),
                    "btst" to listOf("倍他司汀"),
                    "ujit" to listOf("疝查体"),
                    "gan" to listOf("肝")
                )
            )
            val coordinator = TypeFreeKeyCoordinator(
                profile = SchemaProfile.defaultXiaoheFlypy(),
                rimePort = rimePort,
                overlayController = OverlaySymbolController(updatedTrie),
                shadowDictManager = ShadowDictManager(tempDir, "flypy"),
                contextTriggerManager = ctxMgr
            )
            val editor = SimpleEditorBuffer()

            // 1) Type `amxl` -> auto-commits unique 4-code `阿莫西林` AND pops up non-blocking `##1#1` menu!
            typeIntoEditor(coordinator, editor, "amxl")
            assertEquals("阿莫西林", editor.text)
            val postMenu = coordinator.snapshotUi()
            assertTrue("Post-commit auto menu must be active", postMenu.isComposing)
            assertEquals(CoordinatorModeBadge.DUAL_LOOKUP, postMenu.badge)
            assertEquals(
                listOf("阿莫西林胶囊", "阿莫西林克拉维酸钾片", "注射用阿莫西林克拉维酸钾"),
                postMenu.candidates.map { it.displayText }
            )

            // Press `;` (secondary select) -> replaces `阿莫西林` with `阿莫西林克拉维酸钾片`!
            typeIntoEditor(coordinator, editor, ";")
            assertEquals("阿莫西林克拉维酸钾片", editor.text)

            // Now trigger dual-lookup via `;u` (`$cmd(newkey(ocul),双检)\t;u`) -> unique match auto-expands prescription!
            typeIntoEditor(coordinator, editor, ";u")
            assertEquals("阿莫西林克拉维酸钾片 1片 口服 一天三次", editor.text)

            // 2) Cyclic solvent switching on `倍他司汀` (`0.9%氯化钠` <-> `5%葡萄糖`)
            editor.apply(CommitAction.PlainText("\n"))
            coordinator.onFocusChanged()
            typeIntoEditor(coordinator, editor, "btst ") // `btst` -> `倍他司汀`, Space picks `盐酸倍他司汀注射液`
            assertTrue(editor.text.endsWith("盐酸倍他司汀注射液"))

            // First dual-lookup (`ocul` typed directly) -> expands to 0.9% NS
            typeIntoEditor(coordinator, editor, "ocul")
            assertTrue(
                "Expected NS solvent, got: ${editor.text}",
                editor.text.endsWith("盐酸倍他司汀注射液20mg+0.9%氯化钠注射液100ml 静滴，每日1次")
            )

            // Second dual-lookup via `/ul ` -> switches in-place to 5% GS!
            typeIntoEditor(coordinator, editor, "/ul ")
            assertTrue(
                "Expected 5% GS solvent, got: ${editor.text}",
                editor.text.endsWith("盐酸倍他司汀注射液20mg+5%葡萄糖注射液100ml 静滴，每日1次")
            )
            assertFalse("Old NS prescription must be completely replaced", editor.text.contains("0.9%氯化钠"))

            // Third dual-lookup via `;u` -> switches right back to 0.9% NS!
            typeIntoEditor(coordinator, editor, ";u")
            assertTrue(
                "Expected switch back to NS solvent, got: ${editor.text}",
                editor.text.endsWith("盐酸倍他司汀注射液20mg+0.9%氯化钠注射液100ml 静滴，每日1次")
            )
            assertFalse("Old GS prescription must be completely replaced", editor.text.contains("5%葡萄糖"))

            // 3) Multi-choice medical record `$cmd(...,『标签』)` menu & `#0` append completion
            coordinator.onFocusChanged()
            val editor2 = SimpleEditorBuffer()
            typeIntoEditor(coordinator, editor2, "ujit") // auto-commits `疝查体`
            assertEquals("疝查体", editor2.text)
            typeIntoEditor(coordinator, editor2, "ocul") // 2 matches: `『斜疝查体』`, `『直疝查体』` -> stays in candidate bar
            val chatiSnap = coordinator.snapshotUi()
            assertEquals(listOf("『斜疝查体』", "『直疝查体』"), chatiSnap.candidates.map { it.displayText })
            typeIntoEditor(coordinator, editor2, ";") // pick 2nd (`『直疝查体』`)
            assertEquals("腹平坦，指压内环口包块再次突出。", editor2.text)

            // Append mode (`肝#、胰、脾...#ocul#1#0` -> `0` preserves `肝`!)
            coordinator.onFocusChanged()
            val editor3 = SimpleEditorBuffer()
            typeIntoEditor(coordinator, editor3, "gan ")
            assertEquals("肝", editor3.text)
            typeIntoEditor(coordinator, editor3, ";u")
            assertEquals("肝、胰、脾、双肾、膀胱：未见明显异常。双侧输尿管：未见明显扩张。", editor3.text)

            // 4) Non-blocking post-commit menu: typing `blxt` (`吡拉西坦`) pops `吡拉西坦注射液`,
            //    pressing `，` dismisses the menu cleanly without replacing `吡拉西坦`!
            coordinator.onFocusChanged()
            val editor4 = SimpleEditorBuffer()
            typeIntoEditor(coordinator, editor4, "blxt,")
            assertEquals("吡拉西坦，", editor4.text)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `context dark-first boosting wildcard matching typo replacement and terminal host backspace guard`() {
        val tempDir = Files.createTempDirectory("tf_pang_context_").toFile()
        try {
            val ctxMgr = ContextTriggerDictManager(tempDir, "flypy")
            ContextTriggerDictManager.importMixedDictIntoWorkspace(
                rawText = REAL_MEDICAL_PANG_SAMPLE,
                schemaDir = tempDir,
                schemaId = "flypy",
                contextManager = ctxMgr
            )

            val rimePort = FakeXiaoheRimePort(
                mapOf(
                    "jmce" to listOf("检测", "监测"),
                    "xtth" to listOf("血糖"),
                    "xtya" to listOf("血压"),
                    "wwyj" to listOf("伟业", "胃炎"),
                    "huli" to listOf("狐狸", "护理"),
                    "vswu" to listOf("重物", "肿物"),
                    "ggzu" to listOf("高高在上", "梗阻")
                )
            )
            val coordinator = TypeFreeKeyCoordinator(
                profile = SchemaProfile.defaultXiaoheFlypy(),
                rimePort = rimePort,
                shadowDictManager = ShadowDictManager(tempDir, "flypy"),
                contextTriggerManager = ctxMgr
            )
            val editor = SimpleEditorBuffer()

            // 0) `#删` blocked `高高在上`, leaving `梗阻` as unique 4-code candidate for `ggzu`!
            typeIntoEditor(coordinator, editor, "ggzu")
            assertEquals("梗阻", editor.text)

            // 1) Without blood-sugar/pressure context, `jmce` #1 is `检测`; followed by `xtya` (`血压`)
            //    triggers `检测#监测血压#xtya#1#1` retro-correcting `检测` -> `监测血压`!
            coordinator.onFocusChanged()
            val editorTypo = SimpleEditorBuffer()
            typeIntoEditor(coordinator, editorTypo, "jmce ") // commits `检测`
            assertEquals("检测", editorTypo.text)
            typeIntoEditor(coordinator, editorTypo, "xtya ") // #1 is `监测血压` (ReplacePrefix)
            assertEquals("监测血压", editorTypo.text)

            // 2) 5th-key push-commit + wildcard `血_[糖|压]#监测#jmce#1#0`: continuous blind typing `xtthjmce `
            coordinator.onFocusChanged()
            val editorBlind = SimpleEditorBuffer()
            typeIntoEditor(coordinator, editorBlind, "xtthjmce ")
            assertEquals("血糖监测", editorBlind.text)

            // 3) Wildcard `[慢|急]性_#胃炎#wwyj#1#0` matches both `慢性` (0 middle chars) and `慢性浅表性` (3 middle chars)
            coordinator.onFocusChanged()
            val editorWild = SimpleEditorBuffer()
            editorWild.apply(CommitAction.PlainText("慢性浅表性"))
            coordinator.recordCommittedPreview("慢性浅表性")
            typeIntoEditor(coordinator, editorWild, "wwyj ")
            assertEquals("慢性浅表性胃炎", editorWild.text)

            // 4) Consecutive optional single brackets `[外][内][骨][科][一][二][三][级]#护理#huli#1#0`
            coordinator.onFocusChanged()
            val editorNurse = SimpleEditorBuffer()
            editorNurse.apply(CommitAction.PlainText("外科一级"))
            coordinator.recordCommittedPreview("外科一级")
            typeIntoEditor(coordinator, editorNurse, "huli ")
            assertEquals("外科一级护理", editorNurse.text)

            // 5) Multi-prefix shorthand `表#腹部#背部#局部#部#肿物#vswu#1#0`
            coordinator.onFocusChanged()
            val editorMultiPrefix = SimpleEditorBuffer()
            editorMultiPrefix.apply(CommitAction.PlainText("背部"))
            coordinator.recordCommittedPreview("背部")
            typeIntoEditor(coordinator, editorMultiPrefix, "vswu ")
            assertEquals("背部肿物", editorMultiPrefix.text)

            // 6) Terminal / non-reeditable host safety guard: `allowPrefixReplacement = false`
            //    disables `#1#1` retro-delete rules while preserving `#1#0` append boosts!
            coordinator.onFocusChanged()
            coordinator.setAllowPrefixReplacementProvider { false }
            val editorTerminal = SimpleEditorBuffer()
            typeIntoEditor(coordinator, editorTerminal, "jmce ") // commits `检测`
            typeIntoEditor(coordinator, editorTerminal, "xtya")  // `血压` stays #1 without deleting `检测`
            assertEquals("检测血压", editorTerminal.text)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `GBK encoding auto-detect, external cursor context sync, and 5-plus-char medical shortcodes work`() {
        val tempDir = Files.createTempDirectory("tf_pang_gbk_longcode").toFile()
        try {
            val rawSample = """
                疝&${'$'}cmd(左侧腹股沟可复性包块伴疼痛1年,『主诉』)&ocul&1&1
                [疝|股疝主诉]&${'$'}cmd(右侧大腿根部包块1年，不能还纳2月,『股疝主诉』)&ocul&1&1
                氢化可的松	qhkds
                [氢化可的松]#[注射用氢化可的松琥珀酸钠|丁酸氢化可的松乳膏]##1#1
                注射用氢化可的松琥珀酸钠#注射用氢化可的松琥珀酸钠50mg+5%葡萄糖注射液100ml 静滴，每日1次#ocul#1#1
            """.trimIndent()

            // 1) GB18030/GBK byte stream must decode losslessly without U+FFFD corruption
            val gbkBytes = rawSample.toByteArray(java.nio.charset.Charset.forName("GB18030"))
            val decoded = ContextTriggerDictManager.decodeTextAutoCharset(gbkBytes)
            assertEquals(rawSample, decoded)

            val ctxMgr = ContextTriggerDictManager(tempDir, "builtin_flypy") // normalizes to `flypy`
            val report = ContextTriggerDictManager.importMixedDictIntoWorkspace(
                rawText = decoded,
                schemaDir = tempDir,
                schemaId = "flypy",
                contextManager = ctxMgr
            )
            assertTrue(report.ok)

            val fakeRime = FakeXiaoheRimePort(emptyMap())
            val coordinator = TypeFreeKeyCoordinator(
                profile = SchemaProfile.defaultXiaoheFlypy(),
                rimePort = fakeRime,
                contextTriggerManager = ctxMgr
            )
            coordinator.updateExtraUserWordsByCode(mapOf("qhkds" to listOf("氢化可的松")))

            // 2) Focus switch clears internal history, but syncing live editor `cursorBeforeText`
            //    immediately restores dual-lookup on existing document text (`患者：疝` + `ocul`)!
            coordinator.onFocusChanged()
            assertEquals("", coordinator.recentCommittedContext)
            val editor = SimpleEditorBuffer().also { it.apply(CommitAction.PlainText("患者：疝")) }
            coordinator.syncExternalCursorContext(editor.text)
            typeIntoEditor(coordinator, editor, "ocul")
            assertEquals(listOf("『主诉』", "『股疝主诉』"), coordinator.snapshotUi().candidates.map { it.displayText })
            typeIntoEditor(coordinator, editor, ";")
            assertEquals("患者：右侧大腿根部包块1年，不能还纳2月", editor.text)

            // 3) 5-letter imported user phrase `qhkds` (`氢化可的松`) is NOT truncated at 4th/5th key
            //    by `fifthKeyTopCommit`, triggers `##1#1` post-commit popup, and chains into `ocul`!
            coordinator.onFocusChanged()
            val rxEditor = SimpleEditorBuffer()
            typeIntoEditor(coordinator, rxEditor, "qhkds ")
            assertEquals("氢化可的松", rxEditor.text)
            assertTrue(coordinator.isPostCommitTriggerMenuActive)
            // Select #1 (`注射用氢化可的松琥珀酸钠`) via Space, then expand via `ocul`
            typeIntoEditor(coordinator, rxEditor, " ocul")
            assertEquals("注射用氢化可的松琥珀酸钠50mg+5%葡萄糖注射液100ml 静滴，每日1次", rxEditor.text)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `lpln self-suffix target never infinite-loops, 1-option popup allows semicolon-i undo, and ocul never falls into -shuang reverse split`() {
        val tempDir = Files.createTempDirectory("pang_lpln_tbfx_regression_").toFile()
        try {
            val rulesText = """
                硫普罗宁	lpln
                硫普罗宁#[注射用硫普罗宁]##1#1
                注射用硫普罗宁#注射用硫普罗宁0.2g+0.9%氯化钠注射液250ml 静滴，一天一次#ocul#1#1
                注射用硫普罗宁0.2g+0.9%氯化钠注射液250ml 静滴，一天一次#注射用硫普罗宁0.2g+5%葡萄糖注射液250ml 250mL 静滴，一天一次#ocul#1#1
                注射用硫普罗宁0.2g+5%葡萄糖注射液250ml 250mL 静滴，一天一次#注射用硫普罗宁0.2g+0.9%氯化钠注射液250ml 静滴，一天一次#ocul#1#1
                头孢呋辛	tbfx
                头孢呋辛#[注射用头孢呋辛钠|头孢呋辛酯片]##1#1
                注射用头孢呋辛钠#注射用头孢呋辛钠1.5g+0.9%氯化钠注射液100ml 静滴，每日1次#ocul#1#1
            """.trimIndent()
            val ctxMgr = ContextTriggerDictManager(tempDir, "flypy")
            val report = ContextTriggerDictManager.importMixedDictIntoWorkspace(
                rawText = rulesText,
                schemaDir = tempDir,
                schemaId = "flypy",
                contextManager = ctxMgr
            )
            assertTrue(report.ok)

            // Include partial Rime `"oc" -> "-"` & `"ocul" -> "-"` simulation + ReverseSplitEngine (`oc`=`-`, `ul`=`双`)
            // and `;i` Undo overlay!
            val briefIdx = com.typefree.core.ime.enhancer.BriefPrefixIndex.buildFromDictLines(
                mainDictLines = listOf("-\toc", "双\tul", "你好\tnh").asSequence()
            )
            val revSplit = com.typefree.core.ime.enhancer.ReverseSplitEngine(briefIdx)
            val overlay = OverlaySymbolController(
                SymbolTrie(
                    guideKey = ';',
                    entries = listOf(
                        com.typefree.core.ime.overlay.OverlaySymbolEntry(
                            key = "i",
                            displayText = "↶撤销",
                            label = "撤销上屏",
                            action = CommitAction.UndoLastCommit
                        )
                    )
                )
            )
            // Simulate librime's partial 2-char segment candidate `"-"` when rawInput is `"ocul"`!
            val fakeRime = FakeXiaoheRimePort(
                mapOf(
                    "oc" to listOf("-"),
                    "ocul" to listOf("-"),
                    "nh" to listOf("你好")
                )
            )
            val coordinator = TypeFreeKeyCoordinator(
                profile = SchemaProfile.defaultXiaoheFlypy(),
                rimePort = fakeRime,
                reverseSplitEngine = revSplit,
                overlayController = overlay,
                contextTriggerManager = ctxMgr
            )
            coordinator.updateExtraUserWordsByCode(
                mapOf(
                    "lpln" to listOf("硫普罗宁"),
                    "tbfx" to listOf("头孢呋辛")
                )
            )

            // 1) `lpln` (unique 4-code) auto-commits `硫普罗宁` on 4th key `'n'` and shows 1-option `[注射用硫普罗宁]`;
            //    immediately typing `;i` MUST dismiss `[注射用硫普罗宁]` and undo `硫普罗宁` -> `""`!
            var now = 10_000L
            val undoEditor = SimpleEditorBuffer()
            for (ch in "lpl") coordinator.onCharKey(ch, now++)
            val c1 = coordinator.onCharKey('n', now++) as CoordinatorKeyOutcome.Commit
            undoEditor.apply(c1.action)
            assertEquals("硫普罗宁", undoEditor.text)
            assertTrue(coordinator.isPostCommitTriggerMenuActive)

            coordinator.onCharKey(';', now++)
            assertTrue("';' on 1-option post-commit popup must enter overlay for ;i Undo", coordinator.overlayController.isActive)
            val undoOut = coordinator.onCharKey('i', now++) as CoordinatorKeyOutcome.Commit
            undoEditor.apply(undoOut.action)
            assertEquals("", undoEditor.text)

            // 2) `lpln` auto-commits `硫普罗宁` -> 1st Space commits `注射用硫普罗宁` and MUST NOT re-popup `[注射用硫普罗宁]`!
            //    2nd Space passes through as normal idle space (`"注射用硫普罗宁 "`), NEVER `"注射用注射用硫普罗宁"`!
            val rxEditor = SimpleEditorBuffer()
            for (ch in "lpl") coordinator.onCharKey(ch, now++)
            rxEditor.apply((coordinator.onCharKey('n', now++) as CoordinatorKeyOutcome.Commit).action)
            assertEquals("硫普罗宁", rxEditor.text)
            assertTrue(coordinator.isPostCommitTriggerMenuActive)

            rxEditor.apply((coordinator.onSpace(now++) as CoordinatorKeyOutcome.Commit).action)
            assertEquals("注射用硫普罗宁", rxEditor.text)
            assertFalse("Self-suffix target must NOT re-trigger post-commit popup", coordinator.isPostCommitTriggerMenuActive)

            val secondSpace = coordinator.onSpace(now++)
            assertEquals(CoordinatorKeyOutcome.PassThrough, secondSpace)
            rxEditor.apply(CommitAction.PlainText(" "))
            coordinator.onIdleTextPassthrough(" ", now++)
            assertEquals("注射用硫普罗宁 ", rxEditor.text)

            // Backspace removes the idle space; even if lagging Chromium/QQ sends stale or ZWSP cursorBeforeText within 1.2s,
            // `ocul` auto-commits full prescription on 4th key `'l'` (ignoring librime's partial `"-"`) and cycles cleanly!
            coordinator.onIdleBackspace(1, now++)
            rxEditor.apply(CommitAction.ReplacePrefix(1, CommitAction.PlainText("")))
            assertEquals("注射用硫普罗宁", rxEditor.text)

            // Simulate lagging Chromium/QQ TSF shadow buffer within 200ms + `\u200B` sentinel
            coordinator.syncExternalCursorContext("硫普罗宁\u200B", now + 100L)
            assertEquals("注射用硫普罗宁", coordinator.recentCommittedContext)

            for (ch in "ocu") {
                val step = coordinator.onCharKey(ch, now++)
                assertTrue(step is CoordinatorKeyOutcome.Consumed)
            }
            val oculCommit1 = coordinator.onCharKey('l', now++)
            assertTrue("Unique ocul prescription must auto-commit on 4th key 'l' without partial '-' interference", oculCommit1 is CoordinatorKeyOutcome.Commit)
            val oculAct1 = (oculCommit1 as CoordinatorKeyOutcome.Commit).action as CommitAction.ReplacePrefix
            assertEquals("Pure-suffix expansion must emit 0 backspaces via LCP diffing", 0, oculAct1.deleteCodeUnits)
            assertEquals(CommitAction.PlainText("0.2g+0.9%氯化钠注射液250ml 静滴，一天一次"), oculAct1.replacement)
            assertEquals("注射用硫普罗宁0.2g+0.9%氯化钠注射液250ml 静滴，一天一次", oculAct1.logicalFullText)
            rxEditor.apply(oculAct1)
            assertEquals("注射用硫普罗宁0.2g+0.9%氯化钠注射液250ml 静滴，一天一次", rxEditor.text)

            for (ch in "ocu") coordinator.onCharKey(ch, now++)
            val oculCommit2 = coordinator.onCharKey('l', now++) as CoordinatorKeyOutcome.Commit
            val oculAct2 = oculCommit2.action as CommitAction.ReplacePrefix
            // Shared prefix `"注射用硫普罗宁0.2g+"` (12 chars) stays untouched on screen!
            assertEquals(23, oculAct2.deleteCodeUnits)
            assertEquals(CommitAction.PlainText("5%葡萄糖注射液250ml 250mL 静滴，一天一次"), oculAct2.replacement)
            rxEditor.apply(oculAct2)
            assertEquals("注射用硫普罗宁0.2g+5%葡萄糖注射液250ml 250mL 静滴，一天一次", rxEditor.text)

            // `;i` Undo after LCP-diffed ReplacePrefix still removes the ENTIRE logical prescription!
            coordinator.onCharKey(';', now++)
            val undoRx = coordinator.onCharKey('i', now++) as CoordinatorKeyOutcome.Commit
            rxEditor.apply(undoRx.action)
            assertEquals("", rxEditor.text)

            // 3) Unmatched `ocul` after `"你好"` must NEVER fall into ReverseSplitEngine and commit `"-双"`!
            coordinator.onFocusChanged()
            val plainEditor = SimpleEditorBuffer()
            for (ch in "nh") coordinator.onCharKey(ch, now++)
            plainEditor.apply((coordinator.onSpace(now++) as CoordinatorKeyOutcome.Commit).action)
            assertEquals("你好", plainEditor.text)
            for (ch in "ocul") {
                val out = coordinator.onCharKey(ch, now++)
                assertTrue("Unmatched ocul must NOT auto-commit '-双'", out is CoordinatorKeyOutcome.Consumed)
            }
            assertEquals("你好", plainEditor.text)
            assertTrue("Unmatched ocul must show 0 garbage candidates", coordinator.snapshotUi(now).candidates.isEmpty())
            coordinator.onSpace(now++)
            assertEquals("你好", plainEditor.text)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
