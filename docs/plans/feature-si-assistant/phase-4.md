# 阶段 4 Spec：Claude、OpenAI、Gemini、自定义服务商与多轮对话

- 状态：[~]
- 父计划：[SI 助手功能开发计划](../feature-si-assistant.md)
- 日期：2026-12-05
- 目标：补齐四家服务商，并让问 SI 支持连续追问。
- 依赖：阶段 3。阶段 3 本地验证已完成、真机验收尚未完成；若在验收前开发，需用户明确授权（与阶段 1→2、2→3 的方式一致）。
- 实施约束：只覆盖阶段 4；未经确认不实现阶段 5 的发布加固、备份恢复与 Release 验证。
- 协议口径：本 spec 的 endpoint、工具类型、事件名与用量字段按 2026-12 的官方文档整理，实施时必须逐项复核；与官方文档不一致时以官方文档为准，并先更新本 spec 与父计划决策记录。

## 1. 范围

### 1.1 本阶段包含

- Claude Messages、OpenAI Responses、Gemini GenerateContent、自定义（OpenAI 兼容 Chat Completions）四个适配器。
- `SiClient` 注册全部协议；`SiRequestRunner` 不再限定 DeepSeek。
- 多轮对话：有界历史 + 各家原生状态（搜索块、签名、输出项）。
- 各家用量映射补齐；搜索次数无法精确获取时显示“未知”。
- 测试连接支持四家服务商。
- 切换服务商、协议或模型时清空会话；自定义服务商不支持搜索时的降级提示。
- 单元测试、脚本化协议测试、Robolectric 测试与真机验证。

### 1.2 本阶段明确不包含

- 不做费用估算与服务商账单同步。
- 不做后台自动刷新、定时任务或推送通知。
- 不在问答页放预设问题；不做联网搜索开关。
- 不把问答历史、原生状态写入 Room、DataStore 或任何持久化存储。
- 不修改 Room schema、种子数据或 `app/schemas/`。
- 不实现 OpenAI 兼容协议以外的其它自定义协议。
- 不实现语音输入、图片输入或文件上传。
- 不在手表上打开来源链接。
- 不记录问题正文、回答正文、API Key、提示词或原生状态到日志。

## 2. 架构

### 2.1 分层

```text
SiNewsViewModel / SiAskViewModel
        └─ SiRequestRunner（阶段 3）
             ├─ SiSettingsRepository.activeProfile()
             ├─ SiKeyStoreCrypto.decrypt()
             ├─ SiClient
             │    ├─ DeepSeekSiProvider（阶段 2，最小改动）
             │    ├─ ClaudeSiProvider        （新增）
             │    ├─ OpenAiSiProvider        （新增）
             │    ├─ GeminiSiProvider        （新增）
             │    └─ CustomSiProvider        （新增）
             ├─ SiUsageStore（feature = TEST / NEWS / CHAT）
             └─ SiPromptBuilder / SiContextBuilder
        └─ SiAskViewModel 持有 SiConversation（仅内存、有界、不落盘）
```

### 2.2 复用与新增

- 复用阶段 2 的 `SiTransport`、`SiSseParser`、统一事件、错误分类与用量模型；四个适配器只做协议转换。
- `SiSseParser` 不修改：Claude 的事件类型从 data JSON 的 `type` 字段判断，不依赖 SSE `event:` 行；Gemini `alt=sse` 与 OpenAI、Anthropic 同为 `data:` 行。若实施时确认必须读取 `event:` 字段，先停下并更新本 spec。
- 新增统一会话模型（`SiTurn`、`SiConversation`、`SiNativeState`）与原生状态校验。
- `SiProviderPreset` 增加能力字段（是否支持搜索、是否使用原生状态）与四家默认模型。
- `SiClient` 增加注册全部适配器的默认构造；`SiRequestRunner` 的协议校验由“必须 DeepSeek”改为“必须有已注册适配器”。

### 2.3 请求规格

| 场景 | feature | enableSearch | maxOutputTokens | timeoutMs | history |
|---|---|---|---|---|---|
| SI 资讯 | `NEWS` | true（不支持搜索的服务商下降级为不可用） | 600 | 60s | 空 |
| 问 SI（含追问） | `CHAT` | true（自定义服务商强制 false） | 500 | 60s | 最近 N 轮 |
| 测试连接 | `TEST` | false | 见 12 | 60s | 空 |

- 数值仍集中在 `SiPromptBuilder` / `SiRequestRunner`，不散落在 UI。
- 不自动重试；用户点「重试」会新建一条用量记录。

