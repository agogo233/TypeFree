package com.typefree.core.ime

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.EditorActionParseResult
import com.typefree.core.ime.coordinator.EditorActionSequence
import com.typefree.core.ime.coordinator.EditorActionStep
import com.typefree.core.ime.coordinator.SafeEditorAction
import com.typefree.core.ime.enhancer.CommandScope
import com.typefree.core.ime.enhancer.DdcmdCompatibilityParser
import com.typefree.core.ime.enhancer.DdcmdParseResult
import com.typefree.core.ime.enhancer.DirectCommandActionType
import com.typefree.core.ime.enhancer.DirectCommandEngine
import com.typefree.core.ime.enhancer.SnippetTemplateExpander
import com.typefree.core.ime.enhancer.UserDirectCommand
import com.typefree.core.ime.enhancer.UserDirectCommandRegistry
import com.typefree.core.ime.overlay.OverlaySymbolEntry
import com.typefree.core.ime.overlay.SymbolTrie
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.time.Instant
import java.time.ZoneId

class EditorActionSequenceTest {

    @Test
    fun `parses cross-platform key and text sequences with wire protocol and previews`() {
        val parsed = EditorActionSequence.parseResult("""Mod+X > Text("「") > Mod+V > Text("」")""")
        assertTrue(parsed is EditorActionParseResult.Valid)
        val seq = (parsed as EditorActionParseResult.Valid).sequence
        assertEquals(4, seq.steps.size)
        assertEquals(EditorActionStep.Key(SafeEditorAction.MOD_X), seq.steps[0])
        assertEquals(EditorActionStep.Text("「"), seq.steps[1])
        assertEquals(EditorActionStep.Key(SafeEditorAction.MOD_V), seq.steps[2])
        assertEquals(EditorActionStep.Text("」"), seq.steps[3])
        assertEquals(
            """SEQ:[{"k":"MOD_X"},{"t":"「"},{"k":"MOD_V"},{"t":"」"}]""",
            seq.toWireProtocol()
        )
        assertEquals("Ctrl+X → 输入「「」 → Ctrl+V → 输入「」」", seq.formatWindowsPreview())
        assertEquals("⌘X → 输入「「」 → ⌘V → 输入「」」", seq.formatMacPreview())

        // Single legacy primitive preserves legacy wire format
        val endSeq = EditorActionSequence.fromAction(SafeEditorAction.END)
        assertEquals("END", endSeq.toWireProtocol())

        // Composite preset expands to atomic wire protocol
        val delLine = EditorActionSequence.fromAction(SafeEditorAction.DELETE_LINE)
        assertEquals(
            """SEQ:[{"k":"END"},{"k":"SELECT_LINE_HOME"},{"k":"BACKSPACE"}]""",
            delLine.toWireProtocol()
        )
        assertEquals(SafeEditorAction.DELETE_LINE, delLine.matchKnownPreset())

        // Repeat suffix expansion
        val rep = EditorActionSequence.parseOrNull("Left*3 > Backspace*2")
        assertNotNull(rep)
        assertEquals(5, rep!!.steps.size)
        assertEquals("Left > Left > Left > Backspace > Backspace", rep.toCanonicalDsl())
    }

    @Test
    fun `rejects unsafe hotkeys, overlong sequences, and malformed text steps`() {
        val badInputs = listOf(
            "",
            "Mod+Q",
            "Cmd+W",
            "Alt+F4",
            "Win+R",
            "Left*13",
            "DeleteLine*5", // 15 steps > 12
            """Text("")""",
            """Text("unclosed)""",
            "Text(\"bad\u0007bell\")"
        )
        for (raw in badInputs) {
            val res = EditorActionSequence.parseResult(raw)
            assertTrue("Expected invalid for <$raw> but got $res", res is EditorActionParseResult.Invalid)
        }
    }

