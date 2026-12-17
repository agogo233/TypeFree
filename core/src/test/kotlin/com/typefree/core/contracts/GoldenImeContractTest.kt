package com.typefree.core.contracts

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.SafeEditorAction
import com.typefree.core.ime.coordinator.SafeSystemTool
import com.typefree.core.ime.enhancer.CjkLatinSpacer
import com.typefree.core.ime.enhancer.CommandScope
import com.typefree.core.ime.enhancer.DdcmdCompatibilityParser
import com.typefree.core.ime.enhancer.DdcmdParseResult
import com.typefree.core.ime.enhancer.DirectCommandActionType
import com.typefree.core.ime.enhancer.QuoteGuideMode
import com.typefree.core.ime.enhancer.QuoteGuideStepResult
import com.typefree.core.ime.enhancer.VModeAndStrokeHelper
import com.typefree.core.ime.policy.DesktopAppCompatPolicy
import com.typefree.core.ime.policy.DesktopHostCategory
import com.typefree.core.ime.profile.SchemaArchetype
import com.typefree.core.ime.profile.SchemaProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.nio.charset.StandardCharsets

/**
 * WP-E3 (Part D): Cross-platform Golden IME typing contract test backed by
 * `/contracts/ime_typing_v1_golden.json`.
 *
 * Anti-cheat invariant: EVERY JSON case MUST enter an explicit assertion branch;
 * unknown domains or skipped cases fail the test immediately (`executedCases == totalCases`).
 */
class GoldenImeContractTest {

    @Test
    fun `every case in ime_typing_v1_golden json executes explicit assertions with zero skips`() {
        val stream = javaClass.getResourceAsStream("/contracts/ime_typing_v1_golden.json")
            ?: error("Missing Golden IME contract resource: /contracts/ime_typing_v1_golden.json")
        val raw = stream.use { String(it.readBytes(), StandardCharsets.UTF_8) }
        val root = JsonParser.parseString(raw).asJsonObject

        assertEquals("typefree.contract.ime_typing.golden.v1", root.get("schema").asString)
        assertEquals(1, root.get("version").asInt)

        val cases = root.getAsJsonArray("cases")
        val totalCases = cases.size()
        assertTrue("Golden contract must define cases, got $totalCases", totalCases >= 40)

        var executedCases = 0
        val domainCounts = LinkedHashMap<String, Int>()
        val policy = DesktopAppCompatPolicy.default()

        for (el in cases) {
            val c = el.asJsonObject
            val id = c.get("id").asString
            val domain = c.get("domain").asString
            domainCounts[domain] = (domainCounts[domain] ?: 0) + 1

            when (domain) {
                "cjk_latin_spacer" -> assertCjkLatinSpacerCase(id, c)
                "v_mode_and_stroke" -> assertVModeCase(id, c)
                "ddcmd_parser" -> assertDdcmdCase(id, c)
                "quote_guide_mode" -> assertQuoteGuideCase(id, c)
                "desktop_app_compat_policy" -> assertCompatPolicyCase(id, c, policy)
                else -> fail("Anti-cheat gate: unknown/unhandled Golden contract domain '$domain' in case '$id'")
            }
            executedCases++
        }

        assertEquals("Anti-cheat gate: executedCases must equal totalCases", totalCases, executedCases)
        assertEquals(
            setOf(
                "cjk_latin_spacer",
                "v_mode_and_stroke",
                "ddcmd_parser",
                "quote_guide_mode",
                "desktop_app_compat_policy"
            ),
            domainCounts.keys
        )
        for ((domain, count) in domainCounts) {
            assertTrue("Domain '$domain' must execute at least 1 case", count > 0)
        }
    }

    private fun assertCjkLatinSpacerCase(id: String, c: JsonObject) {
        val prevStr = c.get("prevChar").asString
        val prevChar = prevStr.firstOrNull()
        val commitText = c.get("commitText").asString
        val expected = c.get("expected").asString
        val actual = CjkLatinSpacer.applyAutoSpacing(prevChar, commitText)
        assertEquals("[$id] CjkLatinSpacer mismatch", expected, actual)
    }

