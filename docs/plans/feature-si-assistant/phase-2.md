# 阶段 2 Spec：统一 SI 核心与 DeepSeek 打通

- 状态：[~]
- 父计划：[SI 助手功能开发计划](../feature-si-assistant.md)
- 日期：2026-11-29
- 目标：建立可扩展的多服务商 SI 核心，完整打通 DeepSeek 流式回答、内置搜索、引用和用量，并在设置中提供测试连接与用量页。
- 依赖：阶段 1 验收完成。
- 实施约束：只覆盖阶段 2；未经确认不实现阶段 3 的 SI 资讯或问答页面。

## 1. 范围

### 1.1 本阶段包含

- 统一 SI 请求、响应、流式事件、引用、错误和用量模型。
- 可取消的 HTTPS/SSE 传输层。
- DeepSeek Chat Completions 适配器。
- DeepSeek `deepseek_web_search`、引用和搜索用量解析。
- 当前 DeepSeek 配置的“测试连接”。
- 独立 DataStore 用量账本。
- SI 设置中的测试状态与「SI 用量」页面。
- 单元测试、MockWebServer 协议测试和 Robolectric 测试。

### 1.2 本阶段明确不包含

- 不实现 SI 资讯页、全局问 SI、艺人问 SI。
- 不实现 Claude、OpenAI、Gemini、自定义服务商适配器。
- 不实现多轮对话或服务商原生会话状态。
- 不实现费用估算或服务商账单同步。
- 不修改 Room schema、种子数据或首页/艺人详情入口。
- 不自动测试 Key，不自动重试，不后台调用 SI。
- 不在日志或用量记录中保存 API Key、问题正文或回答正文。

## 2. 架构

### 2.1 核心分层

```text
SiSettingsViewModel
  └─ SiClient
       └─ SiProviderAdapter
            └─ SiTransport / SiSseParser
```

- `SiClient`：对外统一入口，负责请求编排、累计文本/引用/用量、超时和取消。
- `SiProviderAdapter`：把统一请求转换为服务商协议，并把 SSE 转为统一事件。
- `SiTransport`：只负责 HTTPS 请求、响应流读取和连接取消。
- `SiSseParser`：解析 `data:`、注释、空行和 `[DONE]`，不包含服务商业务字段。
- `SiPromptBuilder`：生成测试连接和后续阶段复用的 system/user 提示词。
- `SiUsageStore`：记录本机请求元数据，不接触 Key 或正文。

### 2.2 统一事件

```text
SiEvent.Searching(query: String?)
SiEvent.TextDelta(text: String)
SiEvent.Citation(citation: SiCitation)
SiEvent.Completed(
  text: String,
  citations: List<SiCitation>,
  usage: SiUsage?,
  finishReason: SiFinishReason
)
SiEvent.Failed(error: SiError)
```

- `Searching` 用于展示“正在检索”，不展示思维链。
- `TextDelta` 按约 90ms 合并刷新，避免手表频繁重组。
- `Citation` 可重复，UI 按 URL 去重。
- `Completed` 必须携带最终文本；适配器不得把 HTTP 200 直接当作成功。
- `Failed` 必须是分类错误，不直接暴露异常堆栈。

### 2.3 统一请求与用量

```text
SiRequest
  profile: SiProfile
  apiKey: String
  systemPrompt: String
  userPrompt: String
  enableSearch: Boolean
  maxOutputTokens: Int
  timeoutMs: Long

SiCitation
  url: String
  title: String?

SiUsage
  inputTokens: Long?
  outputTokens: Long?
  cachedInputTokens: Long?
  reasoningTokens: Long?
  searchRequests: Long?
  fetchRequests: Long?
  totalTokens: Long?

SiFinishReason
  STOP / LENGTH / CONTENT_FILTER / UNKNOWN
```

## 3. DeepSeek 协议

### 3.1 Endpoint 与鉴权

- 仅允许 HTTPS。
- Endpoint 为 `${baseUrl.trimEnd('/')}/chat/completions`。
- 请求头：
  - `Authorization: Bearer <decrypted-key>`
  - `Content-Type: application/json; charset=utf-8`
  - `Accept: text/event-stream`
