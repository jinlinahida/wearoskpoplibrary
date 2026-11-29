# 阶段 1 Spec：SI 基础、安全配对与设置

- 状态：[~]
- 父计划：[SI 助手功能开发计划](../feature-si-assistant.md)
- 日期：2026-11-29
- 目标：完成“手机配置 API Key → 手表加密保存 → SI 设置中管理”的闭环。
- 依赖：无。
- 实施约束：本 spec 只覆盖阶段 1；未经确认不扩展到后续阶段。

## 1. 范围

### 1.1 本阶段包含

- 设置页新增「SI 设置」入口。
- 服务商配置的数据模型、DataStore 持久化和 Android Keystore 加密。
- 手表显示二维码、手机浏览器填写并提交配置的配对流程。
- 配对服务的安全加固和生命周期管理。
- 多个服务商配置的新增、切换、重新配对和删除。
- 与上述功能直接相关的单元测试、Robolectric 测试和真机验证。

### 1.2 本阶段明确不包含

- 不发任何模型 API 请求，不实现“测试连接”。
- 不实现 SI 资讯、全局问 SI、艺人问 SI。
- 不实现用量统计页面或费用估算。
- 不实现 DeepSeek/Claude/OpenAI/Gemini 协议适配器。
- 不增加手表摄像头权限，不做手表扫码。
- 不修改 Room schema，不把 SI 配置写入艺人数据库。
- 不实现后台自动配对或常驻服务。

## 2. 用户流程

### 2.1 首次配置

1. 用户进入「设置 → SI 设置」。
2. 页面显示“尚未配置 SI”和「添加配置」。
3. 点击「添加配置」进入「SI 配对」。
4. 手表启动临时本地服务并显示二维码。
5. 用户用手机浏览器扫码，填写服务商、API Key、Base URL 和模型。
6. 手机提交后，手表校验配置、加密并写入 DataStore。
7. 保存成功后，手表显示成功并停止配对服务。
8. 返回 SI 设置，新配置自动成为当前配置。

### 2.2 管理配置

- 查看配置列表：服务商、模型、脱敏 Key、当前配置标记。
- 将已有配置设为当前。
- 对已有配置重新配对，以替换密钥或模型。
- 删除配置；删除当前配置后选择下一项或保持未配置。
- 无配置时仍可进入配对页。

## 3. 功能需求

| 编号 | 需求 |
|---|---|
| P1-FR-01 | 设置页必须存在「SI 设置」入口，副标题说明用于服务商、API Key 与配对。 |
| P1-FR-02 | 支持保存多个 SI 配置，同一服务商可保存多份。 |
| P1-FR-03 | 配置列表必须标记当前配置，Key 只显示脱敏尾号。 |
| P1-FR-04 | 支持新增、设为当前、重新配对和删除配置。 |
| P1-FR-05 | 配对页必须显示二维码、操作说明、可信 Wi-Fi 提示、取消按钮和超时状态。 |
| P1-FR-06 | 手机页面必须支持 DeepSeek、Claude、OpenAI、Gemini、自定义五种服务商。 |
| P1-FR-07 | 已知服务商自动填充 Base URL；模型可留空以使用阶段 2 的预设默认值，自定义服务商模型必填。 |
| P1-FR-08 | 保存成功前不得显示成功；失败时保留可操作的错误状态。 |
| P1-FR-09 | 退出配对页、取消或超时后必须关闭本地服务并清除 Token。 |
| P1-FR-10 | 配置、Token 和 Key 不得进入日志、Intent extras、二维码或异常堆栈。 |

## 4. 数据模型与存储

### 4.1 配置模型

```text
SiProviderId
  DEEPSEEK / CLAUDE / OPENAI / GEMINI / CUSTOM

SiProtocol
  DEEPSEEK_CHAT / ANTHROPIC_MESSAGES / OPENAI_RESPONSES
  / GEMINI_INTERACTIONS / OPENAI_CHAT

SiProfile
  id: UUID
  providerId: SiProviderId
  protocol: SiProtocol
  baseUrl: String
  model: String?
  encryptedApiKey: String
  createdAt: Long
  updatedAt: Long

SiSettings
  schemaVersion: Int
  profiles: List<SiProfile>
  activeProfileId: UUID?
```

- 服务商预设集中在 `SiProviderPresets`，不在 UI 中散落。
- 预设 Base URL：
  - DeepSeek：`https://api.deepseek.com`
  - Claude：`https://api.anthropic.com`
  - OpenAI：`https://api.openai.com`
  - Gemini：`https://generativelanguage.googleapis.com`
- 所有保存的外部 Base URL 必须是 HTTPS；本地配对 HTTP 地址不属于 SI 配置。
- `SiProfile.toString()` 必须脱敏，不输出完整 Key。

### 4.2 DataStore

- 使用独立 DataStore 文件 `si_settings`，不修改 `display_settings`。
- 建议键：
  - `si_schema_version`
  - `si_profiles_v1`
  - `si_active_profile_v1`
- profiles 使用 JSON 序列化；Key 字段只保存密文。
- 解密失败的配置标记为“需要重新配对”，不得静默当作空 Key。

