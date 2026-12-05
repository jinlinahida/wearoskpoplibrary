# SI 助手功能开发计划

- 状态：进行中
- 当前阶段：阶段 5（进行中；阶段 1–4 代码完成、待真机验收）
- 最后更新：2026-12-05
- 计划性质：本文件是 SI 助手大功能的唯一计划事实来源；未确认前不进入开发。

状态标记：`[ ]` 未开始，`[~]` 进行中，`[x]` 完成。

## 总目标

在 Wearfinder 中建立一套可选的 SI 能力：

- 用户通过手机浏览器配对，自行配置服务商 API Key，不依赖项目方服务器。
- 使用服务商内置搜索获取近期 K-pop 信息。
- 提供 SI 资讯、全局问 SI、艺人详情问 SI 三种使用方式。
- 支持 DeepSeek、Claude、OpenAI、Gemini 及自定义服务商。
- 在设置中管理服务商、密钥、模型和本机 SI 用量。

## 范围

- Boompala 式手表二维码配对与密钥加密存储。
- 多服务商协议适配、流式响应、引用和用量解析。
- 首页 SI 资讯与全局问 SI 入口。
- 艺人详情页问 SI 入口与艺人上下文。
- SI 设置、服务商配置、本机用量统计。
- 相关单元测试、协议测试、Robolectric 测试和真机验收。

## 明确不做

- 不做项目方 AI 后端服务器。
- 不做传统 RSS 抓取或订阅系统。
- 不做手表扫码二维码。
- 不在问答页面放预设问题。
- 不默认后台自动刷新 SI 资讯。
- 不把 SI 回答自动写回主数据库。
- 不把本地用量统计冒充服务商精确账单。
- 不在日志、APK 或 DataStore 中保存明文 API Key。

## 阶段总览

| 阶段 | 状态 | 依赖 |
|---|---|---|
| 阶段 1：SI 基础、安全配对与设置 | [~] | 无 |
| 阶段 2：统一 SI 核心与 DeepSeek 打通 | [~] | 阶段 1 |
| 阶段 3：SI 资讯、全局问 SI、艺人问 SI | [~] | 阶段 2 |
| 阶段 4：Claude、OpenAI、Gemini 与真正多轮对话 | [~] | 阶段 3 |
| 阶段 5：安全、体验与发布加固 | [~] | 阶段 4 |

## 阶段 1：SI 基础、安全配对与设置

- 详细 spec：[阶段 1](feature-si-assistant/phase-1.md)
- 状态：[~]
- 目标：完成“手机配置 Key → 手表保存 → SI 设置中管理”的闭环。
- 涉及模块/文件：
  - `app/src/main/AndroidManifest.xml`
  - `app/build.gradle.kts`
  - `app/src/main/java/com/kpoplibrary/ui/LibraryApp.kt`
  - 新增 `app/src/main/java/com/kpoplibrary/si/`
  - 新增 `app/src/main/java/com/kpoplibrary/ui/si/`
  - 新增 `app/src/main/res/xml/network_security_config.xml`
- 主要工作：
  - 增加网络权限，建立 SI 配置与加密存储。
  - 使用 Android Keystore AES-GCM，禁止加密失败时降级明文。
  - 实现手表显示二维码、手机浏览器提交配置的配对流程。
  - 加固配对：随机 Token、5 分钟失效、原子消费、局域网接口绑定、请求体与连接数限制、保存成功后反馈。
  - 设置页新增「SI 设置」，支持多个服务商配置和当前配置切换。
- 验收标准：
  - 同一 Wi-Fi 下可完成配对，无摄像头手表也可使用。
  - 过期、重放、并发提交、断网和保存失败均有明确提示。
  - APK、日志和 DataStore 中无明文 Key。
  - Keystore 不可用时要求重新配对，不崩溃、不降级明文。
- 依赖：无。

## 阶段 2：统一 SI 核心与 DeepSeek 打通

