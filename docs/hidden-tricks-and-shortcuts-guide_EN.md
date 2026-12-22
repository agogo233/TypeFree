# TypeFree Hidden Tricks, Shortcuts & Power-User Guide (v4.1.0)

> A practical reference to the high-efficiency built-in tricks across **Android, macOS, and Windows** — verified directly against the v4.1.0 codebase.

---

## 1. Semicolon `;` Quick-Symbol Overlay (Auto-Centered Pairs, Circled Numbers, Undo & Repeat)

Whenever `;` is not a phonetic key in your active schema (**Tiger Code, Xiaohe Flypy, Wubi 86, Rime Ice Full Pinyin, Xiaohe Shuangpin**, etc.; layouts that bind `;` to a vowel such as Microsoft/Sogou Shuangpin disable `;` guide by default), press `;` from an idle buffer to enter the Quick-Symbol Overlay:

### 1.1 Multi-Key Circled Numbers (`①`–`⑩`)

Type `;m` followed by top-row letters `q`–`p` to commit immediately (press `;m` + Space to output `@`):

| Keys | Output | Keys | Output |
| :---: | :---: | :---: | :---: |
| `;mq` | `①` | `;my` | `⑥` |
| `;mw` | `②` | `;mu` | `⑦` |
| `;me` | `③` | `;mi` | `⑧` |
| `;mr` | `④` | `;mo` | `⑨` |
| `;mt` | `⑤` | `;mp` | `⑩` |

### 1.2 Single-Key Symbols, Cursor-Centered Pairs & Quick Actions

| Keys | Result | Keys | Result |
| :---: | :--- | :---: | :--- |
| `;;` | Literal semicolon (`；` / `;`) | `;q` | `：“` |
| `;a` | `！` | `;w` | `？` |
| `;s` | `……` | `;d` | `、` |
| `;g` | `·` | `;x` | `→` |
| `;v` | `——` | `;n` | `=` |
| `;b` | Full-width space (`　`) | `;t` | `Tab` |
| `;y` | `《\|》` (cursor centered) | `;h` | `[\|]` (cursor centered) |
| `;o` | `「\|」` (cursor centered) | `;j` | `“\|”` (cursor centered) |
| `;p` | `『\|』` (cursor centered) | `;k` | `（\|）` (cursor centered) |
| `;l` | `〔\|〕` (cursor centered) | `;m` + Space | `@` |
| **`;i`** | **↶ Undo last commit** | **`;f`** | **↻ Repeat last commit** |

> **Power tip**: Every `;` binding can be customized visually under `Keyboard → Gestures` (Android) or Desktop Settings — including safe editor action macros (delete line, copy line, insert line above/below, jump home/end) — and synced across devices via `.tfsync`.

---

## 2. Apostrophe `'` 5-in-1 Universal Guide Mode (Desktop All Schemas)

> **Platform note**: Natively available across all schemas on **macOS & Windows** physical keyboards. On **Android soft keyboards**, `'` is not routed into this mode by default — use **`Shift + uppercase letter`** from idle on codetables for one-shot English, "Long-press `.` for temporary Shuangpin" in codetable settings, or `v`/`V`, `/rq`, `/sj`, and passive inline math (`125*8=`) for dates and calculations.

Pressing `'` from an **idle Chinese buffer** on desktop (without affecting mid-composition syllable separators like `xi'an` or 3rd-candidate selection) opens a universal 5-in-1 helper across all schemas (Tiger, Wubi, Xiaohe, Full Pinyin, and Shuangpin):

1. **Double-tap `''`**: Commits paired Chinese single quotes `‘|’` with cursor centered (or ASCII `'` in English punctuation mode).
2. **`'` + digit / `=` / `(` (Universal Calculator, RMB Uppercase & Date/Lunar Converter)**: Works even in shape-code schemas without Pinyin `v`-mode — type `'1234.56`, `'(125+37)*8`, `'=2^10`, or `'2026.12.22` for instant calculations, financial uppercase, Gregorian/weekday/Lunar dates, and circled numerals `①`–`⑩`.
3. **`'` + 1–4 lowercase letters (One-Shot Full-Code Passthrough)**: On codetable schemas with full-code tables disabled by default, `'bulw` temporarily passes through rare full-code characters and resets immediately after commit.
4. **`'` + English text (Temporary English & CamelCase Completion)**: Type `'workbuddy` or `'GitHub` to surface learned personal CamelCase words (e.g. `WorkBuddy`) and built-in English completions while automatically returning to Chinese after commit.
5. **Press `'` again or `Enter`**: Force-commits the raw ASCII buffer and exits.

