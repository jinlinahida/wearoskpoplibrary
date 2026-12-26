# K-POP Library Wear OS 项目交接文档

> 2026-12-25 更新。含 SI 资讯和专辑目录的版本使用 Room v10 和预置资料 v30，详见[数据库结构](DB_STRUCTURE.md)和[专辑目录维护](docs/album-catalog.md)。设置导航在 `ui/SettingsScreen.kt`，首页排序在 `ui/home/HomeOrderScreen.kt`，独立月历路由为 `days_matter/calendar`，见 [使用说明](README.md)。以下正文保留 2026 年 8 月的项目记录。

> 面向 Qoder、Cursor 及其他首次接触本项目的 AI 编程助手。
>
> 文档核对时间：2026-08-06。除特别标注外，内容来自当前仓库源码、构建配置、测试和 Git 状态。无法从仓库确认的意图不会被当作事实描述。

## 0. 接手前快速结论

- 项目是一个**单模块、完全离线的 Wear OS K-pop 资料库**。
- 包名与 application ID：`com.kpoplibrary`。
- 主入口：`app/src/main/java/com/kpoplibrary/MainActivity.kt`。
- UI 主要集中在 `app/src/main/java/com/kpoplibrary/ui/LibraryApp.kt`；数据层集中在 `app/src/main/java/com/kpoplibrary/data/`。
- 当前数据库是 Room v4，预置数据来自 `app/src/main/assets/kpop_data.json`。
- 当前源码构建验证通过：

  ```bash
  ./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug
  ```

- Debug APK：`app/build/outputs/apk/debug/app-debug.apk`。
- 当前没有可用的模拟器/手表设备：`adb devices -l` 未能获得设备列表，且本次 ADB server 启动受环境限制。因此旋转表冠、触摸、导航、导入导出 UX 和真实性能均不能视为已做真机验证。
- 当前工作树在 `main`；交接文档本身是本次新增的未提交文件，除此之外没有发现用户原有未提交改动。最近提交为 `a3b77fd Fixed bug`。仓库没有发现正式的分支策略文档。

## 1. 项目概述

### 1.1 应用做什么

`K-POP Library` 是一个运行在 Wear OS 手表上的离线 K-pop 信息查询应用。用户可以在手表上搜索、浏览和收藏公司、团体、艺人，并通过标签、世代和随机发现功能探索资料。

应用不依赖网络服务；资料由本地 Room/SQLite 数据库提供，首次启动时从 APK 内的 JSON 资产导入。

### 1.2 目标用户

- 想在手表上快速查询 K-pop 公司、团体和艺人资料的粉丝。
- 希望离线使用、无需网络请求的用户。
- 需要通过 JSON 维护或替换本地资料库的开发者/数据维护者。

### 1.3 当前产品边界

- 这是非官方粉丝制作资料库，不是任何娱乐公司或艺人的官方应用。
- 当前没有网络 API、账号体系、同步服务、图片下载或云端数据层。
- 关于页写有 GitHub 项目地址：`https://github.com/jinlinahida/wearoskpoplibrary`。

## 2. 技术栈与构建配置

### 2.1 语言和 UI

- Kotlin 为唯一业务源码语言；没有发现 Java 业务源码。
- Jetpack Compose for Wear OS Material 3；没有传统 XML/View 页面。
- Compose UI 使用 `androidx.wear.compose:compose-material3` 和 `compose-foundation`。
- 架构风格：轻量 MVVM + Repository + Room DAO。
- 导航：`androidx.navigation:navigation-compose`。

### 2.2 Android/Wear 配置

- `compileSdk = 35`
- `targetSdk = 35`
- `minSdk = 28`
- Manifest 声明设备类型为手表：`android.hardware.type.watch`，并将触摸屏设为非必需。
- 仓库没有声明一个具体的“最低 Wear OS 版本号”；可确认的最低 Android API 是 28。兼容性不能仅由 `minSdk` 推断为某个 Wear OS 发行版本。
- `applicationId` / namespace：`com.kpoplibrary`
- `versionCode = 1`
- `versionName = 0.1.0`
- Java/Kotlin JVM target：Java 17 / Kotlin `jvmTarget = "17"`
- Release 开启 R8/minify 和 resource shrinking。

### 2.3 Gradle 与主要依赖

