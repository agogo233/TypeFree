# TypeFree Complete User Guide (v4.0.9)

This guide covers **TypeFree v4.0.9** (`Android 8.0+` / Target SDK 36), reflecting the redesigned settings layout, instant Settings Search, inline dual-edge keyboard resizing, redesigned `123` / Symbol / Emoji / Text-Edit panels, desktop-aligned direct commands, on-device offline AI (`sherpa-onnx` + `llama.cpp`), BYOK streaming voice, and cross-device synergy.

- Cloud & LAN BYOK API walkthroughs: **[BYOK API Setup Guide](api-setup-guide_EN.md)**
- Quick reference for power-user tricks (`;mq` circled numerals, `'` 5-in-1 guide, ±10yr date shift, `v/V` symbols/math, wildcards & passive calculator): **[Hidden Tricks & Shortcuts Guide](hidden-tricks-and-shortcuts-guide_EN.md)**
- Custom themes, mechanical switches, 2D layouts & `.scel` dict conversion: **[Customization & AI Examples](https://typefree.xuezhao.space/docs/custom/en/)**
- Using TypeFree on macOS or Windows (setup, permissions, hotkeys, phone synergy & troubleshooting): **[macOS & Windows Desktop Guide](https://typefree.xuezhao.space/docs/desktop/en/)**

---

## 1. Quick Start & App Navigation (v4.0.9 Layout)

### 1.1 4-Step Auto-Return Onboarding

You can revisit first-launch setup anytime under `General → About → Replay Welcome Guide`:

1. **Enable & Select TypeFree**: Opens Android Input Method settings and returns automatically as soon as TypeFree is enabled and selected.
2. **Choose Primary Layout & Optional Lexicons**: Pick Smart English QWERTY, 26-key Full Pinyin, Native 9-Key T9, any of the 6 Shuangpin layouts, or open-source codetables. Pinyin users can queue extended dictionaries (`Full Rime Ice`, `Tencent Vectors`, `41448 Big Charset`) and a 3-tier grammar model (`Baguwen Lite`, `Baguwen Standard`, or `Wanxiang LTS`) in the background without blocking onboarding.
3. **Choose Offline AI or BYOK Cloud Streaming**:
   - **Zero-Key On-Device Offline AI**: Download open-source `sherpa-onnx` speech models + the free fine-tuned `Qwen 0.8B` text polisher. Runs 100% offline at $0 API cost.
   - **Bring Your Own Key (BYOK)**: Connect Google Gemini Live, OpenAI, Groq, DeepSeek, local LAN Ollama, or Mainland China streaming providers for ~`0.3s` live dictation.
4. **Live Typing & Dictation Sandbox**: Test real keyboard gestures and voice polishing before leaving setup.

### 1.2 Four Main Tabs & Instant Settings Search

TypeFree `v4.0.9` includes an **instant Settings Search bar** at the top of the app — search by English keywords, Chinese terms, or Pinyin initials to jump straight to any toggle.

| Bottom Tab | Sub-Sections & Core Controls |
| :--- | :--- |
| **Home** | Top brand/Pro badge & model readiness pill; self-healing setup alert bar (hidden automatically when healthy); **7-Day Input Overview** (dual typing + voice chart, `Voice History`, `Expression Insights`); `2×2` quick tiles (Active Scheme, Keyboard Theme, Desktop Synergy, Phrases & Clipboard); Floating Voice Capsule toggle + inline typing sandbox |
| **Keyboard** | Four segments — **`Scheme \| Gestures \| Lexicon \| Appearance`**: `Scheme` (layout grid, 6 Shuangpin layouts & codetables, sizing & candidate font size, habits & 11-group fuzzy Pinyin, collapsed Advanced Tuning); `Gestures` (visual 26-key/T9 3-way gestures + semicolon `;` quick symbols); `Lexicon` (engine status & UserDB pruning, 3 Pinyin extension packs, 3-tier grammar models, custom dicts & codetable management); `Appearance` (live keyboard preview, Theme Bazaar, 2D Layouts, My Themes, Studio & 5 synthesized switch sounds) |
| **Voice & AI** | Three segments — **`Voice & Hotwords \| AI Assistant \| Models & API`**: `Voice & Hotwords` (live streaming, auto-pause media, Whisper mic boost, cursor context, personal & domain hotwords, auto-learned corrections); `AI Assistant` (top-bar Ask AI, AI sentence completion, ✦ Reply Assist + local memory, custom tones & per-app rules, quick translate); `Models & API` (clean 2-card home: **On-Device Offline Engine** + **Cloud Single-Key Quick Setup**, Token usage entry, plus two collapsible drawers for multi-slot mix-and-match / JSON backup and gateway / 1-Token latency speed test) |
| **General** | Top cross-device & asset group (**Desktop LAN/BLE Synergy**, **WebDAV E2EE Cloud Sync & Snapshots**, **Clipboard, Phrases & Direct Commands**); Appearance (`Light / Dark / System`), haptics with 3-tier tactile tester, key sounds, panel memory, Trilingual UI (`English / 简体中文 / 繁體中文`); Pro seat activation & management, local numeric stats controls, and About (updates, privacy policy, zero-PII diagnostic snapshot export) |

---

## 2. Dual-Engine Typing: Smart English, Pinyin, T9, Shuangpin & Rime Codetables

TypeFree combines an offline **Smart English QWERTY** engine with natively compiled **C++ `librime 1.17.0`** (`librime-lua`, `librime-predict`, optional `librime-octagram`).

### 2.1 Built-In & One-Tap Input Schemes

- **Smart English QWERTY**: 100% offline swipe-to-type, auto-correct, bigram next-word predictions, auto-capitalization, double-space period, and clean switching with CJK schemes (`melt_eng` mixed English also works inside Pinyin).
- **26-Key Full Pinyin (`rime_ice`)**: Full-sentence Pinyin with dynamic frequency tuning and **28 individually toggleable safe Pinyin typo-correction rules** (`Keyboard → Scheme → Advanced Tuning`).
- **Native 9-Key T9 (`t9`)**: Shares the Rime Ice lexicon with zero bloat, features a dynamic left syllable-locking column, **28-digit reversible sliding-window clause anchoring**, and **3-tier progressive Backspace acceleration** (`1 → 3 → 8` chars/tick while composing) for smooth 60+ key long sentences.
- **6 Built-In Shuangpin Layouts**: Xiaohe, Ziranma, Microsoft, Sogou, Intelligent ABC, and Ziguang Shuangpin — layouts requiring `;` automatically add a 27th `;` key on row 2 in Chinese mode.
- **Open-Source Codetables & Custom `.zip` Schemas**: Install Wubi 86, Tiger Code, XKJD6, Yi, Cangjie 5, or Quick 5 from the Bazaar in one tap, or import any standard `.zip` Rime schema (plain `.schema.yaml` + `.dict.yaml`/`.tsv` or precompiled `build/*.table.bin`) with self-healing dependency recovery and automatic archetype isolation.

### 2.2 Ergonomics, Panels & Precision Controls

- **Inline Dual-Edge Keyboard Resizing (v4.0.9)**: Tap `⊞ → Resize` from the keyboard toolbar to drag the top and bottom edges directly over the live keyboard — continuously adjusting key height (`85%–125%`, default `108%`) and bottom lift (`0–64dp`, default `36dp`) inside a jitter-free fixed stage.
- **1,200-Candidate Deep Pagination**: Expanding the candidate grid loads 80 candidates immediately and pages smoothly up to 1,200 items so lower-frequency homophones remain reachable; collapsing restores the compact window automatically. Long-press any candidate to pin or delete/block.
- **Inline Preedit**: Optional in-editor composing text (`Keyboard → Scheme → Advanced Tuning`) with async-editor guards (QQ compatible).
- **Redesigned `123`, Emoji, Symbol & Text-Edit Panels**:
  - Horizontal and 9-grid `123` number panels with dedicated split **Emoji** (Unicode Emoji 18.0 + Kaomoji, skin-tone long-press picker) and categorized **Symbol** drawers (circled numbers, units, Greek, math, auto-centering paired brackets).
  - Official **WeChat-Style Split Symbol/Emoji** layout (`wechat-split-symbol-emoji`) in Theme Bazaar plus customizable spacebar side symbols.
  - Dedicated **Text-Edit** tool panel with directional cursor movement, selection toggle, Select All, Cut, Copy, and Paste.
- **Passive Inline Calculator**: Typing valid arithmetic expressions like `125*8=` or `(35+15)*2` surfaces a one-tap computed result chip in the suggestion bar.

### 2.3 Extended Lexicons & 3-Tier Grammar Models (`Keyboard → Lexicon`)

- **Three On-Demand Pinyin Packs**: `Full Rime Ice` (~580k entries, SHA-256 verified), `Tencent Word Vectors`, and **`41448 Big Charset`** (~0.4 MB, 46,000+ rare CJK characters appended at low priority so everyday ranking stays clean; independently uninstallable).
- **3-Tier Context Grammar Models**: Choose between `Baguwen Lite` (~10 MB), `Baguwen Standard` (~39 MB), and `Wanxiang LTS Flagship` (~366 MB) with isolated download/deploy progress bars.
- **UserDB Pruning & Codetable Tools**: Scan and clean stale low-frequency UserDB entries while protecting custom/rare words; manage `ext/` sub-dictionaries (`initial_quality: -1`), `_top` pinned words, `_user` custom words, blocked words, PangIME context dark dicts, and `ocul` dual lookup.

---

## 3. Gestures, Semicolon Quick Symbols & Desktop-Aligned Direct Commands

### 3.1 26-Key 3-Way Gestures & Keycap Badges

Every letter key decouples **Tap**, **Flick-Up** (punctuation, paired auto-centering brackets, Undo `i`, Repeat `f`), and **Long-Press** (digits `1–0`, symbols, Select All `a`, Cut `x`, Copy `c`, Paste `v`). Customize or reset every key visually under `Keyboard → Gestures`, and choose between `Flick-Up Badges`, `Long-Press Badges`, or `Hidden Badges`. Flicking up on Backspace undoes the last commit; flicking up on Period triggers `/` commands.

### 3.2 Semicolon (`;`) Quick Symbols

From an empty buffer, typing `;` followed by a letter or 2–4 key sequence inserts symbols, auto-centering paired brackets, or editor actions (`;;` semicolon, `;i` undo, `;f` repeat, `;j/k/o/y` paired brackets). Edit visually under `Keyboard → Gestures` and sync seamlessly with macOS and Windows.

### 3.3 Single-Tap `/` Menu, Dynamic Phrases & Direct Commands

Typing `/` alone (or flicking up on Period) opens the discovery menu for built-in commands and personal phrases (also reachable in T9 via numeric codes like `/77` for `/rq`):

| Built-In `/` Command | T9 Code | Action |
| :--- | :---: | :--- |
| `/rq` | `/77` | Date & weekday candidates (with day offsets) |
| `/sj` | `/75` | Current time & full timestamp |
| `/nl` | `/65` | Chinese lunar & sexagenary calendar date |
| `/xq` | `/97` | Day of week |
| `/fi` | — | Reverse-lookup code of last committed or clipboard characters |
| `/dz` | — | Toggle single-character filter mode |
| `/ai` | `/24` | Open top-bar Ask AI card |

- **Dynamic Phrase Templates & 4-Format Batch Import/Export**: Phrases support `{{date}}`, `{{time}}`, `{{lunar}}`, `{{clipboard}}`, and `{{cursor}}` placeholders plus optional voice trigger phrases (`0ms` local expansion). Batch import/export auto-detects **TSV, Rime phrase tables, JSON, and CSV** under `General → Clipboard & Phrases`.
- **Desktop-Aligned Direct Commands (v4.0.9)**: Mobile now shares the desktop direct-command registry supporting multiline `$cmd(...)` templates, `$ddcmd(...)` editor/clipboard action sequences, and safe URL actions while preserving multiple commands bound to the same code.

---

## 4. On-Device Offline AI, BYOK Streaming Voice & Floating Voice Capsule 2.0

### 4.1 100% On-Device Offline AI (`sherpa-onnx` + `llama.cpp`)

Under `Voice & AI → Models & API → On-Device Offline Engine`:

- **8 Free Open-Source Speech Engines (`sherpa-onnx`)**: Includes SenseVoiceSmall (multilingual), Paraformer & Zipformer (streaming bilingual), FireRedASR, Moonshine, and Whisper variants running inside an isolated `:local_ai` process.
- **Fine-Tuned On-Device SLMs (`llama.cpp`)**: Strip spoken fillers (*"um", "uh", "actually wait"*), resolve mid-sentence revisions, and restore clean punctuation offline. **`Qwen 0.8B`** is free forever; **`Qwen 2B` and `Qwen 4B`** unlock with TypeFree Pro (manual `.gguf` import is also supported).
- **Strict Offline Lock**: Blocks business network requests at the app layer so audio and text never leave your device.

### 4.2 BYOK Streaming Dictation & Audio Enhancements

Connect your own API key (Google Gemini Live, OpenAI, Groq, DeepSeek, Alibaba Bailian, Volcengine SeedASR 2.0, SiliconFlow, or LAN `Ollama` / `whisper.cpp`) from the single-key home card, or expand the bottom drawers for 4-slot mix-and-match routing and concurrent **⚡ 1-Token Latency Waterfall** tests. See the **[BYOK API Setup Guide](api-setup-guide_EN.md)**.

- **Tap or Hold Mic**: Tap for hands-free toggle, hold to push-to-talk, tap `✕` to cancel; dictations over 60 seconds roll seamlessly across silence boundaries.
- **Live Composing Write**: Partial transcripts stream directly into the active text box and swap in-place to the polished final text with one-tap **↶ Undo** and cursor-move protection.
- **Audio & Learning Tools**: Whisper soft-gain boost, auto-pause/resume background media, 80-char cursor context awareness, and Myers-Diff auto-learned hotwords when you manually correct proper nouns within 60 seconds.

### 4.3 Floating Voice Capsule 2.0

Enable from **Home** or `Voice & AI → Voice & Hotwords` (optional Overlay + Accessibility permissions) to dictate over any keyboard:

- **1:1 Finger-Locked Dragging & Idle Edge Dock**: Smooth decelerating edge snap, 4-second idle half-dock ear, automatic avoidance above third-party keyboards, and drag-to-bottom temporary hide (restorable from notification).
- **Unified Tap & Hold Gestures**: Tap to toggle or hold (`≥280ms`) to talk (slide inward/upward to cancel).
- **Live 2-Line Subtitles & Mode Pills**: Tap `Dictate / Translate / Write / Edit` directly on the capsule (tap active `Translate` again to cycle target languages), with one-tap Undo, failed-audio Retry, and clipboard fallback Re-insert. Auto-hides on password, banking, and payment screens.

---

## 5. In-Keyboard AI Workbench, Smart Clipboard 2.0 & Expression Insights

- **✍️ Help Write (Zero Screen Reading)**: Draft from quick genre chips or polish/shorten/expand existing rough notes without reading any screen content.
- **🔍 Top-Bar Ask AI**: Appears automatically after 2+ characters (or `/ai`); answers stream inside an in-keyboard card so you never accidentally send queries to a chat — dismiss cleanly or insert in one tap.
- **🪄 Voice Rewrite & 🌐 Quick Translate**: Select text to rewrite by voice or preset; swipe up on the mic key for an arc language wheel.
- **✦ Reply Assist (On-Demand + Local Redaction)**: Strictly off until tapped. Reads visible chat context (plus optional redacted screenshot if enabled), masks phone numbers, IDs, bank cards, and emails locally via `LocalPiiRedactor` before calling your chosen LLM, and offers multiple draft cards that never auto-send.
- **📋 Smart Clipboard 2.0 (200 Items) & Big-Bang Splitter**: Stores text and images (up to 200 unpinned + unlimited pinned items); surfaces dual top-bar pills for OTP codes/parcel pickup codes vs. full text; includes horizontal drag-selection Big-Bang word splitting, password-manager filtering, and Android 11+ inline password autofill.
- **📊 Expression Insights (`Home → Insights`)**: 100% local numeric-only metrics (typed vs. dictated characters, keystrokes saved, voice duration, token usage) with shareable poster themes and bidirectional 365-day aggregation across paired desktop devices.

---

## 6. Themes, Switch Audio & 2D Layouts (`Keyboard → Appearance`)

Browse **24 official Bazaar themes, 7 layouts, and 6 open-source schemas** with a live top preview, add third-party Git repositories, load `.tfpack` 32-key pop-out packs, enable dynamic weekday (`todayColor`) or per-app themes, switch among 5 synthesized `44.1kHz` mechanical switches, and share themes/layouts via lossless offline `TF2:` / `TFL2:` QR codes. See **[Customization & AI Examples](https://typefree.xuezhao.space/docs/custom/en/)** for full specs and copy-paste AI prompts.

---

## 7. Cross-Device Synergy & Tombstone Cloud Sync (Official Full Edition)

### 7.1 Zero-Server Phone ↔ Windows / macOS Synergy (`General → Desktop Synergy`)

Scan the desktop QR code for mutual-TLS (`mTLS`) encrypted LAN pairing (binding physical Wi-Fi to bypass VPN TUN proxies), with automatic **Bluetooth BLE L2CAP** multiplexed fallback on AP-isolated or offline networks:

- **1-Tap Lossless Device Migration**: Transfer saved API credentials, schemes, phrases, semicolon quick symbols, personal dicts, Rime pinned/custom rules, and custom themes from phone to PC/Mac right after pairing.
- **Wireless Phone Mic & Snap-to-Desktop OCR**: Speak into your phone to type directly at your desktop cursor, or snap/pick a photo on your phone to OCR text straight into the active desktop window.
- **Bidirectional Text/Image Clipboard, Office Inbound-Only Lock & Desktop AI Borrow**: Sync clipboard seamlessly, lock direction to phone-to-PC only in sensitive office environments, or borrow desktop local LLM compute over LAN.

### 7.2 E2EE WebDAV Sync (`.tfsync`) with Tombstone Ledger (`General → WebDAV Sync`)

- Encrypts your entire bundle client-side with your passphrase before uploading to any standard WebDAV server.
- **Field-Level LWW + Clock-Skew-Safe Tombstone Ledger**: Deleting a phrase, hotword, or Rime rule stays deleted across all devices without stale-peer resurrection.
- **Local & Cloud Rolling Snapshots**: Restore any previous snapshot in one tap from the split `Local / Cloud` snapshot tabs, plus automatic UserDB size warnings and full local `.json` backup/restore under `Voice & AI → Models & API`.

---

## 8. Privacy Controls & Troubleshooting FAQ

### 8.1 Privacy & Security Guarantees

- **Zero Central Keystroke Servers & Zero Telemetry**: No ads, no analytics SDKs, no cloud relay. API keys stay encrypted locally in Android Keystore / `EncryptedSharedPreferences`.
- **Automatic Shield & Incognito Mode**: Password fields, payment/banking apps, and manual Incognito Mode immediately suspend word learning, clipboard capture, stats, floating overlays, and context reading.
- **Zero-PII Diagnostic Snapshot**: Under `General → About`, copy or export a diagnostic snapshot containing only app/engine/OS metadata — zero typed text, clipboard content, or secrets.

### 8.2 Quick FAQ

1. **Where did a specific setting move after the `v4.0.9` overhaul?**
   - Tap the **Settings Search bar** at the top of the app and search by English keyword, Chinese term, or Pinyin initials.
2. **How do I import a custom Rime `.zip` schema or add incremental codetable words?**
   - Import legal `.zip` bundles under `Keyboard → Lexicon → Import Rime Schema (.zip)`. To add extra wordlists without touching precompiled `.table.bin` tables, use `Codetable Advanced Management → Sub-Dictionaries (ext/)` for Tab-separated `.dict.yaml` / `.tsv` files (up to `64 MB`) or `_top / _user` for individual pinned/custom entries, then tap **Redeploy**.
3. **Why does upgrading from `v3.8.3` or earlier show a signature conflict?**
   - `v3.9.0+` unified onto the official release signing key. Export a full `.json` backup inside the old build, uninstall it, install `v4.0.9`, and import your backup. All `v3.9.0+` releases upgrade in place smoothly.
4. **Dictation says "Stage 1 STT API Key not configured"?**
   - Either download a free on-device `sherpa-onnx` ASR model under `Voice & AI → Models & API → On-Device Offline Engine`, or configure a cloud STT key following the **[BYOK API Setup Guide](api-setup-guide_EN.md)** and verify with **⚡ 1-Token Speed Test**.