> **Codetable tip (Mobile & Desktop)**: On codetable schemas (Tiger, Wubi, Xiaohe), pressing **`Shift + uppercase letter`** from idle launches one-shot temporary English completion and switches back to Chinese automatically on commit.

---

## 3. Universal `/` Direct Commands, Dynamic Templates & ±10-Year Date Time-Travel

Typing bare `/` from an idle buffer (or swiping up `.` on Android 26-key; T9 supports numeric equivalents) opens a 5-slot self-discovery menu. Double-tap **`//`** to output a literal `/`.

### 3.1 Built-in Universal `/` Commands

| Command | T9 Code | Function |
| :--- | :---: | :--- |
| `/rq` | `/77` | Multiple date formats, weekday, GanZhi Lunar date, plus quick Tomorrow / Yesterday |
| `/nl` | `/65` | GanZhi Lunar calendar and Gregorian + Lunar pair |
| `/sj` | `/75` | `HH:mm`, Chinese time with seconds, and **Unix epoch timestamp** |
| `/fi` | — | **Clipboard reverse code lookup**: extracts up to 12 Hanzi from clipboard and shows schema codes (tap to copy) |
| `/dz` | — | Toggle single-character filter mode |
| `/ai` | `/24` | Open "Ask AI" quick panel |
| `/jc` | — | Open Quick Add Word dialog (auto-fills recent commit / clipboard & derives 4-key code) |
| `/ul` | — | Trigger explicit context dual-lookup rules |

### 3.2 Date Time-Travel (±10 Years)

While `/rq` (or `orq` in Xiaohe) candidates are showing:
- Press **`-` / `=`** or **Left / Right arrows** (or tap day-shift buttons on Android) to shift the date live within **±3,650 days (±10 years)** with weekday and Lunar calendar updating in real time.

### 3.3 Dynamic Snippet Variables & Caret Placement

Personal `/` snippets support real-time template expansion (clipboard/last-commit variables are automatically redacted in Incognito mode):

| Placeholder | Output Example |
| :--- | :--- |
| `{{date}}` / `{{date_cn}}` | `2026-12-22` / `2026年12月22日` |
| `{{date:PATTERN}}` / `{{time:PATTERN}}` | Custom `DateTimeFormatter`, e.g. `{{date:yyyy/MM/dd E}}` |
| `{{date_yyyy}}` `{{date_MM}}` `{{date_dd}}` | Individual year / month / day |
| `{{time}}` / `{{datetime}}` | `20:15` / `2026-12-22 20:15` |
| `{{time_hh}}` `{{time_mm}}` `{{time_ss}}` | Individual hour / minute / second |
| `{{weekday}}` / `{{lunar}}` | Chinese weekday / GanZhi Lunar date |
| `{{clipboard}}` / `{{last}}` / `{{clipboard_or_last}}` | Clipboard text / last committed text / fallback chain |
| **`$\|`** or **`{{cursor}}`** | **Caret landing marker**: positions the cursor here after insertion |

- **0ms Voice Trigger Phrases**: Bind any spoken trigger phrase to a snippet for instant local expansion with zero LLM latency.
- **Safe Duoduo `$ddcmd(...)` & Pang `$cmd(...)` Compatibility**: Supports escaped multi-line templates, safe editor key sequences, and URL-encoded `run(https://...)` lookups with `<last.0>` / `<last.1>`, while strictly blocking shell or executable invocations.

---

## 4. Full Pinyin & Shuangpin Exclusives: `v`/`V` Mode, `u` Lookup & Auxiliary Shape Filter

> Rule of thumb: **lowercase `v`** for Full Pinyin, **uppercase `V`** for Shuangpin. Type bare `v` or `V` to see instant hints.

### 4.1 Numbers, RMB Financial Uppercase, Dates & Live Math

| Example (use `V` in Shuangpin) | Instant Candidates |
| :--- | :--- |
| `v1`–`v10` | Lowercase (`一`), uppercase (`壹`), RMB uppercase (`壹元整`), **circled numbers (`①`–`⑩`)** |
| `v1234.56` | Chinese numerals, financial RMB uppercase (`壹仟贰佰叁拾肆元伍角陆分`), thousand-grouped `1,234.56` |
| `v2026.12.22` (`-` `/` supported) | Gregorian, Chinese numerals date, weekday, GanZhi Lunar date |
| `v2026.12` | Year-Month plus decimal/RMB uppercase candidates side by side |
| `v(125+37)*8`, `v2^10`, `v100/4` | Evaluated result, formatted `×`/`÷` equation, plus RMB uppercase for positive results |

