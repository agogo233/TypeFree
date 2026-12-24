# TypeFree Hidden Tricks & Power-User Guide (v4.1.0)

A quick, practical reference to the built-in time-savers across **Android, macOS, and Windows**. Start with the task table below — no need to memorize internal mode names.

### ⚡ Find the Trick You Need in 5 Seconds

| What Do You Want to Type or Do? | Fastest Keys / Gesture | Jump To |
| :--- | :--- | :--- |
| **Type circled numbers `①`–`⑩` or `⓪`–`㊿` instantly** | Type `;mq`–`;mp` (any schema), or `vszq` in Pinyin (`Vszq` in Shuangpin) | [1.1 Circled Numbers](#11-circled-numbers) · [4.2 Symbol Shortcodes](#42-symbol-shortcodes-type-vhelp-or-vhelp-for-the-menu) |
| **Insert paired brackets/quotes `「」` `《》` `“”` with cursor inside** | From idle, type `;o` `;y` `;j` `;k` (or swipe up `O/Y/J/K` on Android) | [1.2 Auto-Centered Pairs](#12-auto-centered-pairs-and-quick-actions) |
| **Calculate math or RMB financial uppercase inline** | Type `125*8=` anywhere; or `v1234.56` (Pinyin) / `'1234.56` (Desktop all schemas) | [6. Inline Calculator](#6-effortless-background-helpers) · [4.1 Math & Uppercase](#41-numbers-financial-uppercase-dates-and-math) |
| **Insert today's date, ±10yr shifted dates, Lunar date, or Unix timestamp** | Type `/rq` (press `-`/`=` to shift days!), `/nl`, or `/sj` | [3. `/` Commands & Date Travel](#3-slash-commands-dynamic-templates-and-10-year-date-travel) |
| **Look up an unknown Chinese character or forgotten codetable key** | Pinyin: `uhspn` (strokes) or `uUhuohuo` (parts); Codetables: backtick `` ` `` wildcard | [4.3 Stroke & Part Lookup](#43-unknown-characters-u-stroke-lookup-and-uu-component-lookup) · [5. Wildcards](#5-codetable-power-tricks-wubi-tiger-xiaohe) |
| **Committed the wrong word and want to re-pick without re-typing** | Within 15s: press **`Ctrl + Backspace`** (`⌃⌫` on Mac), or swipe up Backspace / `;i` on phone | [6. 15s Undo & Re-Edit](#6-effortless-background-helpers) |
| **Type a quick English word (`GitHub`) inside Wubi / Tiger without switching IME** | Press **`Shift + Capital Letter`** from idle (or `'GitHub` on desktop) | [2. Desktop `'` 5-in-1 Helper](#2-single-quote-5-in-1-helper-desktop-all-schemas) |

---

## 1. Semicolon `;` Quick Symbols (Centered Pairs, Circled Numbers, Undo & Repeat)

Whenever `;` isn't used as a vowel key in your active layout (**Full Pinyin, Xiaohe Shuangpin, Wubi, Tiger, Xiaohe Flypy**; disabled by default on Microsoft/Sogou Shuangpin), press `;` from an **empty buffer**:

### 1.1 Circled Numbers

Type `;m` + top-row letters `q`–`p` to commit right away (`;m` + Space outputs `@`):

| Keys | Output | Keys | Output |
| :---: | :---: | :---: | :---: |
| `;mq` | `①` | `;my` | `⑥` |
| `;mw` | `②` | `;mu` | `⑦` |
| `;me` | `③` | `;mi` | `⑧` |
| `;mr` | `④` | `;mo` | `⑨` |
| `;mt` | `⑤` | `;mp` | `⑩` |

### 1.2 Auto-Centered Pairs and Quick Actions

| Keys | Result | Keys | Result |
| :---: | :--- | :---: | :--- |
| `;;` | Literal semicolon (`；` / `;`) | `;q` | `：“` |
| `;a` | `！` | `;w` | `？` |
| `;s` | `……` | `;d` | `、` |
| `;g` | `·` | `;x` | `→` |
| `;v` | `——` | `;n` | `=` |
| `;b` | Full-width space (`　`) | `;t` | `Tab` |
| `;y` | `《\|》` (cursor inside) | `;h` | `[\|]` (cursor inside) |
| `;o` | `「\|」` (cursor inside) | `;j` | `“\|”` (cursor inside) |
| `;p` | `『\|』` (cursor inside) | `;k` | `（\|）` (cursor inside) |
| `;l` | `〔\|〕` (cursor inside) | `;m` + Space | `@` |
| **`;i`** | **↶ Undo last commit** | **`;f`** | **↻ Repeat last commit** |

> **Customize & Sync**: Click any keycap under `Keyboard → Gestures` (Android) or Desktop Settings to rebind `;` shortcuts (including editor macros like *Delete Entire Line* or *Jump to Line End*) and sync them across devices.

---

## 2. Single-Quote 5-in-1 Helper (Desktop All Schemas)

> **Platform note**: Built for **macOS & Windows physical keyboards** across every schema (does not affect mid-word Pinyin separators like `xi'an`). On **Android soft keyboards**, codetable users can press **`Shift + Uppercase Letter`** for one-shot English, or use `/rq`, inline math `125*8=`, and Pinyin `v`/`V`.

Press `'` from an **empty Chinese buffer** on desktop — even inside Wubi or Tiger — to unlock 5 helpers:

1. **Double-tap `''`**: Inserts paired Chinese single quotes `‘|’` with the cursor inside.
2. **`'` + numbers or math**: Type `'1234.56`, `'(125+37)*8`, or `'2026.12.23` for instant evaluations, financial RMB uppercase, weekday/Lunar dates, and circled numerals.
3. **`'` + English (`'GitHub`, `'workbuddy`)**: Completes learned CamelCase/brand words and switches straight back to Chinese after commit.
4. **`'` + 4 lowercase code letters (`'bulw`)**: Temporarily passes through rare full-code characters when full-code tables are hidden.
5. **Press `'` again or `Enter`**: Commits raw ASCII as typed.

---

## 3. Slash Commands, Dynamic Templates and 10-Year Date Travel

Type `/` from an empty buffer (or **swipe up on `.`** on Android 26-key; T9 supports numeric codes) to open the quick menu. Type **`//`** for a literal `/`.

### 3.1 Built-In `/` Commands

| Command | T9 Code | What It Does |
| :--- | :---: | :--- |
| `/rq` | `/77` | Multiple date formats, weekday, Lunar date, plus Yesterday / Tomorrow |
| `/nl` | `/65` | Chinese GanZhi Lunar date |
| `/sj` | `/75` | Current `HH:mm`, Chinese time, and **Unix epoch timestamp** |
| `/fi` | — | **Clipboard code lookup**: shows how to type up to 12 characters currently in your clipboard (tap to copy code) |
| `/dz` | — | Toggle **Single-Character Only** filter |
| `/jc` | — | Open Quick Add Word dialog (pre-fills recent commit and derives code) |
| `/ai` | `/24` | Open the **Ask AI** quick card |

### 3.2 Hidden Gem: ±10-Year Live Date Time-Travel

When `/rq` (or `orq` in Xiaohe) candidates appear, **don't commit yet**:
- Press **`-` / `=`** or **Left / Right arrows** (or tap the day-shift arrows on Android) to scrub backward or forward up to **±3,650 days (±10 years)** with weekday and Lunar calendar updating live!

### 3.3 Dynamic Snippet Placeholders & Cursor Landing

When creating personal `/` snippets under `Clipboard & Phrases`, embed live variables:

| Placeholder | Output Example |
| :--- | :--- |
| `{{date}}` / `{{date_cn}}` | `2026-12-23` / `2026年12月23日` (custom patterns supported: `{{date:yyyy/MM/dd}}`) |
| `{{time}}` / `{{datetime}}` | `20:15` / `2026-12-23 20:15` |
| `{{weekday}}` / `{{lunar}}` | Weekday / GanZhi Lunar date |
| `{{clipboard}}` / `{{last}}` | Current clipboard text / last committed phrase (auto-blocked in Incognito Mode) |
| **`{{cursor}}`** or **`$\|`** | **Exact cursor landing spot** after the template expands |

- **0ms Voice Trigger Phrases**: Bind a spoken phrase to any snippet so speaking that trigger expands locally in `0ms` without calling an LLM.
- **Safe Duoduo `$ddcmd(...)` & Pang `$cmd(...)` Support**: Supports multiline templates, safe editor actions, and URL-encoded `run(https://...)` web searches while blocking shell/executable execution.

---

## 4. Full Pinyin & Shuangpin: `v`/`V` Mode, Stroke Lookup & Aux Filter

> **Quick rule**: Use **lowercase `v`** in Full Pinyin and **uppercase `V`** in Shuangpin.

### 4.1 Numbers, Financial Uppercase, Dates and Math

| Input (use `V` in Shuangpin) | Instant Candidates |
| :--- | :--- |
| `v1`–`v10` | Chinese numerals (`一`, `壹`), RMB uppercase, circled `①`–`⑩` |
| **`v1234.56`** | Spoken Chinese numerals, **RMB financial uppercase (`壹仟贰佰叁拾肆元伍角陆分`)**, `1,234.56` |
| `v2026.12.23` (`-` `/` allowed) | Gregorian date, Chinese date, weekday, Lunar date |
| `v(125+37)*8`, `v2^10` | Evaluated result, `×`/`÷` equation, plus financial uppercase |

### 4.2 Symbol Shortcodes (Type `vhelp` or `Vhelp` for the Menu)

| Code | Symbols | Code | Symbols |
| :--- | :--- | :--- | :--- |
| **`vszq`** | **Circled `⓪`–`㊿` & solid `❶`–`⓴`** | `vszh` / `vszd` | Parenthesized `⑴`–`⒇` / dotted `⒈`–`⒛` |
| `vzmq` / `vlm` | Circled `ⓐ`–`Ⓩ` / Roman `ⅰ` `Ⅰ` | `vsb` / `vxb` | Superscripts `⁰¹²³` / subscripts `₀₁₂₃` |
| `vfs` / `vsx` | Fractions `½ ⅓ ¼` / Math `± × ÷ ≠ ∑ √ ∞` | `vjt` / `vfh` | Arrows `→ ← ⇒ ⇄` / Special `© ® ™ §` |
| `vxl` / `vxld` | Greek `α β γ` / `Α Β Γ` | `vgz` / `vjq` | Stems & branches / 24 solar terms |

### 4.3 Unknown Characters: `u` Stroke Lookup and `uU` Component Lookup

- **5-Stroke Lookup (`u`)**: Type `u` + 2+ stroke keys (`h` horizontal, `s` vertical, `p` left-falling, `n` dot/right-falling, `z` turning) — e.g., `uhspn` — with Pinyin pronunciation shown beside each character.
- **Component Pinyin Lookup (`uU`)**: Don't know how to pronounce `炎`? Type `uUhuohuo` (`火` + `火`) to find it immediately with Pinyin annotations!

### 4.4 Narrow Homophones in 1 Keystroke (Backtick Shape Filter)

After typing Pinyin/Shuangpin, press backtick (`` ` ``) + 1–2 Xiaohe component letters to filter dozens of homophones down to the exact character (Shuangpin users can also enable experimental *Trailing Direct Aux Boost* without needing the backtick).

---

## 5. Codetable Power Tricks (Wubi, Tiger, Xiaohe)

1. **Forgot One Code Key? Use Backtick `` ` `` as a Wildcard**:
   Replace any unknown key position with a backtick on desktop (prefix, suffix, or middle gap like `j` + backtick + `bo`) — candidates display their complete 4-key codes! (On Android soft keyboards, **long-press `Z`** in Xiaohe Flypy).
2. **Order Top Candidates Precisely (Multi-Slot Pinning)**:
   Long-press a candidate on mobile or press `Ctrl + Shift + P` on desktop to pin it. Newer pins move to #1: to turn `A, B, C` into `C, B, A`, pin `B` first, then pin `C`.
3. **2-Tier Clean Auto-Coining (Promotes After 3 Uses)**:
   Newly composed words sit in a temporary tier first so one-off typos don't pollute your dictionary; type a word **3 times** and it auto-promotes into your personal synced lexicon.
4. **Edit Plain-Text Lexicons Directly in Android File Managers**:
   Mount **TypeFree 词库** via Android SAF (e.g., MT Manager / Files) to edit `*_top.txt`, `*_user.txt`, and `ext/*.dict.yaml` directly — changes hot-reload as soon as you return to the keyboard.
5. **Xiaohe Flypy (`flypy`-only) `o*` Commands**:
   `orq` (date), `ouj` (time), `ofi` (clipboard lookup), `oqm` (full-code toggle), `odz` (single-char), `ovy` (punctuation), `ojf` (Simp/Trad), `ojc` (add word), `oai` (Ask AI), **`oiu` (delete entire line)**, plus **`ob`+`a..z`** / **`ox`+`a..z`** root charts.

---

## 6. Effortless Background Helpers

1. **Zero-Prefix Inline Calculator**: Type `125*8=`, `split(35+15)/2=`, or `100+25` in any app and tap the answer chip right from the candidate bar (ignores plain numbers or code like `a=50`).
2. **15-Second Commit Undo & Re-Edit**: Picked the wrong homophone? Within 15s press **`Ctrl + Backspace`** (`⌃⌫` on Mac) or **swipe up on Backspace** (`;i`) on mobile to delete the wrong word and restore your raw code buffer.
3. **Automatic CJK–Latin Spacing**: Cleanly spaces `TypeFree 4.1 Release` between Chinese and English/numbers while skipping URLs and emails.
4. **Experimental Double-Tap Punctuation Flip**: Double-tapping `。` `：` `；` `，` within 0.5s flips it to ASCII `.` `:` `;` `,` — while leaving expressive `？？` and `！！` untouched.
5. **8105 Common-Character Layering**: Keeps rare CJK variants out of your everyday Pinyin pages; press Next Page past the end whenever you actually need rare characters (`〔罕〕`).
6. **Clipboard 💥 BigBang Word Splitter**: Break long copied messages into tappable word chips on mobile or desktop and drag-select only the exact words you need.

---

## 7. Top 5 Desktop Hotkeys & Voice Auto-Learn

- **5 Desktop Shortcuts Worth Memorizing**:
  - Hold **Right `Ctrl`** (**Right `Option`** on Mac) to talk; double-tap for hands-free;
  - **`Ctrl + Backspace`** (`⌃⌫`) to undo & re-edit your last commit within 15s;
  - **`Ctrl + =`** (`⌃=`) to quick-add a custom word;
  - **`Shift + Enter`** (`⇧↩`) while composing to translate the highlighted word inline;
  - **`Ctrl + Shift + E`** (`⌃⇧E`) to search Emoji & symbols by keyword.
- **60-Second Voice Auto-Learn**: Fix a misheard name or technical term within 60 seconds of voice commit and TypeFree learns it into your personal hotword list automatically!