- Key 只在请求构造期间存在于内存，不进入日志、异常消息或用量记录。

### 3.2 请求体

```json
{
  "model": "deepseek-flash",
  "messages": [
    { "role": "system", "content": "<system prompt>" },
    { "role": "user", "content": "<user prompt>" }
  ],
  "stream": true,
  "temperature": 0.2,
  "max_tokens": 400,
  "tools": [
    { "type": "deepseek_web_search" }
  ]
}
```

- 模型优先使用配置中的 `model`；为空时使用 `SiProviderPresets` 中 DeepSeek 的 `defaultModel`。
- 当前默认模型按官方文档设为 `deepseek-flash`，实施时仍需复核。
- `enableSearch=false` 时不发送 `tools`，用于低成本测试连接。
- `enableSearch=true` 时发送 `deepseek_web_search`，用于阶段 3 的近期资讯能力。
- 测试连接使用 `max_tokens=8`，不启用搜索，并在服务商协议支持时显式关闭思考。

### 3.3 SSE 归一化

| DeepSeek 字段/事件 | 统一事件 |
|---|---|
| `choices[0].delta.content` | `TextDelta` |
| `server_tool_event.type=call_started` | `Searching` |
| `server_tool_event.call.action.queries` | `Searching.query` |
| 最终 `delta.annotations` | `Citation` |
| 最终 `delta.server_tool_calls[].sources` | 引用补充 |
| `finish_reason=stop` | `STOP` |
| `finish_reason=length` | `LENGTH` |
| `finish_reason=content_filter` | `CONTENT_FILTER` |
| 最终 `usage` | `SiUsage` |
| 最终 chunk 包含 `error` | `Failed` |
| `[DONE]` 或流结束 | 结束解析并提交最终结果 |

- 忽略 `delta.reasoning_content`，不向用户展示思维链。
- 流异常中断时不得提交为成功。
- 收到 `LENGTH` 时标记回答被截断。
- 引用字段缺失时允许无引用完成，但 UI 不得编造来源。

### 3.4 用量映射

- `usage.input_tokens` → `inputTokens`
- `usage.output_tokens` → `outputTokens`
- `usage.input_tokens_details.cached_tokens` → `cachedInputTokens`
- `usage.output_tokens_details.reasoning_tokens` → `reasoningTokens`
- `usage.server_tool_use.tool_search` → `searchRequests`
- `usage.server_tool_use.tool_fetch` → `fetchRequests`
- `usage.total_tokens` → `totalTokens`
- 缺失字段保留为 `null`，UI 显示“未知”。

## 4. 测试连接

### 4.1 行为

- 仅对当前 DeepSeek 配置启用。
- 当前配置不是 DeepSeek 时按钮禁用，并提示“阶段 2 仅支持 DeepSeek”。
- 点击后解密当前 Key，发送最小非搜索请求：
  - system：`You are a connectivity test. Reply with OK only.`
  - user：`Reply with OK.`
  - `stream=true`、`max_tokens=8`、不发送 `tools`。
- 收到正常终止事件且无错误即成功。
- 不自动执行，不自动重试。
- 按钮旁标注“可能产生少量 token 费用”。

### 4.2 状态

```text
Idle / Testing / Success(model, latencyMs, usage) / Error(error)
```

- 同一时间只允许一个测试请求。
- 离开 SI 设置页时取消请求，并按取消记录用量状态。
- 401、403、429、超时、断网、模型不存在和无效响应分别提示。

## 5. 本机用量账本

### 5.1 数据模型

```text
SiUsageRecord
  id: UUID
  startedAt: Long
  finishedAt: Long?
  feature: TEST / CHAT / NEWS
  providerId: SiProviderId
  model: String
  status: STARTED / SUCCEEDED / FAILED / CANCELLED
  latencyMs: Long?
  usage: SiUsage?
```

