<p align="center">
  <b>🇨🇳 简体中文</b> · <a href="README_EN.md"><b>🌐 English README</b></a>
</p>

<h1 align="center">TypeFree</h1>

<p align="center">
  <img src="docs/logo.svg" width="96" height="96" alt="TypeFree Logo" />
</p>

<p align="center">
  <b>本地优先的原生双引擎输入法：高效打字（智能英文 + C++ librime）× 端侧离线 / BYOK AI 语音与写作</b><br/>
  Kotlin + Jetpack Compose + C++ <code>librime 1.17.0</code> + <code>sherpa-onnx</code> + <code>llama.cpp</code> · GPL-3.0 开源 · 零订阅 · 零中心服务器 · 零埋点
</p>

<p align="center">
  <a href="https://github.com/dengxuezhao/TypeFree/releases/latest"><img src="https://img.shields.io/badge/Release-v4.1.0-10B981?style=flat-square&logo=github" alt="Release v4.1.0" /></a>
  <a href="https://typefree.xuezhao.space/?lang=zh"><img src="https://img.shields.io/badge/Website-typefree.xuezhao.space-0EA5E9?style=flat-square" alt="Website" /></a>
  <a href="https://discord.gg/4GwE7Rk4uZ"><img src="https://img.shields.io/badge/Discord-Join_Community-5865F2?style=flat-square&logo=discord&logoColor=white" alt="Discord" /></a>
  <img src="https://img.shields.io/badge/Local_AI-sherpa--onnx_+_llama.cpp-F59E0B?style=flat-square" alt="Local AI" />
  <img src="https://img.shields.io/badge/Android-8.0+_(SDK_26~36)-brightgreen?style=flat-square" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/License-GPL_v3.0-blue?style=flat-square" alt="GPL-3.0" />
</p>

<p align="center">
  <a href="https://typefree.xuezhao.space/?lang=zh"><b>🏠 官方网站</b></a> ·
  <a href="https://github.com/dengxuezhao/TypeFree/releases/latest"><b>📦 下载安装包</b></a> ·
  <a href="https://typefree.xuezhao.space/pro.html?lang=zh"><b>💎 Pro 买断方案</b></a> ·
  <a href="docs/features-guide.md"><b>📘 使用手册</b></a> ·
  <a href="https://github.com/dengxuezhao/TypeFree/discussions"><b>💬 Discussions</b></a> ·
  <b>QQ 群：<code>801143863</code></b>
</p>