    private fun assertVModeCase(id: String, c: JsonObject) {
        val rawCode = c.get("rawCode").asString
        val isDoublePinyin = c.get("isDoublePinyin").asBoolean
        val expectedFirst = c.get("expectedFirst").asString
        val expectedContains = c.getAsJsonArray("expectedContains").map { it.asString }

        val evaluated = VModeAndStrokeHelper.evaluateVMode(rawCode, isDoublePinyin)
        assertNotNull("[$id] evaluateVMode('$rawCode') returned null", evaluated)
        val texts = evaluated!!.map { it.first }
        assertEquals("[$id] first candidate mismatch (all=$texts)", expectedFirst, texts.first())
        for (needle in expectedContains) {
            assertTrue("[$id] expected '$needle' in $texts", needle in texts)
        }
    }

    private fun assertDdcmdCase(id: String, c: JsonObject) {
        val rawLine = c.get("rawLine").asString
        val expectAccepted = c.get("expectAccepted").asBoolean
        val result = DdcmdCompatibilityParser.parseLine(rawLine, defaultScope = CommandScope.SLASH_GLOBAL)

        if (expectAccepted) {
            assertTrue("[$id] expected Accepted, got $result", result is DdcmdParseResult.Accepted)
            val cmd = (result as DdcmdParseResult.Accepted).command
            val expectedActionType = DirectCommandActionType.valueOf(c.get("expectedActionType").asString)
            assertEquals("[$id] actionType mismatch", expectedActionType, cmd.actionType)
            when (expectedActionType) {
                DirectCommandActionType.OPEN_URL,
                DirectCommandActionType.TEXT_TEMPLATE,
                DirectCommandActionType.OPEN_LOCAL_PATH,
                DirectCommandActionType.LAUNCH_APP -> {
                    assertEquals("[$id] payload mismatch", c.get("expectedPayload").asString, cmd.payload)
                }
                DirectCommandActionType.OPEN_SYSTEM_TOOL -> {
                    assertEquals(
                        "[$id] systemTool mismatch",
                        SafeSystemTool.valueOf(c.get("expectedSystemTool").asString),
                        cmd.systemTool
                    )
                }
                DirectCommandActionType.EDITOR_ACTION -> {
                    assertEquals(
                        "[$id] editorAction mismatch",
                        SafeEditorAction.valueOf(c.get("expectedEditorAction").asString),
                        cmd.editorAction
                    )
                }
                DirectCommandActionType.IME_TOGGLE -> {
                    assertNotNull("[$id] imeToggle must be non-null", cmd.imeToggle)
                }
            }
        } else {
            assertTrue("[$id] expected Rejected, got $result", result is DdcmdParseResult.Rejected)
            val degraded = (result as DdcmdParseResult.Rejected).toSafeDegradedCandidate()
            assertEquals("[$id] rejected candidate commitText must be empty", "", degraded.commitText)
        }
    }

