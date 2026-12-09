package com.typefree.ime.diagnostics

import com.typefree.core.offline.OfflineMode
import com.typefree.ime.data.AppSettings
import com.typefree.ime.data.InputScheme
import com.typefree.ime.data.LlmConfig
import com.typefree.ime.data.OfflineModelConfig
import com.typefree.ime.data.PipelineMode
import com.typefree.ime.data.SttConfig
import com.typefree.ime.data.SttProtocol
import com.typefree.ime.data.VoiceLatencyTrace
import com.typefree.ime.data.VoiceTraceStage
import com.typefree.ime.ime.VoiceController
import com.typefree.ime.ui.screens.AboutDiagnosticsSnapshotHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

class DiagnosticSnapshotAndPrivacyTest {

    @Before
    fun setUp() {
        ImeDiagnosticLogger.clear()
    }

    @After
    fun tearDown() {
        ImeDiagnosticLogger.clear()
    }

    @Test
    fun formatClipboardDiagnostic_redactsSpeechTextAndPersonalTermsByDefault() {
        val secretRaw = "我银行卡密码是889911明天和张三签保密协议"
        val secretPolished = "我银行卡密码是 889911，明天和张三签保密协议。"
        val rawLexiconDiag = """
            ① 链路路由: ✓ 已启用语义润色 (Gemini Live + deepseek-chat)
            ② 挂载词库: 领域词包 [医学词包(生效12词)] · 个人词典 手动 3 + 自学习 1 条
            ③ Stage 1 (ASR偏置): 规划 4 词 [张经理, 秘密项目Alpha, TypeFree] · 原生流式声学热词偏置已下发
            ④ Stage 2/3 (召回与纠错): 耗时 0.42ms · 「秘密相木」→「秘密项目Alpha」(0.92)；字面已命中 1 词(张经理) | 注入 <personal_dictionary> 召回专名 2 条 · 定稿已修正改写
        """.trimIndent()

        val trace = VoiceLatencyTrace(
            micInitMs = 38L,
            wsSetupEn = "Cold WS",
            recordingDurationMs = 1850L,
            firstPartialMs = 620L,
            postReleaseTotalMs = 410L,
            stages = listOf(
                VoiceTraceStage(key = "stt", durationMs = 120L),
                VoiceTraceStage(key = "llm", durationMs = 280L)
            ),
            lexiconDiagnostic = rawLexiconDiag
        )

        val defaultDiag = trace.formatClipboardDiagnostic(
            clockTime = "15:30:00",
            hostApp = "微信",
            routeSummary = "Gemini Live + deepseek-chat",
            rawTranscript = secretRaw,
            polishedText = secretPolished
        )

        assertFalse("Default diagnostic must not contain raw speech", defaultDiag.contains(secretRaw))
        assertFalse("Default diagnostic must not contain polished speech", defaultDiag.contains(secretPolished))
        assertFalse("Default diagnostic must not contain Raw-ASR header", defaultDiag.contains("Raw-ASR"))
        assertFalse("Default diagnostic must not contain Final-Text header", defaultDiag.contains("Final-Text"))
        assertFalse("Default diagnostic must redact personal dictionary samples", defaultDiag.contains("秘密项目Alpha"))
        assertFalse("Default diagnostic must redact literal hit personal terms", defaultDiag.contains("张经理"))
        assertFalse("Default diagnostic must redact wrong speech spans", defaultDiag.contains("秘密相木"))
        assertTrue(defaultDiag.contains("Raw-Len: ${secretRaw.length} chars"))
        assertTrue(defaultDiag.contains("Final-Len: ${secretPolished.length} chars"))
        assertTrue(defaultDiag.contains("stt:120ms + llm:280ms"))
        assertTrue(defaultDiag.contains("字面已命中 1 词([redacted])"))

        val optInRawDiag = trace.formatClipboardDiagnostic(
            clockTime = "15:30:00",
            hostApp = "微信",
            routeSummary = "Gemini Live + deepseek-chat",
            rawTranscript = secretRaw,
            polishedText = secretPolished,
            includeRawText = true
        )
        assertTrue(optInRawDiag.contains("Raw-ASR     : $secretRaw"))
        assertTrue(optInRawDiag.contains("Final-Text  : $secretPolished"))
        assertTrue(optInRawDiag.contains("秘密项目Alpha"))
    }

