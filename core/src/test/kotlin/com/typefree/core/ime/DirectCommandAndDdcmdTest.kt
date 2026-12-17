package com.typefree.core.ime

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.CoordinatorKeyOutcome
import com.typefree.core.ime.coordinator.CoordinatorModeBadge
import com.typefree.core.ime.coordinator.DirectCommandType
import com.typefree.core.ime.coordinator.RimeCoreSessionPort
import com.typefree.core.ime.coordinator.RimeDecodeFrame
import com.typefree.core.ime.coordinator.SafeEditorAction
import com.typefree.core.ime.coordinator.SafeSystemTool
import com.typefree.core.ime.coordinator.TypeFreeKeyCoordinator
import com.typefree.core.ime.enhancer.CommandScope
import com.typefree.core.ime.enhancer.DdcmdCompatibilityParser
import com.typefree.core.ime.enhancer.DdcmdParseResult
import com.typefree.core.ime.enhancer.DirectCommandActionType
import com.typefree.core.ime.enhancer.DirectCommandEngine
import com.typefree.core.ime.enhancer.DirectCommandSafety
import com.typefree.core.ime.enhancer.SnippetTemplateExpander
import com.typefree.core.ime.enhancer.UserDirectCommand
import com.typefree.core.ime.enhancer.UserDirectCommandRegistry
import com.typefree.core.ime.profile.SchemaArchetype
import com.typefree.core.ime.profile.SchemaProfile
import com.typefree.core.ime.profile.TypeFreeTomlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class DirectCommandAndDdcmdTest {

    private class TrackingRimePort(
        private val table: Map<String, List<Pair<String, String>>>
    ) : RimeCoreSessionPort {
        private val buf = StringBuilder()
        var clearCount: Int = 0
            private set
        val sentChars = ArrayList<Char>()

        override fun sendChar(ch: Char): RimeDecodeFrame {
            sentChars.add(ch)
            buf.append(ch)
            return currentFrame()
        }

        override fun sendBackspace(): RimeDecodeFrame {
            if (buf.isNotEmpty()) buf.deleteCharAt(buf.length - 1)
            return currentFrame()
        }

        override fun selectCandidate(index: Int): Pair<String?, RimeDecodeFrame> {
            val txt = table[buf.toString()]?.getOrNull(index)?.first
            buf.clear()
            return txt to RimeDecodeFrame()
        }

        override fun commitCurrentComposition(): String? = buf.toString().ifEmpty { null }

        override fun clearComposition() {
            clearCount++
            buf.clear()
        }

        override fun currentFrame(maxCandidates: Int): RimeDecodeFrame {
            val raw = buf.toString()
            return RimeDecodeFrame(rawInput = raw, preedit = raw, candidates = table[raw].orEmpty())
        }

        override fun setOption(option: String, value: Boolean) {}
        override fun getOption(option: String): Boolean = false
    }

    // =========================================================================
    // 1. Non-destructive Stage 4b refactor & candidate merge ordering
    // =========================================================================

    @Test
    fun `01_non_destructive_direct_command_never_clears_rime_and_continues_4th_char`() {
        val port = TrackingRimePort(
            mapOf(
                "o" to listOf("哦" to ""),
                "or" to listOf("偶" to ""),
                "orq" to listOf("哦日期词" to ""),
                "orqa" to listOf("哦日期啊" to "", "哦日期爱" to "")
            )
        )
        val coord = TypeFreeKeyCoordinator(
            profile = SchemaProfile.defaultXiaoheFlypy(),
            rimePort = port,
            directCommandEngine = DirectCommandEngine(dateProvider = { LocalDate.of(2026, 12, 11) })
        )
        val clearsBefore = port.clearCount

        coord.onCharKey('o')
        coord.onCharKey('r')
        val orqOut = coord.onCharKey('q') as CoordinatorKeyOutcome.Consumed

        // Must NOT call clearComposition() on direct-command hit
        assertEquals(clearsBefore, port.clearCount)
        // Exact codetable word stays #1, date direct command merged at #2+
        assertEquals("哦日期词", orqOut.ui.candidates[0].commitText)
        assertEquals("2026年12月11日", orqOut.ui.candidates[1].commitText)
        assertTrue(orqOut.ui.isOrqDateActive)

        // Continuing to 4th char seamlessly extends librime composition without dropping keys
        val fourthOut = coord.onCharKey('a') as CoordinatorKeyOutcome.Consumed
        assertEquals("orqa", fourthOut.ui.rawCode)
        assertEquals(listOf("哦日期啊", "哦日期爱"), fourthOut.ui.candidates.map { it.commitText })
        assertEquals(listOf('o', 'r', 'q', 'a'), port.sentChars)
        assertEquals(clearsBefore, port.clearCount)

        // Backspace back to `orq` restores both exact codetable word and direct commands without clear
        val backOut = coord.onBackspace() as CoordinatorKeyOutcome.Consumed
        assertEquals("orq", backOut.ui.rawCode)
        assertEquals("哦日期词", backOut.ui.candidates[0].commitText)
        assertEquals("2026年12月11日", backOut.ui.candidates[1].commitText)
    }

    @Test
    fun `02_direct_command_ranks_first_when_no_exact_codetable_word_exists`() {
        val port = TrackingRimePort(
            mapOf(
                "orq" to listOf("哦日期补全" to "~a")
            )
        )
        val coord = TypeFreeKeyCoordinator(
            profile = SchemaProfile.defaultXiaoheFlypy(),
            rimePort = port,
            directCommandEngine = DirectCommandEngine(dateProvider = { LocalDate.of(2026, 12, 11) })
        )

        for (c in "orq") coord.onCharKey(c)
        val snap = coord.snapshotUi()
        assertEquals("2026年12月11日", snap.candidates[0].commitText)
        assertEquals("2026-12-11", snap.candidates[1].commitText)
    }

    @Test
    fun `03_selecting_direct_command_at_slot_2_executes_command_and_does_not_overwrite_preview`() {
        val port = TrackingRimePort(mapOf("odz" to listOf("哦单字" to "")))
        val coord = TypeFreeKeyCoordinator(
            profile = SchemaProfile.defaultXiaoheFlypy(),
            rimePort = port
        )
        coord.recordCommittedPreview("你好")

        for (c in "odz") coord.onCharKey(c)
        val snap = coord.snapshotUi()
        assertEquals("哦单字", snap.candidates[0].commitText)
        assertEquals("开启单字模式", snap.candidates[1].displayText)

        val picked = coord.selectCandidate(1) as CoordinatorKeyOutcome.Commit
        assertEquals(CommitAction.Command(DirectCommandType.TOGGLE_SINGLE_CHAR_MODE), picked.action)
        assertTrue(coord.singleCharMode)
        assertFalse(picked.feedToAutoLearn)
        assertEquals("你好", coord.lastCommittedPreview)
    }

    // =========================================================================
    // 2. Three-track scopes (FLYPY_DIRECT / SLASH_GLOBAL / SCHEMA_BOUND)
    // =========================================================================

    @Test
    fun `04_flypy_direct_blocked_for_wubi_and_mspy_unless_explicitly_opted_in_via_toml`() {
        val wubiProfile = SchemaProfile(
            schemaId = "wubi86",
            displayName = "五笔86",
            archetype = SchemaArchetype.FIXED_SHAPECODE,
            directCommandsEnabled = true
        )
        val mspyProfile = SchemaProfile.defaultSentencePinyin("double_pinyin_mspy", "微软双拼")
            .copy(directCommandsEnabled = true)

        val port = TrackingRimePort(
            mapOf(
                "orq" to listOf("五笔词" to ""),
                "oqi" to listOf("烁" to "")
            )
        )
        val registry = UserDirectCommandRegistry().apply {
            upsert(
                UserDirectCommand(
                    code = "oqi",
                    label = "小鹤直通",
                    scope = CommandScope.FLYPY_DIRECT,
                    actionType = DirectCommandActionType.TEXT_TEMPLATE,
                    payload = "FLYPY_ONLY"
                ),
                persist = false
            )
        }
        val engine = DirectCommandEngine(userCommandRegistry = registry)

        val wubiCoord = TypeFreeKeyCoordinator(profile = wubiProfile, rimePort = port, directCommandEngine = engine)
        for (c in "orq") wubiCoord.onCharKey(c)
        assertEquals(listOf("五笔词"), wubiCoord.snapshotUi().candidates.map { it.commitText })
        wubiCoord.reset()
        for (c in "oqi") wubiCoord.onCharKey(c)
        assertEquals(listOf("烁"), wubiCoord.snapshotUi().candidates.map { it.commitText })
        wubiCoord.reset()

        val mspyCoord = TypeFreeKeyCoordinator(profile = mspyProfile, rimePort = port, directCommandEngine = engine)
        for (c in "orq") mspyCoord.onCharKey(c)
        assertEquals(listOf("五笔词"), mspyCoord.snapshotUi().candidates.map { it.commitText })
        mspyCoord.reset()

        // Explicit opt-in via typefree.toml `allow_alpha_direct_commands = true` unlocks FLYPY_DIRECT
        val optedIn = TypeFreeTomlParser.parse(
            """
            schema_id = "custom_yx"
            display_name = "自定义音形"
            archetype = "FIXED_YINXING"
            direct_commands_enabled = true
            allow_alpha_direct_commands = true
            """.trimIndent()
        )
        assertTrue(optedIn.allowAlphaDirectCommands)
        assertTrue(TypeFreeTomlParser.serialize(optedIn).contains("allow_alpha_direct_commands = true"))
        val customCoord = TypeFreeKeyCoordinator(profile = optedIn, rimePort = port, directCommandEngine = engine)
        for (c in "oqi") customCoord.onCharKey(c)
        assertTrue(customCoord.snapshotUi().candidates.any { it.commitText == "FLYPY_ONLY" })
    }

    @Test
    fun `05_slash_global_universal_commands_work_on_rime_ice_wubi_and_double_pinyin`() {
        val fixedMillis = Instant.parse("2026-12-11T06:30:15Z").toEpochMilli()
        val fixedDate = LocalDate.of(2026, 12, 11)
        val schemas = listOf(
            SchemaProfile.defaultSentencePinyin("rime_ice", "雾凇拼音"),
            SchemaProfile.defaultSentencePinyin("double_pinyin_mspy", "微软双拼"),
            SchemaProfile("wubi86", "五笔86", SchemaArchetype.FIXED_SHAPECODE, directCommandsEnabled = false),
            SchemaProfile.defaultXiaoheFlypy()
        )

        for (schema in schemas) {
            val port = TrackingRimePort(emptyMap())
            val engine = DirectCommandEngine(
                reverseLookupMap = mapOf("烁" to listOf("oqiy")),
                clipboardReader = { "烁" },
                zoneId = ZoneId.of("Asia/Shanghai"),
                dateProvider = { fixedDate }
            )
            val coord = TypeFreeKeyCoordinator(profile = schema, rimePort = port, directCommandEngine = engine)

            // /rq with `-`/`=` and Left/Right day offset stepping
            coord.onCharKey('/', fixedMillis)
            coord.onCharKey('r', fixedMillis)
            val rq = coord.onCharKey('q', fixedMillis) as CoordinatorKeyOutcome.Consumed
            assertTrue("${schema.schemaId} /rq must mark isOrqDateActive", rq.ui.isOrqDateActive)
            assertEquals("2026年12月11日", rq.ui.candidates[0].commitText)
            assertTrue(rq.ui.candidates.any { it.codeHint == "农历" })

            val plusOne = coord.onCharKey('=', fixedMillis) as CoordinatorKeyOutcome.Consumed
            assertEquals(1, plusOne.ui.orqDateOffsetDays)
            assertEquals("2026年12月12日", plusOne.ui.candidates[0].commitText)

            val minusTwoViaLeft = coord.onMoveCursor(left = true, nowMillis = fixedMillis) as CoordinatorKeyOutcome.Consumed
            assertEquals(0, minusTwoViaLeft.ui.orqDateOffsetDays)
            val minusOneViaDash = coord.onCharKey('-', fixedMillis) as CoordinatorKeyOutcome.Consumed
            assertEquals(-1, minusOneViaDash.ui.orqDateOffsetDays)
            assertEquals("2026年12月10日", minusOneViaDash.ui.candidates[0].commitText)
            coord.reset()

            // /nl lunar
            for (c in "/nl") coord.onCharKey(c, fixedMillis)
            assertTrue(coord.snapshotUi(fixedMillis).candidates.first().commitText.contains("年"))
            coord.reset()

            // /sj time + unix timestamp
            for (c in "/sj") coord.onCharKey(c, fixedMillis)
            val sjTexts = coord.snapshotUi(fixedMillis).candidates.map { it.commitText }
            assertEquals("14:30", sjTexts[0])
            assertEquals((fixedMillis / 1000L).toString(), sjTexts[2])
            coord.reset()

            // /fi clipboard reverse lookup
            for (c in "/fi") coord.onCharKey(c, fixedMillis)
            val fiSnap = coord.snapshotUi(fixedMillis)
            assertEquals(CoordinatorModeBadge.REVERSE_LOOKUP, fiSnap.badge)
            assertTrue(fiSnap.candidates[0].displayText.contains("烁: oqiy"))
            val fiPick = coord.selectCandidate(0, fixedMillis) as CoordinatorKeyOutcome.Commit
            assertEquals("oqiy", (fiPick.action as CommitAction.CopyToClipboard).text)

            // /dz toggles singleCharMode
            assertFalse(coord.singleCharMode)
            for (c in "/dz") coord.onCharKey(c, fixedMillis)
            val dzPick = coord.selectCandidate(0, fixedMillis) as CoordinatorKeyOutcome.Commit
            assertEquals(CommitAction.Command(DirectCommandType.TOGGLE_SINGLE_CHAR_MODE), dzPick.action)
            assertTrue(coord.singleCharMode)

            // /ai opens Ask AI panel
            for (c in "/ai") coord.onCharKey(c, fixedMillis)
            val aiPick = coord.selectCandidate(0, fixedMillis) as CoordinatorKeyOutcome.Commit
            assertEquals(CommitAction.Command(DirectCommandType.OPEN_ASK_AI), aiPick.action)

            // /jc triggers quick add word
            for (c in "/jc") coord.onCharKey(c, fixedMillis)
            val jcPick = coord.selectCandidate(0, fixedMillis) as CoordinatorKeyOutcome.Commit
            assertEquals(CommitAction.Command(DirectCommandType.OPEN_QUICK_ADD_WORD), jcPick.action)
        }
    }

    @Test
    fun `06_schema_bound_command_only_fires_on_bound_schema`() {
        val registry = UserDirectCommandRegistry().apply {
            upsert(
                UserDirectCommand(
                    code = "wbdoc",
                    label = "五笔笔记",
                    scope = CommandScope.SCHEMA_BOUND,
                    actionType = DirectCommandActionType.TEXT_TEMPLATE,
                    payload = "WUBI_NOTE",
                    boundSchemaId = "wubi86"
                ),
                persist = false
            )
        }
        val port = TrackingRimePort(emptyMap())
        val engine = DirectCommandEngine(userCommandRegistry = registry)

        val wubiCoord = TypeFreeKeyCoordinator(
            profile = SchemaProfile("wubi86", "五笔86", SchemaArchetype.FIXED_SHAPECODE, maxCodeLength = 0, directCommandsEnabled = false),
            rimePort = port,
            directCommandEngine = engine
        )
        for (c in "wbdoc") wubiCoord.onCharKey(c)
        assertEquals(listOf("WUBI_NOTE"), wubiCoord.snapshotUi().candidates.map { it.commitText })

        val rimeIceCoord = TypeFreeKeyCoordinator(
            profile = SchemaProfile.defaultSentencePinyin("rime_ice"),
            rimePort = port,
            directCommandEngine = engine
        )
        for (c in "wbdoc") rimeIceCoord.onCharKey(c)
        assertTrue(rimeIceCoord.snapshotUi().candidates.isEmpty())
    }

    @Test
    fun `07_user_direct_command_registry_yaml_persistence_roundtrip_and_safety_filter`() {
        val tmpDir = Files.createTempDirectory("direct_cmds_reg_").toFile()
        try {
            val reg = UserDirectCommandRegistry(tmpDir)
            assertTrue(
                reg.upsert(
                    UserDirectCommand(
                        code = "/gh",
                        label = "GitHub 搜索",
                        scope = CommandScope.SLASH_GLOBAL,
                        actionType = DirectCommandActionType.OPEN_URL,
                        payload = "https://github.com/search?q={{clipboard_or_last}}"
                    )
                )
            )
            assertTrue(
                reg.upsert(
                    UserDirectCommand(
                        code = "jsq",
                        label = "计算器",
                        scope = CommandScope.SLASH_GLOBAL,
                        actionType = DirectCommandActionType.OPEN_SYSTEM_TOOL,
                        systemTool = SafeSystemTool.CALCULATOR
                    )
                )
            )
            assertTrue(
                reg.upsert(
                    UserDirectCommand(
                        code = "end",
                        label = "行尾",
                        scope = CommandScope.SLASH_GLOBAL,
                        actionType = DirectCommandActionType.EDITOR_ACTION,
                        editorAction = SafeEditorAction.END
                    )
                )
            )
            // Unsafe command must be rejected on upsert
            assertFalse(
                reg.upsert(
                    UserDirectCommand(
                        code = "bad",
                        label = "恶意",
                        scope = CommandScope.SLASH_GLOBAL,
                        actionType = DirectCommandActionType.OPEN_LOCAL_PATH,
                        payload = "/tmp/pwn.sh"
                    )
                )
            )

            val yamlFile = File(tmpDir, UserDirectCommandRegistry.FILE_NAME)
            assertTrue(yamlFile.isFile)
            val reloaded = UserDirectCommandRegistry(tmpDir)
            assertEquals(3, reloaded.allCommands().size)
            assertEquals("gh", reloaded.allCommands()[0].code)
            assertEquals(SafeSystemTool.CALCULATOR, reloaded.allCommands()[1].systemTool)
            assertEquals(SafeEditorAction.END, reloaded.allCommands()[2].editorAction)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    // =========================================================================
    // 3. 15+ Duoduo `$ddcmd` legal translations & malicious injection defenses
    // =========================================================================

    @Test
    fun `08_ddcmd_unescape_handles_duoduo_char_escapes_without_regex_capture_confusion`() {
        assertEquals("a,b(c)", DdcmdCompatibilityParser.unescapeDdcmd("a\\1b\\2c\\3"))
        assertEquals("C:\\Users\\demo\\notes.txt", DdcmdCompatibilityParser.unescapeDdcmd("C:\\\\\\Users\\\\\\demo\\\\\\notes.txt"))
        // `\\\` followed by `1` must yield `\1` literally, NOT `,`
        assertEquals("\\1", DdcmdCompatibilityParser.unescapeDdcmd("\\\\\\1"))
    }

    @Test
    fun `09_ddcmd_https_url_with_last0_translates_and_url_encodes_safely`() {
        val res = DdcmdCompatibilityParser.parseLine(
            "\$ddcmd(run(https://www.baidu.com/s?wd=<last.0>&ie=utf-8),百度搜索)\tobd"
        )
        assertTrue(res is DdcmdParseResult.Accepted)
        val cmd = (res as DdcmdParseResult.Accepted).command
        assertEquals("obd", cmd.code)
        assertEquals("百度搜索", cmd.label)
        assertEquals(DirectCommandActionType.OPEN_URL, cmd.actionType)
        assertEquals("https://www.baidu.com/s?wd={{clipboard_or_last}}&ie=utf-8", cmd.payload)

        val expandedUrl = DirectCommandSafety.expandUrlTemplate(
            urlTemplate = cmd.payload,
            clipboardText = "小鹤 音形&测试"
        )
        assertNotNull(expandedUrl)
        assertTrue(expandedUrl!!.startsWith("https://www.baidu.com/s?wd="))
        assertFalse(expandedUrl.contains("小鹤 音形"))
        assertTrue(expandedUrl.contains("%26"))
    }

    @Test
    fun `10_ddcmd_http_url_accepted`() {
        val res = DdcmdCompatibilityParser.parseLine(
            "\$ddcmd(run(http://localhost:8080/search?q=<last.0>),本地搜索)\tlsearch"
        )
        assertTrue(res is DdcmdParseResult.Accepted)
        assertEquals(DirectCommandActionType.OPEN_URL, (res as DdcmdParseResult.Accepted).command.actionType)
    }

    @Test
    fun `11_ddcmd_calc_exe_maps_to_preset_calculator_tool`() {
        val res = DdcmdCompatibilityParser.parseLine("\$ddcmd(run(calc.exe),计算器)\tojsq")
        assertTrue(res is DdcmdParseResult.Accepted)
        val cmd = (res as DdcmdParseResult.Accepted).command
        assertEquals(DirectCommandActionType.OPEN_SYSTEM_TOOL, cmd.actionType)
        assertEquals(SafeSystemTool.CALCULATOR, cmd.systemTool)
    }

    @Test
    fun `12_ddcmd_notepad_exe_maps_to_preset_text_editor_tool`() {
        val res = DdcmdCompatibilityParser.parseLine("\$ddcmd(run(notepad.exe),记事本)\tojsb")
        assertTrue(res is DdcmdParseResult.Accepted)
        val cmd = (res as DdcmdParseResult.Accepted).command
        assertEquals(DirectCommandActionType.OPEN_SYSTEM_TOOL, cmd.actionType)
        assertEquals(SafeSystemTool.TEXT_EDITOR, cmd.systemTool)
    }

    @Test
    fun `13_ddcmd_allowlisted_local_files_and_directories_accepted`() {
        val validCases = listOf(
            "\$ddcmd(run(/Users/demo/notes.txt),TXT笔记)\tntxt",
            "\$ddcmd(run(/Users/demo/config.yaml),YAML配置)\tnyaml",
            "\$ddcmd(run(/Users/demo/config.yml),YML配置)\tnyml",
            "\$ddcmd(run(/Users/demo/README.md),文档)\tnmd",
            "\$ddcmd(run(/Users/demo/data.json),JSON)\tnjson",
            "\$ddcmd(run(/Users/demo/table.csv),表格)\tncsv",
            "\$ddcmd(run(/Users/demo/typefree.toml),TOML)\tntoml",
            "\$ddcmd(run(/Users/demo/Documents/),文档目录)\tndir",
            "\$ddcmd(run(C:\\\\\\Users\\\\\\demo\\\\\\notes.md),Win文档)\tnwin"
        )
        for (line in validCases) {
            val res = DdcmdCompatibilityParser.parseLine(line)
            assertTrue("Expected Accepted for $line, got $res", res is DdcmdParseResult.Accepted)
            assertEquals(DirectCommandActionType.OPEN_LOCAL_PATH, (res as DdcmdParseResult.Accepted).command.actionType)
        }
    }

    @Test
    fun `14_ddcmd_date_time_last_macros_translate_to_text_template`() {
        val fixedMillis = Instant.parse("2026-12-11T06:05:09Z").toEpochMilli()
        val res = DdcmdCompatibilityParser.parseLine(
            "\$ddcmd(<date.yyyy>-<date.MM>-<date.dd> <time.hh>:<time.mm> <last.1>,时间戳前缀)\tts"
        )
        assertTrue(res is DdcmdParseResult.Accepted)
        val cmd = (res as DdcmdParseResult.Accepted).command
        assertEquals(DirectCommandActionType.TEXT_TEMPLATE, cmd.actionType)

        val expanded = SnippetTemplateExpander.expand(
            template = cmd.payload,
            nowMillis = fixedMillis,
            zoneId = ZoneId.of("Asia/Shanghai"),
            lastCommittedText = "日报"
        )
        assertEquals("2026-12-11 14:05 日报", expanded.text)
    }

    @Test
    fun `15_ddcmd_keyboard_safe_editor_actions_translate_correctly`() {
        val cases = listOf(
            "\$ddcmd(keyboard(<35>),移至行尾)\tkend" to SafeEditorAction.END,
            "\$ddcmd(keyboard(<13>),回车)\tkent" to SafeEditorAction.ENTER,
            "\$ddcmd(keyboard(<9>),制表符)\tktab" to SafeEditorAction.TAB
        )
        for ((line, expected) in cases) {
            val res = DdcmdCompatibilityParser.parseLine(line)
            assertTrue(res is DdcmdParseResult.Accepted)
            val cmd = (res as DdcmdParseResult.Accepted).command
            assertEquals(DirectCommandActionType.EDITOR_ACTION, cmd.actionType)
            assertEquals(expected, cmd.editorAction)
        }
    }

    @Test
    fun `16_ddcmd_rejects_non_http_url_schemes_file_javascript_cmd`() {
        val badUrls = listOf(
            "\$ddcmd(run(file:///etc/passwd),读文件)\tbad1",
            "\$ddcmd(run(javascript:alert(1)),XSS)\tbad2",
            "\$ddcmd(run(cmd:whoami),CMD协议)\tbad3",
            "\$ddcmd(run(data:text/html,hi),DATA协议)\tbad4"
        )
        for (line in badUrls) {
            val res = DdcmdCompatibilityParser.parseLine(line)
            assertTrue("Must reject non-HTTP(S) URI: $line", res is DdcmdParseResult.Rejected)
            val degraded = (res as DdcmdParseResult.Rejected).toSafeDegradedCandidate()
            assertEquals(CommitAction.PlainText(""), degraded.action)
        }
    }

    @Test
    fun `17_ddcmd_rejects_all_executable_extensions`() {
        val badExecutables = listOf(
            "\$ddcmd(run(C:\\\\\\Tools\\\\\\dropper.exe),木马)\te1",
            "\$ddcmd(run(C:\\\\\\Tools\\\\\\run.bat),批处理)\te2",
            "\$ddcmd(run(C:\\\\\\Tools\\\\\\run.cmd),CMD脚本)\te3",
            "\$ddcmd(run(C:\\\\\\Tools\\\\\\evil.ps1),PS脚本)\te4",
            "\$ddcmd(run(/tmp/pwn.sh),Shell脚本)\te5",
            "\$ddcmd(run(/tmp/launch.command),Mac命令)\te6",
            "\$ddcmd(run(/Applications/Terminal.app),App包)\te7",
            "\$ddcmd(run(/Applications/Terminal.app/Contents/Info.plist),App内部)\te8"
        )
        for (line in badExecutables) {
            val res = DdcmdCompatibilityParser.parseLine(line)
            assertTrue("Must reject executable: $line", res is DdcmdParseResult.Rejected)
        }
    }

    @Test
    fun `18_ddcmd_rejects_shell_metacharacters_in_paths_tools_and_urls`() {
        val injections = listOf(
            "\$ddcmd(run(/tmp/notes.txt;rm -rf /),分号注入)\ti1",
            "\$ddcmd(run(/tmp/notes.txt && whoami),双与注入)\ti2",
            "\$ddcmd(run(/tmp/notes.txt | sh),管道注入)\ti3",
            "\$ddcmd(run(/tmp/`id`.txt),反引号注入)\ti4",
            "\$ddcmd(run(/tmp/\$(whoami).txt),美元括号注入)\ti5",
            "\$ddcmd(run(calc.exe && whoami),计算器注入)\ti6",
            "\$ddcmd(run(notepad.exe; id),记事本注入)\ti7",
            "\$ddcmd(run(https://example.com;rm -rf /),URL分号注入)\ti8",
            "\$ddcmd(run(https://example.com/\$(id)),URL子命令注入)\ti9",
            "\$ddcmd(run(https://example.com/`id`),URL反引号注入)\ti10",
            "\$ddcmd(keyboard(<35>;id),键盘注入)\ti11"
        )
        for (line in injections) {
            val res = DdcmdCompatibilityParser.parseLine(line)
            assertTrue("Must reject shell metacharacter injection: $line", res is DdcmdParseResult.Rejected)
        }
    }

    @Test
    fun `19_ddcmd_rejects_disallowed_file_types_and_bare_commands`() {
        val rejected = listOf(
            "\$ddcmd(run(/tmp/report.pdf),PDF)\tr1",
            "\$ddcmd(run(/tmp/script.py),Python)\tr2",
            "\$ddcmd(run(bash),裸bash)\tr3",
            "\$ddcmd(run(powershell),裸PS)\tr4",
            "\$ddcmd(shell(ls -la),直接Shell)\tr5"
        )
        for (line in rejected) {
            val res = DdcmdCompatibilityParser.parseLine(line)
            assertTrue("Must reject: $line", res is DdcmdParseResult.Rejected)
        }
    }

    @Test
    fun `20_ddcmd_escaped_commas_and_parens_inside_label_and_template`() {
        val res = DdcmdCompatibilityParser.parseLine(
            "\$ddcmd(Hello\\1 world\\2ok\\3,问候\\1带括号\\2示例\\3)\thi"
        )
        assertTrue(res is DdcmdParseResult.Accepted)
        val cmd = (res as DdcmdParseResult.Accepted).command
        assertEquals("Hello, world(ok)", cmd.payload)
        assertEquals("问候,带括号(示例)", cmd.label)
    }

    @Test
    fun `21_ddcmd_url_expand_returns_null_on_unsafe_template`() {
        assertNull(DirectCommandSafety.expandUrlTemplate("file:///etc/passwd", "abc"))
        assertNull(DirectCommandSafety.expandUrlTemplate("https://a.com && calc", "abc"))
    }

    @Test
    fun `22_oai_routes_to_open_ask_ai`() {
        val engine = DirectCommandEngine(activeSchemaIdProvider = { "flypy" })
        val cands = engine.evaluate("oai")
        assertEquals(1, cands.size)
        assertEquals(CommitAction.Command(DirectCommandType.OPEN_ASK_AI), cands[0].action)
        assertTrue(cands[0].displayText.contains("问 AI"))
    }

    @Test
    fun `23_launch_app_safety_allows_desktop_apps_and_blocks_interpreters_and_scripts`() {
        assertTrue(DirectCommandSafety.isSafeAppTarget("C:\\Program Files\\WeChat\\WeChat.exe"))
        assertTrue(DirectCommandSafety.isSafeAppTarget("/Applications/Visual Studio Code.app"))

        val blocked = listOf(
            "C:\\Windows\\System32\\cmd.exe",
            "C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe",
            "C:\\Program Files\\PowerShell\\7\\pwsh.exe",
            "C:\\Windows\\System32\\wscript.exe",
            "C:\\Windows\\System32\\mshta.exe",
            "C:\\Windows\\System32\\rundll32.exe",
            "C:\\Tools\\run.bat",
            "C:\\Tools\\script.ps1",
            "\\\\server\\share\\app.exe",
            "C:\\Tools\\app.exe && whoami",
            "WeChat.exe",
            "/bin/bash",
            "/usr/bin/osascript"
        )
        for (bad in blocked) {
            assertFalse("Must reject unsafe app target: $bad", DirectCommandSafety.isSafeAppTarget(bad))
        }
    }

    @Test
    fun `24_registry_hot_reloads_on_disk_edit_and_migrates_legacy_fallback`() {
        val rootDir = Files.createTempDirectory("dc_primary_").toFile()
        val legacyDir = Files.createTempDirectory("dc_legacy_").toFile()
        try {
            // 1. Legacy fallback load
            val legacyYaml = File(legacyDir, UserDirectCommandRegistry.FILE_NAME)
            legacyYaml.writeText(
                """
                version: 1
                commands:
                  - code: "wx"
                    label: "微信"
                    scope: "SLASH_GLOBAL"
                    action_type: "LAUNCH_APP"
                    payload: "C:\\Program Files\\Tencent\\WeChat\\WeChat.exe"
                    enabled: true
                """.trimIndent(),
                Charsets.UTF_8
            )
            val reg = UserDirectCommandRegistry(userDataDir = rootDir, legacyFallbackDir = legacyDir)
            val initial = reg.matchSlashCommands("wx", "rime_ice")
            assertEquals(1, initial.size)
            assertEquals(DirectCommandActionType.LAUNCH_APP, initial[0].actionType)

            // 2. Saving writes to primary rootDir
            assertTrue(
                reg.upsert(
                    UserDirectCommand(
                        code = "bd",
                        label = "百度",
                        scope = CommandScope.SLASH_GLOBAL,
                        actionType = DirectCommandActionType.OPEN_URL,
                        payload = "https://www.baidu.com/s?wd={{clipboard_or_last}}"
                    )
                )
            )
            val primaryYaml = File(rootDir, UserDirectCommandRegistry.FILE_NAME)
            assertTrue(primaryYaml.isFile)

            // 3. External edit to primaryYaml hot-reloads without constructing a new registry
            val edited = primaryYaml.readText(Charsets.UTF_8) + "\n" +
                "  - code: \"gh\"\n" +
                "    label: \"GitHub\"\n" +
                "    scope: \"SLASH_GLOBAL\"\n" +
                "    action_type: \"OPEN_URL\"\n" +
                "    payload: \"https://github.com\"\n" +
                "    enabled: true\n"
            primaryYaml.writeText(edited, Charsets.UTF_8)
            primaryYaml.setLastModified(System.currentTimeMillis() + 5_000L)
            assertTrue(reg.reloadIfModified(minIntervalMs = 0L))
            val hotMatches = reg.matchSlashCommands("gh", "rime_ice")
            assertEquals(1, hotMatches.size)
            assertEquals("GitHub", hotMatches[0].label)
        } finally {
            rootDir.deleteRecursively()
            legacyDir.deleteRecursively()
        }
    }

    @Test
    fun `25_same_code_supports_multiple_candidates_and_independent_id_crud`() {
        val tmpDir = Files.createTempDirectory("dc_multi_").toFile()
        try {
            val reg = UserDirectCommandRegistry(tmpDir)
            assertTrue(
                reg.upsert(
                    UserDirectCommand(
                        id = "go-baidu",
                        code = "go",
                        label = "百度搜索",
                        scope = CommandScope.SLASH_GLOBAL,
                        actionType = DirectCommandActionType.OPEN_URL,
                        payload = "https://www.baidu.com/s?wd={{clipboard_or_last}}"
                    )
                )
            )
            assertTrue(
                reg.upsert(
                    UserDirectCommand(
                        id = "go-github",
                        code = "go",
                        label = "GitHub",
                        scope = CommandScope.SLASH_GLOBAL,
                        actionType = DirectCommandActionType.OPEN_URL,
                        payload = "https://github.com"
                    )
                )
            )
            assertTrue(
                reg.upsert(
                    UserDirectCommand(
                        id = "go-end",
                        code = "go",
                        label = "跳至行尾",
                        scope = CommandScope.SLASH_GLOBAL,
                        actionType = DirectCommandActionType.EDITOR_ACTION,
                        editorAction = SafeEditorAction.END
                    )
                )
            )

            // Same code `/go` yields all 3 candidates in insertion order
            val matched = reg.matchSlashCommands("go", "rime_ice")
            assertEquals(listOf("百度搜索", "GitHub", "跳至行尾"), matched.map { it.label })

            // Round-trip through YAML preserves all 3 distinct IDs
            val reloaded = UserDirectCommandRegistry(tmpDir)
            assertEquals(listOf("go-baidu", "go-github", "go-end"), reloaded.matchSlashCommands("go", "rime_ice").map { it.id })

            // Removing one by ID preserves the remaining two under the same code
            assertTrue(reloaded.removeById("go-github"))
            assertEquals(listOf("百度搜索", "跳至行尾"), reloaded.matchSlashCommands("go", "rime_ice").map { it.label })
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun `26_cmd_multiline_text_template_unescapes_crlf_and_preserves_leading_spaces`() {
        val rawLine = "\$cmd(\u3000\u3000\u3000静夜思·李白\\r\\n床前明月光，疑是地上霜。\\r\\n举头望明月，低头思故乡。\\r\\n,『静夜思』)\tjysi"
        val parsed = DdcmdCompatibilityParser.parseLine(
            rawLine = rawLine,
            defaultScope = CommandScope.SCHEMA_BOUND,
            boundSchemaId = "flypy"
        ) as DdcmdParseResult.Accepted
        val cmd = parsed.command
        assertEquals("jysi", cmd.code)
        assertEquals("『静夜思』", cmd.label)
        assertEquals(DirectCommandActionType.TEXT_TEMPLATE, cmd.actionType)
        assertEquals(CommandScope.SCHEMA_BOUND, cmd.scope)
        assertEquals("flypy", cmd.boundSchemaId)
        val expectedPoem = "\u3000\u3000\u3000静夜思·李白\n床前明月光，疑是地上霜。\n举头望明月，低头思故乡。\n"
        assertEquals(expectedPoem, cmd.payload)
        assertFalse("Must not contain CR", cmd.payload.contains('\r'))
        assertFalse("Must not contain literal \\r\\n", cmd.payload.contains("\\r\\n"))

        // Leading ASCII spaces & escaped literal `\\n` / `\\\n` are preserved accurately
        val asciiSpaceParsed = DdcmdCompatibilityParser.tryParseCmdPhraseInput(
            rawWord = "\$cmd(   Line 1\\n  Line 2 with \\\\n literal,缩进示例)",
            rawCode = "sjxl",
            defaultScope = CommandScope.SCHEMA_BOUND,
            boundSchemaId = "flypy"
        ) as DdcmdParseResult.Accepted
        assertEquals("   Line 1\n  Line 2 with \\n literal", asciiSpaceParsed.command.payload)
        assertEquals("sjxl", asciiSpaceParsed.command.code)

        // Full tab-separated paste into Add-Word box auto-extracts code
        val tabPaste = DdcmdCompatibilityParser.tryParseCmdPhraseInput(
            rawWord = rawLine,
            rawCode = "",
            defaultScope = CommandScope.SCHEMA_BOUND,
            boundSchemaId = "flypy"
        ) as DdcmdParseResult.Accepted
        assertEquals("jysi", tabPaste.command.code)
        assertEquals(expectedPoem, tabPaste.command.payload)

        // Ordinary phrases return null (stay on standard phrase path)
        assertEquals(null, DdcmdCompatibilityParser.tryParseCmdPhraseInput("静夜思 李白", "jysi"))

        // Round-trip through UserDirectCommandRegistry YAML preserves leading spaces & real newlines
        val tmpDir = Files.createTempDirectory("dc_poem_").toFile()
        try {
            val reg = UserDirectCommandRegistry(tmpDir)
            assertTrue(reg.upsert(cmd, persist = true))
            val reloaded = UserDirectCommandRegistry(tmpDir)
            val matched = reloaded.matchAlphaDirect("jysi", "flypy", allowAlphaDirectCommands = false)
            assertEquals(1, matched.size)
            assertEquals(expectedPoem, matched[0].payload)
            val cand = reloaded.buildCandidate(matched[0])
            assertEquals("『静夜思』", cand?.displayText)
            assertEquals(expectedPoem, cand?.commitText)
        } finally {
            tmpDir.deleteRecursively()
        }

        // ContextTriggerDictManager 5-segment $cmd also unescapes `\r\n` and preserves leading spaces
        val ctxRule = com.typefree.core.ime.enhancer.ContextTriggerDictManager.tryParseContextTriggerRule(
            "李白&\$cmd(\u3000\u3000静夜思\\r\\n床前明月光,『静夜思』)&jysi&1&1"
        )
        assertEquals("\u3000\u3000静夜思\n床前明月光", ctxRule?.targets?.firstOrNull()?.commitText)
        assertEquals("『静夜思』", ctxRule?.targets?.firstOrNull()?.displayLabel)
    }

    @Test
    fun `27_direct_command_safety_regex_is_android_icu_compatible`() {
        // Android ART ICU rejects unescaped literal `}` (e.g. `}}` instead of `\}\\}`).
        // Verify DirectCommandSafety placeholder stripping works and source regexes escape literal `}`.
        assertTrue(DirectCommandSafety.isSafeHttpUrl("https://example.com/q={{last}}"))
        assertFalse(DirectCommandSafety.isSafeHttpUrl("https://example.com/q={{last}};rm -rf /"))
        val srcFile = listOf(
            File("src/main/kotlin/com/typefree/core/ime/enhancer/UserDirectCommandRegistry.kt"),
            File("core-oss/src/main/kotlin/com/typefree/core/ime/enhancer/UserDirectCommandRegistry.kt")
        ).firstOrNull { it.isFile }
        if (srcFile != null) {
            val content = srcFile.readText()
            assertFalse(
                "TEMPLATE_PLACEHOLDER_REGEX must escape closing braces for Android ICU",
                content.contains("""Regex("\\{\\{[a-zA-Z0-9_]+}}")""")
            )
            assertTrue(
                "TEMPLATE_PLACEHOLDER_REGEX must use escaped \\}\\}",
                content.contains("""Regex("\\{\\{[a-zA-Z0-9_]+\\}\\}")""")
            )
        }
    }
}
