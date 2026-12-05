# 阶段 3 Spec：SI 资讯、全局问 SI、艺人问 SI

- 状态：[~]
- 父计划：[SI 助手功能开发计划](../feature-si-assistant.md)
- 日期：2026-12-05
- 目标：把 SI 接到用户可见的三个入口，形成可用的首版：首页「SI 资讯」、首页「问 SI」、艺人详情「问 SI」。
- 依赖：阶段 2。阶段 2 本地验证已完成、真机验收尚未完成；若在验收前开发，需用户明确授权（与阶段 1→2 的并行方式一致）。
- 实施约束：只覆盖阶段 3；未经确认不实现阶段 4 的多轮对话或其它服务商。

## 1. 范围

### 1.1 本阶段包含

- 首页新增「SI 资讯」和「问 SI」两个独立入口。
- SI 资讯：近 7 天 K-pop 要闻摘要，分类展示，附来源与日期，手动刷新，缓存当天结果。
- 全局问 SI：自由输入、单轮流式回答、停止、重试、新对话。
- 艺人详情新增「问 SI」卡片，携带艺人公开上下文，会话与全局隔离。
- 提示词与艺人上下文构造（`SiPromptBuilder` 扩展 + 新增 `SiContextBuilder`）。
- 资讯缓存（独立 DataStore）。
- 把阶段 2 的「取配置 → 解密 → 记账 → 收集事件 → 收尾」流程抽成可复用组件，三个入口和测试连接共用。
- 单元测试、脚本化传输协议测试、Robolectric 测试。

### 1.2 本阶段明确不包含

- 不实现多轮对话，不保存问答历史，不做服务商原生会话状态。
- 不实现 Claude、OpenAI、Gemini、自定义服务商适配器。
- 不做后台自动刷新、定时任务或推送通知。
- 不在问答页放预设问题。
- 不把 SI 回答写回艺人数据库，不修改 Room schema、种子数据或 `app/schemas/`。
- 不做费用估算，不修改用量账本模型。
- 不在手表上打开来源链接（手表无浏览器）。
- 不记录问题正文、回答正文、API Key 或提示词到日志或 DataStore（资讯摘要缓存除外，见 6.2）。

## 2. 架构

### 2.1 分层

```text
HomeScreen（SI 资讯 / 问 SI）      ArtistScreen（问 SI）
        └─ SiNewsViewModel              └─ SiAskViewModel
             └─ SiRequestRunner ─────────────┘
                  ├─ SiSettingsRepository.activeProfile()
                  ├─ SiKeyStoreCrypto.decrypt()
                  ├─ SiClient（阶段 2）
                  ├─ SiUsageStore（feature = NEWS / CHAT）
                  └─ SiPromptBuilder / SiContextBuilder
        └─ SiNewsCacheStore（仅资讯）
```

- `SiRequestRunner`：唯一发起 SI 请求的组件，负责配置解析、Key 解密、用量记账、事件回调和终态收尾。
- `SiClient`、`SiEvent`、`SiUsageStore`、`SiTransport`、`SiSseParser`、DeepSeek 适配器保持阶段 2 实现，本阶段不改协议逻辑。
- 三个入口各自持有独立 ViewModel 实例，不共享会话状态。

### 2.2 复用与新增

- 复用 `WearList`、`KPopCard`、`KPopCardButton`、`NavButton` 风格、现有 DPI/圆屏/表冠/触觉设置。
- 文本输入：把 `LibraryApp.kt` 中私有的 `SearchField` 输入框样式抽成共享无状态组件（`ui/WearTextField.kt`），`SearchScreen` 与问 SI 页共用，避免两份输入框实现。
- `SiRequestRunner` 抽取后，`SiSettingsViewModel.testConnection()` 改为调用它，行为与文案保持不变。

### 2.3 请求规格

| 场景 | feature | enableSearch | maxOutputTokens | timeoutMs |
|---|---|---|---|---|
| SI 资讯 | `NEWS` | true | 600 | 60s（已确认，见 13） |
| 全局问 SI | `CHAT` | true | 500 | 60s |
| 艺人问 SI | `CHAT` | true | 500 | 60s |
| 测试连接（阶段 2） | `TEST` | false | 8 | 60s |

- 数值集中在 `SiPromptBuilder` 或 `SiRequestRunner` 的常量中，不散落在 UI。
- 不自动重试；用户点「重试」会新建一条用量记录。

## 3. 入口与导航

### 3.1 首页

- 在 `HomeScreen` 的「搜索」之后新增两项：
  - `home-si-news`：`NavButton("SI 资讯", "近 7 天 K-pop 要闻")`
  - `home-si-ask`：`NavButton("问 SI", "自由提问")`
- 资讯入口不得命名为「问 SI」；两个入口必须彼此独立，不合并成单一入口。

### 3.2 艺人详情

