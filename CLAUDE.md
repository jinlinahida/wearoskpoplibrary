# CLAUDE.md

## 项目概览

- **项目名称**：K-POP Library（仓库名 `wearfinder`，包名 `com.kpoplibrary`）
- **定位**：Wear OS 离线 K-pop 信息查询库，支持搜索（含艺人别名）、浏览、收藏、Days Matter 纪念日（含迷你日历）、标签/世代筛选、随机发现、图片画廊与 JSON 数据导入导出；另在规划可选的 SI 助手功能（见 `docs/plans/feature-si-assistant.md`）。
- **技术栈**：Kotlin + Jetpack Compose for Wear OS Material 3 (`1.6.2`) + Horologist (`0.6.22`) + Wear Compose Navigation (`1.4.1`) + Room (`2.6.1`, KSP) + Paging 3 + Coil (`2.7.0`)。
- **SDK 与环境**：`minSdk = 28`、`compileSdk = 35`、`targetSdk = 35`、Java 17。

## 常用命令

```bash
# 构建 Debug APK（输出至 app/build/outputs/apk/debug/app-debug.apk）
./gradlew :app:assembleDebug

# 运行本地单元测试（JUnit + Robolectric）
./gradlew testDebugUnitTest

# 完整离线验证（单元测试 + 构建）
./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug
```

> 说明：如当前环境未连接 Wear OS 真机或模拟器，旋转表冠、触感反馈、侧滑返回及实际表盘渲染需明确告知未做真机验证。

## 目录与核心模块

- `app/src/main/java/com/kpoplibrary/`
  - `KPopLibraryApp.kt`：Application 入口；初始化 `ImageAssetManager`、配置 Coil（15% 内存缓存），并在 `Dispatchers.IO` 异步执行启动种子同步。
  - `MainActivity.kt`：单 Activity 入口，挂载 `LibraryApp(viewModel())`。
- `app/src/main/java/com/kpoplibrary/data/`
  - `Entities.kt` / `Daos.kt` / `LibraryDatabase.kt`：Room **v9** 数据库（开启 `exportSchema = true`，schema 导出至 `app/schemas/`）。实体包含 `Artist`、`Group`、`Company`、`DatabaseInfo`、`Favorite`、`Tag`、`ArtistTag`、`ArtistAlias`、`TimelineEvent`、`LibrarySource`；`Group` 与 `Artist` 含 `fandomName1..4` 粉丝名槽位，`Artist` 含 KProfiles 风格资料字段（本名、星座、生肖、身高、体重、血型、喜欢的水果/零食等）。
  - `DatabaseSeedLoader.kt` / `DatabaseTransferManager.kt`：负责读取 `assets/kpop_data.json`、启动增量/版本同步（`syncBundledSeedIfNeeded`）、JSON 导入导出、数据合法性校验（`DatabaseSnapshotValidator`）及并发互斥锁。
  - `LibraryRepository.kt`：封装查询、别名搜索、纪念日聚合（`todayBirthdays`、`todayDebuts`、`eventDaysInMonth`）、标签与随机发现。
  - `ImageAssetManager.kt`：扫描 `assets/images/artists/` 与 `assets/images/groups/`，按 `<id>.webp` 或 `<id>_<order>.webp`（支持 webp/png/jpg/jpeg）索引本地图片。
- `app/src/main/java/com/kpoplibrary/ui/`
  - `LibraryApp.kt`：导航路由、核心页面实现及 `AppPreferences`（SharedPreferences 持久化用户设置、搜索历史、收藏提醒等）。
  - `LibraryViewModel.kt`：管理防抖搜索（250ms）、Days Matter 选中日期与月份事件红点、数据库导入导出状态。
  - 独立 UI 组件：`WearMiniCalendar.kt`（三星手表风格迷你日历）、`HeroImageHeader.kt`（详情页顶部画廊）、`DetailFields.kt`（结构化详情字段）、`CommonCards.kt`、`AppBackground.kt`、`AppHaptics.kt`、`WearLoadingIndicator.kt`、`Theme.kt`。
- `app/src/test/java/com/kpoplibrary/`：单元测试与 Robolectric 测试，包含 `DatabaseSnapshotValidatorTest`（会校验真实的 `app/src/main/assets/kpop_data.json`）。

## 关键约定与踩坑记录

1. **数据库与种子数据（Room v9）**
   - 修改实体或表结构时，必须递增 `LibraryDatabase` 版本号、编写 `Migration` 并导出新 schema，同时保留 `fallbackToDestructiveMigration()` 兜底。
   - 预置数据位于 `app/src/main/assets/kpop_data.json`（当前数据包版本已迭代至 v20+）；修改种子数据后务必运行 `DatabaseSnapshotValidatorTest` 确保校验通过。
   - `DatabaseSnapshotValidator` 已放宽艺人所属公司与团体所属公司必须一致的限制，以支持成员个人约或跨公司活动。
   - 世代支持**双标准**（国内饭圈六代 `generation` 与国际五代 `generationIntl`，可在设置中切换）；团体和艺人包含状态追踪字段（`careerStatus`、`memberStatus`、`lifeStatus` 等）。
   - 粉丝名使用 `fandomName1..4` 四个可空槽位（按槽位顺序展示为 `S2U/哈啾`），已纳入搜索；无粉丝名时保持空值，不写入占位文本。
  - 时间线存储在 `timeline_events` 表（`ownerType` = `ARTIST` / `GROUP`，`ownerId` 关联艺人或团体，`sortKey` 按 yyyyMMdd 排序），通过艺人/团体详情页的「时间线」入口在独立页面展示；资料与时间线来源说明只放在「关于」页，UI 不显示来源链接或「最新已知」类标识。

2. **启动初始化稳定性**
   - `KPopLibraryApp.onCreate()` 中的后台种子同步协程必须保留 `CoroutineExceptionHandler` 与 `try-catch`，避免启动期异常直接导致应用崩溃。

3. **Wear OS UI 开发注意事项**
   - **禁止直接无保护地调用 `focusRequester.requestFocus()`**：Compose 节点尚未附着时调用会引发启动/切页崩溃（历史踩坑）。
   - **圆形表盘与小屏适配**：`WearMiniCalendar` 等密集布局需根据屏幕尺寸动态调整字号、格子与事件圆点大小；周日作为日历第一列。
   - **表冠与手势**：可滚动页面需注意旋转表冠（Rotary Scroll）体验、侧滑返回手势兼容性以及 `AppHaptics` 触感反馈。
   - **图片资源规范**：不要在 `assets/images/groups/` 或 `artists/` 中放置无意义的占位测试图（曾导致下拉回弹时出现方形伪影）；无图时由 UI 降级处理。
   - **纪念日提醒边界**：启动时的收藏纪念日提醒检查仅针对真实系统当天日期触发，切换查看其他日期时不重复弹窗。

4. **历史文档说明**
   - `DB_STRUCTURE.md` 与 `PROJECT_HANDOFF.md` 编写于 Room v4 时期，涉及 v5 新增表（`artist_aliases`）、新增状态字段及近期 UI 重构的内容，请以当前源码与本文件为准。
