<p align="center">
  <b>🇨🇳 简体中文</b> · <a href="README_EN.md"><b>🌐 English README</b></a>
</p>

<h1 align="center">TypeFree（灵言输入法）</h1>

<p align="center">
  <img src="docs/logo.svg" width="96" height="96" alt="TypeFree Logo" />
</p>

<p align="center">
  <b>本地优先的双引擎输入法 × 端侧离线 / 自有 Key AI 语音与写作（Android · Windows · macOS）</b><br/>
  毫秒级原生 <code>librime</code> 与智能英文打字 · 零 Key 离线语音净写（<code>sherpa-onnx</code> + <code>llama.cpp</code>）· 零订阅 · 零中心服务器 · 零埋点
</p>

<p align="center">
  <a href="https://github.com/dengxuezhao/TypeFree/releases/latest"><img src="https://img.shields.io/badge/Release-v4.1.1-10B981?style=flat-square&logo=github" alt="Release v4.1.1" /></a>
  <a href="https://play.google.com/store/apps/details?id=com.typefree.ime"><img src="https://img.shields.io/badge/Google_Play-TypeFree-34A853?style=flat-square&logo=google-play&logoColor=white" alt="Get it on Google Play" /></a>
  <a href="https://typefree.xuezhao.space/?lang=zh"><img src="https://img.shields.io/badge/Website-typefree.xuezhao.space-0EA5E9?style=flat-square" alt="Website" /></a>
  <img src="https://img.shields.io/badge/Platforms-Android_%7C_Windows_%7C_macOS-6366F1?style=flat-square" alt="Platforms" />
  <img src="https://img.shields.io/badge/Local_AI-sherpa--onnx_+_llama.cpp-F59E0B?style=flat-square" alt="Local AI" />
  <a href="https://discord.gg/4GwE7Rk4uZ"><img src="https://img.shields.io/badge/Discord-Join_Community-5865F2?style=flat-square&logo=discord&logoColor=white" alt="Discord" /></a>
  <img src="https://img.shields.io/badge/License-GPL_v3.0-blue?style=flat-square" alt="GPL-3.0" />
</p>

<p align="center">
  <a href="https://typefree.xuezhao.space/?lang=zh"><b>🏠 官网与三端下载</b></a> ·
  <a href="https://play.google.com/store/apps/details?id=com.typefree.ime"><b>▶ Google Play</b></a> ·
  <a href="https://github.com/dengxuezhao/TypeFree/releases/latest"><b>📦 GitHub Releases (APK)</b></a> ·
  <a href="docs/features-guide.md"><b>📘 手机使用手册</b></a> ·
  <a href="https://typefree.xuezhao.space/docs/desktop/"><b>🖥️ 电脑版指南</b></a> ·
  <a href="https://typefree.xuezhao.space/pro.html?lang=zh"><b>💎 免费与 Pro 对比</b></a> ·
  <b>QQ 群：<code>801143863</code></b>
</p>

