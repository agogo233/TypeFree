# TypeFree 国内直连 API 配置指南（DeepSeek / 豆包 / 通义千问 / 硅基流动 & 离线混搭）

本指南面向国内网络环境用户（Android 手机端与 macOS / Windows 桌面端通用），介绍如何在 **不依赖代理、零中间服务器** 的前提下，快速配置 **DeepSeek 官方单 Key**、**阿里云百炼（通义千问）**、**火山引擎（豆包）**、**硅基流动（SiliconFlow）**，以及如何组合 **离线/实时流式听音 + DeepSeek 大脑** 的高性价比混搭方案。

> 如果你暂时不想注册任何 API Key，可以直接在 `语音与 AI → 模型与 API → 本机离线引擎`（桌面端：`模型与 API → 离线模型`）下载免费的 `SenseVoiceSmall` + `Qwen 0.8B`，断网也能离线语音净写。
> 需要查看完整键盘与功能教程，见 [完整功能使用手册](features-guide.md) 或 [桌面端使用与排障指南](https://typefree.xuezhao.space/docs/desktop/)。

---

## 一、先看懂两段式链路（为什么既能单 Key 直用，也能自由混搭）

TypeFree 的语音与 AI 管线拆分为互不耦合的两段，全部直连你填的官方端点：

```text
🎙️ 你说话（16kHz PCM / WAV）
   │
   ▼  【一阶段：👂 听音转写引擎（STT）】
   │   • 本机离线（¥0、零出网）：sherpa-onnx（SenseVoiceSmall / Paraformer）
   │   • 实时流式 WebSocket（边说边出字）：阿里云百炼 / 火山豆包 SeedASR 2.0
   │   • HTTP 整包转写（松手约 0.8~1.5s 出字）：DeepSeek /v1/tools/asr、硅基流动 SenseVoiceSmall
   │
   ▼  识别出原始文本
   │
   ▼  【二阶段：🧠 润色、✍️ 帮写、🔍 问 AI 与 ✦ Jev 军师（LLM）】
       • DeepSeek（deepseek-chat） / 豆包 Seed 2.1 / 通义千问 Qwen / 硅基流动 / 本地 Ollama
```

### 关于 DeepSeek 的两种正确用法

- **用法 1 · DeepSeek 单 Key 全链路（最省心）**：在服务商凭证保险箱填入 1 把 DeepSeek 官方 `sk-...` Key 即可直接起飞——一阶段听音直连官方 `POST https://api.deepseek.com/v1/tools/asr`（自动识别中/粤/英/日/韩，松手整包返回），二阶段润色、帮写、问 AI 与军师统一调用 `deepseek-chat`。
- **用法 2 · 流式/离线听音 + DeepSeek 大脑（追求边说边出字或音频零出网）**：由于 DeepSeek 官方 ASR 目前为松手整包上传模式，如果你希望**边说边在输入框看到实时字幕**，可以把一阶段换成 **阿里云百炼** 或 **火山豆包 SeedASR 2.0**（或换成 **本机离线 SenseVoiceSmall** 让音频完全不出本机），二阶段继续使用 **DeepSeek** 负责润色和军师。

---

## 二、7 种国内主流配置方案速查表

| 方案 | 组合方式 | 需要几把 Key | 边说边出字 | 听音推荐模型（一阶段） | 润色 / 军师推荐模型（二阶段） | 适合人群 |
| :--- | :--- | :---: | :---: | :--- | :--- | :--- |
| **A0** | **纯本机离线（零 Key）** | 0 把 | 离线流式 / 瞬出 | 本机 `SenseVoiceSmall` / `Paraformer` | 本机 `Qwen 0.8B`（免费） / `2B` / `4B` | 断网可用、¥0 API 费、极致隐私 |
| **A1** | **DeepSeek 单 Key 全链路** | 1 把 | 整包（~1.5s） | DeepSeek `/v1/tools/asr` | `deepseek-chat` | 只想配 1 把 Key、主打中文写作与军师 |
| **A2** | **阿里云百炼（千问）单配** | 1 把 | **实时流式** | `paraformer-realtime-v2` | 润色 `qwen-turbo-latest`<br />军师 `qwen-plus-latest` / `qwen-vl-max-latest` | **单 Key 通吃实时流式听写 + 视觉军师** |
| **A3** | **火山引擎（豆包）单配** | 1~2 把 | **实时流式** | `bigmodel`（SeedASR 2.0） | 润色 `doubao-seed-2-1-lite-260915`<br />军师 `doubao-seed-2-1-pro-260915` | 中文听写准确度极高，军师原生支持看聊天截图 |
| **A4** | **硅基流动 单配** | 1 把 | 整包（~0.8s） | `FunAudioLLM/SenseVoiceSmall` | 润色 `Qwen/Qwen2.5-7B-Instruct`<br />军师 `deepseek-ai/DeepSeek-V3` | 新号即用、听音几乎零门槛 |
| **B1** | **豆包 / 百炼流式 + DeepSeek** | 2 把 | **实时流式** | 豆包 `bigmodel` 或 百炼 `paraformer-realtime-v2` | `deepseek-chat` | **主力强推混搭**：边说边出字 + DeepSeek 话术 |
| **B2** | **本机离线听音 + DeepSeek** | 1 把 | 本机即出 | 本机 `SenseVoiceSmall`（¥0） | `deepseek-chat` | **零语音上传 + 极致省费**：仅文字走 DeepSeek |

---

## 三、新版界面入口说明（v4.0.9 手机端 & 桌面端）

- **单 Key 快速接入（推荐大多数用户）**：
  - 手机端：打开 `语音与 AI → 模型与 API`，在首屏第二张卡 **「云端大模型（单 Key 即用）」** 选中对应厂商、粘贴 API Key 并点击一键启用即可。
  - 桌面端（macOS / Windows）：打开左侧 **「模型与 API」**，在厂商凭证保险箱填入 Key 并点选一键主力预设。
- **多槽位自由混搭与 1-Token 实测测速**：
  - 手机端在 `模型与 API` 页面底部展开 **「多槽位自由混搭与配置备份」**（分别指定 STT 听音、LLM 润色、拍图多模态、✦ 军师专用模型，或导入导出加密配置）与 **「网关参数与连通性实测」**（配置思考模式、自定义 Base URL、火山 Resource ID 及 **⚡ 1-Token 并发测速**）。
- **手机配好，电脑免重复填 Key**：
  - 官方完整版支持在电脑端 `手机互联` 用手机扫码建立局域网 mTLS 直连后一键全量迁移，或开启 WebDAV（`.tfsync`）加密同步，已保存的 API 凭证与模型路由会自动加密同步到 macOS / Windows，无需逐台重填。

---

## 四、单平台独立配置步骤

### 1. DeepSeek 官方单 Key（方案 A1）

1. 在 [DeepSeek 开放平台](https://platform.deepseek.com/) 创建 API Key（`sk-...`）。
2. 打开 `语音与 AI → 模型与 API`，在首屏「云端大模型」选择 **DeepSeek**，粘贴 `sk-...` 并点击一键启用：
   - 一阶段自动启用 DeepSeek `/v1/tools/asr` 语音转写；
   - 二阶段自动启用 `deepseek-chat` 负责润色、帮写、问 AI 与军师。
3. 如后续希望升级为**边说边出字**，只需再填一把百炼或豆包语音 Key，按第五章混搭即可。

### 2. 阿里云百炼 / 通义千问（方案 A2 · 单 `sk-` Key 实时流式）

阿里云百炼只需一个 `sk-...` Key，就能同时驱动 WebSocket 实时流式听写与 Qwen 系列大模型，无需单独申请 AppID：

1. 登录 [阿里云百炼控制台](https://bailian.console.aliyun.com/)，确认已开通模型服务并创建 `API Key`（`sk-...`）。
2. 在 TypeFree 中选择 **阿里云百炼**，粘贴 Key 并点击一键启用：
   - 一阶段 STT：自动启用 `paraformer-realtime-v2` 实时流式（也可在混搭抽屉换 `fun-asr-realtime` 或多语 `gummy-realtime-v1`）；
   - 二阶段 LLM：默认使用 `qwen-turbo-latest`（极速关思考）。
3. **进阶军师优化**：展开底部「多槽位自由混搭」，开启 **✦ 军师专用模型** → 选阿里云百炼 → 选 **`qwen-plus-latest`**（综合均衡）或 **`qwen-vl-max-latest`**（需要军师识别聊天截图里的表情包/图片时）。

### 3. 火山引擎 / 豆包（方案 A3 · SeedASR 2.0 流式 + Seed 2.1）

注意火山引擎在控制台中将 **「火山方舟（文本大模型）」** 与 **「豆包语音（流式识别）」** 分为两个入口，TypeFree 已在豆包凭证区提供对应分栏：

1. **豆包语音凭证（👂 一阶段流式听音）**：
   - 前往 [火山引擎豆包语音控制台](https://console.volcengine.com/speech/app)，创建应用并开通 **「流式语音识别大模型」**（默认 Resource ID 为 `volc.seedasr.sauc.duration`；若开通旧版 1.0 `volc.bigasr.sauc.duration`，可在「网关参数」抽屉中修改）。
   - 控制台若提供 **`App ID` + `Access Token`**：分别填入 `Access Token` 栏与 `AppID` 栏；
   - 控制台若提供新版单 **`X-Api-Key`**：仅填入 `Access Token` 栏，`AppID` 留空即可。
2. **火山方舟凭证（🧠 二阶段润色与军师）**：
   - 前往 [火山方舟控制台](https://console.volcengine.com/ark) 创建 API Key 填入方舟 Key 栏，并在控制台开通 `doubao-seed-2-1-lite-260915`、`doubao-seed-2-1-pro-260915`（若使用推理接入点 `ep-xxx`，可在模型框手填接入点 ID）。
3. 点击一键启用后即享 `SeedASR 2.0` 实时边说边写；军师专用模型推荐 **`doubao-seed-2-1-pro-260915`**（原生支持截图理解）。

### 4. 硅基流动 SiliconFlow（方案 A4）

1. 在 [硅基流动控制台](https://cloud.siliconflow.cn/) 创建 API Key（`sk-...`）。
2. 在 TypeFree 中选择 **硅基流动** 填入 Key 并一键启用：
   - 一阶段 STT：`FunAudioLLM/SenseVoiceSmall`（HTTP 整包上传，中英混读准确）；
   - 二阶段 LLM：`Qwen/Qwen2.5-7B-Instruct`。
3. 军师专用模型可在混搭抽屉中设为 **`deepseek-ai/DeepSeek-V3`**（纯文本）或 **`Qwen/Qwen2.5-VL-72B-Instruct`**（多模态看图）。

---

## 五、黄金混搭两步法（流式 / 离线听音 + DeepSeek 大脑）

所有服务商的 Key 均独立加密保存在凭证保险箱中，切换混搭不会覆盖其他已存凭证。

### 组合 B1：百炼或豆包实时流式听音 + DeepSeek 大脑

1. **先配一阶段听音**：在凭证保险箱填入 **阿里云百炼** 或 **火山豆包语音** 的 Key 并点一次一键启用（如果只把豆包当耳朵、不开通火山方舟，仅填豆包语音的 `Access Token` 与 `AppID` 即可）。
2. **再把二阶段切到 DeepSeek**：在 **DeepSeek** 填入 `sk-...` Key，然后展开底部 **「多槽位自由混搭」**：
   - 确认 `👂 听音转写引擎` 保持 **阿里云百炼**（`paraformer-realtime-v2`）或 **火山引擎豆包**（`bigmodel`）；
   - 将 `🧠 润色与写作模型`（及可选 `✦ 军师专用模型`）选为 **DeepSeek**（`deepseek-chat`）。

### 组合 B2：本机离线 `SenseVoiceSmall` + DeepSeek / 任意云端大脑

如果你希望 **录音音频 100% 不离开本机、语音转写零费用**，同时保留云端大模型的润色、帮写、问 AI 与军师能力：

1. 在 `模型与 API → 本机离线引擎` 下载一次 **`SenseVoiceSmall`**（或流式 `Paraformer`）；
2. 在「云端大模型」填好 DeepSeek（或千问/豆包/Gemini）Key；
3. 展开「多槽位自由混搭」，将 `👂 听音转写引擎` 设为 **本机离线引擎（`sherpa-onnx`）**，将 `🧠 润色与写作模型` 设为你的云端服务商即可。

---

## 六、延迟调优技巧

- **0.3s 极速直出 vs. 二阶段润色取舍**：在「多槽位自由混搭」中可以单独开关「语音听写后自动二阶段润色」：
  - **开启（默认）**：松手后经过轻量模型（关思考约 `0.4~0.8s`）自动去口癖、修改口并按当前 App 调语气；
  - **关闭（极限速度）**：若使用豆包 SeedASR 2.0 或百炼流式，松手约 `0.3s` 直接定稿上屏，且 **✍️ 帮写、🔍 问 AI、🪄 改写与 ✦ 军师依然正常调用二阶段大模型**。
- **日常听写关闭思考模式**：推理/思考 Token 会额外增加 `1~3s` 首字等待时间；日常二阶段润色建议保持 **关闭思考（OFF）**，军师保持 **自动（AUTO）** 即可。
- **多模态截图说明**：DeepSeek 官方为纯文本模型，使用 DeepSeek 跑军师时系统自动走纯文本语境；如需军师识别聊天中的表情包或图片，可在「军师专用模型」单独挂豆包 `doubao-seed-2-1-pro-260915`、百炼 `qwen-vl-max-latest`、硅基 `Qwen2.5-VL-72B` 或 Gemini。

---

## 七、常见配置排查（FAQ）

1. **提示「语音听写（一阶段 STT）尚未配置 API Key」**
   - 说明当前一阶段路由指向了尚未填 Key 的云端通道。若想零成本使用，请切到 **本机离线引擎** 并下载 `SenseVoiceSmall`；若用云端，请在凭证保险箱填好对应服务商 Key，或在混搭抽屉确认一阶段与已填 Key 匹配。
2. **硅基流动 / OpenAI 兼容端点报 `HTTP 404` 或模型不存在**
   - 核对是否把对话模型（如 `deepseek-chat`）填进了「一阶段音频转写」，或把语音模型（`SenseVoiceSmall`）填进了「二阶段文本模型」。
3. **豆包流式报错 `401` / `403` 或连接失败**
   - 确认填入的是 **豆包语音控制台** 的 `Access Token` / `X-Api-Key`（而非仅开了火山方舟文本 Key），且已在豆包语音控制台正式开通/领取 `volc.seedasr.sauc.duration` 流式识别资源包。
4. **如何确认当前网络下哪家最快、配置是否通畅？**
   - 展开 `模型与 API → 网关参数与连通性实测`，点击 **⚡ 1-Token 测速**——出现绿色毫秒徽标（如 `180 ms`）即表示鉴权与端到端网络均已验证通过。