    private fun assertQuoteGuideCase(id: String, c: JsonObject) {
        when (val mode = c.get("mode").asString) {
            "supports_schema" -> {
                val archetype = SchemaArchetype.valueOf(c.get("archetype").asString)
                val profile = when (archetype) {
                    SchemaArchetype.FIXED_YINXING -> SchemaProfile.defaultXiaoheFlypy()
                    SchemaArchetype.FIXED_SHAPECODE -> SchemaProfile.defaultXiaoheFlypy().copy(
                        schemaId = "wubi86",
                        displayName = "五笔86",
                        archetype = SchemaArchetype.FIXED_SHAPECODE
                    )
                    SchemaArchetype.SENTENCE_PINYIN -> SchemaProfile.defaultSentencePinyin("rime_ice")
                    else -> fail("[$id] unsupported archetype '$archetype'") as Nothing
                }
                assertEquals(
                    "[$id] QuoteGuideMode.supportsSchema($archetype)",
                    c.get("expectedSupported").asBoolean,
                    QuoteGuideMode.supportsSchema(profile)
                )
            }
            "sequence" -> {
                val asciiPunct = c.get("asciiPunct").asBoolean
                val fullCodeMap = LinkedHashMap<String, List<String>>()
                if (c.has("fullCodeMap")) {
                    val mapObj = c.getAsJsonObject("fullCodeMap")
                    for (entry in mapObj.entrySet()) {
                        fullCodeMap[entry.key] = entry.value.asJsonArray.map { it.asString }
                    }
                }
                val guide = QuoteGuideMode(fullCodeToCharsMap = fullCodeMap)
                guide.enter()
                var finalStep: QuoteGuideStepResult = QuoteGuideStepResult.Stay
                for (kEl in c.getAsJsonArray("keys")) {
                    val ch = kEl.asString.single()
                    finalStep = guide.onChar(ch, asciiPunct = asciiPunct)
                }
                when (val commitKey = c.get("commitKey").asString) {
                    "NONE" -> Unit
                    "SPACE" -> finalStep = guide.onSpace(asciiPunct = asciiPunct)
                    "ENTER" -> finalStep = guide.onEnter(asciiPunct = asciiPunct)
                    else -> fail("[$id] unknown commitKey '$commitKey'")
                }
                assertTrue("[$id] expected CommitAndExit, got $finalStep", finalStep is QuoteGuideStepResult.CommitAndExit)
                val action = (finalStep as QuoteGuideStepResult.CommitAndExit).action
                val expectedText = c.get("expectedCommitText").asString
                when (val expectedKind = c.get("expectedCommitKind").asString) {
                    "PLAIN_TEXT" -> {
                        assertTrue("[$id] expected PlainText, got $action", action is CommitAction.PlainText)
                        assertEquals("[$id] PlainText mismatch", expectedText, (action as CommitAction.PlainText).text)
                    }
                    "PAIRED_TEXT" -> {
                        assertTrue("[$id] expected PairedText, got $action", action is CommitAction.PairedText)
                        val paired = action as CommitAction.PairedText
                        assertEquals("[$id] PairedText mismatch", expectedText, paired.left + paired.right)
                    }
                    else -> fail("[$id] unknown expectedCommitKind '$expectedKind'")
                }
            }
            else -> fail("[$id] unknown quote_guide_mode test mode '$mode'")
        }
    }

    private fun assertCompatPolicyCase(id: String, c: JsonObject, policy: DesktopAppCompatPolicy) {
        val hostId = c.get("hostId").asString
        val rule = policy.resolve(hostId)
        assertEquals("[$id] category mismatch", DesktopHostCategory.valueOf(c.get("expectedCategory").asString), rule.category)
        assertEquals("[$id] defaultEnglishMode", c.get("expectedDefaultEnglish").asBoolean, rule.defaultEnglishMode)
        assertEquals("[$id] allowAutoBackspaceReedit", c.get("expectedAllowAutoBackspaceReedit").asBoolean, rule.allowAutoBackspaceReedit)
        assertEquals("[$id] allowExplicitReeditShortcut", c.get("expectedAllowExplicitReeditShortcut").asBoolean, rule.allowExplicitReeditShortcut)
        assertEquals("[$id] allowAutoPairPunct", c.get("expectedAllowAutoPairPunct").asBoolean, rule.allowAutoPairPunct)
        assertEquals("[$id] requireConfirmedPairForDoubleDelete", c.get("expectedRequireConfirmedPair").asBoolean, rule.requireConfirmedPairForDoubleDelete)
        assertEquals("[$id] allowAutoSpaceCjkLatin", c.get("expectedAllowAutoSpaceCjkLatin").asBoolean, rule.allowAutoSpaceCjkLatin)
    }
}
