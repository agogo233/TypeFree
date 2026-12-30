<p align="center">
  <b>🌐 English</b> · <a href="README.md"><b>🇨🇳 简体中文</b></a>
</p>

<h1 align="center">TypeFree</h1>

<p align="center">
  <img src="docs/logo.svg" width="96" height="96" alt="TypeFree Logo" />
</p>

<p align="center">
  <b>Local-First Dual-Engine Keyboard × Offline &amp; BYOK AI Voice Dictation (Android · Windows · macOS)</b><br/>
  100% On-Device Offline AI (<code>sherpa-onnx</code> + <code>llama.cpp</code>) · Direct BYOK Streaming · Native C++ <code>librime</code> &amp; Smart QWERTY · Zero Subscriptions · Zero Telemetry
</p>

<p align="center">
  <a href="https://github.com/dengxuezhao/TypeFree/releases/latest"><img src="https://img.shields.io/badge/Release-v4.1.1-10B981?style=flat-square&logo=github" alt="Release v4.1.1" /></a>
  <a href="https://play.google.com/store/apps/details?id=com.typefree.ime"><img src="https://img.shields.io/badge/Google_Play-Get_it_on_Play-34A853?style=flat-square&logo=google-play&logoColor=white" alt="Get it on Google Play" /></a>
  <a href="https://typefree.xuezhao.space/?lang=en"><img src="https://img.shields.io/badge/Website-typefree.xuezhao.space-0EA5E9?style=flat-square" alt="Website" /></a>
  <img src="https://img.shields.io/badge/Platforms-Android_%7C_Windows_%7C_macOS-6366F1?style=flat-square" alt="Platforms" />
  <img src="https://img.shields.io/badge/Local_AI-sherpa--onnx_+_llama.cpp-F59E0B?style=flat-square" alt="Local AI" />
  <a href="https://discord.gg/4GwE7Rk4uZ"><img src="https://img.shields.io/badge/Discord-Join_Community-5865F2?style=flat-square&logo=discord&logoColor=white" alt="Discord" /></a>
  <img src="https://img.shields.io/badge/License-GPL_v3.0-blue?style=flat-square" alt="GPL-3.0" />
</p>

<p align="center">
  <a href="https://play.google.com/store/apps/details?id=com.typefree.ime"><b>▶ Google Play</b></a> ·
  <a href="https://typefree.xuezhao.space/?lang=en"><b>🏠 Website &amp; Desktop Downloads</b></a> ·
  <a href="https://github.com/dengxuezhao/TypeFree/releases/latest"><b>📦 GitHub Releases (APK)</b></a> ·
  <a href="docs/features-guide_EN.md"><b>📘 Mobile Guide</b></a> ·
  <a href="https://typefree.xuezhao.space/docs/desktop/en/"><b>🖥️ Desktop Guide</b></a> ·
  <a href="https://typefree.xuezhao.space/pro.html?lang=en"><b>💎 Free vs. Pro ($19+)</b></a> ·
  <a href="https://discord.gg/4GwE7Rk4uZ"><b>💬 Discord</b></a>
</p>