### 4.2 Rich Symbol Shortcodes (`vhelp` / `Vhelp`)

Replace leading `v` with `V` in Shuangpin:

| Code | Symbols | Code | Symbols |
| :--- | :--- | :--- | :--- |
| **`vszq`** | **Circled `⓪`–`㊿` & solid black `⓿` `❶`–`⓴`** | `vszh` / `vszd` | Parenthesized `⑴`–`⒇` / dotted `⒈`–`⒛` |
| `vzmq` / `vzmh` | Circled letters `ⓐ`–`Ⓩ` / parenthesized | `vlm` / `vlmd` | Roman numerals `ⅰ`–`ⅻ` / `Ⅰ`–`Ⅻ` |
| `vsb` / `vxb` | Superscripts `⁰¹²³` / subscripts `₀₁₂₃` | `vfs` | Fractions `½ ⅓ ¼ ¾` |
| `vfh` | Special symbols `© ® ™ §` | `vsx` | Math `± × ÷ ≠ ≈ ∑ √ ∞` |
| `vjt` | Arrows `→ ← ↑ ↓ ⇒ ⇄` | `vxl` / `vxld` | Greek `α β γ` / `Α Β Γ` |
| `vbg` / `vlssg` | Bagua `☰ ☱` / 64 hexagrams | `vxq` / `vmj` / `vpk` | Chess / Mahjong / Poker `♠ ♥ ♦ ♣` |
| `vxz` / `vtq` | Zodiac `♈ ♉` / weather symbols | `vgz` / `vjq` | Heavenly stems & branches / 24 solar terms |

### 4.3 `u` Five-Stroke & `uU` Component Lookup

- **Five-stroke lookup**: Type `u` + at least 2 stroke keys (`h` horizontal, `s` vertical, `p` left-falling, `n` dot/right-falling, `z` turning) to find unknown characters with Pinyin annotations.
- **Component decomposition (`uU`)**: Type `uU` + component Pinyin (e.g. `uUhuohuo` for `炎`) prioritized by common 8105 characters with Pinyin hints.

### 4.4 Backtick Auxiliary Shape-Code Filter

- While composing in Full Pinyin or Shuangpin, type a backtick + 1–2 Xiaohe shape letters to narrow down homophones immediately (multi-char words support either first-char 2-letter shape or first-char + last-char leading shapes).
- Shuangpin users can also opt into **Trailing Direct Aux Boost** (append 1–2 shape letters without a backtick; built-in high-frequency continuation guard prevents sentence jitter).

---

## 5. Codetable Power-User Tricks (Tiger, Wubi 86, Xiaohe Flypy)

1. **Backtick Wildcard Reverse Lookup**: Use a backtick as a wildcard for prefix (`oq` + backtick), suffix/shape (backtick + `bo`), or positional gap queries (`j` + backtick + `bo`), with full codes displayed beside every candidate (available across fixed-length codetables on desktop; on Android soft keyboards, long-press `Z` triggers it for Xiaohe Flypy).
2. **Multi-Slot Pin Ordering**: Pinning writes to an ordered list (`<schemaId>.shadow.yaml`) where newer pins move to slot #1. To order `A, B, C` into `C, B, A`, simply pin `B` first, then pin `C`.
3. **Empty-Code Reverse Split & Prefix Continuation**: Automatically splits empty 4-key codes into `2+1` / `2+2` phrases (on fixed YinXing schemas) or lists prefix-matched longer codes in original dictionary order.
4. **2-Tier Auto Phrase Coining**: First-time composed phrases enter a temporary candidate tier immediately and auto-promote into your personal user dictionary after 3 uses.
5. **PangIME Context Triggers & Dual-Lookup (`ocul` / `/ul`)**: Supports regex/literal preceding-text rules, post-commit auto-menus (`##1#1`), and explicit dual-lookup triggers.
6. **Android SAF Direct Lexicon Mounting (MT Manager / Files App)**: Add local storage → **TypeFree 词库** to edit plain-text `*_top.txt`, `*_user.txt`, `ext/*.dict.yaml`, and `*.context_triggers.txt` directly (auto-normalizes UTF-8 and hot-reloads on return to keyboard; editing built-in primary `.dict.yaml` weights takes effect after tapping Redeploy).
7. **Xiaohe Flypy (`flypy`-only) `o*` Commands & Root Lookup**: `orq`, `ouj`, `ofi`, `oqm`, `ovy`, `ojf`, `oai`, `odz`, `ojc`, **`oiu` (delete entire line)**, plus **`ob`+`a..z` (component roots)** and **`ox`+`a..z` (small-char roots)**.