> 🚀 **v4.1.1 三端正式版已发布**：**Windows**（64/32 位双架构原生 TSF）与 **macOS**（Apple 官方公证版）桌面输入法现已在官网开放下载，**[Android Google Play](https://play.google.com/store/apps/details?id=com.typefree.ime)** 正式版已上架。三端基础打字、离线语音净写与自带 API 永久免费；跨端 Pro 买断首发早鸟价 **`¥29 / ¥68 / ¥108`** 持续至 **2027 年 1 月 1 日 24:00**（1 月 2 日起恢复 `¥48 / ¥98 / ¥148`），详见 [typefree.xuezhao.space/pro.html](https://typefree.xuezhao.space/pro.html?lang=zh)。

---

## 💡 为什么选择 TypeFree？

市面上的输入法往往让人两难：**传统商业输入法**词库顺手，但伴随云端上传与广告打扰；**新兴 AI 语音键盘**动辄收取 `¥60–¥100/月` 的订阅费，且所有语音都经过厂商服务器中转；**传统开源 Rime 客户端**干净自由，但配置门槛高、缺少好用的语音听写与跨端同步。

TypeFree 把这三件事做成了一个开箱即用的工具：
- **平时打字快而跟手**：无需手写 YAML，开箱即用雾凇全拼、原生九键 T9、6 种双拼、智能英文滑行输入，一键加装五笔 / 虎码 / 键道或导入自己的小鹤音形等 Rime 方案包。
- **说话自动去口水词，断网也能 ¥0 用**：内置本机离线语音识别与微调 `Qwen 0.8B` 净写模型，飞行模式下也能把“呃、那个、不对重说”整理成通顺文字；想更快更聪明，直接填你自己的 API Key 直连官方接口，没有中间商赚差价。
- **手机与电脑直接加密互联，不经过任何云端服务器**：同一 Wi‑Fi（或无网蓝牙）扫码即连——拿手机当电脑的无线语音麦克风、双向复制粘贴文字图片、手机拍照识字直接打进电脑光标。

---

## 📸 界面预览

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/voice-dictation.webp" alt="AI 语音净写与实时翻译" width="100%" /><br/>
      <sub><b>0.3s 语音净写与快译</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/keyboard-26key.webp" alt="26 键双引擎键盘" width="100%" /><br/>
      <sub><b>原生 Rime + 智能英文</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/offline-ai.webp" alt="零 Key 端侧离线 AI" width="100%" /><br/>
      <sub><b>免 Key 断网离线语音 AI</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/theme-bazaar.webp" alt="客制化主题集市" width="100%" /><br/>
      <sub><b>机械轴音 · 皮肤与自由配列</b></sub>
    </td>
  </tr>
</table>

---

## ✨ 五大核心能力

- **⌨️ 双引擎本地打字（全平台离线可用）**
  原生 C++ `librime 1.17.0 + Lua` 搭配独立智能英文引擎（滑行输入 / 拼写纠错 / 词组预测）。开箱内置雾凇全拼、原生九键 T9、6 种双拼，集市一键安装五笔 86、虎码、星空键道 6、仓颉等开源方案，也支持一键导入 `.zip` 完整 Rime 方案包与 `.dict.yaml` / `.tsv` 扩展词库。
- **🎙️ 免 Key 离线语音净写 + 自带 API（BYOK）极速流式**
  独立 `:local_ai` 进程内置 8 款 `sherpa-onnx` 离线听音模型与微调 `Qwen 0.8B` 离线净写模型（永久免费、零流量）；也可填入 DeepSeek、阿里云百炼、火山豆包、Google Gemini、OpenAI 或内网 Ollama 的 Key，获得约 `0.3s` 边说边出字、零读屏 **✍️ 帮写**、**🪄 选中改写** 与键盘内 **🔍 问 AI**。
- **⚡ 跨应用悬浮语音球 & 高效输入百宝箱**
  不用切换当前键盘，悬浮语音球在任意 App 里支持“短按免提 / 长按按住说”、实时双行字幕与一键撤回；内置 200 条图文剪贴板（自动提取短信验证码与取件码、大爆炸分词重组）、26 键上滑/长按三向手势、`;` 快符表、`/` 动态常用语模板与算式自动计算。
- **🔗 手机 ↔ Windows / macOS 零服务器互联（Pro）**
  扫码建立局域网 mTLS 双向加密直连（公司 Wi‑Fi 隔离或断网时自动切蓝牙 BLE）：支持手机充当电脑无线麦克风、双向图文剪贴板、手机拍图 OCR 直传电脑光标、办公电脑“只进不出”单向锁，以及 WebDAV（`.tfsync`）端到端加密云同步与历史快照一键回滚。
- **🎨 跨端皮肤集市、机械轴音效与 2D 自由改键**
  集市提供 **25 套跨端皮肤**（含支持动态立绘与多轨音效的 `.tfpack` 富媒体主题）、5 款 `44.1kHz` 实时合成机械轴体音、手机 2D 自由坐标改键与离线二维码扫码分享；配套主题制作 CLI 与搜狗 `.scel` 词库转换 AI Skill 已在 [`dengxuezhao/typefree-bazaar`](https://github.com/dengxuezhao/typefree-bazaar) 开源。

### 🆕 v4.1.1 最新升级亮点

- **全端中英文词库与词级语法模型大升级**：内置升级 `15.3 万` 精选中文主词库、九键 `t9_ice` 独立高频词表、`10.1 MB` 词级语法模型 `typefree-zh-hans-lt.gram`（并上线 `31 MB` 进阶 `plus.gram` 按需下载）与 `librime` C++ 贝叶斯个人词频防老化平滑；同步升级 `29,200` 英文带词频主表、下一词 Bigram 联想、1-edit 邻键容错，以及 `@` 邮箱/网址/自定义词头无打扰智能触发补全。
- **Android 折叠屏双槽位、外接物理键盘、零权限悬浮与单手模式**：支持 `600dp` 宽窄屏独立配列与紧凑垫高、外接蓝牙/磁吸物理 QWERTY 键盘 `~44dp` 单行候选条、零悬浮窗权限原生 IME 悬浮拖拽键盘、左右单手缩窄模式与点击拼音预编辑区移光标改字。
- **macOS & Windows 剪贴板 2.0、长稳内存与蓝牙近场流控加固**：双桌面端上线剪贴板大爆炸分词与悬浮置顶贴纸窗、大幅降低主程序长驻内存与剪贴板空闲轮询开销，修复 Windows Word/WebView2 混合焦点稳定性，以及笔记本休眠唤醒蓝牙近场自愈与大体积词库同步流控。

> 完整版本演进记录（`v2.5.0 – v4.1.1`）请见 👉 **[CHANGELOG.md](CHANGELOG.md)**。

---

## 🚀 下载与 3 步快速上手

### 1. 选择你的平台下载

| 平台 | 下载渠道 | 适用版本与说明 |
| :--- | :--- | :--- |
| **Android 手机 / 平板** | [官方网站直连](https://typefree.xuezhao.space/?lang=zh) · [Google Play](https://play.google.com/store/apps/details?id=com.typefree.ime) · [GitHub Releases](https://github.com/dengxuezhao/TypeFree/releases/latest) | Android 8.0+；提供 **官方完整版 APK / Google Play 版**（推荐，含免费核心 + 14 天跨端 Pro 体验）与 **纯开源版 `foss-libre.apk`**（同签名可随时无损互刷） |
| **macOS 电脑** | [官方网站下载 `.dmg`](https://typefree.xuezhao.space/?lang=zh) | Apple Silicon（M1–M4）、macOS 14.0+；已通过 Apple Developer ID 签名与官方公证，双击内置向导一键安装/升级 |
| **Windows 电脑** | [官方网站下载 `Setup.exe`](https://typefree.xuezhao.space/?lang=zh) | Windows 10 / 11（64 位 `x64`）；一键自动注册 64/32 位系统 TSF 输入法（亦提供免安装便携 `.zip`） |

### 2. 三步开用（不到 3 分钟）

1. **按引导启用输入法**：打开应用跟随 3–4 步向导启用 TypeFree，选好全拼、双拼、九键或形码即可直接离线打字。
2. **开启零成本离线语音（可选，免注册）**：进入 `语音与 AI → 模型与 API → 本机离线引擎`，一键下载 `SenseVoiceSmall`（听音）+ `Qwen 0.8B`（去口水词净写），断网也能免费语音输入。
3. **接入云端极速流式 AI（可选，自带 Key）**：在 `模型与 API` 选择服务商粘贴你的 API Key，系统会自动探测匹配模型，也可点 **⚡ 1-Token 测速** 检验真实延迟：

| 你的需求 | 推荐听音（一阶段 STT） | 推荐润色 / 帮写 / 问 AI（二阶段 LLM） | 体验特点 |
| :--- | :--- | :--- | :--- |
| **零花钱、音频不出本机** | 本机 `SenseVoiceSmall` / `Paraformer` | 本机 `Qwen 0.8B`（免费） | `¥0` API 费，飞行模式可用 |
| **国内 1 把 Key 边说边出字** | 阿里云百炼 `paraformer-realtime-v2` | 通义千问 `qwen-turbo-latest` | 单 `sk-` Key 搞定实时流式听写与视觉军师 |
| **国内极致口语 + DeepSeek 文笔** | 火山豆包 `SeedASR 2.0`（或本机离线听音） | DeepSeek `deepseek-chat` | 边说边出字（或零语音上传）+ DeepSeek 润色 |
| **DeepSeek 最简 1 把 Key** | DeepSeek `/v1/tools/asr` | DeepSeek `deepseek-chat` | 仅填 1 把 DeepSeek Key 通吃听写与写作 |
| **海外 1 把 Key 实时流式** | Google `Gemini Live WebSocket` | `gemini-3.5-flash-lite` | 单 Key 实时流式 + 多模态支持 |

> 保姆级配 Key 与**零充值白嫖国内免费 API 额度（硅基流动 / 百炼百万额度 / 智谱免费 GLM）**手把手教程，见 👉 **[国内直连 API 与免费额度配置指南](docs/domestic-api-setup-guide.md)** · 导入小鹤音形等第三方方案请在 `键盘 → 词库 → 导入 Rime 方案包 (.zip)` 导入官方合法挂接包。

---

## 📦 免费版、纯开源版与 Pro 买断边界（Open-Core）

**日常打字、本机离线语音净写与自带 API Key 在 Android、Windows、macOS 三端均永久免费。** 新装官方完整版额外赠送 **14 天全功能 Pro 与跨端互联体验**，到期后自动回到永久免费基础版，绝不锁死输入法。

| 功能范围 | 纯开源版 (`foss-libre` · Android) | 官方完整版（永久免费基础档 · 三端） | 官方完整版（Pro 一次买断 · 多端通用） |
| :--- | :---: | :---: | :---: |
| 全拼 / 双拼 / 九键 T9 / 五笔虎码 / 导入 Rime 方案 / 智能英文 | ✅ 永久免费 | ✅ 永久免费（手机 + Win + Mac） | ✅ 永久免费 |
| 8 款离线语音识别 + `Qwen 0.8B` 离线净写 | ✅ 永久免费 | ✅ 永久免费（手机 + Win + Mac） | ✅ 永久免费 |
| 自带 API Key（语音流式 / 帮写 / 改写 / 问 AI）+ 近 7 天统计 | ✅ 永久免费 | ✅ 永久免费（手机 + Win + Mac） | ✅ 永久免费 |
| ✦ Jev 军师（按需脱敏读屏生成高情商回复草稿） | — | 🎁 14 天畅玩 + 赠 30 次 | ✅ 不限次数永久解锁 |
| `Qwen 2B / 4B` 进阶本地大模型 + 主题/2D 配列定制工坊 + 365 天统计 | — | 🎁 14 天畅玩 | ✅ 永久解锁 |
| 手机 ↔ 电脑零服务器互联（无线麦 / 双向剪贴板 / 拍图 OCR / 蓝牙） | — | 🎁 14 天畅玩 | ✅ 多机席位通用（互联需各占 1 席） |
| WebDAV（`.tfsync`）端到端加密云同步 & 邮箱免密换机解绑 | — | — | ✅ 永久解锁 |

> 💎 **一次买断，拒绝订阅制**：首发早鸟价 **1 台设备 `¥29` · 3 台跨端主力版 ⭐ `¥68` · 5 台多机版 `¥108`**（优惠截至 `2027-01-01`，`1 月 2 日`起恢复 `¥48 / ¥98 / ¥148`；支持绑定邮箱免密恢复、随时自助解绑换机与补差升级）→ **[查看详情与共创免费领码活动](https://typefree.xuezhao.space/pro.html?lang=zh)**。

---

## 📚 使用指南按需速查

| 你想了解或解决什么问题？ | 直接看这篇文档 |
| :--- | :--- |
| 📱 **手机端怎么调键盘高度、导小鹤音形/五笔词库、用悬浮语音球？** | [📘 Android 手机端使用手册](docs/features-guide.md) |
| 🖥️ **Mac / Windows 怎么安装授权、查全局快捷键、连手机、干净卸载？** | [🖥️ macOS & Windows 桌面端使用与排障指南](https://typefree.xuezhao.space/docs/desktop/) |
| 🔌 **没有 Key 怎么免费领国内云端额度？怎么配 DeepSeek、百炼、豆包？** | [🔌 国内直连 API 与免费额度手把手指南](docs/domestic-api-setup-guide.md) |
| ✨ **怎么快速打 `①`–`⑩`、大写金额、日期漫游、通配符查字、撤回重拼？** | [✨ 实用小功能与隐藏技巧大全](docs/hidden-tricks-and-shortcuts-guide.md) |
| 🎨 **怎么换机械轴音效、改 2D 配列、用 AI 生成专属皮肤或转搜狗词库？** | [🎨 个性化定制指南与 AI 提示词示例](https://typefree.xuezhao.space/docs/custom/) |
| 🌐 **Looking for English documentation & global BYOK setup?** | [🌐 English README](README_EN.md) · [BYOK API Guide](docs/api-setup-guide_EN.md) |

---

## 🏗️ 系统架构与源码编译

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/diagrams/arch-ecosystem-concept-zh-dark.svg" />
    <source media="(prefers-color-scheme: light)" srcset="docs/diagrams/arch-ecosystem-concept-zh-light.svg" />
    <img src="docs/diagrams/arch-ecosystem-concept-zh-light.svg" alt="TypeFree 四端 Open-Core 生态与零服务器互联全景" width="100%" />
  </picture>
</p>

<details>
<summary>📐 展开查看 Android 双引擎隔离与混合 AI 隐私路由架构图</summary>

#### Android 双引擎与 `:local_ai` 进程隔离
<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/diagrams/arch-android-engine-zh-dark.svg" />
    <source media="(prefers-color-scheme: light)" srcset="docs/diagrams/arch-android-engine-zh-light.svg" />
    <img src="docs/diagrams/arch-android-engine-zh-light.svg" alt="TypeFree Android 双引擎与进程隔离架构" width="100%" />
  </picture>
</p>

#### 混合 AI 路由与零信任隐私边界
<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/diagrams/arch-hybrid-ai-privacy-zh-dark.svg" />
    <source media="(prefers-color-scheme: light)" srcset="docs/diagrams/arch-hybrid-ai-privacy-zh-light.svg" />
    <img src="docs/diagrams/arch-hybrid-ai-privacy-zh-light.svg" alt="TypeFree 混合 AI 路由与零信任隐私边界" width="100%" />
  </picture>
</p>

</details>

---

## 🚀 5 分钟快速上手

1. **安装与启用**：前往 **[官方网站](https://typefree.xuezhao.space)** 或 **[GitHub Releases](https://github.com/dengxuezhao/TypeFree/releases/latest)** 下载最新 APK（推荐完整版 `TypeFree-vX.Y.Z.apk` 或纯开源版 `TypeFree-vX.Y.Z-foss-libre.apk`），打开主应用按引导完成「启用输入法 → 切换输入法」（如需全局悬浮语音胶囊，可按需开启无障碍服务）。
2. **纯打字与端侧离线语音零 Key 可用**：智能英文、离线中文打字、26 键手势、剪贴板、计算提示与 Rime 方案导入开箱即用；在 **语音与 AI → 离线模型** 点击「获取资源」从 GitHub Releases（标签 `offline-resources`）取得文件后导入本地语音模型与 `Qwen 0.8B`，断网也能完成语音听写、口语净写与基础改写。离线版不再内置联网下载。
3. **接入云端 AI 语音与创作（可选 BYOK）**：进入 **语音与 AI → 模型与 API**，在凭证保险箱填入任一厂商 Key 并点选一键预设即可使用；支持 **⚡ 1-Token 实测测速** 自动按当前网络真实延迟排序，并可按「混合智能 / 仅离线 / 仅云端」自由路由。

| 推荐场景 | 语音识别（STT） | 润色 / 帮写 / 问 AI（LLM） | 特点 |
| :--- | :--- | :--- | :--- |
| **手机纯离线（零 Key）** | 本地 `SenseVoiceSmall` / `Paraformer` | 本地 `Qwen 0.8B`（`llama.cpp`） | ¥0 API 费、数据不出手机 |
| **国内双阶段流式** | 阿里云百炼 / 火山豆包 `SeedASR 2.0` | `doubao-seed-2-1-lite` / `deepseek-chat` | 国内直连稳定、边说边出字 |
| **DeepSeek 单 Key** | DeepSeek `/v1/tools/asr` | `deepseek-chat` | 1 把 Key 通吃语音与文本 |
| **海外单 Key 流式** | Google `Gemini Live WebSocket` | `gemini-3.5-flash-lite` / `gemini-3.8-flash` | 实时流式、单 Key 覆盖 |
| **局域网全离线** | 本地 `whisper.cpp` Server | 本地 `Ollama`（如 `qwen3:8b`） | 数据不出内网、¥0 成本 |

> 详细配置见 [国内直连 API 与 DeepSeek 指南](docs/domestic-api-setup-guide.md) · 小鹤音形等第三方方案请在「键盘 → 词库管理」直接导入官方合法 `.zip` 挂接包（本仓库严格遵守版权边界，仅含开源词库）。

---

## 📦 版本选择与定价边界（Open-Core）

TypeFree 提供两款同签名安装包（可随时直接覆盖切换，不丢词库与设置）：
- **官方完整版（`TypeFree-vX.Y.Z.apk` · 推荐）**：永久免费包含全部开源核心能力，另赠 **14 天全功能与跨端协同体验**，内置 Pro 一次买断激活入口。
- **纯开源版（`TypeFree-vX.Y.Z-foss-libre.apk`）**：100% 由本仓库 GPL-3.0 源码直接编译，不含任何闭源扩展或激活模块。

| 能力模块 | 纯开源版 (`foss-libre`) | 官方完整版（免费） | 官方完整版（Pro 买断） |
| :--- | :---: | :---: | :---: |
| 全拼 / 6 种双拼 / 九键 T9 / Rime 码表 / 智能英文 | ✅ 永久免费 | ✅ 永久免费 | ✅ 永久免费 |
| 8 款离线语音 + `Qwen 0.8B` 离线净写 + 无限 BYOK AI | ✅ 永久免费 | ✅ 永久免费 | ✅ 永久免费 |
| ✦ Jev 军师场景回复、关系记忆与脱敏截图理解 | — | 🎁 14 天 + 30 次 | ✅ 无限次永久解锁 |
| `Qwen 2B / 4B` 端侧大模型直下 + 主题与 2D 配列工坊 + 全周期洞察 | — | 🎁 14 天畅玩 | ✅ 永久解锁 |
| WebDAV（`.tfsync`）加密多端云同步 & 换机自解绑 | — | — | ✅ 永久解锁 |
| Win / macOS 原生桌面端 + 跨端协同（无线麦/剪贴板/OCR/BLE）& 后续 iOS | — | 🎁 14 天畅玩 | ✅ 多机席位通用 |

> 💎 **Pro 一次买断（无订阅费，支持随时换机解绑与补差升级）**：早鸟价 **1 台 ¥29 / 3 台跨端 ⭐ ¥68 / 5 台 ¥108**，双桌面正式版发布后上调至 ¥48 / ¥98 / ¥148 → **[查看完整方案与免费共创领码](https://typefree.xuezhao.space/pro.html?lang=zh)**。

---

## 📚 文档导航 & 源码编译

| 文档 | 说明 |
| :--- | :--- |
| [🌐 English README](README_EN.md) | Overseas-focused English documentation |
| [📘 详细功能使用手册](docs/features-guide.md) | 新版设置导航、手势与分号快符、`/` 直通车、词库导入与 FAQ |
| [🖥️ macOS & Windows 桌面端指南](https://typefree.xuezhao.space/docs/desktop/) | 双桌面安装权限、全局快捷键速查、手机互联与排障指南 |
| [🔌 国内直连 API 配置指南](docs/domestic-api-setup-guide.md) | DeepSeek 单 Key、豆包、百炼千问、硅基流动与离线混搭配置 |
| [🎨 主题与词库定制示例](https://typefree.xuezhao.space/docs/custom/) | 跨端桌面皮肤规范、`.tfpack`、2D 配列与搜狗 `.scel` 转换指南 |
| [📝 完整更新日志](CHANGELOG.md) | v2.5.0 – v4.0.9 全部版本变更记录 |

<summary>💻 展开查看纯开源版（Android + 核心引擎）本地编译与测试命令</summary>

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

## 🔒 隐私承诺与开源社区

- **零中心服务器与零埋点**：无广告 SDK、无第三方行为追踪；离线推理运行于独立 `:local_ai` 进程，自带 API 直连你选定的服务商官方接口；密码框与银行支付界面自动熔断停用剪贴板与悬浮球；API Key 经系统硬件密钥库加密存储，内置开源端侧脱敏引擎 `LocalPiiRedactor`。
- **开源许可**：本仓库代码基于 [GNU General Public License v3.0 (GPL-3.0)](LICENSE) 开源。
- **交流与反馈**：[GitHub Issues](https://github.com/dengxuezhao/TypeFree/issues) · [GitHub Discussions](https://github.com/dengxuezhao/TypeFree/discussions) · QQ 交流群 **`801143863`** · [Discord 社区](https://discord.gg/4GwE7Rk4uZ) · 特别致谢 [LINUX DO](https://linux.do/) 社区伙伴的支持与共创。