- 详细 spec：[阶段 2](feature-si-assistant/phase-2.md)
- 状态：[~]
- 目标：建立可扩展的多服务商架构，并完整打通 DeepSeek。
- 涉及模块/文件：
  - 新增 `si/SiModels.kt`、`si/SiClient.kt`、`si/SiPromptBuilder.kt`
  - 新增 `si/provider/DeepSeekSiProvider.kt`
  - 新增 `si/SiUsageStore.kt`
  - 新增 `ui/si/SiSettingsScreen.kt`、`ui/si/SiUsageScreen.kt`
  - `app/build.gradle.kts`
- 主要工作：
  - 统一 Searching、TextDelta、Citation、Completed、Error 事件。
  - 实现 HTTPS、SSE、超时、取消、错误分类和最终用量采集。
  - 接入 DeepSeek `deepseek_web_search`、引用和搜索用量。
  - 使用独立 DataStore 记录本机用量，不修改主 Room schema。
  - 完成测试连接和基础用量页。
- 验收标准：
  - DeepSeek 可流式回答并展示引用。
  - 401、403、429、超时、断网和取消有明确状态。
  - 取消后连接关闭，不自动重试。
  - 完成后用量正确记录，缺失字段显示“未知”。
- 依赖：阶段 1。

## 阶段 3：SI 资讯、全局问 SI、艺人问 SI

- 详细 spec：[阶段 3](feature-si-assistant/phase-3.md)
- 状态：[~]
- 目标：把三条产品线接到界面，形成可用的 SI 功能首版。
- 涉及模块/文件：
  - `ui/LibraryApp.kt`
  - 新增 `ui/si/SiNewsScreen.kt`、`ui/si/SiChatScreen.kt`
  - 新增 `si/SiNewsService.kt`、`si/SiContextBuilder.kt`
  - 新增 SI 相关导航与状态管理。
- 主要工作：
  - 首页增加「SI 资讯」和「问 SI」两个独立入口。
  - SI 资讯默认汇总近 7 天，分类展示回归/发行、官宣/活动、热点和传闻，附来源与日期，手动刷新并缓存当天结果。
  - 全局问 SI 提供自由输入、流式回答、停止、重试和新对话；本阶段先完成单轮。
  - 艺人详情增加「问 SI」卡片，携带艺人公开上下文。
  - 全部文案使用「SI」，不放预设问题。
- 验收标准：
  - 三个入口均可从对应页面进入。
  - SI 资讯无提问输入框，缓存命中不重复请求。
  - 全局与艺人上下文不串。
  - 不发送收藏记录、搜索历史等无关数据。
  - SI 回答不自动写回艺人数据库。
- 依赖：阶段 2。

## 阶段 4：Claude、OpenAI、Gemini 与真正多轮对话

- 详细 spec：[阶段 4](feature-si-assistant/phase-4.md)
- 状态：[~]
- 目标：补齐服务商，并实现可连续追问的对话。
- 涉及模块/文件：
  - 新增 `si/provider/ClaudeSiProvider.kt`
  - 新增 `si/provider/OpenAiSiProvider.kt`
  - 新增 `si/provider/GeminiSiProvider.kt`
  - 新增 `si/provider/CustomSiProvider.kt`
  - 扩展 `SiClient`、`SiUsageStore`、`SiChatScreen`
  - 新增多服务商协议测试。
- 主要工作：
  - 接入 Claude Messages、OpenAI Responses、Gemini Interactions/GenerateContent。
  - 自定义服务商首版支持 OpenAI 兼容协议。
  - 保留各家原生搜索块、签名或会话标识，实现有界多轮历史。
  - 完善各家用量映射；无法精确获取的搜索次数显示“未知”。
- 验收标准：
  - 四家服务商均通过普通问答、强制搜索、引用、流式取消、用量记录和至少一轮追问测试。
  - 切换服务商后上下文不串。
  - 历史长度受限，可随时新建对话。
  - 自定义服务商不支持搜索时明确降级提示。
- 依赖：阶段 3。

## 阶段 5：安全、体验与发布加固

- 详细 spec：[阶段 5](feature-si-assistant/phase-5.md)
- 状态：[~]
- 目标：达到可发布状态。
- 涉及模块/文件：
  - SI 模块、配对模块、设置与用量页面
  - `app/src/main/AndroidManifest.xml`
  - `app/src/main/res/xml/network_security_config.xml`
  - `app/proguard-rules.pro`
  - `README.md`
  - 单元测试、Robolectric 测试和真机测试。