---

## 6. Silent Passive Helpers & Micro-Interactions

1. **Passive Inline Calculator (Zero Prefix)**: Type `125*8=`, `price(35+15)*2=`, or even `100+25` in any text field and the candidate/prediction bar offers the evaluated result directly (ignoring plain numbers or `a=50`).
2. **Automatic CJK–Latin Spacing**: Inserts clean spaces between Chinese characters and Latin letters/digits while automatically skipping URLs, emails, and punctuation boundaries.
3. **15-Second Commit Undo & Re-Edit**: Picked the wrong homophone? Within 15 seconds press **`Ctrl+Backspace`** on desktop (or swipe up Backspace / `;i` on Android) to delete the commit and restore the original code buffer.
4. **Experimental Double-Tap Punctuation Flip**: Double-tapping `.` (`。`), `:` (`：`), `;` (`；`), or `,` (`，`) within 0.5s converts it to ASCII `.` `:` `;` `,` — while intentionally excluding `?`, `!`, and `\` so `？？` and `！！` stay intact.
5. **8105 Common-Character Layering**: Keeps rare single CJK glyphs out of the way in Pinyin without hiding multi-char words containing them; pressing Next Page at the end reveals rare characters tagged `〔罕〕`.
6. **Clipboard 💥 BigBang Tokenizer**: Splits long clipboard paragraphs locally into tappable word chips so you can assemble and paste only the exact words you need (with optional punctuation stripping).

---

## 7. Desktop Hotkeys, Mobile Gestures & AI Synergy Tricks

### 7.1 Desktop (macOS / Windows) Default IME Shortcuts

All 11 shortcuts can be remapped or disabled in Desktop Settings:

| Action | Default Shortcut (Win / Mac) | When |
| :--- | :--- | :--- |
| Quick Schema & Toggle Switcher | `F4` or Ctrl+Backtick | Idle |
| **Emoji & Symbol Search Panel** (`①`–`㊿` Numbered tab) | `Ctrl + Shift + E` / `⌃⇧E` | Idle |
| **One-Shot AI Inline Translate** | **`Shift + Enter`** / `⇧↩` | Composing |
| **15s Undo Commit & Re-Edit** | **`Ctrl + Backspace`** / `⌃⌫` | Idle |
| **Quick Add Word** | **`Ctrl + =`** / `⌃=` | Idle |
| **Pin Highlighted Candidate** | **`Ctrl + Shift + P`** / `⌃⇧P` | Composing |
| **Delete / Block Highlighted Candidate** | **`Shift + Delete`** / `⇧⌦` | Composing |
| Toggle Chinese/ASCII Punctuation | `Ctrl + .` / `⌃.` | Idle |
| Toggle Simplified/Traditional | `Ctrl + Shift + F` / `⌃⇧F` | Idle |
| Page Prev / Page Next | `-` / `=` | Composing |

### 7.2 Mobile Gestures & Voice AI Tricks

- **26-Key 3-Way Decoupling**: Independent tap / swipe-up / long-press per letter key (swipe up `.` for `/`, swipe up Backspace to undo, long-press `a/x/c/v` for Select All / Cut / Copy / Paste).
- **Arc Translate**: Hold the mic button and swipe up to translate spoken input directly into the target language.
- **Floating Voice Capsule 2.0**: Dictate anywhere without switching keyboards; auto-docks to a translucent edge tab after 4s idle.
- **Myers Diff 60s Auto-Learn Hotwords**: Manually fixing a misheard proper noun within 60s of voice commit automatically teaches it to your personal hotword list.
- **Phone ↔ Desktop Synergy (LAN mTLS / BLE)**: Use your phone as a wireless desktop mic, snap paper/screen photos on phone for instant on-device OCR into your computer cursor, or offload heavy mobile local SLM tasks to your desktop.