> 🚀 **TypeFree v4.1.1 — Android (Google Play), Windows &amp; macOS Official Release**: Native **macOS** (Apple-notarized `.dmg`) and **Windows** (64/32-bit native TSF `Setup.exe`) desktop editions are live alongside **[Google Play](https://play.google.com/store/apps/details?id=com.typefree.ime)**. Everyday typing, offline AI voice dictation, and BYOK cloud AI stay **free forever across all platforms**; one-time Pro seats start at **`$19 / $35 / $49`** (zero subscriptions) → **[typefree.xuezhao.space/pro.html](https://typefree.xuezhao.space/pro.html?lang=en)**.

---

## 💡 Why TypeFree?

Choosing a modern keyboard usually means picking which compromise you hate least: **mainstream cloud keyboards** profile your typing and push bloat; **AI dictation apps** charge **$10–$15/month** just to route your voice through vendor servers; and **classic open-source Rime keyboards** demand hand-edited YAML files with no modern voice or cross-device workflow.

TypeFree brings them together without the trade-offs:
- **Fast, zero-YAML daily typing**: Offline Smart English QWERTY (glide typing, auto-correct, next-word prediction) paired with native C++ `librime 1.17.0 + Lua` for Chinese Pinyin, T9, Shuangpin, Wubi, Tiger, Cangjie, and 1-tap `.zip` schema imports.
- **Clean voice dictation at $0/month — even in airplane mode**: Run 8 open-source speech engines and a fine-tuned `Qwen 0.8B` filler-removal model locally on your device for free, or plug in your own API key (Gemini, OpenAI, Groq, DeepSeek, or LAN `Ollama`) with zero middleman servers.
- **Zero-server phone ↔ computer synergy**: Pair your Android phone with Windows or macOS over mutual-TLS Wi‑Fi (or offline Bluetooth BLE) to use your phone as a wireless desktop mic, share text/image clipboards, and snap camera OCR straight into your computer cursor.

---

## 📸 Interface Preview

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/voice-dictation.webp" alt="0.3s AI Voice Dictation" width="100%" /><br/>
      <sub><b>0.3s Clean Dictation &amp; Translate</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/keyboard-26key.webp" alt="Dual-Engine Keyboard" width="100%" /><br/>
      <sub><b>Smart QWERTY + Native Rime</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/offline-ai.webp" alt="Zero-Key Offline AI" width="100%" /><br/>
      <sub><b>Zero-Key On-Device Offline AI</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/theme-bazaar.webp" alt="Custom Themes & 2D Studio" width="100%" /><br/>
      <sub><b>Switch Sounds, Themes &amp; 2D Layouts</b></sub>
    </td>
  </tr>
</table>

---

## ✨ Core Capabilities

- **⌨️ Native Dual-Engine Typing (100% Offline)**
  Smart English QWERTY + C++ `librime 1.17.0 + Lua` out of the box. Includes Full Pinyin (`rime_ice`), Native 9-Key T9, 6 Shuangpin layouts, 1-tap Wubi / Tiger / XKJD6 / Cangjie installs, and hassle-free `.zip` Rime schema & `.dict.yaml` / `.tsv` wordlist imports.
- **🎙️ Free On-Device Offline AI + Direct BYOK Streaming**
  Runs 8 free `sherpa-onnx` ASR models and a fine-tuned `Qwen 0.8B` polisher inside an isolated `:local_ai` process to strip spoken fillers (*"um", "uh", "wait no"*) offline at **$0 API cost**. Or bring your own key (Google Gemini Live, Groq, OpenAI, DeepSeek, Alibaba Bailian, Volcengine, or LAN `Ollama` / `whisper.cpp`) for ~`0.3s` streaming dictation, zero-screen-read **✍️ Help Write**, **🪄 Speak-to-Edit**, and in-keyboard **🔍 Ask AI**.
- **⚡ Floating Voice Capsule 2.0 & Power Tools**
  Dictate over any third-party keyboard with tap-to-toggle or hold-to-talk gestures, live 2-line subtitles, and 1-tap Undo. Built-in 200-item Smart Clipboard (OTP pills, BigBang word splitter, Android 11+ inline password autofill), 26-key 3-way gestures, `;` quick symbols, `/` dynamic phrase templates, and passive inline math (`125*8=`).
- **🔗 Zero-Server Phone ↔ Windows / macOS Synergy (Pro)**
  Scan a QR code for mutual-TLS LAN pairing (with automatic Bluetooth BLE fallback on isolated office Wi‑Fi): wireless phone-to-PC microphone, bidirectional text/image clipboard, camera-to-cursor OCR, **Office Inbound-Only Lock**, and client-side encrypted WebDAV (`.tfsync`) sync with 1-click snapshot rollback.
- **🎨 Unified Themes, Synthesized Mechanical Switches & 2D Layouts**
  **25 official cross-platform Bazaar themes** (including animated `.tfpack` rich-media packs), 5 synthesized `44.1kHz` mechanical switches (`hifi_thocky`, `cherry_blue`, `topre_silent`, `retro_typewriter`, `water_drop`), arbitrary 2D mobile key layouts, and lossless offline QR sharing ([`typefree-bazaar`](https://github.com/dengxuezhao/typefree-bazaar)).

### 🆕 What's New in v4.1.1

- **Major Chinese/English Lexicon, Word-Level Language Model & Passive Triggers**: Upgraded bundled Chinese lexicon (`153k` weighted entries + dedicated `63k` T9 `t9_ice` table), bundled `10.1 MiB` word-level `typefree-zh-hans-lt.gram` (with optional `31 MB` `plus.gram` download) and C++ `librime` Bayesian UserDB prior smoothing; added `29,200`-word frequency-ranked English dictionary, post-space bigram prediction, 1-edit QWERTY typo recovery, and non-intrusive `@` email / URL / custom prefix triggers.
- **Android Foldables, Physical Keyboards, Zero-Permission Floating & One-Handed Mode**: Added `600dp` narrow/wide dual-slot layouts and independent bottom lift, a `~44dp` single-row candidate bar for Bluetooth/magnetic QWERTY keyboards, zero-permission native IME floating keyboard, `LEFT / RIGHT` one-handed mode, and tap-to-move-caret inside Pinyin preedit.
- **Desktop Clipboard 2.0, Resident Memory & BLE Sleep/Sync Hardening**: Added BigBang word splitting and pinned floating desktop sticky cards on macOS & Windows, 99.8% idle pasteboard polling reduction, Windows Word `_WwG`/WebView2 hybrid focus fixes, and laptop sleep-wake BLE peripheral self-healing with backpressure flow control for large full-lexicon syncs.

> Full release history (`v2.5.0 – v4.1.1`) → **[CHANGELOG.md](CHANGELOG.md)**.

---

## 🚀 Download & 3-Step Quick Start

### 1. Download for Your Platform

| Platform | Where to Download | Requirements & Package Notes |
| :--- | :--- | :--- |
| **Android** | [Google Play](https://play.google.com/store/apps/details?id=com.typefree.ime) · [Official Website](https://typefree.xuezhao.space/?lang=en) · [GitHub Releases](https://github.com/dengxuezhao/TypeFree/releases/latest) | Android 8.0+; install via **Google Play** (recommended) or download **Official Full APK** / **Pure FOSS `foss-libre.apk`** (same signing key for lossless in-place switching) |
| **macOS** | [Download `.dmg` from Website](https://typefree.xuezhao.space/?lang=en) | Apple Silicon (M1–M4), macOS 14.0+; signed & Apple-Notarized with built-in 1-click installer/upgrader |
| **Windows** | [Download `Setup.exe` from Website](https://typefree.xuezhao.space/?lang=en) | Windows 10 / 11 (64-bit `x64`); registers both 64-bit and 32-bit native TSF IMEs automatically (portable `.zip` also available) |

### 2. Get Running in Under 3 Minutes

1. **Enable TypeFree**: Follow the 3–4 step onboarding wizard to enable the keyboard and pick Smart English, Pinyin, T9, Shuangpin, or a Rime codetable.
2. **Turn On Free Offline Voice (Optional, Zero Keys)**: Open `Voice & AI → Models & API → On-Device Offline Engine` and download `SenseVoiceSmall` + `Qwen 0.8B` for 100% offline dictation.
3. **Connect Cloud AI (Optional BYOK)**: Paste your own key under `Models & API` — TypeFree auto-matches available models, and **⚡ 1-Token Speed Test** ranks real latency:

| Your Goal | Stage 1 Speech-to-Text (Ear) | Stage 2 Polish / Write / Ask AI (Brain) | Highlights |
| :--- | :--- | :--- | :--- |
| **$0 Cost & 100% Offline** | Local `SenseVoiceSmall` / `Paraformer` | Local `Qwen 0.8B` (free) | $0 API bill, audio never leaves device |
| **1-Key Global Live Streaming** | Google `Gemini Live WebSocket` | `gemini-3.5-flash-lite` | Real-time word-by-word streaming + vision |
| **Ultra-Fast Multilingual Batch** | Groq `whisper-large-v3-turbo` | `gpt-4o-mini` / `gemini-3.5-flash-lite` | ~0.5s Whisper accuracy + your favorite LLM |
| **1-Key Bilingual Simplicity** | DeepSeek `/v1/tools/asr` | `deepseek-chat` | Single `sk-` key for speech & writing |
| **100% Self-Hosted Home/Office LAN** | Local `whisper.cpp` (or on-device ASR) | Local `Ollama` (`qwen3:8b`) | Zero cloud egress, $0 API bill |

> Step-by-step provider & **free-tier cloud API signup guides (Gemini, Groq, SiliconFlow, Zhipu `glm-4-flash`, Bailian)** → **[BYOK, Free-Tier & Local API Setup Guide](docs/api-setup-guide_EN.md)**.

---

## 📦 Free Forever vs. Pure FOSS vs. Pro Lifetime (Open-Core)

**Everyday typing, on-device offline dictation (`sherpa-onnx` + `Qwen 0.8B`), and BYOK cloud AI stay free forever on Android, Windows, and macOS.** The Official Full Edition includes a **14-day full Pro & cross-device synergy trial** out of the box and reverts cleanly to the free-forever tier afterward — your keyboard is never locked.

| Capability | Pure FOSS (`foss-libre` · Android) | Official Full (Free Forever · All Platforms) | Official Full (Pro Lifetime · Multi-Platform) |
| :--- | :---: | :---: | :---: |
| Smart English QWERTY + Pinyin / Shuangpin / T9 / Rime Schemas | ✅ Free | ✅ Free (Android + Win + Mac) | ✅ Free |
| All 8 Offline ASR Models + `Qwen 0.8B` Local Filler Cleanup | ✅ Free | ✅ Free (Android + Win + Mac) | ✅ Free |
| Unlimited BYOK AI (Dictate / Write / Edit / Ask AI) + 7-Day Stats | ✅ Free | ✅ Free (Android + Win + Mac) | ✅ Free |
| ✦ Reply Assist (On-Demand Redacted Context Drafts & Memory) | — | 🎁 14d trial + 30 free runs | ✅ Unlimited |
| `Qwen 2B / 4B` Local SLMs + Theme/2D Studio + 365-Day Insights | — | 🎁 14d trial | ✅ Lifetime |
| Zero-Server Phone ↔ Desktop Synergy (Phone Mic / Clipboard / OCR / BLE) | — | 🎁 14d trial | ✅ Shared Seats (1 seat per linked device) |
| E2EE WebDAV (`.tfsync`) Cloud Sync & Email Seat Transfer | — | — | ✅ Lifetime |

> 💎 **Pay Once, Own Forever (Zero Subscriptions)**: Launch pricing **1 Device `$19` · 3 Devices ⭐ `$35` · 5 Devices `$49`** (Reg. `$29 / $55 / $79`, tax exclusive; unbind or transfer devices anytime via email verification) → **[Compare Plans & Earn Free Community Codes](https://typefree.xuezhao.space/pro.html?lang=en)**.

---

## 📚 User Guides by Task

| What Do You Want to Do? | Jump Straight Here |
| :--- | :--- |
| 📱 **Resize the mobile keyboard, import Rime `.zip` schemas, or use the floating voice capsule?** | [📘 Android Mobile User Guide](docs/features-guide_EN.md) |
| 🖥️ **Install on Mac/Windows, grant permissions, check hotkeys, link your phone, or uninstall cleanly?** | [🖥️ macOS & Windows Desktop Guide](https://typefree.xuezhao.space/docs/desktop/en/) |
| 🔌 **Claim a free-tier cloud API key or set up Gemini, Groq, OpenAI, Ollama & DeepSeek?** | [🔌 BYOK, Free-Tier & Local API Setup Guide](docs/api-setup-guide_EN.md) |
| ✨ **Type `①`–`⑩`, financial uppercase, ±10yr dates, wildcard code lookups, or undo & re-edit commits?** | [✨ Hidden Tricks & Shortcuts Guide](docs/hidden-tricks-and-shortcuts-guide_EN.md) |
| 🎨 **Customize switch sounds, build 2D layouts, or prompt AI to design themes & convert `.scel` dicts?** | [🎨 Customization & AI Prompts Guide](https://typefree.xuezhao.space/docs/custom/en/) |
| 🇨🇳 **阅读简体中文文档与国内直连配置教程？** | [🇨🇳 简体中文 README](README.md) · [国内 API 配置指南](docs/domestic-api-setup-guide.md) |

---

## 🏗️ Architecture & Build from Source

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/diagrams/arch-ecosystem-concept-en-dark.svg" />
    <source media="(prefers-color-scheme: light)" srcset="docs/diagrams/arch-ecosystem-concept-en-light.svg" />
    <img src="docs/diagrams/arch-ecosystem-concept-en-light.svg" alt="TypeFree Open-Core Cross-Platform and Zero-Server Ecosystem" width="100%" />
  </picture>
</p>

<details>
<summary>📐 Expand Android Dual-Engine Isolation &amp; Hybrid Privacy Routing Diagrams</summary>

#### Android Dual-Engine & `:local_ai` Process Isolation
<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/diagrams/arch-android-engine-en-dark.svg" />
    <source media="(prefers-color-scheme: light)" srcset="docs/diagrams/arch-android-engine-en-light.svg" />
    <img src="docs/diagrams/arch-android-engine-en-light.svg" alt="TypeFree Android Dual-Engine and Process Isolation Architecture" width="100%" />
  </picture>
</p>

#### Hybrid AI Routing & Zero-Trust Privacy Boundary
<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/diagrams/arch-hybrid-ai-privacy-en-dark.svg" />
    <source media="(prefers-color-scheme: light)" srcset="docs/diagrams/arch-hybrid-ai-privacy-en-light.svg" />
    <img src="docs/diagrams/arch-hybrid-ai-privacy-en-light.svg" alt="TypeFree Hybrid AI Routing and Zero-Trust Privacy Boundary" width="100%" />
  </picture>
</p>

</details>

---

## 🚀 Quick Start (5 Minutes)

1. **Install & Enable**: Download the latest APK (`TypeFree-vX.Y.Z.apk` Official Full Edition or `TypeFree-vX.Y.Z-foss-libre.apk` Pure FOSS Build) from **[GitHub Releases](https://github.com/dengxuezhao/TypeFree/releases/latest)** or the **[Official Website](https://typefree.xuezhao.space/?lang=en)**, launch TypeFree, and follow the setup wizard to enable and switch to TypeFree (optional: grant Accessibility Service only if you want the Global Floating Voice Bubble).
2. **Type & Dictate Offline (Zero API Keys)**: Smart English QWERTY, Rime Chinese input, 26-key gestures, Smart Clipboard 2.0, inline calculator, and custom `.zip` Rime schemas work immediately offline. To dictate offline with zero keys, open **Voice & AI → Offline Models**, tap **Get Resources** to fetch files from GitHub Releases (tag `offline-resources`), then import a `sherpa-onnx` voice model and `Qwen 0.8B` locally. The offline build no longer downloads models in-app.
3. **Connect Cloud AI via BYOK (Optional)**: Go to **Voice & AI → Models & API**, store your own API key in the encrypted **Provider Vault**, pick a 1-tap preset, and run **⚡ 1-Token Speed Test** to rank models by real latency on your network.

| Recommended Setup | Speech-to-Text (STT) | Polish / Write / Ask AI (LLM) | Best For |
| :--- | :--- | :--- | :--- |
| **100% On-Device Offline** | Local `SenseVoiceSmall` / `Paraformer` | Local `Qwen 0.8B` (`llama.cpp`) | $0 cost, audio never leaves device |
| **Global Single-Key Streaming** | Google `Gemini Live WebSocket` | `gemini-3.5-flash-lite` / `gemini-3.8-flash` | Real-time streaming (~0.5–1.5s) |
| **Global Fast Batch** | Groq `whisper-large-v3-turbo` | `gpt-4o-mini` / `gemini-3.5-flash-lite` | High multilingual accuracy |
| **DeepSeek Single-Key** | DeepSeek `/v1/tools/asr` | `deepseek-chat` | Simplest 1-key bilingual setup |
| **Self-Hosted LAN Offline** | Local `whisper.cpp` Server | Local `Ollama` (`qwen3:8b`) | Zero cloud egress, $0 cost |

> Full BYOK recipes (Gemini, Groq, OpenAI, Ollama, DeepSeek & more) → **[BYOK & API Setup Guide](docs/api-setup-guide_EN.md)**.

---

## 📦 Editions & Lifetime Pricing (Open-Core)

Both APKs share the same signing key so you can switch or upgrade in place without losing dictionaries or settings:
- **Official Full Edition (`TypeFree-vX.Y.Z.apk` · Recommended)**: Includes 100% of the free-forever core, a **14-day full Pro & synergy trial**, and in-app lifetime seat activation.
- **Pure FOSS Libre (`TypeFree-vX.Y.Z-foss-libre.apk`)**: Built 100% from this public GPL-3.0 repository with zero proprietary modules or licensing UI.

| Capability | Pure FOSS (`foss-libre`) | Official Full (Free) | Official Full (Pro Lifetime) |
| :--- | :---: | :---: | :---: |
| Smart English QWERTY + Pinyin / Shuangpin / T9 / Rime Codetables | ✅ Free | ✅ Free | ✅ Free |
| All 8 Offline ASR Models + `Qwen 0.8B` Polish + Unlimited BYOK AI | ✅ Free | ✅ Free | ✅ Free |
| ✦ Jev Context-Aware Reply Drafts, Memory & Redacted Vision | — | 🎁 14d + 30 runs | ✅ Unlimited |
| One-Tap `Qwen 2B / 4B` Local SLMs + Theme/2D Studio + Long-Range Insights | — | 🎁 14d trial | ✅ Lifetime |
| E2EE WebDAV (`.tfsync`) Multi-Device Sync & Self-Service Seat Transfer | — | — | ✅ Lifetime |
| Windows / macOS Native Desktop Companions, Synergy & Upcoming iOS | — | 🎁 14d trial | ✅ Shared Seats |

> 💎 **One-Time Pro Lifetime (Zero Subscriptions · Unbind & Transfer Anytime)**: Early-Bird **1 Device `$19` · 3 Devices ⭐ `$35` · 5 Devices `$49`** (Reg. `$29 / $55 / $79`, tax exclusive) → **[Compare Plans & Earn Free Codes](https://typefree.xuezhao.space/pro.html?lang=en)**.

---

## 📚 Documentation & Build from Source

| Document | Description |
| :--- | :--- |
| [🇨🇳 简体中文 README](README.md) | Simplified Chinese project overview |
| [📘 Complete Feature Guide](docs/features-guide_EN.md) | Redesigned settings, gestures, direct commands, Rime schemas & FAQ |
| [🖥️ macOS & Windows Desktop Guide](https://typefree.xuezhao.space/docs/desktop/en/) | Desktop setup, permissions, hotkeys, phone synergy & troubleshooting |
| [🔌 BYOK & API Setup Guide](docs/api-setup-guide_EN.md) | Gemini Live, Groq, OpenAI, Ollama, DeepSeek & hybrid recipes |
| [🎨 Theme & Dict Customization](https://typefree.xuezhao.space/docs/custom/en/) | Unified mobile/desktop themes, `.tfpack`, 2D layouts & `.scel` skills |
| [📝 Full Changelog](CHANGELOG.md) | Complete release history (v2.5.0 – v4.0.9) |

<summary>💻 Expand Build &amp; Test Commands (Pure FOSS Android + Core)</summary>

```bash
git clone https://github.com/dengxuezhao/TypeFree.git
cd TypeFree
bash rime/src/main/cpp/fetch_librime_deps.sh
bash scripts/fetch_offline_deps.sh
./gradlew :core:test :app:testStandardDebugUnitTest
./gradlew :app:assembleStandardRelease
```

</details>

---

## 🔒 Privacy & Community

- **Zero Central Servers & Zero Telemetry**: No ads, no analytics SDKs, no TypeFree cloud relay. Offline AI runs inside an isolated `:local_ai` process, BYOK connects directly to your chosen provider, password/banking screens automatically mute clipboard and overlays, API keys stay encrypted in Android Keystore, and `LocalPiiRedactor` masks sensitive PII locally.
- **License**: [GNU General Public License v3.0 (GPL-3.0)](LICENSE).
- **Community**: [Discord](https://discord.gg/4GwE7Rk4uZ) · [GitHub Discussions](https://github.com/dengxuezhao/TypeFree/discussions) · [GitHub Issues](https://github.com/dengxuezhao/TypeFree/issues) · Special thanks to the [LINUX DO](https://linux.do/) open-source community.