- Gradle Wrapper：8.9，配置见 `gradle/wrapper/gradle-wrapper.properties`。
- Android Gradle Plugin：8.7.3。
- Kotlin：2.0.21。
- KSP：2.0.21-1.0.28。
- Compose BOM：2024.12.01。
- Wear Compose Material 3/Foundation：1.6.2。
- Activity Compose：1.10.0。
- Navigation Compose：2.8.5。
- Lifecycle Compose/ViewModel：2.8.7。
- Room runtime/ktx/paging/compiler：2.6.1。
- Paging runtime/compose：3.3.5。
- DataStore Preferences：1.1.1。
- Kotlin Coroutines Android：1.9.0。
- JUnit：4.13.2。

## 3. 项目结构

```text
.
├── build.gradle.kts                    # 根项目插件版本
├── settings.gradle.kts                 # 仓库与 :app 模块配置
├── gradle.properties
├── gradlew / gradlew.bat
├── README.md
├── PROJECT_HANDOFF.md                   # 本交接文档
└── app/
    ├── build.gradle.kts                 # Android、Compose、依赖、Room KSP 配置
    ├── proguard-rules.pro
    ├── schemas/                         # Room v2/v3/v4 导出 schema
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── assets/kpop_data.json    # 预置/可编辑资料 JSON
        │   ├── java/com/kpoplibrary/
        │   │   ├── KPopLibraryApp.kt
        │   │   ├── MainActivity.kt
        │   │   ├── data/
        │   │   └── ui/
        │   └── res/values/
        └── test/java/com/kpoplibrary/data/
```

### 3.1 应用入口与初始化

- `MainActivity.kt`：唯一 Activity；通过 `setContent` 启动 `LibraryApp(viewModel())`。
- `KPopLibraryApp.kt`：Application 入口。创建 Room 数据库，在 `Dispatchers.IO` 中检查数据库信息和自定义数据库标记；必要时从 `assets/kpop_data.json` 导入预置数据。
- `AndroidManifest.xml`：声明手表设备、可选触摸屏、Application、Launcher Activity。

### 3.2 数据层

- `data/Entities.kt`：Room 实体与展示查询 DTO。
  - 实体：`Company`、`Group`、`Artist`、`Tag`、`ArtistTag`、`DatabaseInfo`、`Favorite`。
  - `GroupType`：`BOY`、`GIRL`、`MIXED`。
  - `Artist` 的部分扩展字段可为空，例如中文名、国籍、MBTI、定位、喜好和趣闻。
- `data/Daos.kt`：`LibraryDao`。包含搜索、详情、标签关系、分页浏览、收藏、统计和批量导入/删除 SQL。
- `data/LibraryDatabase.kt`：Room 数据库 v4、TypeConverter，以及 v1→v2、v2→v3、v3→v4 migration。
- `data/LibraryRepository.kt`：DAO 的薄封装；建立 Paging 流、随机发现和收藏操作。
- `data/RandomTarget.kt`：随机发现目标模型：团体、艺人或公司。
- `data/DatabaseSeedLoader.kt`：读取并解析 APK asset JSON，兼容旧的顶层 `tags`/`artistTags`，并支持当前 `artists[*].tags` 形式。
- `data/DatabaseTransferManager.kt`：数据库 JSON 导入导出全流程。
  - `DatabaseJsonCodec`：严格 JSON decode/encode。
  - `DatabaseSnapshotValidator`：校验 ID、必填字段、引用完整性、标签名和关系唯一性。
  - `DatabaseSourcePreferences`：记录当前数据库是否来自用户自定义导入。

### 3.3 UI 与状态

- `ui/LibraryApp.kt`：当前绝大多数 Compose UI、导航 route、Wear 列表容器、页面和设置都在此文件中。
- `ui/LibraryViewModel.kt`：AndroidViewModel；提供搜索 debounce、数据库流、Paging、随机发现、收藏互斥写入和数据库导入导出状态机。
- `ui/Theme.kt`：Wear Material 3 主题颜色、DataStore 中的主题颜色保存与读取。
- `res/values/strings.xml`：应用名称等资源。大量页面文案目前直接写在 Kotlin 中，这是现状，不要假设已有完整多语言体系。
- `res/values/styles.xml`：应用基础 style。

### 3.4 测试与 schema

- `DatabaseSnapshotValidatorTest.kt`：有效快照、重复 ID、缺失公司/团体/标签引用、重复 ArtistTag 关系等校验。
- `LibraryRepositoryTest.kt`：随机发现目标权重边界、空库和缺失类型场景。
- `app/schemas/com.kpoplibrary.data.LibraryDatabase/2.json`、`3.json`、`4.json`：Room schema 历史。
- 当前仓库没有发现 `app/src/androidTest` 下的设备/Compose instrumentation 测试。

## 4. 已完成的功能