## 3. 会话与多轮

### 3.1 数据模型

```text
SiNativeState                 // 不透明；仅内存；不进入日志与 toString
  protocol: SiProtocol
  profileId: UUID
  payload: String             // 各家原生 JSON（content blocks / output items / contents）

SiTurn
  question: String
  answer: String
  citations: List<SiCitation>
  nativeState: SiNativeState?

SiConversation
  profileId: UUID
  protocol: SiProtocol
  model: String
  turns: List<SiTurn>
```

- `SiRequest` 增加 `history: List<SiTurn> = emptyList()`（最旧在前）；`SiEvent.Completed` 增加 `nativeState: SiNativeState? = null`。阶段 3 的单轮调用无需改动。
- `SiNativeState.toString()` 只输出协议与长度，不输出内容。

### 3.2 有界历史

- 最多保留最近 5 轮；`question + answer` 总字符超过 4000 时从最旧整轮丢弃。
- 原生状态与轮次绑定，整轮丢弃，不单独裁剪。
- 超限时 UI 不提示。

### 3.3 原生状态规则

- 每轮请求前校验 `history` 的 `profileId` / `protocol` / `model` 与当前配置一致，不一致整轮丢弃（防御；ViewModel 已在切换时清空）。
- 适配器收到 `nativeState` 时再次校验协议与 `profileId`，不匹配则退化为纯文本历史。
- 纯文本退化会丢失搜索上下文与引用，不视为错误。
- 思维链（Claude `thinking`、OpenAI `reasoning`、Gemini `thought`）不展示，但随原生状态原样回传，不裁剪。

### 3.4 切换与重置

- 当前配置、协议或模型变化时清空会话，并提示「已切换服务商，已开始新对话」。
- 「新对话」清空历史与原生状态。
- 离页销毁 ViewModel 时会话丢弃；进程重建后会话为空。

## 4. 各服务商协议

### 4.1 Claude Messages

- Endpoint：`{baseUrl}/v1/messages`；`baseUrl` 已以 `/v1` 结尾时只追加 `/messages`。
- Headers：`x-api-key`、`anthropic-version: 2023-06-01`、`content-type: application/json; charset=utf-8`、`accept: text/event-stream`。
- 请求体：`model`、`max_tokens`（必填）、`system`、`messages`（user/assistant 交替）、`stream: true`、`temperature`；`enableSearch=true` 时追加 `tools: [{type: <官方 web search 工具类型>, name: "web_search", max_uses: 5}]`。
- 事件归一化（按 data JSON 的 `type`）：

| Claude | 统一事件 |
|---|---|
| `message_start` | 记录 `usage.input_tokens` |
| `content_block_start`（`server_tool_use` / `web_search`） | `Searching` |
| `content_block_start`（`web_search_tool_result`） | 引用补充 |
| `content_block_delta`（`text_delta`） | `TextDelta` |
| `content_block_delta`（`citations_delta`） | `Citation` |
| `content_block_delta`（`thinking_delta` / `signature_delta` / `input_json_delta`） | 忽略，不展示思维链 |
| `message_delta` | `finishReason`、`usage.output_tokens` |
| `message_stop` | 结束 |
| `error` | `Failed` |

- 引用：`citations_delta.delta.citation`（url、title）与 `web_search_tool_result.content[].results[]`（url、title），按 URL 去重。
- 用量：`input_tokens`、`output_tokens`、`cache_read_input_tokens` → `cachedInputTokens`、`cache_creation_input_tokens` → `cacheWriteTokens`、`server_tool_use.web_search_requests` → `searchRequests`。
- `finishReason`：`end_turn` → `STOP`、`max_tokens` → `LENGTH`、`refusal` → `CONTENT_FILTER`、`pause_turn` → 继续（见下）、其它 → `UNKNOWN`。
- `pause_turn`：同一次请求内最多自动继续 2 次（把已收到的 assistant content 原样作为下一轮 `messages` 追加）；超过后按 `UNKNOWN` 结束并提示「回答未完成」。
- 多轮：历史 assistant 轮优先使用 `nativeState` 的 content blocks（含 `server_tool_use`、`web_search_tool_result`、`thinking` + `signature`），缺失时退化为纯文本。

### 4.2 OpenAI Responses

