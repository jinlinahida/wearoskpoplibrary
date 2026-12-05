# K-POP Library

Wear OS 上的 K-pop 资料库，主体功能完全离线，另提供可选的联网 SI 助手。

## 功能

- 团体、艺人、公司搜索，支持中文名、韩文名与艺人别名。
- 按公司、世代（中国六代 / 国际五代）、标签浏览，随机发现。
- 收藏夹、Days Matter 纪念日与迷你日历。
- 艺人详情、图片画廊、结构化字段与 JSON 数据导入导出。
- 可选 SI 助手：SI 资讯、全局问 SI、艺人详情问 SI。

## SI 助手（BYOK）

SI 是可选功能，默认不配置、不联网。用户自行提供服务商 API Key，不经过项目方服务器。

支持的服务商：

- DeepSeek
- Claude
- OpenAI
- Gemini
- 自定义（OpenAI 兼容 Chat Completions，不支持联网搜索）

配置流程：

1. 手表进入「设置 → SI 设置 → 添加配置」。
2. 手表显示二维码，手机连接同一 Wi-Fi 后用浏览器扫码。
3. 手机填写服务商、API Key、Base URL 与模型并提交。
4. 手表校验后用 Android Keystore AES-GCM 加密保存，只在界面显示脱敏尾号。

SI 请求由手表直接发往服务商；除配对页外，所有服务商请求强制 HTTPS。OpenAI 使用 `store: false`，Gemini Key 放在请求头而不是 URL。

## 隐私

- API Key 只以密文保存在本机 DataStore，不进入日志、APK、二维码或异常消息。
- SI 用量只记录请求元数据与 token 数，不记录问题、回答、提示词或原生会话状态。
- SI 资讯缓存只保留当天摘要与引用；问答历史只在内存中，离开页面即丢弃。
- 备份与换机迁移排除 `si_settings`、`si_usage`、`si_news`；恢复后需要重新配对。
- 不发送收藏、搜索历史、标签等用户行为数据；艺人问 SI 只发送公开身份字段。
- 配对使用局域网 HTTP，请只在可信 Wi-Fi 下操作，不要分享二维码。

## 构建

```bash
# Debug APK
./gradlew :app:assembleDebug

# 单元测试（含 Robolectric 与 Compose 界面测试）
./gradlew :app:testDebugUnitTest

# Release APK（R8 + 资源压缩）
./gradlew :app:assembleRelease
```

Debug APK 输出到 `app/build/outputs/apk/debug/app-debug.apk`。

### Release 签名

Release 默认使用 debug 签名，便于本地验证，不可用于正式分发。正式发布前在仓库根目录创建未入库的 `keystore.properties`：

```properties
storeFile=/absolute/path/to/release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

`keystore.properties`、`*.jks` 与 `*.keystore` 已加入 `.gitignore`。

## 已知限制

- 手表无浏览器，来源链接只显示标题与域名，不能点击打开。
- SI 用量是本机统计，不是服务商账单；搜索次数口径以服务商控制台为准。
- 自定义服务商不支持联网搜索，SI 资讯页会显示降级引导。
- Gemini 目前使用 `streamGenerateContent`；官方推荐的 Interactions API 留待后续评估。
- 局域网配对为明文 HTTP，依赖可信 Wi-Fi；服务商请求始终为 HTTPS。
- 真机上的表冠、触觉、圆屏/方屏与弱网场景需在 Wear OS 设备上验收。