- `DetailList` 新增可选参数 `siAskArtistId: Long? = null`；仅 `ArtistScreen` 传入，团体与公司详情不出现该卡片。
- 卡片：`KPopCardButton`，标题「问 SI」，副标题「向 SI 提问关于 TA 的问题」，位于收藏按钮之后、字段列表之前。

### 3.3 路由

| 路由 | 说明 |
|---|---|
| `si_news` | SI 资讯页 |
| `si_ask` | 全局问 SI |
| `si_ask?artistId={artistId}` | 艺人问 SI，`Long`，可空，默认 `null` |

- 每个 `composable` 使用独立 `viewModel()`，保证全局与艺人会话隔离。
- 无当前配置或需要重新配对时，页面显示引导卡片和「去 SI 设置」按钮，不发请求。

## 4. SI 资讯

### 4.1 行为

- 进入页面先读缓存：
  - 缓存日期为当天 → 直接展示，不发请求，不产生用量记录。
  - 无缓存或缓存非当天 → 展示空态和「刷新」按钮，**不自动请求**。
- 点击「刷新」发起一次带搜索的请求；按钮旁标注「会产生搜索与 token 费用」。
- 页面没有提问输入框。
- 离开页面时取消进行中的请求，用量记为 `CANCELLED`。

### 4.2 提示词

- system：要求只汇总近 7 天 K-pop 要闻，按固定四个分类输出，每条附来源与日期，无法证实的内容必须标注为传闻，不得编造。
- user：固定请求「汇总近 7 天 K-pop 回归/发行、官宣/活动、热点与传闻」。
- 分类固定为：回归/发行、官宣/活动、热点、传闻。
- 提示词中不包含用户收藏、搜索历史或任何本地数据。

### 4.3 输出解析

```text
SiNewsItem
  category: String
  title: String
  detail: String
  date: String?      // 从条目中提取的 YYYY-MM-DD
  isRumor: Boolean

SiNewsDigest
  generatedAt: Long
  dateKey: String    // 本地日期 yyyy-MM-dd
  items: List<SiNewsItem>
  rawText: String
  citations: List<SiCitation>
  providerId: SiProviderId
  model: String
```

- 按 `## 分类` 标题与 `- 条目` 行解析；日期从 `（YYYY-MM-DD）` 提取。
- 条目含「传闻 / 网传 / 未证实」等标记时 `isRumor = true`，UI 追加「未证实」标签。
- 解析失败、缺标题或结构异常时 `items` 为空，UI 降级展示 `rawText`，不得编造结构。
- 引用来自 `SiEvent.Citation`，按 URL 去重；无引用时不显示来源区块。

### 4.4 状态

```text
Loading / Empty / Ready(digest, fromCache) / Refreshing / Error(error)
NoProfile / NeedsRepair
```

## 5. 问 SI（全局与艺人）

### 5.1 行为

- 自由输入，无预设问题；空输入不可提交；输入长度上限 200 字符。
- 提交后隐藏键盘，流式展示回答；提供「停止」「重试」「新对话」。
- 单轮：每次提交都是独立请求，不携带上一轮内容；「新对话」清空当前问答与引用。
- 离开页面取消请求，用量记为 `CANCELLED`。
- 问答正文不落盘，离开页面即丢弃。

### 5.2 艺人上下文

`SiContextBuilder.artistContext(artist, group, company, aliases)` 只输出身份锚点：

- 包含：姓名、韩文名、中文名与已验证中文别名、所属团体、所属公司、生日、出道日期、定位、状态（已退团 / 已故 / 团体暂停或解散）。
- 不包含：简介、代表作、趣闻、喜好、MBTI、代表 Emoji、标签、收藏状态、搜索历史、`sourceUrl`。
- 理由：避免模型把本地资料当事实复述，也避免把用户行为数据发往服务商。
- 上下文总长裁剪到 600 字符以内，超出时优先保留姓名与团体。
- system 提示需声明「以下为本地资料，可能不完整或过时，请以搜索结果为准」。

### 5.3 展示

- 回答卡片流式追加文本；展示「正在检索」状态，不展示思维链。
- 引用区块显示来源标题与域名（纯文本，不可点击），按 URL 去重。
- `finishReason = LENGTH` 时提示「回答被截断」；`CONTENT_FILTER` 时提示内容被服务商过滤。
- 状态：`Idle / Asking / Streaming(text, citations, searching) / Completed / Failed(error) / Cancelled / NoProfile / NeedsRepair`。

## 6. 数据与存储

### 6.1 用量

- 资讯记 `SiFeature.NEWS`，问答记 `SiFeature.CHAT`。
- 每请求先写 `STARTED`，终态写 `SUCCEEDED / FAILED / CANCELLED`。
- 缓存命中不产生用量记录。
- 不修改 `SiUsageRecord`、`SiUsageSummary` 和用量页。