> 🖥️ **Windows & macOS 原生桌面端 v4.1.0 正式发布**：双桌面正式版现已在官网开放下载（macOS Apple 官方公证版 + Windows 64/32 位原生 TSF 输入法 · 原生 `librime` + 全局语音胶囊 + 手机无线麦/双向剪贴板/拍图 OCR + 四端免密邮箱绑定）。三端联合首发早鸟买断 **`¥29 / ¥68 / ¥108`** 持续至 1 月 1 日 24:00（1 月 2 日零点起恢复 `¥48 / ¥98 / ¥148`），详情见 [typefree.xuezhao.space/pro.html](https://typefree.xuezhao.space/pro.html?lang=zh)。

---

## 📸 界面预览

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/voice-dictation.webp" alt="AI 语音净写" width="100%" /><br/>
      <sub><b>0.3s 语音净写与翻译</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/keyboard-26key.webp" alt="26 键双引擎键盘" width="100%" /><br/>
      <sub><b>原生 Rime + 智能英文</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/offline-ai.webp" alt="零 Key 端侧离线 AI" width="100%" /><br/>
      <sub><b>零 Key 端侧离线 AI</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/theme-bazaar.webp" alt="客制化主题集市" width="100%" /><br/>
      <sub><b>客制化主题与 2D 配列</b></sub>
    </td>
  </tr>
</table>

---

## ✨ 核心能力一览

- **双引擎流畅打字（完全离线）**：原生 C++ `librime 1.17.0 + librime-lua`，开箱内置 **智能英文 QWERTY（滑行/纠错/预测）**、**雾凇全拼**、**原生九键 T9** 与 **6 种主流双拼**，支持一键安装五笔 86 / 虎码 / 星空键道 6，以及 `.zip` 完整 Rime 方案与 `.dict.yaml` 自定义词库直装。
- **零 Key 端侧离线 AI + BYOK 极速语音**：内置 8 款 `sherpa-onnx` 离线语音引擎 + `llama.cpp` 本地 `Qwen 0.8B` 免费净写（断网可用、零 API 费）；也可填自有 API Key 直连 Gemini Live / DeepSeek / 阿里云百炼 / 豆包 / OpenAI / 本地 Ollama，享受 0.3s 流式听写、零读屏 **✍️ 帮写** 与划词 **🔍 问 AI**。
- **悬浮语音胶囊 2.0 与效率工具**：支持短按开关与长按按住说、实时双行字幕、口述/翻译/帮写/改写秒切、一键撤回与失败重试；内置 200 条智能剪贴板（验证码胶囊、大爆炸拆词）、26 键三向手势与 Android 11+ 系统密码自动填充。
- **手机 ↔ 电脑零服务器跨端协同（官方完整版）**：扫码建立 mTLS 局域网加密直连，AP 隔离或无网时自动切蓝牙 BLE L2CAP；支持手机无线语音麦、双向图文剪贴板、拍图 OCR 直传光标、办公单向隔离锁与 WebDAV（`.tfsync`）加密多端同步。
- **主题与 2D 配列工坊**：5 套 44.1kHz 合成机械轴体音、多层矢量皮肤、2D 自由改键与无损离线二维码分享；配套创作者 CLI 与 AI Skill 已在 [`dengxuezhao/typefree-bazaar`](https://github.com/dengxuezhao/typefree-bazaar) 开源。

### 🆕 v4.0.10 最新动态

- **AI 自定义动作胶囊、面板内打字与键语联邦词库**：帮写、改写与军师新增自定义动作胶囊与多语种翻译插槽，支持面板内直接打字提交（兼容形码/音形，零高度跳变）与确定性微排版；键盘与语音个人词库互通，支持云端 `12+6` 双层动态召回、0.8B 上下文借位与纠偏 2 次自动转正；上线 `PersonalContextBus` 常用语零明文脱敏槽位与 0ms 多槽位切换（高危凭据强制屏蔽）。
- **顶栏图标化、9 键符号栏与全量词库管理**：空闲态顶栏改用无框图标与动态短胶囊，语音右侧新增「收起键盘」按钮，拆分独立「表情 / 符号」入口并修复 123 数字层与定制顶栏异常；新增 9 键左侧符号栏自定义排序与紧凑版常用语弹窗；支持个人词库与双检规则增删改查/热生效、双层自动造词与个人英文词库，并修复小鹤音形逗号顶屏（`w` + `,` -> `我，`）。
- **主题引擎 v3、离线模型可选升级与跨端同步隔离**：新增 5 套内置皮肤（含 `homing_bars` 真无刻定位横杠）与服务端 `hiddenBuiltinThemeIds` 热下架，官方集市同步至 **25 套皮肤 / 7 套配列 / 6 套开源方案**；已装旧版离线模型新增非侵入式 v5/v5.1 补下升级入口；官方完整版补齐局域网/WebDAV 按终端隔离激活皮肤与方案、截屏自动跨端同步（纯蓝牙自动压缩）及自定义网关跨端算力借用。

> 完整历史版本记录（v2.5.0 – v4.0.10）请见 👉 **[CHANGELOG.md](CHANGELOG.md)**。

---

## 🏗️ 系统架构全景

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

1. **安装启用**：从 [官网](https://typefree.xuezhao.space/?lang=zh) 或 [GitHub Releases](https://github.com/dengxuezhao/TypeFree/releases/latest) 下载安装 APK，按 4 步引导启用输入法。
2. **零 Key 离线直用**：全拼、双拼、九键、智能英文开箱即用；在 **语音与 AI → 离线模型** 下载语音模型 + `Qwen 0.8B`，断网也能离线听写净写。
3. **接入云端 AI（可选 BYOK）**：在 **语音与 AI → 模型与 API** 填入任一服务商 Key，支持 **⚡ 1-Token 实测测速** 自动按延迟排序。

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
| [✨ 实用小功能与隐藏技巧大全](docs/hidden-tricks-and-shortcuts-guide.md) | `;mq` 圆圈数字、`'` 五合一引导、日期漫游、`v/V` 符号算式、通配符查字与被动计算器 |
| [🖥️ macOS & Windows 桌面端指南](https://typefree.xuezhao.space/docs/desktop/) | 双桌面安装权限、全局快捷键速查、手机互联与排障指南 |
| [🔌 国内直连 API 配置指南](docs/domestic-api-setup-guide.md) | DeepSeek 单 Key、豆包、百炼千问、硅基流动与离线混搭配置 |
| [🎨 主题与词库定制示例](https://typefree.xuezhao.space/docs/custom/) | 跨端桌面皮肤规范、`.tfpack`、2D 配列与搜狗 `.scel` 转换指南 |
| [📝 完整更新日志](CHANGELOG.md) | v2.5.0 – v4.0.10 全部版本变更记录 |

<details>
<summary>💻 展开查看本地源码编译与测试命令</summary>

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

## 🔒 隐私承诺与社区

- **零中心服务器与零埋点**：无广告、无追踪 SDK；离线推理运行于独立 `:local_ai` 进程，BYOK 直连你自己的服务商端点；密码与金融界面自动熔断，API Key 由 Android Keystore + AES-GCM 加密存储；内置开源端侧脱敏引擎 `LocalPiiRedactor`。
- **许可证**：基于 [GNU General Public License v3.0 (GPL-3.0)](LICENSE) 开源。
- **社区与反馈**：[GitHub Issues](https://github.com/dengxuezhao/TypeFree/issues) · [GitHub Discussions](https://github.com/dengxuezhao/TypeFree/discussions) · QQ 反馈群 **`801143863`** · [Discord 社区](https://discord.gg/4GwE7Rk4uZ) · 致谢 [LINUX DO](https://linux.do/) 开源社区。