- Endpoint：`{baseUrl}/v1/responses`（同样处理已含 `/v1` 的 baseUrl）。
- Headers：`Authorization: Bearer <key>`、`Content-Type`、`Accept: text/event-stream`。
- 请求体：`model`、`instructions`（system）、`input`（历史 items + 本轮 user `input_text`）、`tools: [{type: "web_search"}]`、`stream: true`、`max_output_tokens`、`store: false`。
- 事件归一化：

| OpenAI | 统一事件 |
|---|---|
| `response.output_item.added`（`item.type = web_search_call`） | `Searching` |
| `response.output_text.delta` | `TextDelta` |
| `response.output_text.annotation.added` | `Citation`（`url_citation`） |
| `response.output_item.done`（`web_search_call`） | 搜索计数 +1 |
| `response.completed` | `Completed`、usage |
| `response.incomplete` | `LENGTH` / `CONTENT_FILTER`（`incomplete_details.reason`） |
| `response.failed` / `error` | `Failed` |

- 用量：`usage.input_tokens`、`output_tokens`、`total_tokens`、`input_tokens_details.cached_tokens`、`output_tokens_details.reasoning_tokens`；`searchRequests` 取本次 `web_search_call` 输出项数量，缺失时为 `null`。
- 多轮：把上一轮 `response.output` items 原样放入下一轮 `input`，不依赖 `previous_response_id`（见 12）。

### 4.3 Gemini

- Endpoint：`{baseUrl}/v1beta/models/{model}:streamGenerateContent?alt=sse`；默认 baseUrl `https://generativelanguage.googleapis.com`。
- Headers：`x-goog-api-key`（不放 query，避免 Key 进入 URL 与日志）、`Content-Type`、`Accept: text/event-stream`。
- 请求体：`systemInstruction`、`contents`（user/model 交替）、`tools: [{google_search: {}}]`、`generationConfig: {maxOutputTokens, temperature}`。
- 归一化：

| Gemini | 统一事件 |
|---|---|
| `candidates[0].content.parts[].text` | `TextDelta` |
| `candidates[0].groundingMetadata.webSearchQueries` | `Searching` |
| `candidates[0].groundingMetadata.groundingChunks[].web` | `Citation`（uri、title） |
| `candidates[0].finishReason` | `finishReason` |
| `usageMetadata` | usage |
| `promptFeedback.blockReason` | `CONTENT_FILTER` |

- 用量：`promptTokenCount` → `inputTokens`、`candidatesTokenCount` → `outputTokens`、`totalTokenCount`、`cachedContentTokenCount` → `cachedInputTokens`、`thoughtsTokenCount` → `reasoningTokens`；`searchRequests` 取 `webSearchQueries.size`，缺失时为 `null`（该口径可能与计费不同，用量页已标注非账单）。
- `finishReason`：`STOP` → `STOP`、`MAX_TOKENS` → `LENGTH`、`SAFETY` / `RECITATION` / `BLOCKLIST` / `PROHIBITED_CONTENT` → `CONTENT_FILTER`、其它 → `UNKNOWN`。
- 多轮：历史 model 轮优先使用 `nativeState` 的 `content.parts` 与 `groundingMetadata`。
- 协议选择：首版使用 GenerateContent（`streamGenerateContent`）；若实施时官方已提供稳定的 Interactions 接口且更适合有界多轮，先更新本 spec 再评估。
- 枚举保留既有的 `GEMINI_INTERACTIONS`（配置已持久化该值），本阶段不改名、不迁移配置。

### 4.4 自定义（OpenAI 兼容 Chat Completions）

- Endpoint：`{baseUrl}/chat/completions`（已结尾则不重复拼接）。
- Headers：`Authorization: Bearer <key>`、`Content-Type`、`Accept: text/event-stream`。
- 请求体：`model`、`messages`（system + 历史纯文本 + 本轮 user）、`stream: true`、`max_tokens`、`temperature`；不发送 `tools`，不发送 `stream_options`（见 12）。
- 归一化与 DeepSeek 相同（`choices[0].delta.content`、`finish_reason`、最终 `usage`、`[DONE]`），但没有搜索事件与引用。
- 搜索降级：`enableSearch` 强制为 `false`；问 SI 页常驻提示「当前服务商不支持联网搜索」，资讯页显示降级引导且不可刷新。
- 用量：仅当服务商在最终 chunk 返回 `usage` 时采集，否则字段为 `null`（显示“未知”）。

### 4.5 能力表