- 主要工作：
  - 配对安全测试：重放、并发、非法 Host、超大请求体、恶意页面。
  - 处理备份恢复后 Keystore 失效，引导重新配对。
  - 验证无 Wi-Fi、蓝牙代理、弱网、锁屏、离页和进程重建。
  - 完成圆屏/方屏、表冠、长回答、来源链接和字体缩放验收。
  - 验证搜索次数、输出 token、资讯缓存和取消行为，避免重复扣费。
  - 更新项目说明为“本地资料库 + 可选联网 SI”。
- 验收标准：
  - 真机完成四家服务商配对与问答。
  - 无 Key 泄露、崩溃或重复扣费。
  - 全部自动化测试通过，Release 包通过 R8/ProGuard 验证。
  - 无摄像头、无 Wi-Fi 和弱网场景均有明确降级提示。
- 依赖：阶段 4。

## 关键决策记录

| 日期 | 决策 | 原因 |
|---|---|---|
| 2026-11-29 | 采用 BYOK，不做项目方服务器 | 降低运维成本，密钥和费用由用户掌握 |
| 2026-11-29 | 沿用 Boompala 配对方向：手表显示二维码，手机浏览器提交 | 无需手表摄像头，兼容更多设备 |
| 2026-11-29 | 只使用服务商内置搜索 | 无需自建搜索服务或第二个搜索密钥 |
| 2026-11-29 | 支持 DeepSeek、Claude、OpenAI、Gemini 和自定义服务商 | 避免绑定单一服务商 |
| 2026-11-29 | 采用多协议适配器，不复用单一 OpenAI 兼容客户端 | 四家请求、流式事件、引用和会话协议不同 |
| 2026-11-29 | 设置「SI 资讯」「全局问 SI」「艺人问 SI」「SI 设置」四个入口 | 区分资讯摘要、自由对话、艺人上下文和配置管理 |
| 2026-11-29 | 问答页面不放预设问题 | 保持自由提问，避免把 SI 做成固定问答模板 |
| 2026-11-29 | SI 资讯是搜索生成的摘要，不是传统 RSS | 与已选的服务商内置搜索方案一致 |
| 2026-11-29 | 用量页展示本机统计，服务商控制台为账单依据 | 普通 API Key 无法可靠获取组织级精确账单 |
| 2026-11-29 | 多轮对话保留各家原生状态 | 仅保存纯文本会丢失搜索上下文和引用 |
| 2026-11-29 | 配对密钥不明文降级，保存成功后再提示成功 | 避免密钥泄露和假成功 |
| 2026-11-29 | 阶段细节拆到 `feature-si-assistant/phase-N.md` | 保持总计划精简，阶段执行以详细 spec 为准 |
| 2026-11-29 | 配对 Token 放在 URL fragment 并随 POST 正文提交 | 避免 Token 进入 GET 请求路径和手表服务日志 |
| 2026-11-29 | 配对成功或保存失败后统一关闭本地服务 | 避免失败重试时遗留监听端口 |
| 2026-11-29 | 阶段 1 不硬编码默认模型 | 模型更新频繁，阶段 2 按官方文档集中配置 |
| 2026-11-29 | 按用户指令并行开发阶段 2，阶段 1 真机验收继续保留 | 阶段 1 代码与本地验证已完成，但设备验收尚未完成 |
| 2026-12-05 | 按用户指令在阶段 2 真机验收前并行开发阶段 3 | 与阶段 1→2 的并行方式一致；阶段 1、2 的设备验收继续保留 |
| 2026-12-05 | 阶段 3 采用 spec 建议值：不做联网搜索开关、请求总时限 60 秒、艺人上下文不含简介与代表作、跨天缓存不展示 | 无需额外手表端 UI 与状态；代价已记录在阶段 3 spec 第 13 节 |
| 2026-12-05 | 三个入口与测试连接共用 `SiRequestRunner` | 请求编排、Key 解密和用量记账只保留一份实现 |
| 2026-12-05 | `si_ask` 的 `artistId` 使用可空字符串路由参数 | `NavType.LongType` 不支持可空，路由形态与 spec 一致 |
| 2026-12-05 | 按用户指令在阶段 3 真机验收前并行开发阶段 4 | 与前两次并行方式一致；阶段 1、2、3 的设备验收继续保留 |
| 2026-12-05 | 阶段 4 采用 spec 建议值：5 轮/4000 字符历史、Claude `pause_turn` 最多续传 2 次、自定义服务商不发送 `stream_options` | 控制上下文长度与费用；代价已记录在阶段 4 spec 第 12 节 |
| 2026-12-05 | 测试连接上限提高到 32 token，`LENGTH` 视为成功 | 四家服务商的最小回答长度不同，避免误判连接失败 |
| 2026-12-05 | 四家协议按官方文档复核：Claude `web_search_20250305`、OpenAI Responses `web_search` + `store:false`、Gemini `streamGenerateContent?alt=sse` | 各协议请求体、流式事件与用量字段不同，不能共用单一客户端 |
| 2026-12-05 | Gemini 阶段 4 保持 GenerateContent，暂不迁移 Interactions | 官方已推荐 Interactions，但迁移会扩大本阶段范围；留待后续评估 |
| 2026-12-05 | 历史非空时收到 400 清空会话并提示重新提问 | 避免服务端会话或签名失效后反复发送无效原生状态 |
| 2026-12-05 | 按用户确认的 8 项决策实施阶段 5 | 决策与代价记录在阶段 5 spec 第 10 节 |
| 2026-12-05 | 备份与换机迁移排除 `si_settings`、`si_usage`、`si_news` | 密文、用量与资讯缓存不随备份外泄；恢复后重新配对 |
| 2026-12-05 | 新增 Compose 测试依赖，Robolectric 固定 SDK 34 | Robolectric 4.11.1 不支持 SDK 35；界面测试需 `isIncludeAndroidResources` |
| 2026-12-05 | Release 支持 `keystore.properties`，未配置时使用 debug 签名 | 便于本地验证，正式分发前必须配置 |
| 2026-12-05 | 版本号提升到 `1.0.0` | 进入可发布阶段 |
| 2026-12-05 | Lint 的 Kotlin Analysis API 崩溃记录为已知问题 | 不是本阶段代码报错，修复需升级工具链 |

