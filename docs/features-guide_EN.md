# TypeFree Android User Guide (v4.1.0)

This guide covers **TypeFree for Android** (`Android 8.0+`). Use the task table below to jump straight to what you want to do in seconds.

> **Can't find a toggle?** Tap the **Settings Search bar** at the top of the TypeFree app and type any keyword (e.g., *resize*, *fuzzy*, *offline*, *sync*) to jump right to it.

### ⚡ Quick Jump by Task

| What Do You Want to Do? | Fastest Path | Section |
| :--- | :--- | :--- |
| **Change keyboard height or bottom chin padding** | Open keyboard → tap top-left `⊞` → **Resize** → drag top/bottom edges | [2.2 Resize & Panels](#22-resize-keyboard-deep-candidates-and-built-in-panels) |
| **Switch between Smart English, Pinyin, T9, Shuangpin, or Wubi** | App → **Keyboard** tab → `Scheme` (1-tap codetables under `Lexicon`) | [2.1 Input Schemes](#21-switch-english-pinyin-t9-shuangpin-and-codetables) |
| **Import a custom Rime `.zip` schema or extra wordlist** | `Keyboard → Lexicon → Import Rime Schema (.zip)` or `Sub-Dictionaries` | [2.3 Import Rime & Dicts](#23-import-custom-rime-schemas-and-add-words) |
| **Dictate 100% offline for $0 (no account or API key)** | `Voice & AI → Models & API → On-Device Offline Engine` → download ASR + `Qwen 0.8B` | [4.1 Free Offline Voice](#41-option-1-free-on-device-offline-voice-0-cost-zero-keys) |
| **Connect a free-tier cloud API or your own Gemini / Groq / OpenAI / DeepSeek key** | `Voice & AI → Models & API → Cloud Single-Key` → paste key (auto-matches models) | [4.2 Free-Tier & BYOK Voice](#42-option-2-free-tier-cloud-apis-or-your-own-byok-key) |
| **Use TypeFree voice dictation over another keyboard** | **Home** tab → turn on **Floating Voice Capsule** | [4.4 Floating Voice Capsule](#44-floating-voice-capsule-use-over-any-keyboard) |
| **Type fast symbols, dates, or text-expansion snippets** | Swipe up on letters; type `;` for quick symbols; type `/` for snippets & dates | [3. Gestures & `/` Snippets](#3-gestures-quick-symbols-and-text-snippets) |
| **Link your Windows / Mac computer or set up cloud sync** | Open `Phone Synergy` on desktop → tap **Home → Desktop Synergy** on phone to scan QR | [7. Desktop Link & Sync](#7-cross-device-synergy-and-webdav-sync) |

- Companion guides: **[BYOK & Local API Setup](api-setup-guide_EN.md)** · **[macOS & Windows Desktop Guide](https://typefree.xuezhao.space/docs/desktop/en/)** · **[Hidden Tricks & Shortcuts](hidden-tricks-and-shortcuts-guide_EN.md)** · **[Theme & Dict Customization](https://typefree.xuezhao.space/docs/custom/en/)**

---

## 1. First-Time Setup & App Layout

### 1.1 3-Minute Onboarding

When you first open TypeFree, follow the 4-step welcome flow (replayable anytime under `General → About → Replay Welcome Guide`):

1. **Enable & Select TypeFree**: Tap to enable TypeFree in Android settings and select it as your active keyboard — the app returns automatically.
2. **Pick Your Main Layout**: Choose Smart English QWERTY, 26-key Full Pinyin, Native 9-Key T9, any of 6 Shuangpin layouts, or open-source codetables (optional extended Pinyin dictionaries and grammar models download quietly in the background).
3. **Choose Offline or Cloud Voice**: Download free **On-Device Offline Models** for airplane-mode dictation, paste a **BYOK Cloud API Key**, or finish setup and scan your computer's QR code to migrate everything in one tap.
4. **Test Live**: Try typing gestures and voice cleanup right inside the sandbox box.

### 1.2 Where Everything Lives (4 Bottom Tabs)

| Bottom Tab | What You Control Here |
| :--- | :--- |
| **Home** | Model readiness status, 7-day typing & voice stats, `2×2` quick tiles (Active Scheme / Theme / Desktop Synergy / Phrases & Clipboard), **Floating Voice Capsule toggle**, and live typing sandbox |
| **Keyboard** | Four segments: **`Scheme`** (layouts, Shuangpin, font sizes, fuzzy Pinyin & typo rules) · **`Gestures`** (visual 26-key swipe/hold map & `;` quick symbols) · **`Lexicon`** (extended dicts, grammar packs, `.zip` schema import & custom words) · **`Appearance`** (25 Bazaar themes, `.tfpack` animated packs, 2D layouts & 5 mechanical switch sounds) |
| **Voice & AI** | Three segments: **`Voice & Hotwords`** (live streaming text, Whisper mic boost, custom hotwords) · **`AI Assistant`** (Ask AI, ✦ Reply Assist & contact memory, writing tones, quick translate) · **`Models & API`** (offline model downloads, 1-key cloud setup, multi-slot mix-and-match & speed test) |
| **General** | **Desktop LAN/BLE Synergy**, **WebDAV E2EE Cloud Sync & Snapshots**, **Clipboard & Phrases**, Light/Dark UI, haptics & key sounds, UI language (`English / 简体中文 / 繁體中文`), **Pro seat activation & email restore**, updates, and privacy-safe diagnostics |

---

## 2. Everyday Typing, Resizing & Importing Dictionaries

### 2.1 Switch English, Pinyin, T9, Shuangpin and Codetables

Go to `Keyboard → Scheme` to pick or combine your layouts:
- **Smart English QWERTY**: 100% offline glide typing (swipe across letters), spell-check auto-correct, next-word predictions, auto-capitalization, and double-space period.
- **26-Key Full Pinyin (`rime_ice`)**: Full-sentence Chinese + mixed English (`melt_eng`), with 11 fuzzy-Pinyin groups (`Habits → Fuzzy Pinyin`) and 28 toggleable typo-fix rules (`Advanced Tuning`).
- **Native 9-Key T9 (`t9`)**: Shares the full Pinyin dictionary with a left syllable filter bar and progressive Backspace acceleration when holding delete.
- **6 Built-In Shuangpin Layouts**: Xiaohe, Ziranma, Microsoft, Sogou, Intelligent ABC, and Ziguang (layouts using `;` automatically add a `;` key in Chinese mode).
- **1-Tap Open-Source Codetables**: Install **Wubi 86, Tiger Code, XKJD6, Yi, Cangjie 5, or Quick 5** in one tap under `Keyboard → Lexicon`.

### 2.2 Resize Keyboard, Deep Candidates and Built-In Panels

- **Drag to Resize Height & Bottom Lift**: Pop up the keyboard → tap top-left **`⊞ → Resize`** → drag the top bar (key height) and bottom bar (ergonomic bottom lift) directly over the live keyboard.
- **Find Rare Characters, Pin, or Block Words**: Tap the expand arrow on the right of the candidate bar to browse up to 1,200 candidates; **long-press any candidate** to **Pin to #1** or **Delete / Block** it.
- **Split Emoji, Categorized Symbols & Cursor Edit Pad**: Separate **Emoji** (searchable Emoji 18.0 + Kaomoji) and **Symbol** panels (circled numbers `①`–`㊿`, math, auto-centering paired brackets), plus **`⊞ → Text Edit`** for arrow keys, text selection, Select All, Copy, and Paste.
- **Instant Math in Any App**: Type expressions like `125*8=` or `(35+15)*2` and tap the calculated result chip in the candidate bar.

### 2.3 Import Custom Rime Schemas and Add Words

1. **Import a Full Rime Schema Bundle (`.zip`)**:
   - Download a legal `.zip` schema bundle (plain `.schema.yaml` + `.dict.yaml`/`.tsv` or precompiled `build/*.table.bin`);
   - Go to `Keyboard → Lexicon → Import Rime Schema (.zip)` and select the file;
   - Switch to it under `Keyboard → Scheme`.
2. **Add Bulk Wordlists to a Codetable (`ext/`)**:
   - Go to `Keyboard → Lexicon → Codetable Advanced Management → Sub-Dictionaries (ext/) → Import`;
   - Pick your `.dict.yaml` or Tab-separated `.tsv` (`word<Tab>code`, up to `64 MB`) and tap **Redeploy**.
3. **Pin or Coin Individual Words**:
   - Use `Codetable Advanced Management → Custom & Pinned Words (_top / _user)` for instant hot-reloaded entries.
4. **Optional Large Pinyin Packs**:
   - Under `Keyboard → Lexicon`, Pinyin users can download `Full Rime Ice` (580k words), `Tencent Vectors`, `41448 Big Charset` (rare characters ranked at the bottom so common candidates stay clean), and a 3-tier context grammar model (`Baguwen Lite / Standard` or `Wanxiang LTS`).

---

## 3. Gestures, Quick Symbols and Text Snippets

### 3.1 26-Key Swipe-Up & Long-Press Shortcuts

Every letter key supports independent **Tap**, **Swipe-Up**, and **Long-Press** actions (all editable visually under `Keyboard → Gestures`):
- **Hold top row `Q`–`P`**: Digits `1`–`0`.
- **Hold `A / X / C / V`**: Select All / Cut / Copy / Paste.
- **Swipe up `Y / O / P / H / J / K / L`**: Inserts paired brackets/quotes (`《》`, `「」`, `『』`, `[]`, `“”`, `（）`, `〔〕`) and **places the cursor automatically inside the pair**.
- **Two huge time-savers**: **Swipe up on Backspace** undoes your last commit (within 15s it restores your raw code to re-pick); **swipe up on Period (`.`)** types `/` to open snippets and quick commands.

### 3.2 Semicolon (`;`) Quick Symbols & `/` Dynamic Snippets

- **Semicolon `;` Quick Symbols**: From an empty buffer, press `;` + a key for instant punctuation or actions — e.g., `;;` for `;`, `;mq`–`;mp` for circled `①`–`⑩`, `;i` to Undo, `;f` to Repeat.
- **Type `/` for Built-In Quick Commands**:
  - `/rq` (T9 `/77`): Today's date & weekday (shift days live before committing);
  - `/sj` (T9 `/75`): Current time & Unix timestamp;
  - `/nl` (T9 `/65`): Lunar calendar date;
  - `/fi`: Reverse-lookup schema codes for characters in your clipboard;
  - `/ai` (T9 `/24`): Open the in-keyboard **Ask AI** card.
- **Create Personal Text Snippets**:
  Open `General → Clipboard & Phrases` to add your own `/shortcut` expansions (emails, addresses, templates). Supports live placeholders like `{{date}}`, `{{clipboard}}`, and `{{cursor}}` (exact caret landing spot), optional **0ms spoken voice triggers**, and batch TSV / CSV / JSON / Rime import & export.

> For advanced power-user tricks (RMB uppercase `v1234.56`, stroke lookup `uhspn`, backtick wildcard search, and more), see the **[Hidden Tricks & Shortcuts Guide](hidden-tricks-and-shortcuts-guide_EN.md)**.

---

## 4. AI Voice Dictation: Free Offline vs. Cloud BYOK

TypeFree cleans up spoken fillers (*"um", "uh", "actually wait make it Tuesday"*) and formats punctuation automatically. Choose 100% free local models, your own cloud API key, or a hybrid of both.

### 4.1 Option 1: Free On-Device Offline Voice ($0 Cost, Zero Keys)

1. Go to `Voice & AI → Models & API` and tap **On-Device Offline Engine → Manage Models**.
2. **Download a Speech Model (Ear)**: Pick **`SenseVoiceSmall`** (fast multilingual) or **`Paraformer`** (bilingual streaming) — all 8 `sherpa-onnx` models are free.
3. **Download the Polisher Model (Brain)**: Download the free **`Qwen 0.8B`** model (Pro also unlocks larger `Qwen 2B / 4B` models or custom `.gguf` import).
4. Optional: Turn on **Strict Offline Lock** on the card so zero business network requests leave the app.

### 4.2 Option 2: Free-Tier Cloud APIs or Your Own BYOK Key

> **No API key yet and don't want to prepay?** You can register a free-tier key with zero credit card required on **Google AI Studio**, **GroqCloud**, **SiliconFlow** (free STT + free Qwen), **Zhipu `glm-4-flash`**, or **Alibaba Bailian** (1M free new-user tokens) — follow the step-by-step signup guide in **[BYOK, Free-Tier & Local AI Setup Guide](api-setup-guide_EN.md)**.

1. Open `Voice & AI → Models & API` and pick your provider under **Cloud Single-Key Quick Setup** (Google Gemini, SiliconFlow, Alibaba Bailian, Volcengine, DeepSeek, or Custom / Gateway).
2. Paste your API key and activate — **in `v4.1.0`, TypeFree automatically probes your key and assigns compatible speech, polishing, and Reply Assist models**.
3. Want to mix providers (e.g., **free local offline ASR + free Zhipu `glm-4-flash` or DeepSeek** so raw audio never uploads) or benchmark latency? Expand the bottom **Multi-Slot Mix & Match** and **⚡ 1-Token Speed Test** drawers.

### 4.3 Everyday Dictation Tips

- **Tap vs. Hold Mic**: **Tap** the mic for hands-free dictation (tap again to finish); **hold** the mic to push-to-talk and commit on release.
- **Hold Mic & Swipe Up**: Opens the arc language wheel to translate your speech directly into another language.
- **Auto-Learned Names & Jargon**: If you manually fix a misheard proper noun within 60 seconds of dictation, TypeFree automatically remembers it as a personal hotword (manage hotwords anytime under `Voice & Hotwords`).

### 4.4 Floating Voice Capsule (Use Over Any Keyboard)

Prefer keeping another keyboard for typing while using TypeFree for voice and AI?
1. Toggle on **Floating Voice Capsule** at the bottom of **Home** and grant Overlay permission (plus optional Accessibility for direct text insertion).
2. The capsule rests half-docked at the screen edge when idle: **tap** for hands-free, **hold** to talk, **swipe inward/up** to cancel, or tap `Dictate / Translate / Write / Edit` right on the pill. It hides automatically on password and banking screens.

---

## 5. In-Keyboard AI Tools & Smart Clipboard 2.0

- **✍️ Help Write (Zero Screen Reading)**: Tap `Help Write` on the toolbar to draft from genre chips or polish/shorten/expand existing text by voice or inline typing — never reads your screen.
- **🔍 Top-Bar Ask AI**: Type 2+ characters (or `/ai`) and tap `Ask AI`. Answers stream inside the keyboard card so you never accidentally send a prompt into a chat; dismiss cleanly or insert in one tap.
- **🪄 Speak-to-Edit**: Select text in any editor, tap `Rewrite`, and speak how you want it changed (*"make this more polite"*, *"translate to Japanese"*).
- **✦ Reply Assist (On-Demand + Local PII Masking)**: Strictly inactive until you tap `✦ Reply Assist`. Reads visible chat messages on demand, strips phone numbers, IDs, bank cards, and emails locally via `LocalPiiRedactor`, and generates multiple draft replies (never auto-sends).
- **📋 Smart Clipboard 2.0 (200 Items + BigBang Word Splitter)**: Surfaces 1-tap top-bar pills for copied SMS verification/pickup codes, stores text & images (pin favorites permanently), and lets you tap **Split** to drag-select individual words from long paragraphs.

---

## 6. Themes, Mechanical Switch Audio & 2D Layouts

Open `Keyboard → Appearance` to customize look, sound, and key positions with a live top preview:
- **25 Official Cross-Platform Themes**: Includes `.tfpack` rich-media animated packs (like the *Trilight* launch edition), blank-legend minimalist sets, and e-ink paper themes.
- **5 Synthesized 44.1kHz Switch Sounds**: Switch between `HiFi Thocky`, `Cherry Blue`, `Topre Silent`, `Retro Typewriter` (with brass Enter bell), and `Water Drop`, plus adjustable haptic strength.
- **2D Custom Layouts & AI Theme Prompts**: Pick 5-row developer layouts or one-handed arcs under `2D Layouts`, or generate your own themes and dictionaries with AI using **[Customization & AI Prompts](https://typefree.xuezhao.space/docs/custom/en/)**.

---

## 7. Cross-Device Synergy and WebDAV Sync

The Official Full Edition offers three ways to connect your devices — all sharing the same conflict-free item merge engine (safe to mix without duplicate entries or resurrected deletions):

| Your Scenario | Best Method | Where to Start |
| :--- | :--- | :--- |
| **Phone & computer are both nearby** (wireless mic, live clipboard, camera OCR, 1-tap setup migration) | **Phone ↔ Desktop Synergy** (no cloud drive or passphrase needed; Wi‑Fi mTLS or Bluetooth BLE) | Phone: **Home → Desktop Synergy** → scan computer QR code |
| **Devices aren't online at the same time** (or syncing **Mac ↔ Windows** / **Phone ↔ Phone**) | **E2EE WebDAV Cloud Sync** (Nextcloud, Nutstore, Synology/Alist NAS) | `General → WebDAV Sync` |
| **Air-gapped or manual backup** | **Offline `.tfsync` Encrypted Bundle / Local `.json`** | `General → WebDAV Sync` (export file) or `Models & API` |

### 7.1 Pair with Windows or macOS in 3 Steps (Zero Servers)

1. On your Mac or Windows PC, open TypeFree and click **Phone Synergy** to show the pairing QR code.
2. On Android, tap **Home → Desktop Synergy** and scan the QR code.
3. **What works immediately** (encrypted directly device-to-device; automatically falls back to Bluetooth BLE on isolated office Wi‑Fi):
   - **1-Time Setup Migration**: Merges your dictionaries, phrases, and saved API keys onto your computer automatically (tap **Sync All Now** anytime after future dictionary edits).
   - **Wireless Phone Mic**: Press `Alt+M` (`⌃⌥M` on Mac) to dictate into your phone mic and type straight at your computer cursor.
   - **Live Text/Image Clipboard & Camera OCR**: Copy on one device and paste on the other (OTPs/keys are masked until confirmed); snap paper documents on your phone to insert OCR text on your PC; turn on **Office Inbound-Only Lock** on work PCs so desktop data never flows back out.

### 7.2 Set Up Encrypted WebDAV Sync in 3 Steps

1. Grab your **WebDAV server URL, username, and app password** from Nextcloud, Nutstore, or your NAS.
2. Go to `General → WebDAV Sync`, enter your credentials, and set an **encryption passphrase (4+ chars)** — data is encrypted locally with AES-256-GCM into `typefree_sync.v1.tfsync` before upload.
3. Tap **Sync Now**. TypeFree automatically keeps **local and 4-hour cloud snapshots** before every sync so you can roll back to any point in time in one tap.

### 7.3 Two Helpful Sync Rules to Know

- **Your phone and desktop themes/layouts never overwrite each other**: Routine syncs keep your **active theme** and **active input scheme** separate between mobile and desktop (e.g., T9 on phone vs. Wubi/Pinyin on PC), while still sharing custom `.tftheme.json` files into your theme library. Same-type devices (**Phone ↔ Phone** or **Mac ↔ Windows**) sync active themes/schemes normally.
- **7 Granular Toggles**: Control exactly what syncs — Settings, API Keys, Personal Dict & Phrases, Rime Custom Words & Frequency, Themes & Layouts, Pinned Clipboard, and Numeric Stats.

---

## 8. Pro Activation, Email Seat Restore & Quick FAQ

### 8.1 Activate or Transfer Pro Without Re-Typing Codes (New in v4.1.0)

- **First-Time Activation**: Open `General → TypeFree Pro` and paste your `TF-XXXX` lifetime code (or purchase directly in-app on the Google Play edition).
- **Passwordless Email Restore**: Link your license once to your email address inside an activated app (or on [typefree.xuezhao.space/pro.html](https://typefree.xuezhao.space/pro.html?lang=en)). On any new phone, Mac, or Windows PC, simply enter your **email + 6-digit verification code** to restore your Pro seat or unbind an old device.

### 8.2 Quick Troubleshooting FAQ

1. **Dictation says *"Stage 1 STT API Key not configured"*?**
   - For $0 offline use: go to `Voice & AI → Models & API → On-Device Offline Engine` and download/select an ASR model like `SenseVoiceSmall`.
   - For cloud BYOK: check that your provider key is saved under `Models & API` and run **⚡ 1-Token Speed Test** to confirm green millisecond latency.
2. **Why did the floating voice capsule disappear and clipboard pause in my banking/password app?**
   - By design: TypeFree automatically mutes clipboard capture, word learning, overlays, and context reading on password fields, payment apps, and in manual Incognito Mode.
3. **Upgrading from an old pre-`v3.8.3` build shows a signature conflict?**
   - `v3.9.0+` unified onto the official release signing certificate. Export a `.json` backup in the old app, uninstall it, install `v4.1.0`, and import your backup. All `v3.9.0+` builds (and Official Full ↔ `foss-libre`) upgrade in place without losing data.
4. **How do I report a bug without sharing private text?**
   - Go to `General → About → Diagnostic Snapshot` to copy or export a summary containing only version/engine status — **zero typed text, clipboard items, or API keys** — and share it on [Discord](https://discord.gg/4GwE7Rk4uZ) or [GitHub Issues](https://github.com/dengxuezhao/TypeFree/issues).