### 4.3 Android Keystore

- 别名：`wearfinder_si_secure_v1`。
- 算法：AES-256-GCM，随机 IV，128-bit tag。
- 密文格式：`enc:v1:<base64-iv>:<base64-ciphertext>`。
- 加密失败必须抛出 `SiSecureStorageException`，禁止返回明文。
- 解密失败或认证失败必须返回可恢复错误，禁止返回明文或伪造空配置。
- 备份恢复后 Keystore 密钥缺失时，引导用户重新配对；备份排除策略在阶段 5 完善。

## 5. 配对协议

### 5.1 生命周期

- 仅进入「SI 配对」页面时启动。
- 优先绑定端口 `8899`，占用时使用随机可用端口。
- 只绑定当前可用 Wi-Fi 的局域网 IPv4 接口，不监听全部网卡。
- 配对 Token 使用 32 个随机字节的 Base64URL 编码。
- 有效期 5 分钟；测试环境必须可注入更短时钟。
- 页面退出、用户取消、保存成功或超时时停止服务。

### 5.2 二维码

- 内容仅为本地配对 URL，不包含 API Key、服务商或模型。
- URL 使用 fragment 携带 Token，避免 Token 出现在 GET 请求路径中：
  - `http://<watch-ip>:<port>/#<token>`
- 使用 ZXing Core 在内存生成约 240px 二维码，不落盘。
- 二维码页面需提示“不要分享二维码”。

### 5.3 手机页面与接口

- `GET /`
  - 返回纯本地 HTML 配置页。
  - 不加载外部脚本、字体、图片或分析服务。
  - 使用 CSP 限制 `script-src`、`style-src`、`connect-src` 和 `form-action`。
- `POST /api/config`
  - `Content-Type: application/json`
  - 请求体：

```json
{
  "token": "<配对 Token>",
  "providerId": "deepseek",
  "apiKey": "<用户输入>",
  "baseUrl": "https://api.deepseek.com",
  "model": ""
}
```

- 响应：
  - `200`：配置已加密并持久化成功。
  - `400`：字段缺失或格式错误。
  - `403`：Token 无效、过期或已使用。
  - `413`：请求体超限。
  - `500`：加密或 DataStore 保存失败。
- 保存完成后才返回 `200`；响应刷新后关闭服务。
- 非法 JSON 或空 Key 返回 `400`，不消耗有效 Token；合法提交原子消费 Token。

### 5.4 服务安全基线

- Token 校验使用常量时间比较，并通过原子操作消费。
- 并发 POST 只能有一个成功。
- 请求体上限 16KB，请求头上限 8KB，Socket 读取超时 8 秒。
- 最大并发连接数 2。
- 校验 `Host`，拒绝与二维码地址不符的请求。
- 不返回 `Access-Control-Allow-Origin: *`；同源表单不需要跨域。
- 页面不执行模型或用户输入中的 HTML/脚本。
- 配对 HTTP 仅用于可信局域网；SI 服务商请求在阶段 2 强制 HTTPS。

## 6. UI 状态

### 6.1 SI 设置

- `Loading`
- `Empty`：尚未配置 SI。
- `Ready(profiles, activeProfileId)`
- `Error(message)`

每个配置项显示：

- 服务商名称；
- 模型或“默认模型”；
- `••••1234` 形式的 Key 尾号；
- 当前配置标记；
- 「设为当前」「重新配对」「删除」。

删除必须二次确认。

### 6.2 SI 配对

- `Starting`
- `Ready(qrCode, expiresAt)`
- `Receiving`
- `Success`
- `NoNetwork`
- `Timeout`
- `SaveFailed`
- `SecureStorageFailed`
- `Error`

必备文案语义：

- 无 Wi-Fi：无法配对，请连接 Wi-Fi。
- 超时：配对已失效，请重新打开。
- 保存失败：配置未保存，请重新配对。
- 安全存储失败：无法安全保存 Key，请重试或重新配对。
- 成功：SI 配置已保存。

所有页面支持圆屏/方屏、表冠滚动和现有触觉设置；不调用无保护的 `FocusRequester.requestFocus()`。

## 7. 文件与模块范围

### 7.1 新增

- `app/src/main/java/com/kpoplibrary/si/SiModels.kt`
- `app/src/main/java/com/kpoplibrary/si/SiProviderPresets.kt`
- `app/src/main/java/com/kpoplibrary/si/SiSettingsRepository.kt`
- `app/src/main/java/com/kpoplibrary/si/SiKeyStoreCrypto.kt`
- `app/src/main/java/com/kpoplibrary/si/pairing/LocalKeySyncServer.kt`
- `app/src/main/java/com/kpoplibrary/si/pairing/QrCodeGenerator.kt`
- `app/src/main/java/com/kpoplibrary/ui/si/SiSettingsViewModel.kt`
- `app/src/main/java/com/kpoplibrary/ui/si/SiSettingsScreen.kt`
- `app/src/main/java/com/kpoplibrary/ui/si/SiPairingScreen.kt`
- `app/src/main/res/xml/network_security_config.xml`
- 对应 `app/src/test/` 与 `app/src/androidTest/` 测试。