## 遗留问题 / 下一步

- 阶段 1–5 的代码及本地自动化验证均完成（153 项测试通过，`assembleDebug`、`assembleRelease` 通过），分别等待真机验收。
- 下一步：连接 Wear OS 设备，完成阶段 1 配对/Keystore 验收、阶段 2 真实 DeepSeek 测试连接与用量页验收、阶段 3 的资讯/问答验收、阶段 4 四家真实 Key 的问答/搜索/追问/取消/弱网验收，以及阶段 5 的备份恢复、锁屏、蓝牙代理、无摄像头与 Release 冒烟。
- 阶段 3、阶段 4 的界面测试已补基础 Compose 用例（`SiScreensTest`），完整交互与真机场景仍待验收。
- 当前不进入后续阶段；阶段 5 是计划的最后一个阶段。
- Release 包当前默认使用 debug 签名，正式分发前需要配置 `keystore.properties`。
- `lintDebug` 仍因 Kotlin Analysis API 与 Compose 检测器崩溃，记录为已知问题。
- 四家默认模型与 token 上限需在真实 Key 下复核，只修改 `SiProviderPresets` 与 `SiPromptBuilder`。
- Claude `pause_turn` 续传、OpenAI 无状态多轮和 Gemini grounding 需在真实 API 下复核。
- 自定义服务商首版仅支持 OpenAI 兼容协议，其他协议后续再评估。
- 费用估算默认只做明确标注的估算，不追求与服务商账单完全一致。
- 每个阶段建议对应一个分支或 PR，PR 描述链接回本文件。
- 功能全部完成后，由用户指示将索引改为“已完成”或归档到 `docs/plans/archive/`。