| 服务商 | 协议 | 搜索 | 原生状态 | 多轮方式 |
|---|---|---|---|---|
| DeepSeek | `deepseek_chat` | 是 | 无 | 纯文本 messages |
| Claude | `anthropic_messages` | 是 | content blocks | 原生 blocks 回传 |
| OpenAI | `openai_responses` | 是 | output items | items 回传（`store=false`） |
| Gemini | `gemini_interactions` | 是 | contents + grounding | 原生 contents 回传 |
| 自定义 | `openai_chat` | 否 | 无 | 纯文本 messages |

## 5. 界面与交互

### 5.1 问 SI

- 输入框、当前回答、引用、停止/重试/新对话保持阶段 3 行为；无预设问题。
- 多轮时在回答卡片上方显示「已追问 N 轮」与最近 3 个问题摘要（单行），不展示历史回答正文与历史引用。
- 切换配置、协议或模型后显示「已切换服务商，已开始新对话」。
- 自定义服务商显示不支持搜索的常驻提示。

### 5.2 SI 资讯

- 四家支持搜索的服务商均可刷新；缓存与服务商无关（仍是当天一份）。
- 不支持搜索的服务商显示降级引导与「去 SI 设置」，不可刷新。

### 5.3 SI 设置

- 测试连接对四家可用；自定义服务商可测试连接（不带搜索）。
- 移除「阶段 2 仅支持 DeepSeek 测试」文案，改为仅在协议没有适配器时出现的「当前服务商尚未支持」。

## 6. 数据与存储

- 会话只在 ViewModel 内存中，不落盘；进程重建即清空。
- 用量：`SiUsage` 增加 `cacheWriteTokens`（可空）；账本编解码与汇总同步支持；用量页不新增展示项，保持阶段 2 页面不变。
- 资讯缓存不变（`si_news`，当天一份）。
- 不写 Room，不改 schema 与种子数据。

## 7. 错误与降级

- 沿用阶段 2 错误码；四家 HTTP 状态映射一致（401 / 403 / 429 / 400 / 404 / 5xx）。
- 各家 200 响应内的错误（Claude `error` 事件、OpenAI `response.failed` / `error`、Gemini `promptFeedback.blockReason`）必须映射为 `Failed`，不得当作成功。
- 流中断、空响应、非法 JSON → `INVALID_RESPONSE`。
- 签名或会话标识失效（服务端 400）→ 丢弃该轮原生状态并提示「上下文已失效，请重试」，不自动重试。
- 自定义服务商不支持搜索 → 明确降级提示，不静默。
- 不自动重试；用户点「重试」新建一条用量记录。
- 取消时同时取消协程与 OkHttp Call；用量记 `CANCELLED`。

## 8. 安全与隐私

- 四家请求强制 HTTPS；Gemini Key 放 header，不放 query。
- `SiRequest.toString()` 与 `SiNativeState.toString()` 保持脱敏。
- 原生状态可能包含搜索结果与引用，只在内存，不进日志、不进 DataStore。
- 思维链不展示、不记录。
- OpenAI 使用 `store: false`，避免服务端留存对话（见 12）。
- 艺人上下文仍只含公开身份字段；不发送收藏、搜索历史与标签。
- 引用只展示文本，不自动打开链接。

## 9. 文件与模块范围

### 9.1 新增

- `app/src/main/java/com/kpoplibrary/si/provider/ClaudeSiProvider.kt`
- `app/src/main/java/com/kpoplibrary/si/provider/OpenAiSiProvider.kt`
- `app/src/main/java/com/kpoplibrary/si/provider/GeminiSiProvider.kt`
- `app/src/main/java/com/kpoplibrary/si/provider/CustomSiProvider.kt`
- `app/src/main/java/com/kpoplibrary/si/SiConversation.kt`
- 对应 `app/src/test/` 测试。

### 9.2 修改

- `si/SiModels.kt`：`SiRequest.history`、`SiEvent.Completed.nativeState`、`SiUsage.cacheWriteTokens`。
- `si/SiProviderPresets.kt`：能力字段与四家默认模型。
- `si/SiClient.kt`：默认注册全部适配器。
- `si/SiRequestRunner.kt`：协议校验改为适配器存在性；透传 `history`。
- `si/provider/DeepSeekSiProvider.kt`：仅在构造 `messages` 时插入历史纯文本轮次，不改搜索、引用、用量与错误映射；现有测试必须全部继续通过。
- `si/SiUsageStore.kt`：账本编解码与汇总支持 `cacheWriteTokens`。
- `ui/si/SiAskViewModel.kt`、`ui/si/SiAskScreen.kt`：多轮会话、历史摘要、切换重置、降级提示。
- `ui/si/SiNewsViewModel.kt`、`ui/si/SiNewsScreen.kt`：不支持搜索时的降级引导。
- `ui/si/SiSettingsViewModel.kt`、`ui/si/SiSettingsScreen.kt`：四家测试连接与文案。
- `app/src/main/res/values/strings.xml`：多轮、降级与错误文案。