### 7.2 修改

- `app/src/main/AndroidManifest.xml`：网络权限、本地配对 cleartext 配置。
- `app/build.gradle.kts`：ZXing Core、协程测试依赖。
- `app/src/main/java/com/kpoplibrary/ui/LibraryApp.kt`：设置入口与 `si_settings`、`si_pairing` 路由。
- `app/src/main/res/values/strings.xml`：SI 相关文案资源。

### 7.3 明确不修改

- `data/Entities.kt`
- `data/LibraryDatabase.kt`
- `app/schemas/`
- `assets/kpop_data.json`
- 首页、艺人详情页的 SI 入口（阶段 3）

## 8. 错误处理

- 所有异常按用户可理解类型映射，不直接展示堆栈。
- DataStore 读写失败不得显示“保存成功”。
- Keystore 不可用时不得降级明文。
- 端口占用自动回退；无法绑定时显示错误并允许重试。
- 无网络、AP 隔离、手机浏览器无法访问时给出排查提示。
- 进程死亡后不恢复 Token，用户重新进入配对页。

## 9. 测试计划

### 9.1 单元测试

- 服务商预设与协议映射。
- Base URL 规范化和 HTTPS 校验。
- 配置 JSON 序列化/反序列化。
- `SiProfile.toString()` 脱敏。
- Token 长度、字符集和原子消费。
- 请求体、Host、Origin、JSON 和字段校验。
- 二维码内容不包含 Key。
- 删除当前配置后的 activeProfileId 规则。

### 9.2 本地服务集成测试

- GET 页面仅包含本地资源。
- 合法 POST 保存成功后返回 200。
- 无效 Token、过期 Token、重复 POST 返回 403。
- 非法 JSON、空 Key、超大 Body 返回 400/413。
- 保存失败返回 500，手表不显示成功。
- 取消和超时后端口关闭、Token 清除。
- 并发 POST 只有一个成功。

### 9.3 Robolectric / 仪器测试

- 设置页入口与导航。
- 空配置、配置列表、切换、重新配对、删除状态。
- Keystore 加解密、密文篡改、错误密钥、不可用场景。
- DataStore 重启后配置保留。

### 9.4 真机验证

- 手机与手表同一 Wi-Fi 完成配对。
- 无 Wi-Fi、AP 隔离、蓝牙代理、锁屏、退出页面、进程重建。
- 圆屏与方屏二维码可扫描。
- 日志和 DataStore 检查无明文 Key。
- 四家服务商表单均可保存，阶段 2 再验证真实 API。

## 10. 验收清单

- [x] 设置页存在「SI 设置」入口。
- [ ] 可通过手机浏览器完成配对并保存配置（待真机验证）。
- [x] 支持五个服务商选项和多个配置。
- [ ] Key 只以密文持久化，界面只显示脱敏尾号（实现完成，Keystore 仪器测试待运行）。
- [x] 二维码、日志、Intent、异常信息中无 Key。
- [x] Token 5 分钟失效且不可重放。
- [x] 并发提交只有一个成功。
- [x] 保存失败不显示成功。
- [x] 取消、退出、超时后本地服务关闭。
- [ ] 无 Wi-Fi、Keystore 不可用、端口占用均有明确提示（代码路径完成，待真机验证）。
- [x] 未修改 Room schema、种子数据或首页/艺人详情入口。
- [ ] 自动化测试通过，真机验证结果记录到 PR。

## 11. 本地验证结果（2026-11-29）

- `./gradlew :app:testDebugUnitTest`：通过，49 项测试，0 失败。
- `./gradlew :app:assembleDebug`：通过，产物 `app/build/outputs/apk/debug/app-debug.apk`。
- `./gradlew :app:compileDebugAndroidTestKotlin`：通过。
- `adb devices -l`：无连接设备，未运行仪器测试和真机配对。
- `./gradlew :app:lintDebug`：未完成；Lint 在既有 Kotlin Analysis API 上崩溃（`NullSafeMutableLiveDataDetector`、`FrequentlyChangingValueDetector`、`RememberInCompositionDetector`），不是本阶段代码报错。

## 12. 遗留问题 / 下一步

- 阶段 1 代码与本地自动化验证完成，等待 Wear OS 真机验收。
- 下一步：连接设备后运行 `SiKeyStoreCryptoTest`，验证手机浏览器扫码配对、无 Wi-Fi、AP 隔离、锁屏与进程重建。
- 真机验收通过后再把状态改为 `[x]` 并提交；当前不进入阶段 2。
- 阶段 1 只保存配置，不验证 Key 是否有效；“测试连接”在阶段 2 实现。
- 用量页在阶段 2 实现，本阶段不放占位入口。
- 局域网 HTTP 存在被嗅探风险，页面必须提示可信 Wi-Fi；TLS 加固不在本阶段。
- 服务商默认模型值需在实施时按当时官方文档确认，并集中在预设表中。
- spec 确认后建立阶段 1 分支实施；完成后先更新父计划状态、决策和遗留问题，再提交。