- 阶段 2 只产生 `TEST` 记录；`CHAT`、`NEWS` 枚举提前保留给阶段 3。
- 请求开始写 `STARTED`，终止时更新状态和 usage。
- 进程中断可能留下 `STARTED`，聚合时显示“未完成”，不伪造 token。
- 不保存 Key、system/user prompt、回答正文或引用正文。

### 5.2 存储

- 使用独立 DataStore 文件 `si_usage`。
- JSON 列表存储，最多保留 500 条或 90 天，先删除最旧记录。
- DataStore 失败不得导致 SI 请求崩溃，但用量页必须显示存储错误。
- 不修改主 Room 数据库。

### 5.3 用量页

- 今日 / 近 7 天切换。
- 总请求数、成功、失败、取消、未完成。
- 输入、输出、缓存、推理 token。
- 搜索请求数；未知显示“未知”。
- 按服务商、模型和功能分类。
- 明确标注“本机统计，不是服务商账单”。
- 本阶段不显示金额估算。

## 6. 错误、超时与取消

### 6.1 错误分类

```text
NetworkUnavailable / Timeout / Unauthorized / Forbidden / RateLimited
InvalidRequest / ModelNotFound / ServerError / InvalidResponse
ContentFiltered / Cancelled / Unknown
```

- HTTP 401 → Unauthorized。
- HTTP 403 → Forbidden。
- HTTP 429 → RateLimited。
- HTTP 400 → InvalidRequest，可提取安全的服务端 message。
- HTTP 404 → ModelNotFound 或 InvalidResponse，按响应内容判断。
- HTTP 5xx → ServerError。
- SSE 中断、空响应、非法 JSON → InvalidResponse。
- `content_filter` → ContentFiltered。

### 6.2 超时与取消

- 连接超时 10 秒。
- 读取空闲超时 30 秒。
- 单次请求总时限 60 秒。
- 取消时同时取消协程和 OkHttp Call，关闭响应流。
- 不自动重试；用户手动重试会创建新用量记录。

## 7. 安全与隐私

- SI 客户端拒绝非 HTTPS Base URL。
- `SiRequest` 必须重写 `toString()`，不得输出 API Key。
- 阶段 1 的 cleartext 仅用于本地配对，阶段 2 不扩大明文流量范围。
- 不记录 Authorization、Key、提示词或回答正文。
- 服务端错误 message 需限制长度并去除敏感内容。
- 测试连接只发送静态提示词，不发送艺人资料、收藏或搜索历史。
- 搜索网页内容在阶段 3 才进入提示词；阶段 2 仅验证工具事件和引用结构。

## 8. 文件与模块范围

### 8.1 新增

- `app/src/main/java/com/kpoplibrary/si/SiClient.kt`
- `app/src/main/java/com/kpoplibrary/si/SiProviderAdapter.kt`
- `app/src/main/java/com/kpoplibrary/si/SiTransport.kt`
- `app/src/main/java/com/kpoplibrary/si/SiSseParser.kt`
- `app/src/main/java/com/kpoplibrary/si/SiPromptBuilder.kt`
- `app/src/main/java/com/kpoplibrary/si/SiUsageModels.kt`
- `app/src/main/java/com/kpoplibrary/si/SiUsageStore.kt`
- `app/src/main/java/com/kpoplibrary/si/provider/DeepSeekSiProvider.kt`
- `app/src/main/java/com/kpoplibrary/ui/si/SiUsageScreen.kt`
- 对应 `app/src/test/` 测试。

### 8.2 修改

- `si/SiModels.kt`：扩展统一请求、事件、引用、错误和用量模型。
- `si/SiProviderPresets.kt`：集中配置 DeepSeek 默认模型。
- `si/SiSettingsRepository.kt`：提供当前配置和安全读取 Key 的能力。
- `ui/si/SiSettingsViewModel.kt`：测试连接、取消和用量状态。
- `ui/si/SiSettingsScreen.kt`：测试按钮、状态和用量入口。
- `ui/LibraryApp.kt`：`si_usage` 路由。
- `app/src/main/res/values/strings.xml`：测试与用量文案。
- `app/build.gradle.kts`：OkHttp、MockWebServer。