以下功能有对应源码实现；“已完成”表示代码和 Debug 构建存在，不等同于已在真实手表上逐项验收。

### 4.1 首页与导航

- 首页横向三页：标签探索、主首页、K-pop 浏览。
- Wear Material 3 `ScreenScaffold`、`TimeText`、`ScrollIndicator`。
- Compose Navigation 路由覆盖首页、搜索、标签、详情、浏览、随机、收藏、设置、关于和数据库管理。
- 页面切换支持可关闭的淡入淡出动画。

### 4.2 搜索和详情

- 艺人、团体、公司离线搜索。
- 搜索输入 250 ms debounce；空白输入不显示全部数据库结果，而是显示输入提示。
- 团体搜索可按“全部/仅女团/仅男团”筛选。
- 艺人详情：中文名、韩文名、国籍、生日、出道、MBTI、Emoji、定位、喜好、动物塑、代表作品、趣闻、描述和标签。
- 团体详情：韩文名、出道、世代、代表作品、描述、所属公司和成员链接。
- 公司详情：描述和旗下团体链接。

### 4.3 浏览和发现

- 按公司分页浏览。
- 公司内按男团、女团、Solo 艺人分类浏览。
- 按第 1 代至第 6 代浏览团体，并按女团、男团、混合团体分组。
- 随机发现团体/艺人/公司；权重在可用类型之间按 50/40/10 分配，空类型会被跳过。

### 4.4 标签和收藏

- 标签探索库与标签详情。
- 艺人标签关系来自 `artist_tags` 规范化表。
- 艺人、团体、公司均可收藏；收藏列表按类型和创建时间展示。
- 收藏写入使用 `Mutex` 串行化，避免快速连续点击产生竞态。

### 4.5 设置和 Wear 交互

- 显示缩放：小/标准/大，通过调整 Compose `Density` 实现。
- 圆屏/方屏模式：目前影响水平边缘留白比例。
- 主题色：紫、蓝、粉、绿；主题色保存在 DataStore Preferences。
- 动画开关。
- 旋转表冠滚动开关，默认开启；关闭时移除 rotary modifier，但保留触摸滚动、点击和导航。
- `WearList` 和 `HomeColumn` 统一处理 `FocusRequester`、`rotaryScrollable`、滚动状态和右侧 `ScrollIndicator`。

### 4.6 数据维护

- 启动时从 `assets/kpop_data.json` 导入预置库。
- 用户可通过系统文件选择器导出数据库 JSON。
- 导入时先读取、严格解析和校验，再显示数量预览，确认后通过 Room transaction 替换资料数据。
- 输入文件限制为 5 MB。
- 导入后标记为 custom database，避免应用启动时再次被 asset seed 覆盖。
- 兼容旧 JSON 的顶层 `tags`、`artistTags`，同时支持更适合人工维护的 `artists[*].tags`。

## 5. 进行中、待完成与未确认事项

仓库没有单独的 issue/roadmap 文档，也没有明确标记为“开发中”的功能。因此下面区分“代码事实”和“建议接手任务”，不要把建议误认为原作者已经承诺的路线图。

### 5.1 已知待验证事项

1. **真实 Wear OS 设备验证未完成**：需要手表或 Wear OS emulator，确认旋转表冠滚动、触摸滚动、焦点、震动/旋转反馈、右侧滚动指示器、页面导航和输入法行为。
2. **性能未做真机量化**：没有当前 FPS、内存或耗电基线；构建成功不能证明 Galaxy Watch 等设备上的体验。
3. **导入导出 UX 未做设备验收**：文件选择器、权限/URI、超大文件、取消、损坏 JSON 和应用重启后的自定义数据库状态需要在设备上测试。
4. **数据内容仍是可编辑 seed**：当前 `kpop_data.json` 很小，核对时包含 4 个 Company、1 个 Group、4 个 Artist，且根对象没有显式 `tags`/`artistTags`；解析器会由 `artists[*].tags` 生成关系。
5. **没有 instrumentation/androidTest**：当前测试主要覆盖 JVM 数据逻辑，不覆盖 Compose 交互、Room 真数据库 migration 或设备行为。

### 5.2 可能的后续工作（需产品确认）

- 扩充并审核 K-pop 数据、标签、作品和日期；同步更新 `databaseVersion` 与 `lastUpdateDate`。
- 增加更多测试：JSON 编解码 round-trip、asset seed、Room migration、导入事务回滚和 Compose 导航。
- 若要支持更多 Wear OS/设备，建立 emulator matrix，并记录圆屏、方屏、小屏和旋转输入差异。
- 逐步将硬编码中文文案迁移到资源文件，并决定是否正式支持多语言。
- 评估是否需要把近 1000 行的 `LibraryApp.kt` 按页面/组件拆分；这不是当前功能所必需的重构，修改前应保持路由、数据查询和设置语义不变。