### 9.3 明确不修改

- `data/Entities.kt`、`data/LibraryDatabase.kt`、`app/schemas/`、`assets/kpop_data.json`
- `si/SiTransport.kt`、`si/SiSseParser.kt`
- `si/pairing/*`、`si/SiKeyStoreCrypto.kt`、`si/SiSettingsRepository.kt`
- `ui/si/SiUsageScreen.kt`

## 10. 测试计划

### 10.1 单元测试

- 四个适配器：endpoint 拼接、headers、请求体（system 位置、tools、max tokens、`store`）、SSE 归一化、引用去重、`finishReason`、用量映射与缺失字段。
- 会话：历史上限与裁剪、原生状态校验与退化、切换配置清空、`profileId` / `protocol` / `model` 不匹配丢弃。
- 能力表与降级：自定义服务商强制关闭搜索、资讯不可用。
- `SiRequestRunner`：非 DeepSeek 协议可运行、无适配器协议仍返回 `UNSUPPORTED_PROVIDER`、`history` 透传。

### 10.2 脚本化传输协议测试（四家各一套）

- 普通问答、强制搜索、引用、流式取消、用量记录、至少一轮追问。
- 401 / 403 / 429 / 400 / 404 / 5xx、200 内错误、断流、非法 JSON。
- 原生状态回传（Claude blocks、OpenAI items、Gemini contents）与签名、会话标识失效。
- 取消后不再发请求、不自动重试。

### 10.3 Robolectric 测试

- 四家配置下测试连接可用；无适配器协议仍禁用。
- 切换服务商后上下文不串。
- 历史长度受限；「新对话」清空。
- 自定义服务商降级提示与资讯不可刷新。
- 用量页四家聚合与“未知”展示。

### 10.4 真机验证

- 四家真实 Key 完成配对、测试连接、资讯刷新、问答与追问。
- 圆屏/方屏、表冠滚动、长回答、字体缩放。
- 弱网、蓝牙代理、离页取消、进程重建。
- 日志与 DataStore 检查无 Key、问题与回答正文、原生状态。

## 11. 验收清单

- [~] 四家服务商均通过普通问答、强制搜索、引用、流式取消、用量记录和至少一轮追问测试（脚本化协议测试覆盖问答/搜索/引用/用量/追问；四家流式取消真机待验）。
- [x] 切换服务商后上下文不串。
- [x] 历史长度受限，可随时新建对话。
- [x] 自定义服务商不支持搜索时明确降级提示。
- [x] 四个适配器的 endpoint、鉴权、请求体与事件归一化符合官方文档。
- [x] 200 响应内的错误不会被当作成功。
- [x] 签名或会话标识失效时丢弃原生状态并提示，不自动重试。
- [x] 资讯页在不支持搜索的服务商下不可刷新并显示引导。
- [x] 用量正确记录 `TEST` / `NEWS` / `CHAT`，取消记 `CANCELLED`，缺失字段显示“未知”。
- [x] SI 回答与问答历史不写回数据库，Room schema 与种子数据未改。
- [x] 日志与 DataStore 无 Key、提示词、问题与回答正文、原生状态。
- [~] 自动化测试通过，真机验证结果记录到 PR（137 项单元/协议测试通过，真机未验）。

## 12. 待确认决策（2026-12-05 已确认）

2026-12-05 用户指示按本 spec 开发，八项均采用建议值。实施时按官方文档复核，补充以下结论：

