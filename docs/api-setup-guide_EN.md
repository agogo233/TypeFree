# TypeFree BYOK API Setup Guide (Global & Mainland China)

TypeFree runs on a **Local-First + Bring Your Own Key (BYOK)** architecture across Android, macOS, and Windows. You can run **100% offline with zero API keys** using the bundled `sherpa-onnx` speech engines and free `Qwen 0.8B` text polisher — or enter your own API key so audio and text connect **directly over encrypted `HTTPS` / `WSS` to the provider you choose**, with zero middleman servers and zero monthly markup.

- Keyboard, offline models & Android features: **[Complete User Guide](features-guide_EN.md)**
- macOS & Windows installation, hotkeys & phone synergy: **[Desktop User Guide](https://typefree.xuezhao.space/docs/desktop/en/)**

---

## 1. Understanding TypeFree's Two-Stage AI Pipeline

In **Voice & AI → Models & API** (Desktop: **Models & API** sidebar tab), TypeFree supports both **Single-Pass Native Multimodal Live Streaming** and a modular **Two-Stage (`Ear + Brain`)** pipeline:

```text
🎙️ Your Speech (16kHz PCM / WAV)
   │
   ├──► [Option A: Single-Pass Multimodal Live WebSocket]
   │      • Google Gemini Live (gemini-3.5-transcribe-live) — real-time streaming with 1 key
   │
   └──► [Option B: Two-Stage Modular Pipeline (Mix & Match Any Provider)]
          │
          ▼  Stage 1 · 👂 Speech-to-Text Ear (STT)
          │   • On-Device Offline ASR: SenseVoiceSmall / Paraformer (sherpa-onnx, $0 cost, 0 upload)
          │   • Cloud WebSocket Streaming: Alibaba Bailian / Volcengine SeedASR 2.0 (live words)
          │   • Cloud HTTP Fast Upload: Groq Whisper / OpenAI Audio / DeepSeek ASR / Local whisper.cpp
          │
          ▼  Raw Transcript
          │
          ▼  Stage 2 · 🧠 Text Brain (Polishing · ✍️ Help Write · 🔍 Ask AI · ✦ Reply Assist)
              • Cloud LLMs: Gemini Flash-Lite / OpenAI GPT-4o-mini / Groq / DeepSeek / Qwen / Doubao
              • Local LAN LLMs: Ollama (e.g., qwen3:8b, llama3.2) over home/office Wi-Fi
```

- **v4.0.9 Clean Home + Collapsible Advanced Drawers**: On Android `v4.0.9`, the top of **Voice & AI → Models & API** shows two simple cards (**On-Device Offline Engine** and **Cloud Single-Key Quick Setup**). Expand the two drawers at the bottom whenever you want 4-slot mix-and-match routing, encrypted `.json` backup, custom Base URLs, thinking-mode controls, or **⚡ `1-Token` Live Latency Waterfall** speed tests.
- **Configure Once on Phone, Sync to Desktop**: With Official Full Edition, scanning your Mac or Windows QR code under **Phone Synergy** (or enabling E2EE WebDAV `.tfsync`) transfers your encrypted provider vault and slot routing to your desktop automatically — no manual re-typing required.

---

## 2. Recommended Setup Matrix (Global & Mainland China)

| Preset | Provider Combination | Keys Needed | Live Word-by-Word | Stage 1 STT (Ear) | Stage 2 LLM (Brain) | Best For |
| :--- | :--- | :---: | :---: | :--- | :--- | :--- |
| **G0** | **100% On-Device Offline** | 0 Keys | Local Instant | Local `SenseVoiceSmall` / `Paraformer` | Local `Qwen 0.8B` (free) / `2B` / `4B` | $0 API bill, airplane-mode ready, audio never leaves device |
| **G1** | **Google Gemini All-in-One** | 1 Key | **Yes (WebSocket)** | `gemini-3.5-transcribe-live` | `gemini-3.5-flash-lite` / `gemini-3.8-flash` | Simplest global single-key live streaming + multimodal Reply Assist |
| **G2** | **Groq Whisper + OpenAI / Gemini** | 1–2 Keys | Fast Batch (~0.6s) | Groq `whisper-large-v3-turbo` | `gpt-4o-mini` / `gemini-3.5-flash-lite` / `llama-3.3-70b` | Ultra-fast Whisper transcription paired with your favorite LLM |
| **G3** | **OpenAI Single-Key** | 1 Key | Fast Batch (~0.9s) | `gpt-4o-mini-transcribe` / `whisper-1` | `gpt-4o-mini` / `gpt-4.1-mini` | Straightforward single OpenAI key workflow |
| **G4** | **Hybrid Local ASR + Cloud LLM** | 1 Key | Local Instant | On-device `SenseVoiceSmall` ($0) | Any Cloud LLM (Gemini / OpenAI / DeepSeek) | **Zero audio upload**; $0 STT + flagship cloud writing |
| **G5** | **100% Self-Hosted LAN** | 0 Cloud Keys | Local LAN | `whisper.cpp` / Faster-Whisper HTTP | `Ollama` (`qwen3:8b` / `gemma3`) | Complete home/office LAN sovereignty & $0 cloud bill |
| **CN1** | **DeepSeek Single-Key** | 1 Key | Batch (~1.5s) | DeepSeek `/v1/tools/asr` | `deepseek-chat` | 1 key covering multilingual ASR + top-tier bilingual writing |
| **CN2** | **Volcengine SeedASR 2.0 + DeepSeek** | 2 Keys | **Yes (WebSocket)** | Doubao `bigmodel` (SeedASR 2.0) | `deepseek-chat` / `doubao-seed-2-1-pro` | Lowest-latency Mainland China live streaming without a proxy |
| **CN3** | **Alibaba Bailian Single-Key** | 1 Key | **Yes (WebSocket)** | `paraformer-realtime-v2` | `qwen-turbo-latest` / `qwen-plus-latest` | Single `sk-` key unlocking WebSocket live STT + Qwen LLMs |

---

## 3. Global Provider Setup Walkthroughs

### 3.1 Google Gemini — Single-Key Live Streaming + Multimodal (Preset G1)

1. Create an API key (`AIza...`) in [Google AI Studio](https://aistudio.google.com/apikey).
2. Open **Voice & AI → Models & API**, pick **Google Gemini**, paste your `AIza...` key, and activate:
   - **Live Voice**: Uses `Gemini Live WebSocket` (`gemini-3.5-transcribe-live`) for low-latency streaming dictation.
   - **Stage 2 Polishing & Tools**: Uses `gemini-3.5-flash-lite` (Thinking `OFF` for crisp sub-second cleanup).
   - **✦ Reply Assist**: Supports `gemini-3.8-flash` (or your selected Gemini model) with optional redacted screenshot vision.
3. Expand the bottom gateway drawer and tap **⚡ Speed Test** to verify connectivity and inspect live `ms` latency.

### 3.2 Groq & OpenAI — High-Speed OpenAI-Compatible Setup (Presets G2 & G3)

TypeFree natively supports OpenAI and any OpenAI-compatible `/v1/audio/transcriptions` + `/v1/chat/completions` provider:

- **OpenAI Single-Key**:
  1. Generate an `sk-...` key at [OpenAI Platform](https://platform.openai.com/api-keys).
  2. Select **OpenAI / Compatible**, keep Base URL `https://api.openai.com/v1`, and paste your key.
  3. Set Stage 1 STT to `gpt-4o-mini-transcribe` (or `whisper-1`) and Stage 2 LLM to `gpt-4o-mini`.
- **Groq Ultra-Fast Whisper (`whisper-large-v3-turbo`)**:
  1. Create a `gsk_...` key at [GroqCloud Console](https://console.groq.com/keys).
  2. In **OpenAI / Compatible**, set Base URL to `https://api.groq.com/openai/v1` and paste your `gsk_...` key.
  3. Pick `whisper-large-v3-turbo` for Stage 1 STT (~`0.4–0.7s`). For Stage 2 LLM, stay on Groq (`llama-3.3-70b-versatile`) or mix with Gemini / OpenAI / DeepSeek in your Provider Vault.

### 3.3 Hybrid Privacy & Cost Saver: Local SenseVoice + Cloud LLM (Preset G4)

1. Open **Models & API → On-Device Offline Engine** and download **`SenseVoiceSmall`** (or streaming `Paraformer`) once.
2. Save any cloud LLM key in your Provider Vault.
3. Expand **Multi-Slot Mix & Match**, set **Stage 1 STT** to **On-Device Offline ASR (`sherpa-onnx`)**, and set **Stage 2 LLM** to your cloud model. Raw audio stays 100% on-device while only the transcript is polished in the cloud.

### 3.4 100% Self-Hosted LAN Setup: Ollama + Local Whisper Server (Preset G5)

1. Start Ollama on your LAN host with `OLLAMA_HOST=0.0.0.0:11434 ollama serve` and pull a fast model such as `ollama pull qwen3:8b` or `ollama pull llama3.2:3b`.
2. Optional local STT: run `whisper.cpp` server or `faster-whisper-server` (or simply use TypeFree's built-in on-device `sherpa-onnx` ASR so no LAN STT server is needed).
3. In **OpenAI / Compatible**, point Base URL to `http://<YOUR_LAN_IP>:11434/v1` (leave API Key as `ollama`), run **⚡ Speed Test** to auto-fetch installed Ollama models, and assign Stage 2.

---

## 4. Mainland China Direct Providers (Zero Proxy Required)

- **DeepSeek Official API (Preset CN1 / CN2)**: Paste your `sk-...` key from [DeepSeek Platform](https://platform.deepseek.com/) to run a single-key loop (`POST /v1/tools/asr` + `deepseek-chat`), or pair Alibaba Bailian / Volcengine SeedASR 2.0 as your real-time WebSocket Stage 1 ear while keeping `deepseek-chat` as your Stage 2 brain.
- **Alibaba Cloud Bailian (Preset CN3)**: A single `sk-...` key from [Alibaba Cloud Bailian Console](https://bailian.console.aliyun.com/) unlocks real-time WebSocket `paraformer-realtime-v2` (or multilingual `gummy-realtime-v1`) plus `qwen-turbo-latest` / `qwen-plus-latest` / `qwen-vl-max-latest`.
- **Volcengine Doubao**: Enter your Speech Console `Access Token` + `AppID` (or single `X-Api-Key` for `volc.seedasr.sauc.duration`) for live WebSocket `bigmodel` dictation, plus your Ark API key for `doubao-seed-2-1-lite-260915` / `doubao-seed-2-1-pro-260915` (multimodal vision supported).

---

## 5. Latency Tuning & Troubleshooting

- **0.3s Instant Commit vs. Stage 2 Polishing**: Inside the multi-slot routing drawer, toggling automatic post-dictation LLM polishing **OFF** commits live streaming transcripts in ~`0.3s` while keeping **Help Write**, **Ask AI**, **Voice Rewrite**, and **Reply Assist** connected to your Stage 2 LLM.
- **Keep Thinking OFF for Dictation**: Reasoning tokens add `1–3s` before the first character streams; keep Thinking `OFF` for dictation polishing and `AUTO` for Reply Assist.
- **Common Errors**:
  - *"Stage 1 Speech-to-Text API Key is not configured"*: Enable an on-device `sherpa-onnx` model or configure a Stage 1 cloud STT provider.
  - *`HTTP 404` / Model not found*: Verify you did not assign a chat LLM name to Stage 1 STT or an audio model name to Stage 2 LLM.
  - *`HTTP 401 / 403`*: Check for stray whitespace in keys and confirm quota/resource packs are enabled (for Volcengine Speech, ensure `volc.seedasr.sauc.duration` is active).
  - *Verify speed*: Run **⚡ Speed Test** in the gateway drawer — green millisecond badges confirm live authentication and real network latency.