    @Test
    fun `xiaohe built-in oiu deletes line and can be overridden by user rule`() {
        val tempDir = Files.createTempDirectory("tf_oiu_preset_test").toFile()
        try {
            val reg = UserDirectCommandRegistry(tempDir)
            val flypyEngine = DirectCommandEngine(
                activeSchemaIdProvider = { "flypy" },
                allowAlphaDirectProvider = { true },
                userCommandRegistry = reg
            )
            assertTrue(flypyEngine.isCommandPrefixOrMatch("oiu"))
            val defaultCands = flypyEngine.evaluate("oiu")
            assertEquals(1, defaultCands.size)
            assertEquals("[删除整行]", defaultCands[0].displayText)
            assertEquals(CommitAction.EditorAction(SafeEditorAction.DELETE_LINE), defaultCands[0].action)

            // Disabled on non-alpha schemas (e.g. rime_ice)
            val pinyinEngine = DirectCommandEngine(
                activeSchemaIdProvider = { "rime_ice" },
                allowAlphaDirectProvider = { false },
                userCommandRegistry = reg
            )
            assertFalse(pinyinEngine.isCommandPrefixOrMatch("oiu"))
            assertTrue(pinyinEngine.evaluate("oiu").isEmpty())

            // User override takes rank #1
            assertTrue(
                reg.upsert(
                    UserDirectCommand(
                        code = "oiu",
                        label = "删整行含换行",
                        scope = CommandScope.FLYPY_DIRECT,
                        actionType = DirectCommandActionType.EDITOR_ACTION,
                        editorAction = SafeEditorAction.DELETE_LINE_FULL
                    )
                )
            )
            val overridden = flypyEngine.evaluate("oiu")
            assertEquals("删整行含换行", overridden[0].displayText)
            assertEquals(CommitAction.EditorAction(SafeEditorAction.DELETE_LINE_FULL), overridden[0].action)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `ddcmd parser maps safe multi-key sequences and blocks dangerous chords`() {
        val delLineRes = DdcmdCompatibilityParser.parseLine(
            "\$ddcmd(keyboard(<35><16+36><8>),[删行])\toiu",
            defaultScope = CommandScope.FLYPY_DIRECT
        )
        assertTrue(delLineRes is DdcmdParseResult.Accepted)
        val delCmd = (delLineRes as DdcmdParseResult.Accepted).command
        assertEquals(DirectCommandActionType.EDITOR_ACTION, delCmd.actionType)
        assertEquals(SafeEditorAction.DELETE_LINE, delCmd.editorAction)

        val delFullRes = DdcmdCompatibilityParser.parseLine(
            "\$ddcmd(keyboard(<36><16+35><8><8>),删整行)\toiu",
            defaultScope = CommandScope.FLYPY_DIRECT
        )
        assertTrue(delFullRes is DdcmdParseResult.Accepted)
        assertEquals(SafeEditorAction.DELETE_LINE_FULL, (delFullRes as DdcmdParseResult.Accepted).command.editorAction)

        val undoRes = DdcmdCompatibilityParser.parseLine("\$ddcmd(keyboard(<17+90>),撤销)\tcz")
        assertTrue(undoRes is DdcmdParseResult.Accepted)
        assertEquals(SafeEditorAction.MOD_Z, (undoRes as DdcmdParseResult.Accepted).command.editorAction)

        val clearAllRes = DdcmdCompatibilityParser.parseLine("\$ddcmd(keyboard(<17+65><8>),清空全部)\tclr")
        assertTrue(clearAllRes is DdcmdParseResult.Accepted)
        val clearCmd = (clearAllRes as DdcmdParseResult.Accepted).command
        assertNull(clearCmd.editorAction)
        assertEquals("Mod+A > Backspace", clearCmd.payload)

        // Dangerous chords must be rejected
        for (bad in listOf(
            "\$ddcmd(keyboard(<18+115>),关窗)\tbad1", // Alt+F4
            "\$ddcmd(keyboard(<17+81>),退出)\tbad2",  // Ctrl+Q
            "\$ddcmd(keyboard(<17+87>),关标签)\tbad3", // Ctrl+W
            "\$ddcmd(keyboard(<91+82>),运行)\tbad4"   // Win+R
        )) {
            val r = DdcmdCompatibilityParser.parseLine(bad)
            assertTrue("Expected Rejected for $bad", r is DdcmdParseResult.Rejected)
        }
    }

    @Test
    fun `direct command registry persists custom sequence and expands text step templates`() {
        val tempDir = Files.createTempDirectory("tf_seq_yaml_test").toFile()
        try {
            val reg = UserDirectCommandRegistry(tempDir)
            assertTrue(
                reg.upsert(
                    UserDirectCommand(
                        code = "wrap",
                        label = "选中套日期括号",
                        scope = CommandScope.SLASH_GLOBAL,
                        actionType = DirectCommandActionType.EDITOR_ACTION,
                        payload = """Mod+X > Text("【{{date}} ") > Mod+V > Text("】")"""
                    )
                )
            )
            val reloaded = UserDirectCommandRegistry(tempDir)
            assertEquals(1, reloaded.allCommands().size)
            val cmd = reloaded.allCommands()[0]
            assertNull(cmd.editorAction)
            assertEquals("""Mod+X > Text("【{{date}} ") > Mod+V > Text("】")""", cmd.payload)

            val fixedNow = Instant.parse("2026-12-12T08:00:00Z").toEpochMilli()
            val cand = reloaded.buildCandidate(
                command = cmd,
                nowMillis = fixedNow,
                clipboardText = "SECRET",
                incognito = false,
                zoneId = ZoneId.of("Asia/Shanghai")
            )
            assertNotNull(cand)
            val act = cand!!.action as CommitAction.EditorSequence
            assertEquals(EditorActionStep.Text("【2026-12-12 "), act.sequence.steps[1])
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `symbol trie round-trips custom editor action sequence in quick_symbols yaml`() {
        val seq = EditorActionSequence.parseOrNull("""Mod+X > Text("「") > Mod+V > Text("」")""")!!
        val trie = SymbolTrie(
            entries = listOf(
                OverlaySymbolEntry(
                    key = "w",
                    displayText = SymbolTrie.formatEditorSequenceDisplay(seq),
                    label = "套括号",
                    action = CommitAction.EditorSequence(seq)
                )
            )
        )
        val yaml = trie.serializeQuickSymbolsYaml()
        assertTrue(yaml.contains("""type: "editor_action", sequence:"""))
        val reparsed = SymbolTrie.parseQuickSymbolsYaml(yaml)
        val act = reparsed.collectCandidates("w").first().action
        assertTrue(act is CommitAction.EditorSequence)
        assertEquals(seq, (act as CommitAction.EditorSequence).sequence)
    }

    @Test
    fun `snippet template expander supports cursor placeholder alongside legacy marker`() {
        val fixedNow = Instant.parse("2026-12-12T08:00:00Z").toEpochMilli()
        val exp = SnippetTemplateExpander.expand(
            template = "```kotlin\n// {{date}}\n{{cursor}}\n```",
            nowMillis = fixedNow,
            zoneId = ZoneId.of("Asia/Shanghai")
        )
        assertTrue(exp.hasCursorMarker)
        assertEquals("```kotlin\n// 2026-12-12\n", exp.leftPart)
        assertEquals("\n```", exp.rightPart)
        val action = exp.toCommitAction()
        assertTrue(action is CommitAction.PairedText)
        assertEquals(exp.leftPart, (action as CommitAction.PairedText).left)
        assertEquals(exp.rightPart, action.right)
    }
}