## 6. 关键设计决策、坑点与 known issues

### 6.1 设计决策

- **离线优先**：用 Room/SQLite 而不是网络 API，保证手表无网络时仍可查询。
- **Room 规范化标签**：标签使用 `Tag` + `ArtistTag`，避免把标签含义塞进 Artist 单字段；JSON 层仍允许 `artists[*].tags`，由导入层投影到关系表。
- **预置数据不直接打包 SQLite**：asset JSON 更便于人工维护和版本控制；首次启动在 transaction 中批量导入。
- **自定义数据库优先级**：一旦用户确认导入，`database_settings/custom_database` 防止后续启动 seed 初始化覆盖用户数据。
- **Paging**：公司、公司分类下的团体和 Solo 艺人使用 Paging，限制页面内存和初始加载量。
- **Wear 输入采用可选层**：旋转表冠行为叠加在既有触摸滚动之上；设置关闭旋转时不应破坏触摸、点击或导航。
- **保留 UI 反馈**：动画、按钮反馈和滚动指示器没有因性能优化被整体删除；列表使用稳定 key 和 content type。

### 6.2 重要数据契约

- Room schema 当前版本为 4；不要直接改实体后忽略 migration 和 `app/schemas`。
- `GroupType` 序列化值是 `BOY`、`GIRL`、`MIXED`，JSON 中必须使用这些字符串。
- JSON 根节点需要 `databaseVersion`、`lastUpdateDate`、`companies`、`groups`、`artists`。
- Company/Group/Artist/Tag/ArtistTag ID 必须为正数且各自唯一。
- Group 必须引用存在的 Company；Artist 的 Company 必须存在；若 Artist 有 Group，则 Group 必须存在且属于同一 Company。
- Tag 名称不能重复；ArtistTag 的 Artist/Tag 引用必须存在，`(artistId, tagId)` 关系不能重复。
- 导入是“先预览，确认后全量替换资料表”的语义，不是增量合并。收藏会保留可继续匹配的项，并删除指向不存在对象的无效收藏。

### 6.3 已踩过或应避免的坑

- 不要把 `minSdk = 28` 直接解释成一个确定的 Wear OS 版本；仓库未声明该映射。
- 不要用普通 `LazyColumn + LazyListState + rotaryScrollable` 的局部代码替换统一的 `WearList`/`HomeColumn` 而不验证 Wear scaffold、焦点和 indicator 链路。
- 不要把编译成功或 Compose 测试中的旋转事件注入当作真机旋转表冠体验已验证。
- 不要把关闭 rotary 理解成关闭所有滚动；触摸滚动必须仍然可用。
- 不要让空搜索返回全库；当前约定是空白时显示“请输入搜索内容”。
- 不要把 `artists[*].tags` 直接持久化为 Artist 字段；它是 JSON 维护格式，数据库仍使用 Tag/ArtistTag。
- 不要为了 UI 改动改变实体、查询排序或业务数据含义；尤其要保留 Room v4 和现有导入兼容性。
- 预置 seed 只在数据库为空/非 custom 且版本允许时导入。修改 `kpop_data.json` 后，测试 seed 变化通常需要清除应用数据或卸载重装；已有自定义数据库不会被覆盖。

### 6.4 已知工具链问题

历史验证中曾遇到 Android Lint 的 Kotlin Analysis API/Compose/Lifecycle detector `IncompatibleClassChangeError`，典型信息包括 `KaCallableMemberCall ... interface was expected`。这属于工具链兼容性问题，不能据此断言 Kotlin/Room 源码失败，也不能把绕过 lint 当作 lint 通过。接手后若运行完整 release/lint，应重新记录当前错误；本次只验证了 Debug 单元测试和 Debug APK 构建。

### 6.5 代码中尚未完全确认的意图

- `AppPreferences.filter` 当前只作用于搜索结果中的团体，不影响公司浏览、世代浏览或随机发现；是否应扩展到其他页面，仓库没有说明。
- `roundMode` 当前主要影响左右边缘留白比例；名称看起来像屏幕形状设置，但没有发现自动读取设备形状的逻辑。
- README 中提到“SharedPreferences 持久化显示、屏幕、筛选和动画设置”，实际主题色使用 DataStore，数据库来源标记使用另一个 SharedPreferences 文件；以后修改文档或设置层时应按源码为准。
- 关于页写有作者、版权年份和项目地址，但仓库没有额外元数据证明这些信息的来源或是否应修改。
- 当前没有从源码确认完整数据更新流程、数据审核责任人或正式发布流程。

