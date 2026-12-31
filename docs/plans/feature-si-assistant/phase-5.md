# 阶段 5 Spec：安全、体验与发布加固

> 2026-12-27 更新。下文记录阶段 5 的原始约定。后续新增的问答历史按[总计划](../feature-si-assistant.md)在手表本机单独加密保存，原生会话状态仍仅留在内存。保留范围和删除方式见[问答历史](../../../README.md#问答历史)。

- 状态：[~]
- 父计划：[SI 助手功能开发计划](../feature-si-assistant.md)
- 日期：2026-12-05
- 目标：在不新增功能的前提下，把阶段 1–4 的 SI 能力加固到可发布状态：配对与密钥安全、备份恢复、网络与系统场景降级、圆屏/方屏与表冠体验、用量与费用正确性、Release 构建与文档。
- 依赖：阶段 4。阶段 1–4 的代码与本地自动化验证已完成，真机验收均未完成；阶段 5 的真机验收必须在阶段 1–4 的真机验收之后进行。
- 范围原则：阶段 5 不重写已通过测试的协议实现；所有修复都必须补对应测试。

## 1. 范围

### 1.1 本阶段包含

- 配对安全测试与必要修复：重放、并发、非法 Host / Origin、超长 URI、超大请求头与请求体、恶意页面与 CSP、端口占用、连接数、Token 过期、取消与超时、进程死亡。
- 明文流量范围复核：确认只有本地配对使用 HTTP，SI 请求在代码层强制 HTTPS，并补自动化测试。
- 备份与恢复：新增备份规则，处理备份恢复后 Keystore 失效并引导重新配对。
- 密钥与隐私复核：APK、日志、DataStore、崩溃堆栈、Intent、二维码、异常消息中原生状态与正文不泄露。
- 场景验收：无 Wi-Fi、蓝牙代理、弱网、锁屏、离页、进程重建、无摄像头。
- 体验验收：圆屏/方屏、表冠滚动、触觉、字体缩放、长回答、来源链接展示。
- 用量与费用正确性：搜索次数、输出 token、资讯缓存、取消行为，避免重复扣费；四家口径在真实 Key 下复核。
- Release 构建：R8/ProGuard 规则、签名、版本号、`assembleRelease` 冒烟、Lint 状态。
- 补齐阶段 3、阶段 4 未实现的 Robolectric 界面测试（需先确认测试依赖，见 10）。
- 文档：README 更新为“本地资料库 + 可选联网 SI”，补充隐私、配对、已知限制与构建说明。

### 1.2 本阶段明确不包含

- 不新增服务商、协议或 SI 功能，不做联网搜索开关、预设问题、语音或图片输入。
- 不迁移 Gemini Interactions API，不实现 OpenAI 兼容以外的其它自定义协议。
- 不做费用估算与服务商账单同步。
- 不把问答历史或 SI 回答写入 Room、DataStore 或任何持久化存储。
- 不修改 Room schema、种子数据或 `app/schemas/`。
- 不做项目方后端、不做推送通知、不做后台自动刷新。
- 不在手表上打开来源链接。
- 不引入自签名 TLS 的配对服务（局域网明文配对的风险以提示与文档说明处理）。

## 2. 加固项总览

| 领域 | 加固内容 | 现状 |
|---|---|---|
| 配对 | 重放、并发、Host/Origin、请求体与请求头、恶意页面、Token 生命周期 | 阶段 1 已实现，缺完整安全测试 |
| 明文流量 | 仅本地配对使用 HTTP，SI 请求强制 HTTPS | 代码层已强制，配置为全局允许明文 |
| 备份恢复 | 备份规则、Keystore 失效引导重新配对 | `allowBackup="true"`，无备份规则 |
| 密钥与隐私 | Key、提示词、问题、回答、原生状态不落盘、不进日志 | 阶段 1–4 已遵守，需系统性复核 |
| 场景降级 | 无 Wi-Fi、蓝牙代理、弱网、锁屏、离页、进程重建、无摄像头 | 多数已有状态，需真机验收 |
| 体验 | 圆屏/方屏、表冠、触觉、字体缩放、长回答、来源链接 | 复用现有组件，需真机验收 |
| 用量与费用 | 记录口径、缓存命中、取消、不重复请求 | 已有实现，需真实 Key 复核 |
| 发布 | R8/ProGuard、签名、版本号、Release 冒烟、Lint | 规则极少，release 仍用 debug 签名 |
| 文档 | README、隐私说明、已知限制 | README 仍是“完全离线”描述 |

## 3. 安全加固

### 3.1 配对安全

需要覆盖并断言的行为：

- Token：32 字节随机、Base64URL、5 分钟失效、常量时间比较、原子消费、重放返回 403、过期后服务关闭且端口不可达（不额外返回 403，与阶段 1 的“超时关闭服务”一致）。
- 并发：并发 POST 只有一个成功，其余返回 403，且不产生第二条配置。
- 非法请求：Host 不匹配返回 400；Origin 不匹配返回 403；超长 URI 返回 414；请求头超限返回 431；请求体超限返回 413；非法 JSON、空 Key、未知服务商、非法 Base URL 返回 400，且不消耗有效 Token。
- 恶意页面：配置页为静态 HTML，不回显任何用户输入；响应头包含 CSP（`default-src 'none'`、`script-src 'unsafe-inline'`、`connect-src 'self'`、`form-action 'self'`、`frame-ancestors 'none'`）；不加载外部脚本、字体、图片或统计服务；提交的模型名、Base URL 中包含 `<script>` 等内容时不会被执行或回显。
- 服务生命周期：只绑定当前 Wi-Fi 的局域网 IPv4；端口占用时回退随机端口；最大并发连接 2；Socket 读取超时 8 秒；保存成功、保存失败、取消、超时、离页后关闭端口并清除 Token；进程死亡后不恢复 Token。
- 泄露面：`SiPairingPayload.toString()`、异常消息、响应体与日志中不出现 API Key；二维码内容只含本地 URL 与 fragment Token。

### 3.2 明文流量范围

- 现状：`network_security_config.xml` 使用 `base-config cleartextTrafficPermitted="true"`，范围大于“仅本地配对”。
- 手表局域网 IP 动态，无法用 `domain-config` 预先枚举，因此本阶段不做域名级收紧，也不引入自签名 TLS。
- 加固方式：保留全局明文开关，但在代码层保证只有配对服务使用 HTTP——`SiProviderPresets.normalizeBaseUrl` 拒绝非 HTTPS，四个适配器与 `SiRequestRunner` 复用该校验；新增测试断言四家适配器对 `http://` Base URL 返回 `INVALID_REQUEST` 且不发起请求。
- 在 `network_security_config.xml` 与 `AndroidManifest.xml` 注释中写明该取舍，并在 README 的隐私说明中提示“配对仅限可信 Wi-Fi，SI 请求始终为 HTTPS”。

### 3.3 备份与恢复

- 新增 `res/xml/backup_rules.xml`（`android:fullBackupContent`）与 `res/xml/data_extraction_rules.xml`（`android:dataExtractionRules`），在 `AndroidManifest.xml` 中引用。
- 排除 SI 相关 DataStore 文件（`si_settings`、`si_usage`、`si_news`），避免密文、用量与资讯缓存随备份外泄。
- Keystore 密钥本身不参与备份；恢复后 `SiKeyStoreCrypto.decrypt` 失败必须返回 `SiSecureStorageException`，配置列表显示“需要重新配对”，引导重新配对，不崩溃、不降级明文、不伪造空 Key。
- 保留显示设置与 Room 数据库的备份行为不变。

### 3.4 密钥与隐私复核

逐项检查并保留证据：

- APK：`assets`、`res`、字符串资源、BuildConfig 中无 API Key；`SiProfile` / `SiRequest` / `SiPairingPayload` / `SiNativeState` 的 `toString()` 保持脱敏。
- 日志：新增与既有日志不打印 Key、Authorization、提示词、问题、回答、引用正文与原生状态；资讯缓存解码失败只记录错误类型。
- DataStore：`si_settings` 只存密文；`si_usage` 不含正文；`si_news` 只含摘要正文、分类条目、引用、生成时间、服务商与模型。
- 崩溃与异常：服务端错误消息去除 Key 并限制长度；异常堆栈不携带 Key。
- 传输：四家请求强制 HTTPS；Gemini Key 放 header 不放 query；OpenAI 使用 `store: false`。
- 行为数据：不发送收藏、搜索历史、标签；艺人上下文只含公开身份字段。

### 3.5 Release 与 R8

- `app/proguard-rules.pro` 现有规则只保留 `com.kpoplibrary.data.**`；按需补充 OkHttp、ZXing、协程、DataStore 等的 `-dontwarn`，不新增宽泛 `keep`。
- 验证 `assembleRelease`（`isMinifyEnabled`、`isShrinkResources` 已开启）产物可安装并完成冒烟：启动、数据库种子、SI 设置、配对、测试连接、资讯刷新、问答与追问。
- `release` 目前使用 debug 签名：按 10 的决策决定是否改为外部 keystore 配置；未配置时必须在 README 明确“Release 包使用 debug 签名，不可用于正式分发”。
- Lint：`lintDebug` 曾在 Kotlin Analysis API 上崩溃（`NullSafeMutableLiveDataDetector` 等），本阶段复核是否可定位修复；无法修复时记录为已知问题并保持 `abortOnError = false`。
- 版本号：按 10 的决策更新 `versionCode` / `versionName`。

## 4. 体验与兼容

### 4.1 网络与系统场景

| 场景 | 期望行为 |
|---|---|
| 无 Wi-Fi | 配对页显示“无法配对，请连接 Wi-Fi”；SI 请求仍可用（走蓝牙代理或蜂窝） |
| 蓝牙代理 | 配对不可用并提示需要 Wi-Fi；资讯、问答可用，弱网错误可重试 |
| 弱网 | 连接 10 秒、读取 30 秒、单次 60 秒超时；超时、断流、非法响应分别提示，不自动重试 |
| 锁屏 / 后台 | 配对服务停止并清除 Token；不恢复进行中的配对 |
| 离页 | 请求取消并记 `CANCELLED`；配对服务关闭；会话按设计丢弃 |
| 进程重建 | 会话清空；配置、用量、当天资讯缓存保留 |
| 无摄像头 | 手表不申请相机权限；二维码由手表显示，手机扫码 |

### 4.2 界面验收

- 圆屏与方屏（含设置中的圆屏模式）、DPI 与字体缩放（小 / 标准 / 大）与系统 `fontScale`。
- 表冠滚动与滚动指示；新页面（资讯、问答、用量）首项居中与可滚动。
- 触觉强度与开关；按钮按压反馈。
- 长回答：可滚动、`LENGTH` 提示“回答被截断”、`UNKNOWN` 提示“回答未完成”。
- 来源链接：只显示标题与域名纯文本，不可点击；无引用时不显示来源区块。
- 引导卡片、降级提示、错误文案在最小字号下不截断。

### 4.3 降级提示矩阵

| 条件 | 提示 |
|---|---|
| 无当前配置 | 尚未配置 SI + 去 SI 设置 |
| Keystore 不可用 / 备份恢复后失效 | 需要重新配对 + 去 SI 设置 |
| 协议无适配器 | 当前服务商尚未支持 |
| 自定义服务商 | 当前服务商不支持联网搜索；资讯页显示引导且不可刷新 |
| 无 Wi-Fi | 无法配对，请连接 Wi-Fi |
| 401 / 403 | Key 无效或无权限，去 SI 设置重新配对 |
| 429 | 请求过于频繁，可稍后重试 |
| 超时 / 断网 | 请求超时或网络不可用，可重试 |
| 上下文失效（历史非空时 400） | 上下文已失效，请重试 |

## 5. 用量与费用正确性

- 每请求一条用量记录：`STARTED` → `SUCCEEDED` / `FAILED` / `CANCELLED`；缓存命中不产生记录；重试新建记录；取消后不自动重试。
- 避免重复扣费：同一页面不并发请求；进行中的请求禁用刷新与提交；旋转屏幕、进程重建、返回页面都不自动重发；`OkHttpSiTransport` 保持 `retryOnConnectionFailure(false)`。
- 资讯缓存：只保留当天一份；跨天不展示；命中时不发请求、不产生用量。
- 搜索次数口径在真实 Key 下与服务商控制台复核：DeepSeek `server_tool_use.tool_search`、Claude `server_tool_use.web_search_requests`、OpenAI `web_search_call` 计数、Gemini `webSearchQueries` 去重计数；无法精确获取时保持“未知”。
- 用量页继续标注“本机统计，不是服务商账单”；是否展示缓存写入 token 见 10。

## 6. 文档与发布

- README 更新为“本地资料库 + 可选联网 SI”：功能概览、BYOK 与配对流程、四家服务商与自定义服务商、隐私说明（Key 仅加密保存在本机、不经过项目方服务器）、构建与 Release 说明、已知限制（手表不能打开链接、搜索次数口径、非账单、局域网明文配对需可信 Wi-Fi）。
- 记录已知限制与排查提示（AP 隔离、手机浏览器无法访问、端口占用）。

## 7. 文件与模块范围

### 7.1 新增

- `app/src/main/res/xml/backup_rules.xml`
- `app/src/main/res/xml/data_extraction_rules.xml`
- 配对安全、明文流量、隐私与发布相关测试（`app/src/test/`、`app/src/androidTest/`）
- 若确认新增 Compose 测试依赖：界面测试与 `app/src/test/` 下的 Robolectric 用例

### 7.2 修改

- `app/src/main/AndroidManifest.xml`：备份规则、网络配置注释。
- `app/src/main/res/xml/network_security_config.xml`：注释与范围说明（按 10 的决策）。
- `app/proguard-rules.pro`：按需补充规则。
- `app/build.gradle.kts`：签名、版本号、测试依赖（按 10 的决策）。
- `README.md`：项目说明、隐私与已知限制。
- SI 模块与配对模块：仅修复验收发现的缺陷，并补测试。
- `ui/si/SiUsageScreen.kt`：仅在确认展示缓存写入 token 时修改。
- `docs/plans/*`：状态、决策记录、遗留问题与归档。

### 7.3 明确不修改

- `data/Entities.kt`、`data/LibraryDatabase.kt`、`app/schemas/`、`assets/kpop_data.json`
- `si/SiTransport.kt`、`si/SiSseParser.kt`
- 四家适配器的协议逻辑（除验收发现缺陷）
- `si/pairing/*` 的协议行为（除验收发现缺陷）
- `ui/si/SiAskScreen.kt`、`ui/si/SiNewsScreen.kt` 的交互结构（除验收发现缺陷）

## 8. 测试计划

### 8.1 单元与安全测试

- 配对：重放、并发、Host、Origin、URI / 请求头 / 请求体超限、恶意页面与 CSP、端口回退、连接数、Token 过期、取消与超时、进程死亡。
- 明文流量：四家适配器与 `SiRequestRunner` 对非 HTTPS Base URL 返回 `INVALID_REQUEST` 且不发起请求。
- 隐私：`toString()` 脱敏、错误消息去 Key、缓存与用量不含正文与原生状态。
- 用量：缓存命中不产生记录、取消记 `CANCELLED`、重试新建记录、不自动重试。

### 8.2 协议测试

- 四家在超时、断流、非法 JSON、200 内错误下不重复请求。
- 取消后连接关闭且不再发请求。

### 8.3 Robolectric 界面测试（需先确认依赖）

- 首页存在「SI 资讯」与「问 SI」两个独立入口，命名正确；资讯页无输入框。
- 无配置引导态、需要重新配对态、协议不支持态。
- 全局与艺人会话隔离，回答不串；仅艺人详情出现问 SI 卡片。
- 问答页停止、重试、新对话与追问状态流转；切换服务商提示。
- 自定义服务商降级提示；资讯页不可刷新。
- 用量页四家聚合与“未知”展示。

### 8.4 仪器测试

- `SiKeyStoreCrypto`：加解密、密文篡改、错误密钥、Keystore 不可用。
- 备份恢复后配置显示“需要重新配对”，不崩溃、不降级明文。
- DataStore 重启后配置、用量与当天资讯缓存保留。

### 8.5 真机验证

- 四家真实 Key：配对、测试连接、资讯刷新、问答、追问、取消、弱网。
- 圆屏 / 方屏、表冠滚动、长回答、字体缩放、触觉。
- 无 Wi-Fi、蓝牙代理、锁屏、离页、进程重建、无摄像头。
- 日志、DataStore 与 APK 检查无 Key、提示词、问题、回答与原生状态。
- Release 包安装与冒烟。

### 8.6 构建验证

- `./gradlew :app:testDebugUnitTest`
- `./gradlew :app:assembleDebug`
- `./gradlew :app:assembleRelease`
- `./gradlew :app:lintDebug`（或记录已知崩溃）

## 9. 验收清单

- [x] 配对安全测试覆盖重放、并发、非法 Host / Origin、超限请求、恶意页面与生命周期，且全部通过。
- [x] 只有本地配对使用 HTTP；四家 SI 请求在代码层强制 HTTPS 并有测试。
- [~] 备份规则已生效；备份恢复后 Keystore 失效会引导重新配对，不崩溃、不降级明文（真机恢复待验）。
- [~] APK、日志、DataStore、崩溃堆栈、Intent、二维码中无 API Key、提示词、问题、回答与原生状态（代码与测试复核通过，APK 扫描待做）。
- [ ] 无 Wi-Fi、蓝牙代理、弱网、锁屏、离页、进程重建、无摄像头均有明确提示或符合设计。
- [~] 圆屏 / 方屏、表冠、触觉、字体缩放、长回答与来源链接展示通过真机验收（Compose 测试覆盖基础界面，真机待验）。
- [~] 搜索次数、输出 token、资讯缓存与取消行为在真实 Key 下复核，未出现重复扣费（本地测试通过，真实 Key 待验）。
- [~] 全部自动化测试通过；Release 包通过 R8/ProGuard 并完成冒烟（R8 构建通过，安装冒烟待真机）。
- [x] README 已更新为“本地资料库 + 可选联网 SI”，含隐私与已知限制。
- [ ] 真机验收结果记录到 PR；计划文件状态、决策与遗留问题已更新。

## 10. 待确认决策（2026-12-05 已确认）

2026-12-05 用户确认按以下建议实施：

| 项 | 实施结论 |
|---|---|
| Compose 测试依赖 | 新增 `ui-test-junit4`、`ui-test-manifest`，开启 `testOptions.unitTests.isIncludeAndroidResources`，并用 `robolectric.properties` 固定 SDK 34 |
| 备份策略 | 排除 `si_settings`、`si_usage`、`si_news`，换机后重新配对并重新生成当天资讯 |
| 明文流量范围 | 保留全局允许明文；四家适配器强制 HTTPS 并新增测试；配置与 README 说明取舍 |
| Release 签名 | 支持未入库的 `keystore.properties`；未配置时保留 debug 签名并在 README 标注 |
| 用量页缓存写入 token | 展示“缓存写入 token”，继续标注本机统计不是账单 |
| Lint 崩溃 | 先复核；无法修复时记录为已知问题 |
| 版本号 | `versionName = 1.0.0`、`versionCode = 1` |
| Gemini Interactions 迁移 | 本阶段不迁移，README 与遗留问题中说明 |

## 11. 遗留问题 / 下一步

- 阶段 5 的本地加固、自动化测试与文档已完成，等待阶段 1–4 真机验收与阶段 5 真机场景验收。
- Release 包当前默认使用 debug 签名；正式分发前需要配置 `keystore.properties`。
- 备份恢复后的 Keystore 失效、锁屏、蓝牙代理、弱网与无摄像头场景需要真机验证。
- 四家真实 Key 的搜索次数、token 与取消行为仍需复核；用量页不是服务商账单。
- Lint 若仍因 Kotlin Analysis API 崩溃，记录为已知问题。
- Gemini Interactions 迁移、费用估算与其它自定义协议留待后续评估。

## 12. 本地验证结果（2026-12-05）

- `./gradlew :app:testDebugUnitTest`：通过，153 项测试，0 失败（阶段 4 为 137 项）。
- `./gradlew :app:assembleDebug`：通过。
- `./gradlew :app:assembleRelease`：通过（R8 + 资源压缩，约 10 分钟；当前未配置 `keystore.properties`，使用 debug 签名）。
- `./gradlew :app:lintDebug`：失败，命中既有工具链问题：Kotlin Analysis API `IncompatibleClassChangeError`，崩溃检测器为 Compose `FrequentlyChangingValueDetector` / `RememberInCompositionDetector`，另涉及 `NullSafeMutableLiveDataDetector`。不是本阶段代码报错，记录为已知问题；`abortOnError = false` 保持不变。
- 测试配置：Robolectric 4.11.1 不支持 SDK 35，新增 `app/src/test/resources/robolectric.properties` 固定 `sdk=34`；Compose 界面测试使用 `createAndroidComposeRule<ComponentActivity>`，并在 `testOptions.unitTests.isIncludeAndroidResources = true` 下运行。
- 新增覆盖：
  - 配对安全：非法 Host、非法 Origin、超长请求行 414、超大请求头 431、端口占用回退、提交内容不回显；既有重放、并发、超大请求体、CSP、取消与超时测试继续通过。
  - HTTPS：DeepSeek、Claude、OpenAI、Gemini、自定义五个适配器拒绝 `http://` Base URL 且不发起请求。
  - 界面：`SiScreensTest` 覆盖引导卡片、来源卡片、输入框、无配置资讯页无输入框、无配置问答页隐藏提交。
  - 用量：`cacheWriteTokens` 汇总与账本编解码；用量页新增缓存写入 token 行。
  - 回归：修复 `SiAskViewModel` 初始化 preflight 覆盖失败态的竞态。

## 参考

- Android 备份与恢复：https://developer.android.com/guide/topics/data/autobackup
- Android 网络安全配置：https://developer.android.com/training/articles/security-config
- R8 规则与 shrink：https://developer.android.com/build/shrink-code
- 配对与 Keystore 基线：[阶段 1](phase-1.md)
- 统一 SI 核心与 DeepSeek：[阶段 2](phase-2.md)
- 资讯与问答入口：[阶段 3](phase-3.md)
- 多服务商与多轮：[阶段 4](phase-4.md)