### 8.3 明确不修改

- `data/Entities.kt`
- `data/LibraryDatabase.kt`
- `app/schemas/`
- `assets/kpop_data.json`
- 首页和艺人详情页

## 9. 测试计划

### 9.1 单元测试

- Endpoint 拼接和 HTTPS 校验。
- 测试连接提示词与请求体。
- SSE 文本增量合并。
- `Searching`、引用、finish reason 和 error 归一化。
- DeepSeek usage 字段映射与缺失字段处理。
- 用量记录、90 天/500 条裁剪和今日/7 天聚合。
- `STARTED` 未完成记录统计。

### 9.2 MockWebServer 协议测试

- 正常流式回答。
- 搜索事件和最终引用。
- HTTP 401/403/429/400/404/5xx。
- HTTP 200 但响应体包含 error。
- `length`、`content_filter`、断流和非法 JSON。
- 取消请求后服务端观察到连接关闭。
- 确认不自动重试。

### 9.3 Robolectric 测试

- 当前 DeepSeek 配置显示测试按钮。
- 非 DeepSeek 配置禁用测试。
- 测试中、成功、失败和取消状态。
- 用量页空状态、今日/7 天汇总和未知字段展示。
- DataStore 重启后用量保留。

### 9.4 真机验证

- DeepSeek 真实 Key 测试连接。
- 弱网、蓝牙代理、锁屏和离页取消。
- 用量页在圆屏/方屏的滚动与可读性。
- 日志和 DataStore 检查无 Key、提示词或回答正文。

## 10. 验收清单

- [x] 统一 SI 事件模型可被阶段 3 复用。
- [x] DeepSeek 普通流式回答协议可用。
- [x] DeepSeek 搜索事件可转为 Searching，最终引用可展示。
- [ ] 当前 DeepSeek 真实配置可完成测试连接（待真实 Key/真机）。
- [x] 401、403、429、超时、断网和取消有明确状态。
- [ ] 取消后真实连接关闭且不自动重试（协议测试覆盖错误映射，真机待验）。
- [x] 用量正确记录，缺失字段显示“未知”。
- [x] 用量页展示今日/近 7 天汇总，并注明不是账单。
- [x] 未修改 Room schema、种子数据或阶段 3 页面。
- [ ] 真实 DeepSeek 与真机验证结果记录到 PR。

## 11. 本地验证结果（2026-11-29）

- `./gradlew :app:testDebugUnitTest`：通过，60 项测试，0 失败。
- `./gradlew :app:assembleDebug`：通过，产物 `app/build/outputs/apk/debug/app-debug.apk`。
- `./gradlew :app:compileDebugAndroidTestKotlin`：通过。
- DeepSeek 协议使用脚本化传输与 MockWebServer 验证，未调用真实 API。
- `adb devices -l`：无连接设备，未运行真机测试。
- 阶段 1 的 Lint 工具链崩溃问题仍未解决，本阶段未重复运行 Lint。

## 12. 遗留问题 / 下一步

- 阶段 2 代码与本地自动化验证完成，等待真实 DeepSeek Key 和 Wear OS 真机验收。
- 下一步：连接设备并使用真实 DeepSeek 配置完成测试连接、取消、弱网和用量页验证。
- 阶段 1 真机验收仍未完成；当前按用户指令并行推进，风险继续保留。
- 验收通过后再把状态改为 `[x]` 并提交；当前不进入阶段 3。
- DeepSeek 默认模型需在实施时按官方文档复核，并只修改 `SiProviderPresets`。
- 测试连接默认不启用搜索，以降低费用；搜索能力通过协议测试验证，阶段 3 实际使用。
- 用量金额估算不在本阶段，后续如增加必须标注价格更新时间与估算误差。
- 本阶段完成后进入阶段 3，但需先更新父计划状态、决策和遗留问题。

## 参考

- DeepSeek 联网工具：https://api-docs.deepseek.com/zh-cn/guides/web_tools/
- DeepSeek Responses/ Chat Completions 兼容说明：https://api-docs.deepseek.com/zh-cn/guides/responses_api/
