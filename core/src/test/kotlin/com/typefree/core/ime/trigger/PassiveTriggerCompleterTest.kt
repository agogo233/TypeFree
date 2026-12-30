package com.typefree.core.ime.trigger

import com.typefree.core.context.RawPersonalSnippetInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PassiveTriggerCompleterTest {

    @Test
    fun emailDomain_triggersOnValidAccountAndNarrowsCaseInsensitively() {
        val snippets = listOf(
            RawPersonalSnippetInput(
                id = "work-mail",
                title = "工作邮箱",
                content = "deng@mycompany.cn"
            )
        )

        // 1. zhangsan@ -> own domain prioritized first, followed by built-in domains
        val initial = PassiveTriggerCompleter.evaluate(
            contextBeforeCursor = "zhangsan@",
            personalSnippets = snippets
        )
        assertNotNull(initial)
        assertEquals(PassiveTriggerRuleKind.EMAIL_DOMAIN, initial!!.ruleKind)
        assertEquals("", initial.filterPrefix)
        assertEquals(0, initial.replacePrefixLength)
        assertEquals("mycompany.cn", initial.candidates.first().commitText)
        assertTrue(initial.candidates.any { it.commitText == "gmail.com" })
        assertTrue(initial.candidates.any { it.commitText == "qq.com" })
        assertTrue(initial.candidates.any { it.commitText == "163.com" })

        // 2. Continue typing uppercase 'G' -> narrows to gmail.com with replacePrefixLength = 1
        val narrowedUpper = PassiveTriggerCompleter.evaluate(
            contextBeforeCursor = "zhangsan@G",
            personalSnippets = snippets
        )
        assertNotNull(narrowedUpper)
        assertEquals("G", narrowedUpper!!.filterPrefix)
        assertEquals(1, narrowedUpper.replacePrefixLength)
        assertEquals("gmail.com", narrowedUpper.candidates.first().commitText)
        // Applying replacement yields exact normalized "zhangsan@gmail.com" (no "zhangsan@Ggmail.com")
        val adopted = applyCandidate("zhangsan@G", narrowedUpper.candidates.first())
        assertEquals("zhangsan@gmail.com", adopted)

        // 3. Numeric narrowing: zhangsan@1 -> narrows to 163.com, 126.com, 139.com
        val narrowedDigit = PassiveTriggerCompleter.evaluate(
            contextBeforeCursor = "zhangsan@1",
            personalSnippets = snippets
        )
        assertNotNull(narrowedDigit)
        assertEquals(1, narrowedDigit!!.replacePrefixLength)
        assertEquals(
            listOf("163.com", "126.com", "139.com"),
            narrowedDigit.candidates.map { it.commitText }
        )
        assertEquals("zhangsan@163.com", applyCandidate("zhangsan@1", narrowedDigit.candidates.first()))

        // 4. Once domain is fully typed verbatim ("zhangsan@163.com"), popup auto-dismisses
        val completed = PassiveTriggerCompleter.evaluate(
            contextBeforeCursor = "zhangsan@163.com",
            personalSnippets = snippets
        )
        assertNull(completed)
    }

    @Test
    fun emailDomain_zeroPopupOnChatMentionsCodeAnnotationsAndInvalidAt() {
        val falsePositiveCases = listOf(
            "@",
            "你好 @",
            "@all",
            "@all ",
            "@Override",
            "    @Override",
            "@@",
            "zhangsan@@",
            "...@",
            "a@b@c",
            "zhangsan@163.com "
        )
        for (ctx in falsePositiveCases) {
            assertNull(
                "Expected 0 popup for context: '$ctx'",
                PassiveTriggerCompleter.evaluate(contextBeforeCursor = ctx)
            )
        }
    }

    @Test
    fun urlDomain_triggersOnExplicitSchemeOrWwwAndZeroPopupOnProseDecimalsOrCode() {
        // Negative cases: prose periods, decimals, code member access MUST produce 0 popup
        val negativeCases = listOf(
            "Hello.",
            "Hello. World",
            "3.14",
            "price is 3.14",
            "user.name",
            "System.out.",
            "obj.foo"
        )
        for (ctx in negativeCases) {
            assertNull(
                "Expected 0 popup for non-URL context: '$ctx'",
                PassiveTriggerCompleter.evaluate(contextBeforeCursor = ctx, isUriField = false)
            )
        }

        // Positive 1: https://www.g -> narrows to google.com, github.com, gitee.com
        val wwwG = PassiveTriggerCompleter.evaluate(contextBeforeCursor = "https://www.g")
        assertNotNull(wwwG)
        assertEquals(PassiveTriggerRuleKind.URL_DOMAIN, wwwG!!.ruleKind)
        assertEquals("g", wwwG.filterPrefix)
        assertEquals(1, wwwG.replacePrefixLength)
        assertTrue(wwwG.candidates.any { it.commitText == "google.com" })
        assertTrue(wwwG.candidates.any { it.commitText == "github.com" })
        val pickedGoogle = wwwG.candidates.first { it.commitText == "google.com" }
        assertEquals("https://www.google.com", applyCandidate("https://www.g", pickedGoogle))

        // Positive 2: https://github. -> suggests TLD suffixes com / cn / org / net / io
        val githubDot = PassiveTriggerCompleter.evaluate(contextBeforeCursor = "https://github.")
        assertNotNull(githubDot)
        assertEquals(0, githubDot!!.replacePrefixLength)
        val tlds = githubDot.candidates.map { it.commitText }
        assertTrue(tlds.containsAll(listOf("com", "org", "io")))
        assertEquals("https://github.com", applyCandidate("https://github.", githubDot.candidates.first()))

        // Positive 3: https://github.i -> narrows to "io"
        val githubIo = PassiveTriggerCompleter.evaluate(contextBeforeCursor = "https://github.i")
        assertNotNull(githubIo)
        assertEquals(1, githubIo!!.replacePrefixLength)
        assertEquals("io", githubIo.candidates.first().commitText)
        assertEquals("https://github.io", applyCandidate("https://github.i", githubIo.candidates.first()))

        // Positive 4: URI editor field allows bare domain dot TLD completion (`github.`), still rejects `3.14`
        val uriFieldDot = PassiveTriggerCompleter.evaluate(
            contextBeforeCursor = "github.",
            isUriField = true
        )
        assertNotNull(uriFieldDot)
        assertTrue(uriFieldDot!!.candidates.any { it.commitText == "com" })
        assertNull(PassiveTriggerCompleter.evaluate(contextBeforeCursor = "3.14", isUriField = true))
    }

    @Test
    fun removedBuiltInFormSlotsAndWorkplacePhrases_produceZeroPopupUnlessConfiguredByUser() {
        val snippets = listOf(
            RawPersonalSnippetInput(
                id = "s-work",
                title = "工作邮箱",
                content = "a@work.com"
            ),
            RawPersonalSnippetInput(
                id = "s-phone",
                title = "联系电话",
                content = "13812345678"
            )
        )

        // Form labels (`邮箱：`, `电话：`, `税号：`) and unconfigured workplace phrases (`顺祝`, `附件是`) must NOT auto-popup
        for (ctx in listOf("邮箱：", "邮箱:", "电话：1", "税号：", "顺祝", "附件是")) {
            assertNull(
                "Expected 0 built-in popup for '$ctx'",
                PassiveTriggerCompleter.evaluate(contextBeforeCursor = ctx, personalSnippets = snippets)
            )
        }
    }

    @Test
    fun passwordAndSecureMode_hardCircuitBreakerNeverReadsOrEvaluates() {
        val snippets = listOf(
            RawPersonalSnippetInput(
                id = "s-work",
                title = "工作邮箱",
                content = "a@work.com"
            )
        )
        assertNull(
            PassiveTriggerCompleter.evaluate(
                contextBeforeCursor = "邮箱：",
                personalSnippets = snippets,
                isPasswordOrSecure = true
            )
        )
        assertNull(
            PassiveTriggerCompleter.evaluate(
                contextBeforeCursor = "zhangsan@",
                personalSnippets = snippets,
                isPasswordOrSecure = true
            )
        )
        assertNull(
            PassiveTriggerCompleter.evaluate(
                contextBeforeCursor = "附件是",
                personalSnippets = snippets,
                isPasswordOrSecure = true
            )
        )
    }

    @Test
    fun customUserRules_prioritizedOverBuiltInsAndCodecMergesIdempotently() {
        val ruleA = UserPassiveTriggerRule(
            id = "rule-attach",
            triggerPrefix = "附件是",
            completions = listOf("请查收", "辛苦审核"),
            enabled = true,
            updatedAtMs = 1_000L
        )
        val ruleBank = UserPassiveTriggerRule(
            id = "rule-bank",
            triggerPrefix = "开户行：",
            completions = listOf("招商银行深圳高新园支行"),
            enabled = true,
            updatedAtMs = 1_200L
        )
        val cfg = PassiveTriggerConfig(
            enabled = true,
            customEmailDomains = listOf("@corp.internal.com"),
            userRules = listOf(ruleA, ruleBank),
            updatedAtMs = 1_200L
        )

        // JSON round-trip
        val json = PassiveTriggerConfigCodec.encodeJson(cfg)
        val decoded = PassiveTriggerConfigCodec.decodeJson(json)
        assertEquals(listOf("corp.internal.com"), decoded.customEmailDomains)
        assertEquals(2, decoded.activeUserRules.size)

        // Trigger evaluation & auto-dismiss on space or unrelated typing
        val hit = PassiveTriggerCompleter.evaluate(
            contextBeforeCursor = "您好，附件是",
            config = decoded
        )
        assertNotNull(hit)
        assertEquals(listOf("请查收", "辛苦审核"), hit!!.candidates.map { it.commitText })
        assertNull(PassiveTriggerCompleter.evaluate(contextBeforeCursor = "您好，附件是 ", config = decoded))
        assertNull(PassiveTriggerCompleter.evaluate(contextBeforeCursor = "您好，附件是我", config = decoded))

        // Multi-device item-level merge with tombstone deletion
        val remoteEdited = PassiveTriggerConfig(
            enabled = true,
            customEmailDomains = listOf("partner.org"),
            userRules = listOf(
                ruleA.copy(deleted = true, updatedAtMs = 2_000L),
                UserPassiveTriggerRule(
                    id = "rule-new",
                    triggerPrefix = "@corp.",
                    completions = listOf("hq.com", "lab.cn"),
                    updatedAtMs = 2_100L
                )
            ),
            updatedAtMs = 2_100L
        )
        val merged = PassiveTriggerConfigCodec.mergeConfigs(
            remote = remoteEdited,
            local = decoded,
            localNewerOrEqual = false,
            nowEpochMs = 2_500L
        )
        assertTrue(merged.customEmailDomains.containsAll(listOf("corp.internal.com", "partner.org")))
        assertEquals(setOf("rule-bank", "rule-new"), merged.activeUserRules.map { it.id }.toSet())
        assertFalse(merged.activeUserRules.any { it.id == "rule-attach" })

        // Verify '@corp.' user rule triggers after account name, not on bare '@corp.' mention
        assertNotNull(PassiveTriggerCompleter.evaluate("alice@corp.", config = merged))
        assertNull(PassiveTriggerCompleter.evaluate("@corp.", config = merged))

        // Verify all 10 default email domains are surfaced under MAX_CANDIDATES = 12
        val allEmailMatch = PassiveTriggerCompleter.evaluate(
            contextBeforeCursor = "zhangsan@",
            config = PassiveTriggerConfig()
        )
        assertNotNull(allEmailMatch)
        assertEquals(10, allEmailMatch!!.candidates.size)
        assertTrue(allEmailMatch.candidates.map { it.commitText }.containsAll(listOf("hotmail.com", "sina.com")))
    }

    @Test
    fun codecDomSerialization_isImmuneToR8ObfuscationAndRecoversLegacyShortFieldKeys() {
        val rule = UserPassiveTriggerRule(
            id = "rule-r8",
            triggerPrefix = "附件是",
            completions = listOf("请查收，辛苦审核", "最新版安装包"),
            enabled = true,
            updatedAtMs = 1_760_000_000L,
            deleted = false
        )
        val encoded = PassiveTriggerConfigCodec.encodeJson(
            PassiveTriggerConfig(
                enabled = true,
                customEmailDomains = listOf("xuezhao.space"),
                userRules = listOf(rule),
                updatedAtMs = 1_760_000_000L
            )
        )
        // Canonical wire field names must always be emitted
        assertTrue(encoded.contains("\"schema\":\"typefree.passive_triggers.v1\""))
        assertTrue(encoded.contains("\"userRules\":["))
        assertTrue(encoded.contains("\"triggerPrefix\":\"附件是\""))
        assertTrue(encoded.contains("\"completions\":["))

        // Legacy R8-obfuscated payload (WireConfig a..f + WireUserRule a..f) must self-heal without ClassCastException
        val r8ObfuscatedJson = """
            {"a":true,"b":["EMAIL_SUFFIX","URL_AND_TLD"],"c":["xuezhao.space"],"d":["139.com"],"e":[{"a":"r-legacy","b":"附件是","c":["请查收","辛苦审核"],"d":true,"e":1760000123,"f":false}],"f":1760000123}
        """.trimIndent()
        val recovered = PassiveTriggerConfigCodec.decodeJson(r8ObfuscatedJson)
        assertTrue(recovered.enabled)
        assertEquals(listOf("xuezhao.space"), recovered.customEmailDomains)
        assertEquals(setOf("139.com"), recovered.disabledEmailDomains)
        assertEquals(1, recovered.activeUserRules.size)
        assertEquals("附件是", recovered.activeUserRules.single().triggerPrefix)
        assertEquals(listOf("请查收", "辛苦审核"), recovered.activeUserRules.single().completions)

        // Malformed / unexpected JSON types must never throw
        assertEquals(PassiveTriggerConfig(), PassiveTriggerConfigCodec.decodeJson("not-json"))
        assertEquals(PassiveTriggerConfig(), PassiveTriggerConfigCodec.decodeJson("{\"userRules\":\"corrupted\"}"))
    }

    private fun applyCandidate(beforeCursor: String, candidate: PassiveTriggerCandidate): String {
        val kept = beforeCursor.substring(0, beforeCursor.length - candidate.replacePrefixLength)
        return kept + candidate.commitText
    }
}