    @Test
    fun aboutDiagnosticsSnapshotHelper_includesRichStateAndNeverLeaksKeysOrPrivateHosts() {
        val secretSttKey = "AIzaSySuperSecretGeminiKey987654321"
        val secretLlmKey = "sk-deepseek-ultra-secret-token-abcdef"
        val privateProxyHost = "my-private-corp-gw.internal.example.net"
        val settings = AppSettings(
            inputScheme = InputScheme.RIME_DOUBLE_PINYIN_FLYPY,
            pipelineMode = PipelineMode.DUAL_STAGE,
            offlineConfig = OfflineModelConfig(
                mode = OfflineMode.HYBRID,
                asrSlotOn = true,
                slmSlotOn = false,
                selectedAsrModelId = "asr_sensevoice_small"
            ),
            sttConfig = SttConfig(
                protocol = SttProtocol.GEMINI_LIVE_WS,
                baseUrl = "https://$privateProxyHost/gemini-gw/v1beta?key=$secretSttKey",
                apiKey = secretSttKey,
                model = "gemini-3.5-transcribe-live"
            ),
            llmConfig = LlmConfig(
                enabled = true,
                baseUrl = "https://api.deepseek.com/v1",
                apiKey = secretLlmKey,
                model = "deepseek-chat"
            )
        )

        val extraState = AboutDiagnosticsSnapshotHelper.buildExtraState(
            settings = settings,
            imeEnabled = true,
            imeSelected = true,
            accessibilityEnabled = false,
            localServiceAlive = true,
            localServiceDeathCount = 2,
            installedLocalModels = listOf("asr_sensevoice_small"),
            romDisplay = "MIUI-15.0.1"
        )

        assertEquals("RIME_DOUBLE_PINYIN_FLYPY", extraState["inputScheme"])
        assertEquals("HYBRID", extraState["offlineMode"])
        assertEquals("GEMINI_LIVE_WS", extraState["sttProto"])
        assertEquals("true", extraState["sttHasKey"])
        assertEquals("custom_proxy", extraState["sttProxy"])
        assertEquals("true", extraState["llmHasKey"])
        assertEquals("deepseek", extraState["llmProxy"])
        assertEquals("true", extraState["localAiAlive"])
        assertEquals("2", extraState["localAiDeaths"])
        assertEquals("asr_sensevoice_small", extraState["localInstalled"])
        assertEquals("MIUI-15.0.1", extraState["romDisplay"])

        val snapshot = AboutDiagnosticsSnapshotHelper.buildSnapshotText(
            settings = settings,
            imeEnabled = true,
            imeSelected = true,
            accessibilityEnabled = false,
            localServiceAlive = true,
            localServiceDeathCount = 2,
            installedLocalModels = listOf("asr_sensevoice_small"),
            romDisplay = "MIUI-15.0.1",
            appVersion = "4.0.1 (108)",
            deviceSummary = "TestDevice | Android 15 (SDK 35)"
        )

        assertFalse("Snapshot must never contain STT API key", snapshot.contains(secretSttKey))
        assertFalse("Snapshot must never contain LLM API key", snapshot.contains(secretLlmKey))
        assertFalse("Snapshot must never expose private reverse-proxy hostname", snapshot.contains(privateProxyHost))
        assertTrue(snapshot.contains("sttProxy=custom_proxy"))
        assertTrue(snapshot.contains("llmProxy=deepseek"))
    }

    @Test
    fun errorCodeClassificationAndShortSessionIdCorrelation_produceExpectedFormat() {
        val sid = ImeDiagnosticLogger.nextShortSessionId()
        assertTrue("Short session ID must match #xxxx lowercase hex: $sid", Regex("^#[0-9a-f]{4}$").matches(sid))

        val code401 = ImeDiagnosticLogger.classifyVoiceErrorCode(IOException("Gemini 接口错误 (401): invalid"))
        assertEquals("E:HTTP_401", code401)

        val codeTimeout = ImeDiagnosticLogger.classifyVoiceErrorCode(IOException("Gemini Live 收尾超时"))
        assertEquals("E:WS_TIMEOUT", codeTimeout)

        val codeNoKey = ImeDiagnosticLogger.classifyVoiceErrorCode(IllegalStateException("请先在 API 配置中填写 API Key"))
        assertEquals("E:NO_KEY", codeNoKey)

        val taggedBanner = VoiceController.formatErrorWithDiagTag(
            message = "API 鉴权失败，请检查密钥",
            code = code401,
            sid = sid
        )
        assertEquals("API 鉴权失败，请检查密钥 · E:HTTP_401 $sid", taggedBanner)
        // Idempotent when called again with same tag
        assertEquals(taggedBanner, VoiceController.formatErrorWithDiagTag(taggedBanner, code401, sid))

        ImeDiagnosticLogger.record(
            category = "VOICE_RESULT",
            event = "fail",
            detail = "sid=$sid intent=DICTATE route=CLOUD proto=GEMINI_LIVE_WS proxy=custom_proxy durMs=1200 fb=true code=$code401 rawLen=0 outLen=0"
        )
        val snapshot = ImeDiagnosticLogger.exportSnapshot(
            appVersion = "4.0.1 (108)",
            deviceSummary = "TestDevice"
        )
        assertTrue(snapshot.contains("VOICE_RESULT | fail | sid=$sid"))
        assertTrue(snapshot.contains("code=E:HTTP_401"))
    }
}