### 6.2 资讯缓存

- 独立 DataStore 文件 `si_news`，键 `digest_v1`，单对象 JSON。
- 只保留当天一份；跨天视为过期，不展示旧内容（避免把旧资讯当新闻）。
- 缓存内容仅包含摘要正文、分类条目、引用、生成时间、服务商与模型；不含 Key、提示词。
- JSON 损坏时视为无缓存，并在日志中只记录错误类型。

### 6.3 明确不写

- 不写 Room，不改 `data/Entities.kt`、`data/LibraryDatabase.kt`、`app/schemas/`、`assets/kpop_data.json`。
- 不把 SI 回答写回艺人字段。

## 7. 错误与降级

- 复用阶段 2 错误码与文案，不新增分类。
- 无当前配置 → `NO_ACTIVE_PROFILE` 引导页；解密失败 → `SECURE_STORAGE` 引导重新配对。
- 当前配置不是 DeepSeek → `UNSUPPORTED_PROVIDER`，提示「该服务商将在后续阶段支持」。
- 超时、断网、429 → 显示错误与「重试」，不自动重试。
- 资讯解析失败 → 纯文本降级；引用为空 → 不显示来源区块。
- 请求失败不得展示任何部分内容为「完成」。

## 8. 安全与隐私

- Key 仅在请求构造期间存在于内存；`SiRequest.toString()` 保持脱敏。
- 不记录问题正文、回答正文、提示词、Authorization。
- 艺人上下文只含公开身份字段（见 5.2）。
- 不发送收藏记录、搜索历史、标签等用户行为数据。
- 引用只展示文本，不自动打开链接。
- 资讯缓存是唯一落盘的正文内容，且不含 Key 与提示词。

## 9. 文件与模块范围

### 9.1 新增

- `app/src/main/java/com/kpoplibrary/si/SiRequestRunner.kt`
- `app/src/main/java/com/kpoplibrary/si/SiContextBuilder.kt`
- `app/src/main/java/com/kpoplibrary/si/SiNewsModels.kt`
- `app/src/main/java/com/kpoplibrary/si/SiNewsCacheStore.kt`
- `app/src/main/java/com/kpoplibrary/ui/WearTextField.kt`
- `app/src/main/java/com/kpoplibrary/ui/si/SiNewsViewModel.kt`
- `app/src/main/java/com/kpoplibrary/ui/si/SiNewsScreen.kt`
- `app/src/main/java/com/kpoplibrary/ui/si/SiAskViewModel.kt`
- `app/src/main/java/com/kpoplibrary/ui/si/SiAskScreen.kt`
- 对应 `app/src/test/` 测试。

### 9.2 修改

- `si/SiPromptBuilder.kt`：资讯与问答提示词、token 与超时常量。
- `ui/si/SiSettingsViewModel.kt`：测试连接改用 `SiRequestRunner`，行为不变。
- `ui/LibraryApp.kt`：首页两个入口、`DetailList` 问 SI 卡片、`si_news` / `si_ask` 路由、抽取共享输入组件。
- `app/src/main/res/values/strings.xml`：入口、资讯、问答与降级文案。

### 9.3 明确不修改

- `data/Entities.kt`、`data/LibraryDatabase.kt`、`app/schemas/`、`assets/kpop_data.json`
- `si/SiTransport.kt`、`si/SiSseParser.kt`、`si/provider/DeepSeekSiProvider.kt`
- `si/pairing/*`、`si/SiKeyStoreCrypto.kt`、`si/SiSettingsRepository.kt`
- `ui/si/SiUsageScreen.kt`、用量账本模型

## 10. 测试计划

### 10.1 单元测试

- `SiContextBuilder`：字段选择、禁止字段缺失、长度裁剪。
- 资讯提示词常量与分类解析：正常、缺标题、乱序、空响应、纯文本兜底、日期提取、传闻标记。
- 资讯缓存编解码、当天/跨天判定、损坏 JSON。
- `SiRequestRunner`：无配置、Keystore 失败、非 DeepSeek、`STARTED`→终态记账、取消记 `CANCELLED`、不保存正文。

### 10.2 脚本化传输协议测试

- 资讯请求 `enableSearch=true`、token 上限、无 Key 泄露。
- 问答流式文本、引用去重、`LENGTH` 截断、`content_filter`。
- 取消后不再发请求、不自动重试。
- 缓存命中时不创建传输调用。

### 10.3 Robolectric 测试

- 首页存在「SI 资讯」「问 SI」两个入口，命名正确；资讯页无输入框。
- 无配置引导态、需要重新配对态。
- 全局与艺人会话隔离，回答不串。
- 仅艺人详情出现问 SI 卡片。
- 问答页「停止」「重试」「新对话」状态流转。

### 10.4 真机验证