## 7. 本地开发、构建与调试

### 7.1 环境

建议使用 Android Studio 或能调用本地 Android SDK/Gradle 的 Qoder/Cursor 环境，并确保：

- JDK 17 可用。
- Android SDK Platform 35、Build Tools 及 Wear OS 相关 emulator system image 已安装。
- Gradle Wrapper 可以访问或使用本机缓存中的 Gradle 8.9。
- `adb` 在 PATH 中；如使用真机，需要开启开发者选项和 ADB/Wi-Fi 调试。

仓库没有额外的 `.env`、API key、网络服务或签名配置要求。当前没有发现自定义 flavor。

### 7.2 常用命令

```bash
# Debug 单元测试 + Debug APK
./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug

# 只构建 Debug APK
./gradlew --no-daemon :app:assembleDebug

# 检查 whitespace/patch 格式
git diff --check

# 查看设备/模拟器
adb devices -l

# 安装 Debug APK（设备已连接时）
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### 7.3 模拟器/真机调试

1. 在 Android Studio Device Manager 创建 Wear OS emulator，或连接已开启 ADB 的手表。
2. 确认 `adb devices -l` 出现 `device` 状态，而不是空列表/offline/unauthorized。
3. 运行 `:app:assembleDebug`，安装 APK。
4. 使用 Android Studio Logcat 过滤 `com.kpoplibrary`。
5. 重点验证：首次启动 seed 导入、搜索空态、搜索筛选、横向首页、详情跳转、收藏、旋转开关、圆屏/方屏留白、数据库导入预览/确认/取消/失败和重启后的 custom database 保留。

特别注意：本项目当前只有 JVM unit tests；即使命令通过，也不能替代上述硬件链路验证。

## 8. 代码风格、约定与协作规则

### 8.1 Kotlin/目录约定

- 遵循 Kotlin official code style（`gradle.properties` 中为 `kotlin.code.style=official`）。
- 包名使用 `com.kpoplibrary`；数据类/实体放 `data`，Compose 页面和 ViewModel 放 `ui`。
- Room 实体使用 PascalCase 单数类名，表名显式写在 `@Entity(tableName = ...)`。
- Flow/StateFlow 用于数据库观察和 UI 状态；Compose 页面通常用 `collectAsStateWithLifecycle()`。
- 列表要提供稳定 key；Paging 项目同时提供 `itemKey`/`itemContentType`。
- 数据库写操作尽量在 `Dispatchers.IO` 和 Room transaction 中执行；随机发现、导入导出要正确清理 loading 状态并保留取消异常语义。
- 不要用大范围重构解决局部 UI 问题；先定位入口、ViewModel、Repository、DAO 和 schema 影响面。

### 8.2 文案和数据

- 当前主要是中文 UI，少量英文 About 文案；大量字符串直接位于 `LibraryApp.kt`。
- 日期、版本、ID、GroupType 和 JSON 字段是数据契约，不要未经确认做“自动纠正”或重命名。
- 更新 seed 时检查 `databaseVersion`、`lastUpdateDate`、关联 ID、标签重复和关系唯一性。

### 8.3 Git

- 当前默认分支是 `main`，远端显示为 `origin/main`。
- 最近提交历史较短；没有发现 CONTRIBUTING、分支命名、PR 模板或发布流程文档。
- 新工作建议使用清晰、局部的提交；只提交与任务相关的文件，并在提交前运行：

  ```bash
  git status --short
  git diff --check
  ./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug
  ```

## 9. 推荐的 AI 接手流程

1. 先读取本文件、`README.md`、`app/build.gradle.kts`、`LibraryDatabase.kt`、`LibraryApp.kt`、`LibraryViewModel.kt` 和相关测试。
2. 修改前先确认目标属于 UI、ViewModel、Repository/DAO、Room schema、JSON seed 还是设备验证问题。
3. 保留现有离线架构、查询路径、数据契约和设置语义；不要因一个页面需求重构整个项目。
4. 涉及实体字段、表结构或 JSON 字段时，同时更新 migration/schema/codec/validator/seed/tests。
5. 涉及 Wear 旋转或滚动时，先确认 `WearList`/`HomeColumn` 的状态和 scaffold 链路，再做真机或 emulator 验证。
6. 完成后报告三类证据：源码/静态检查、构建/测试、真实设备行为；不要把前两类写成第三类。
