# TypeFree BYOK, Free-Tier Cloud & Local AI Setup Guide (v4.1.0)

TypeFree runs on a **Local-First + Bring Your Own Key (BYOK)** design across **Android, macOS, and Windows**. You can dictate **100% offline for $0** with no account, grab a **free-tier cloud API key with zero prepayment**, or connect your favorite paid API key directly — zero middleman servers and zero monthly subscriptions.

### ⚡ 10-Second Picker: Where Should You Start?

- **$0 cost, zero accounts, airplane-mode privacy** → Download free `SenseVoiceSmall` + `Qwen 0.8B` under `Models & API → On-Device Offline Engine`.
- **Want cloud AI for $0 without entering a credit card?** → Jump to **[2. Free-Tier Cloud APIs (Step-by-Step Registration)](#2-zero-cost-cloud-apis-free-tiers-and-step-by-step-signup)** (Google AI Studio, Groq, SiliconFlow, Zhipu `glm-4-flash`, and Alibaba Bailian).
- **100% self-hosted home/office LAN** → Jump to **[3.3 Self-Hosted LAN Ollama](#33-self-hosted-lan-local-ollama)**.

> **Configure Once on Phone, Sync to PC**: Pair your computer via QR code under **Phone Synergy** (or enable E2EE WebDAV `.tfsync`) and your encrypted API vault syncs to macOS / Windows automatically.

---

## 1. How TypeFree's Ear + Brain Pipeline Works

```text
🎙️ Your Speech
   │
   ├──► [Single-Pass Live WebSocket]
   │      • Google Gemini Live — real-time streaming with 1 key
   │
   └──► [Modular Two-Stage Pipeline (Mix & Match Any Provider)]
          ├── Stage 1 · 👂 Speech-to-Text (Ear): Free On-Device ASR / SiliconFlow SenseVoice / Groq Whisper / OpenAI / DeepSeek / Bailian
          └── Stage 2 · 🧠 Text Brain (Polish · Write · Edit · Ask AI · Reply Assist): Local Qwen / Gemini / Groq / Zhipu glm-4-flash / GPT-4o-mini / DeepSeek / Ollama
```

> **New in `v4.1.0` — Auto Model Matching**: Paste and verify any cloud or LAN API key and TypeFree automatically detects available models on your account and assigns working Speech, Polishing, and Reply Assist defaults.

---

## 2. Zero-Cost Cloud APIs: Free Tiers and Step-by-Step Signup

Don't have an API key yet and don't want to prepay? Several global and Mainland China providers offer generous **free-forever models** or **new-user free credits** (note: rate limits and promotional quotas are subject to each provider's live console policy):

| Provider | Region | What's Free | Credit Card Needed? | Best Free Setup in TypeFree |
| :--- | :---: | :--- | :---: | :--- |
| **Google AI Studio** | Global | Free-tier rate-limited `Gemini` Flash / Flash-Lite & Live API | No | **1-Key Global Free**: Live WebSocket dictation + polishing + vision |
| **GroqCloud** | Global | Free-tier rate-limited `whisper-large-v3-turbo` + `llama-3.3-70b` | No | **Ultra-Fast Free Whisper**: ~0.5s multilingual speech + LLM |
| **SiliconFlow** (硅基流动) | Mainland China | Free `FunAudioLLM/SenseVoiceSmall` (STT) + free `Qwen2.5-7B` / `Qwen3-8B` / `GLM-4-9B` + signup bonus | No (Phone + ID verify) | **1-Key China Free**: Covers both speech & text cleanup at ¥0 |
| **Zhipu BigModel** (智谱) | Mainland China | Free-forever **`glm-4-flash`** (128K text LLM) | No (Phone + ID verify) | Pair with TypeFree **free On-Device ASR** for ¥0 cloud writing |
| **Alibaba Bailian** (百炼) | Mainland China | ~**1M free tokens** per Qwen model + `Paraformer` trial (90 days for new users) | No (Alipay login; enable *Stop on Free Quota Exhausted*) | **1-Key Live Word-by-Word Streaming** in Mainland China |

### 2.1 Global Free Option A: Google AI Studio (1 Key for Everything)

1. Sign in to [Google AI Studio (`aistudio.google.com/apikey`)](https://aistudio.google.com/apikey) with your Google account and click **Create API key** (`AIza...`).
2. Open TypeFree → `Voice & AI → Models & API` (Desktop: `Models & API`), select **Google Gemini**, paste your `AIza...` key, and activate — live WebSocket speech, text cleanup, and Reply Assist work immediately.

### 2.2 Global Free Option B: GroqCloud (Free Whisper + Llama)

1. Sign up at [GroqCloud Console (`console.groq.com/keys`)](https://console.groq.com/keys) and click **Create API Key** (`gsk_...`).
2. In TypeFree `Models & API`, select **Custom / Gateway** (`OpenAI / Compatible`), set Base URL to `https://api.groq.com/openai/v1`, and paste your `gsk_...` key.
3. Verify the key — use `whisper-large-v3-turbo` for Stage 1 STT and `llama-3.3-70b-versatile` for Stage 2 LLM.

### 2.3 Mainland China Free Option A: SiliconFlow (1 Key Free STT + Free Qwen)

1. Register at [SiliconFlow (`cloud.siliconflow.cn`)](https://cloud.siliconflow.cn/) with your phone number, complete personal ID verification, and go to **API Keys → Create New API Key** (`sk-...`).
2. In TypeFree `Models & API`, pick **SiliconFlow (硅基流动)**, paste your `sk-...` key, and activate. TypeFree defaults directly to SiliconFlow's free `FunAudioLLM/SenseVoiceSmall` (ear) and free `Qwen/Qwen2.5-7B-Instruct` (brain) — zero top-up needed.

### 2.4 Mainland China Free Option B: Zhipu `glm-4-flash` + Free On-Device Ear

1. Register at [Zhipu BigModel (`open.bigmodel.cn`)](https://open.bigmodel.cn/), complete verification, and create a key under **Console → API Keys**.
2. In TypeFree `Models & API → On-Device Offline Engine`, download the free **`SenseVoiceSmall`** model for local speech recognition.
3. Select **Custom / Gateway**, set Base URL to `https://open.bigmodel.cn/api/paas/v4`, paste your Zhipu key, and under **Multi-Slot Mix & Match** set Stage 1 Ear to **On-Device Offline Engine** and Stage 2 Brain to **`glm-4-flash`**.

### 2.5 Mainland China Free Option C: Alibaba Cloud Bailian (90-Day 1M Free Tokens)

1. Log in to [Alibaba Cloud Bailian (`bailian.console.aliyun.com`)](https://bailian.console.aliyun.com/) via Alipay, activate Model Studio (Beijing region), and turn **ON** the **"Stop when free quota is exhausted" (免费额度用完即停)** toggle so you are never billed unexpectedly.
2. Create an `sk-...` key under **API-KEY**, select **Alibaba Bailian (阿里云百炼)** in TypeFree, paste, and activate for real-time WebSocket `paraformer-realtime-v2` streaming + Qwen polishing.

---

## 3. Paid Flagship & Self-Hosted LAN Setups

### 3.1 OpenAI & DeepSeek Single-Key Setups

- **OpenAI**: Create an `sk-...` key at [OpenAI Platform](https://platform.openai.com/api-keys), select **Custom / Gateway**, keep Base URL `https://api.openai.com/v1`, and paste your key (`gpt-4o-mini-transcribe` + `gpt-4o-mini`).
- **DeepSeek**: Create an `sk-...` key at [DeepSeek Platform](https://platform.deepseek.com/) (small pay-as-you-go top-ups last for months), select **DeepSeek** in TypeFree, and paste your key for 1-key `/v1/tools/asr` + `deepseek-chat`.

### 3.2 Hybrid Privacy Saver: Local Offline Ear + Any Cloud LLM

Want **zero raw audio uploaded** while using a flagship cloud LLM for writing?
1. Download free **`SenseVoiceSmall`** under `On-Device Offline Engine`.
2. Save your preferred cloud key (DeepSeek, Gemini, OpenAI, or Zhipu).
3. Under **Multi-Slot Mix & Match**, set **Stage 1 STT** to **On-Device Offline ASR** and **Stage 2 LLM** to your cloud model.

### 3.3 Self-Hosted LAN: Local Ollama

1. Start Ollama on your computer/server exposed to LAN: `OLLAMA_HOST=0.0.0.0:11434 ollama serve` and pull a fast model (`ollama pull qwen3:8b`).
2. In TypeFree **Custom / Gateway**, set Base URL to `http://<YOUR_LAN_IP>:11434/v1` (API key: `ollama`) and pair it with built-in On-Device Offline ASR for 100% local sovereignty.

---

## 4. Speed Tips & Quick Troubleshooting

- **~0.3s Instant Commit**: Toggle *Post-Dictation Stage 2 Polishing* **OFF** inside **Multi-Slot Mix & Match** to commit live streaming transcripts immediately on release while keeping **Help Write, Ask AI, Rewrite, and Reply Assist** active on your Stage 2 LLM.
- **Keep Thinking Mode OFF for dictation**: Reasoning tokens add `1–3s` of latency; keep Thinking `OFF` for everyday cleanup.
- **Common Errors**:
  - *"Stage 1 STT API Key is not configured"*: Select a downloaded on-device `sherpa-onnx` model or a cloud STT provider (text-only providers like Zhipu `glm-4-flash` need a separate Stage 1 ear).
  - *`HTTP 401 / 403`*: Remove stray spaces around pasted keys and confirm ID verification / quota activation on your provider console.
  - *`HTTP 429`*: You hit the free-tier per-minute rate limit — wait a few seconds and retry.
  - *Verify live latency*: Open the bottom gateway drawer and tap **⚡ 1-Token Speed Test** — a green `ms` badge confirms everything is working!