- 真实 DeepSeek Key 下完成资讯刷新、全局问答、艺人问答。
- 圆屏/方屏、表冠滚动、长回答、字体缩放。
- 弱网、蓝牙代理、离页取消、进程重建。
- 日志与 DataStore 检查无 Key、问题正文、回答正文（资讯缓存除外）。

## 11. 验收清单

- [x] 首页存在「SI 资讯」与「问 SI」两个独立入口，资讯入口未命名为「问 SI」。
- [x] 艺人详情存在「问 SI」卡片，团体与公司详情不出现。
- [x] SI 资讯无提问输入框，缓存命中不重复请求、不产生用量记录。
- [x] 资讯分类、来源与日期正确展示，解析失败时纯文本降级。
- [x] 全局与艺人上下文不串，单轮问答不携带上一轮内容。
- [x] 问答页无预设问题，支持停止、重试、新对话。
- [x] 艺人上下文只含公开身份字段，不发送收藏、搜索历史等数据。
- [x] SI 回答不写回艺人数据库，Room schema 与种子数据未改。
- [x] 无配置、需要重新配对、非 DeepSeek、超时、断网、429 均有明确提示。
- [x] 用量正确记录 `NEWS` / `CHAT`，取消记 `CANCELLED`。
- [x] 日志与 DataStore 无 Key、提示词、问题与回答正文。
- [ ] 自动化测试通过，真机验证结果记录到 PR（单元与协议测试通过，10.3 界面测试未实现，真机验证未做）。

## 12. 本地验证结果（2026-12-05）

- `./gradlew :app:testDebugUnitTest`：通过，100 项测试，0 失败（阶段 2 为 60 项）。
- `./gradlew :app:assembleDebug`：通过，产物 `app/build/outputs/apk/debug/app-debug.apk`。
- 未连接 Wear OS 设备，未做真机验证；未调用真实 DeepSeek API。
- 10.3 的 Robolectric 界面测试未实现：工程没有 Compose 测试依赖（`androidx.compose.ui:ui-test-junit4`），新增依赖超出本阶段文件范围，待确认后再补。
- 10.1、10.2 的覆盖方式：
  - `SiContextBuilderTest`、`SiNewsParserTest`：字段选择、禁止字段、长度裁剪、分类解析与提示词常量。
  - `SiNewsCacheStoreTest`：编解码、当天/跨天判定、损坏 JSON。
  - `SiRequestRunnerTest`：无配置、Keystore 失败、非 DeepSeek、`STARTED`→终态记账、取消记 `CANCELLED`、不保存正文、搜索开关与 token 上限、引用去重、截断与内容过滤、不自动重试。
  - `SiNewsViewModelTest`、`SiAskViewModelTest`：缓存命中不发请求、刷新与缓存写入、失败态、离页取消、停止/新对话、全局与艺人上下文隔离、单轮不携带上一轮。

## 13. 待确认决策

2026-12-05 用户指示按本 spec 开发，四项均采用建议值。

| 项 | 建议 | 代价 |
|---|---|---|
| 是否提供「联网搜索」开关 | 阶段 3 不做开关，默认启用搜索 | 无法为纯常识问题省搜索费用；开关会增加手表端 UI 与状态 |
| 资讯请求总时限 | 保持 60 秒 | 带搜索的长回答可能被截断；放宽到 90 秒需同步调整阶段 2 约束并记入父计划决策 |
| 艺人上下文是否包含简介与代表作 | 不包含 | 模型可能重复询问已知信息；包含会增加 token 与幻觉风险 |
| 跨天缓存是否展示 | 不展示，仅提示刷新 | 每天首次进入必须手动刷新一次 |

## 14. 遗留问题 / 下一步

- 阶段 3 代码与本地自动化验证完成，等待 Wear OS 真机验收；阶段 1、阶段 2 的真机验收同样仍未完成。
- 10.3 的 Robolectric 界面测试未实现，需要先确认是否新增 Compose 测试依赖。
- `si_ask` 的 `artistId` 使用可空字符串参数（`NavType.LongType` 不支持可空），路由形态与 spec 一致。
- 测试连接文案仍保留阶段 2 的「阶段 2 仅支持 DeepSeek 测试」，按 spec「行为与文案不变」未改。
- 多轮对话、其它服务商与搜索开关留到阶段 4 及以后评估。
- 资讯分类解析依赖模型输出格式，若真实模型不稳定，需在阶段 5 复核降级策略。
- 资讯 `maxOutputTokens` 与超时需在真实 DeepSeek Key 下复核后集中调整常量。
- 问答历史不落盘；若后续需要「上次问答」，需单独评估隐私与存储。

## 参考

- DeepSeek 联网工具：https://api-docs.deepseek.com/zh-cn/guides/web_tools/
- 阶段 2 spec：[阶段 2](phase-2.md)