| 项 | 实施结论 |
|---|---|
| 测试连接 token 上限与 `LENGTH` 判定 | `TEST_MAX_OUTPUT_TOKENS = 32`，`LENGTH` 视为成功，仅 `CONTENT_FILTER` 或空文本判为失败 |
| OpenAI 多轮状态 | `store: false`，历史非空时发送 `include: ["reasoning.encrypted_content"]`，回传完整 output items |
| Claude `pause_turn` | 同一次请求内最多自动继续 2 次；续传时把已累积的 assistant content blocks 原样回传 |
| 会话历史上限 | 5 轮且问题+回答总字符不超过 4000，整轮丢弃 |
| Gemini 协议 | 官方文档已推荐 Interactions API；阶段 4 仍按 spec 使用 GenerateContent（`streamGenerateContent?alt=sse`），Interactions 留待后续评估 |
| 自定义服务商 `stream_options` | 不发送，仅采集服务商主动返回的 usage |
| 历史展示 | 只显示“已追问 N 轮”和最近 3 个问题，不显示历史回答正文 |
| 资讯页在不支持搜索的服务商下 | 显示降级引导，不可刷新 |
| 协议复核 | Claude 使用 `web_search_20250305`；OpenAI 使用 Responses `web_search`；Gemini 使用 `google_search` 与 `x-goog-api-key` |
| 默认模型 | `claude-sonnet-5-5`、`gpt-5.5`、`gemini-3.6-flash`、`deepseek-flash` |
| Gemini 原生状态 | 只保存 assistant 文本 parts；`groundingMetadata` 是响应字段，不回传，引用随轮次展示 |
| 错误降级 | 历史非空时收到 400，清空会话并提示“上下文已失效，请重试”，不自动重试 |

## 13. 遗留问题 / 下一步

- 阶段 4 代码与本地自动化验证完成，等待四家真实 Key 与 Wear OS 真机验收；阶段 1、2、3 的真机验收同样仍未完成。
- 10.3 的 Robolectric 界面测试未实现，需要先确认是否新增 Compose 测试依赖。
- Claude `pause_turn` 续传、OpenAI 无状态多轮与 Gemini grounding 需要在真实 Key 下复核。
- 默认模型与 token 上限需按真实服务商行为复核，只修改 `SiProviderPresets` 与 `SiPromptBuilder`。
- Gemini 官方已推荐 Interactions API，后续评估是否迁移。
- 费用估算、备份恢复与 Release 加固留到阶段 5。
- OpenAI 兼容以外的其它自定义协议后续再评估。

## 14. 本地验证结果（2026-12-05）

- `./gradlew :app:testDebugUnitTest`：通过，137 项测试，0 失败（阶段 3 为 100 项）。
- `./gradlew :app:assembleDebug`：通过，产物 `app/build/outputs/apk/debug/app-debug.apk`。
- 未连接 Wear OS 设备，未调用四家真实 API。
- 新增覆盖：
  - `ClaudeSiProviderTest`：文本/搜索/引用/用量、请求头与工具、`pause_turn` 续传、原生 blocks 回传、401、流内错误、`max_tokens`。
  - `OpenAiSiProviderTest`：文本/搜索/引用/用量、`store:false` 与 `web_search`、原生 items 回传、`response.incomplete`、`response.failed`、401。
  - `GeminiSiProviderTest`：文本/grounding/引用/用量、header 鉴权与 `streamGenerateContent`、思维链跳过、原生 parts 回传、`MAX_TOKENS`、`promptFeedback.blockReason`、401。
  - `CustomSiProviderTest`：文本/usage、无 tools、历史消息、429、缺少模型。
  - `SiConversationTest`：5 轮/4000 字符裁剪、配置匹配、原生状态退化、最近问题、脱敏。
  - `SiRequestRunnerTest`：非 DeepSeek 适配器可运行、历史透传、原生状态返回、无适配器仍拒绝。
  - `SiAskViewModelTest`：追问携带上一轮、切换服务商清空、自定义服务商关闭搜索、400 清空上下文。
  - `SiNewsViewModelTest`：不支持搜索的服务商显示降级态且不发请求。
  - `SiUsageSummarizerTest`：`cacheWriteTokens` 汇总与账本编解码。

## 参考

- Claude Messages API：https://docs.anthropic.com/en/api/messages
- Claude web search 工具：https://docs.anthropic.com/en/docs/agents-and-tools/tool-use/web-search-tool
- Claude 流式事件：https://docs.anthropic.com/en/docs/build-with-claude/streaming
- OpenAI Responses API：https://platform.openai.com/docs/api-reference/responses
- OpenAI 流式事件：https://platform.openai.com/docs/api-reference/responses-streaming
- OpenAI web search：https://platform.openai.com/docs/guides/tools-web-search
- OpenAI Chat Completions（自定义服务商）：https://platform.openai.com/docs/api-reference/chat/create
- Gemini generateContent：https://ai.google.dev/api/generate-content
- Gemini 流式：https://ai.google.dev/api/generate-content#method:-models.streamgeneratecontent
- Gemini Grounding with Google Search：https://ai.google.dev/gemini-api/docs/grounding
- 阶段 3 spec：[阶段 3](phase-3.md)
