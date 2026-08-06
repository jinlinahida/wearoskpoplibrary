# 数据库结构交接文档

本文只描述本项目的本地数据库设计、数据导入/更新方式和数据库相关约束，供未接触过项目的 AI 编程助手直接使用。内容以当前源码和 `app/schemas/com.kpoplibrary.data.LibraryDatabase/4.json` 为准。

## 1. 数据库类型与版本

- 数据库：Android Room 2.6.1，底层为 SQLite。
- 数据库文件名：`kpop_library.db`。
- Room schema 版本：`4`，定义在 `app/src/main/java/com/kpoplibrary/data/LibraryDatabase.kt` 的 `@Database(..., version = 4)`。
- Room 使用 KSP 生成实现代码；业务代码只维护 Entity、DAO、TypeConverter 和 Migration。
- `GroupType` 通过 `Converters` 转换为 SQLite `TEXT`，存储值为 `BOY`、`GIRL`、`MIXED`。
- 数据库当前有 7 张表：`companies`、`groups`、`artists`、`tags`、`artist_tags`、`database_info`、`favorites`。
- `database_info.databaseVersion` 是资料数据版本，不是 Room schema 版本；两者不要混用。

## 2. 完整表结构

类型是 SQLite 类型/Room affinity。默认值一栏区分了 SQL 默认值与 Kotlin 构造器默认值：当前 schema 没有为字段声明 SQL `DEFAULT`。

### 2.1 `companies`：公司

对应 Entity：`Company`。

| 字段 | SQLite 类型 | 主键 | 外键 | 可为空 | 默认值 | 说明 |
|---|---|---|---|---|---|---|
| `id` | INTEGER | 是 | 否 | 否 | 无（Kotlin 无默认值） | 业务 ID，导入时要求正数且在本表唯一 |
| `name` | TEXT | 否 | 否 | 否 | 无 | 公司名称 |
| `description` | TEXT | 否 | 否 | 否 | 无 | 公司描述 |

索引：无额外索引。

### 2.2 `groups`：组合

对应 Entity：`Group`。

| 字段 | SQLite 类型 | 主键 | 外键 | 可为空 | 默认值 | 说明 |
|---|---|---|---|---|---|---|
| `id` | INTEGER | 是 | 否 | 否 | 无（Kotlin 无默认值） | 组合 ID |
| `name` | TEXT | 否 | 否 | 否 | 无 | 组合名称 |
| `koreanName` | TEXT | 否 | 否 | 否 | 无 | 韩文名称 |
| `type` | TEXT | 否 | 否 | 否 | 无 | `BOY`、`GIRL` 或 `MIXED` |
| `companyId` | INTEGER | 否 | 否 | 否 | 无 | 逻辑引用 `companies.id`；数据库层未声明 FK |
| `debutDate` | TEXT | 否 | 否 | 否 | 无 | 日期以字符串保存，格式由数据内容约定；源码未声明更严格格式 |
| `generation` | TEXT | 否 | 否 | 否 | 无 | 世代字符串 |
| `representativeWorks` | TEXT | 否 | 否 | 否 | 无 | 代表作品文本 |
| `description` | TEXT | 否 | 否 | 否 | 无 | 组合描述 |

索引：`companyId`；复合索引 `companyId, type`。

### 2.3 `artists`：艺人

对应 Entity：`Artist`。

| 字段 | SQLite 类型 | 主键 | 外键 | 可为空 | 默认值 | 说明 |
|---|---|---|---|---|---|---|
| `id` | INTEGER | 是 | 否 | 否 | 无（Kotlin 无默认值） | 艺人 ID |
| `name` | TEXT | 否 | 否 | 否 | 无 | 艺人名称 |
| `koreanName` | TEXT | 否 | 否 | 否 | 无 | 韩文名称 |
| `birthday` | TEXT | 否 | 否 | 否 | 无 | 生日字符串 |
| `debutDate` | TEXT | 否 | 否 | 否 | 无 | 出道日期字符串 |
| `groupId` | INTEGER | 否 | 否 | 是 | 无 | 可为空；为空表示 Solo 或无组合归属。逻辑引用 `groups.id`，无数据库 FK |
| `companyId` | INTEGER | 否 | 否 | 否 | 无 | 逻辑引用 `companies.id`，无数据库 FK |
| `representativeWorks` | TEXT | 否 | 否 | 否 | 无 | 代表作品文本 |
| `description` | TEXT | 否 | 否 | 否 | 无 | 艺人描述 |
| `chineseName` | TEXT | 否 | 否 | 是 | 无 | 可选扩展资料 |
| `nationality` | TEXT | 否 | 否 | 是 | 无 | 可选扩展资料 |
| `mbti` | TEXT | 否 | 否 | 是 | 无 | 可选扩展资料 |
| `emoji` | TEXT | 否 | 否 | 是 | 无 | 可选扩展资料 |
| `position` | TEXT | 否 | 否 | 是 | 无 | 可选组合定位/艺人定位 |
| `favoriteFood` | TEXT | 否 | 否 | 是 | 无 | 可选资料 |
| `favoriteColor` | TEXT | 否 | 否 | 是 | 无 | 可选资料 |
| `animalSymbol` | TEXT | 否 | 否 | 是 | 无 | 可选资料 |
| `funFacts` | TEXT | 否 | 否 | 是 | 无 | 可选趣闻 |

索引：`groupId`、`companyId`。

### 2.4 `tags`：标签定义

对应 Entity：`Tag`。

| 字段 | SQLite 类型 | 主键 | 外键 | 可为空 | 默认值 | 说明 |
|---|---|---|---|---|---|---|
| `id` | INTEGER | 是 | 否 | 否 | 无（Kotlin 无默认值） | 标签 ID |
| `name` | TEXT | 否 | 否 | 否 | 无 | 标签名；导入校验要求全表不重复 |
| `emoji` | TEXT | 否 | 否 | 是 | 无 | 可选标签图标 |
| `category` | TEXT | 否 | 否 | 否 | 无 | 标签分类；由导入校验要求非空 |

索引：无额外索引。

### 2.5 `artist_tags`：艺人与标签的连接表

对应 Entity：`ArtistTag`。

| 字段 | SQLite 类型 | 主键 | 外键 | 可为空 | 默认值 | 说明 |
|---|---|---|---|---|---|---|
| `id` | INTEGER | 是 | 否 | 否 | SQL 无默认值；Kotlin 构造器默认 `0`，用于自增插入 | 关系记录 ID |
| `artistId` | INTEGER | 否 | 是，`artists.id` | 否 | 无 | 删除艺人时 CASCADE 删除关系 |
| `tagId` | INTEGER | 否 | 是，`tags.id` | 否 | 无 | 删除标签时 CASCADE 删除关系 |

索引/约束：`artistId`、`tagId` 单列索引；`artistId, tagId` 唯一复合索引，禁止同一艺人重复关联同一标签。两个外键均为 `ON DELETE CASCADE`，`ON UPDATE NO ACTION`。

### 2.6 `database_info`：资料库元信息

对应 Entity：`DatabaseInfo`。

| 字段 | SQLite 类型 | 主键 | 外键 | 可为空 | 默认值 | 说明 |
|---|---|---|---|---|---|---|
| `id` | INTEGER | 是 | 否 | 否 | SQL 无默认值；Kotlin 构造器默认 `1` | 实际按单行元信息使用，DAO 固定查询 `id = 1` |
| `databaseVersion` | INTEGER | 否 | 否 | 否 | 无 | asset/JSON 资料版本，不等于 Room schema 版本 |
| `lastUpdateDate` | TEXT | 否 | 否 | 否 | 无 | 资料更新日期字符串 |

索引：无额外索引。代码没有数据库层面的单行约束，但正常流程只写入 `id = 1`。

### 2.7 `favorites`：收藏

对应 Entity：`Favorite`。

| 字段 | SQLite 类型 | 主键 | 外键 | 可为空 | 默认值 | 说明 |
|---|---|---|---|---|---|---|
| `id` | INTEGER | 是，自增 | 否 | 否 | SQL 无默认值；Kotlin 构造器默认 `0`，由 SQLite AUTOINCREMENT 生成 | 收藏记录 ID |
| `targetId` | INTEGER | 否 | 否 | 否 | 无 | 目标实体 ID |
| `targetType` | TEXT | 否 | 否 | 否 | 无 | 多态目标类型，当前使用 `artist`、`group`、`company` |
| `createdTime` | INTEGER | 否 | 否 | 否 | 无 | Unix epoch 毫秒时间戳，用于倒序展示 |

索引/约束：`targetId, targetType` 唯一复合索引。`targetId` 没有外键，目标实体由 `targetType` 解释；导入后由 `deleteInvalidFavorites()` 清理失效收藏。

## 3. 表间关联关系

```mermaid
erDiagram
    COMPANIES ||--o{ GROUPS : "逻辑 companyId"
    COMPANIES ||--o{ ARTISTS : "逻辑 companyId"
    GROUPS o|--o{ ARTISTS : "逻辑 groupId，可为空"
    ARTISTS ||--o{ ARTIST_TAGS : "真实 FK CASCADE"
    TAGS ||--o{ ARTIST_TAGS : "真实 FK CASCADE"
    ARTISTS ||..o{ FAVORITES : "多态 targetType=artist"
    GROUPS ||..o{ FAVORITES : "多态 targetType=group"
    COMPANIES ||..o{ FAVORITES : "多态 targetType=company"
```

- 公司与组合：一对多，`groups.companyId` 指向公司的业务 ID；Entity 未声明 `ForeignKey`，所以 SQLite 不会自动阻止孤儿组合。
- 公司与艺人：一对多，`artists.companyId` 是逻辑引用。它表示艺人的所属公司，即使艺人是 Solo 也必须有公司。
- 组合与艺人：一对多，`artists.groupId` 可为空。非空时表示组合成员；为空时可作为 Solo 艺人展示。SQLite 没有 FK，导入校验器会检查引用存在以及艺人与组合的 `companyId` 一致。
- 艺人与标签：多对多，通过 `artist_tags` 拆分为两个一对多关系。该连接表是唯一一个同时声明了两个真实 SQLite 外键的业务关联表。
- 收藏：逻辑上的多态关联，不是 SQLite 外键。`targetType + targetId` 标识一个公司、组合或艺人目标；表级唯一索引保证同一目标不会有重复收藏。
- 当前没有专辑、歌曲、发行事件或“组合-成员-专辑-事件”相关表和代码实体；如果后续加入这些实体，不能假设它们已经存在于当前 schema。

## 4. Entity / DAO 结构

### 4.1 Entity 与数据库文件

所有 Entity 都在 `app/src/main/java/com/kpoplibrary/data/Entities.kt`：

| 表 | Entity | 备注 |
|---|---|---|
| `companies` | `Company` | `id` 手动提供，不自增 |
| `groups` | `Group` | `type: GroupType` 由 `Converters` 存为 TEXT |
| `artists` | `Artist` | `groupId` 以及 9 个扩展字段可为空 |
| `tags` | `Tag` | `emoji` 可为空 |
| `artist_tags` | `ArtistTag` | `id` 自增；`artistId/tagId` 为真实 FK |
| `database_info` | `DatabaseInfo` | 约定只保存 `id = 1` |
| `favorites` | `Favorite` | `id` 自增；多态目标无 FK |

数据库入口、TypeConverter、Migration 和 Room 数据库单例在 `app/src/main/java/com/kpoplibrary/data/LibraryDatabase.kt`；数据库单例通过 `LibraryDatabase.get(context)` 创建。

### 4.2 DAO

DAO 接口在 `app/src/main/java/com/kpoplibrary/data/Daos.kt`，接口名为 `LibraryDao`。Room 根据注解生成实现。

主要查询方法：

- 搜索：`searchArtists()`、`searchGroups()`、`searchCompanies()`；按名称/韩文名称匹配，最多返回 30 条。
- 详情：`artist()`、`group()`、`company()`、`tag()`。
- 标签关系：`tags()`、`artistTags(artistId)`、`artistsByTag(tagId)`、`tagByName()`、`nextTagId()`。
- 层级浏览：`members(groupId)`、`companyGroups(companyId)`、`companyCategoryCounts(companyId)`、`groupsByGeneration()`。
- 分页：`pagedCompanies()`、`pagedGroups(companyId, type)`、`pagedSoloArtists(companyId)`，返回 `PagingSource`；`LibraryRepository` 再包装成 `Pager`。
- 随机发现：`groupCount()`、`artistCount()`、`companyCount()` 以及按 offset 取记录的 `groupAtOffset()`、`artistAtOffset()`、`companyAtOffset()`。
- 数据库信息与导出：`databaseInfo()`、`databaseInfoValue()`、`allCompanies()`、`allGroups()`、`allArtists()`、`allTags()`、`allArtistTags()`。
- 收藏：`isFavorite()`、`favorites(targetType)`、`insertFavorite()`、`removeFavorite()`。
- 批量写入/删除：各实体的 `insert...()`，以及 `deleteAllArtistTags()`、`deleteAllArtists()`、`deleteAllGroups()`、`deleteAllCompanies()`、`deleteAllTags()`、`deleteDatabaseInfo()`、`deleteArtistTagsForArtists()`、`deleteInvalidFavorites()`。

`LibraryRepository.kt` 是 DAO 的薄封装，不拥有独立存储。收藏写入由 `LibraryViewModel` 的互斥逻辑串行化；Repository 本身负责调用 DAO、创建 Paging、随机目标选择和 50/40/10 的组合/艺人/公司权重。

## 5. 数据库编写、分发、迁移与录入流程

### 5.1 数据如何构建

- 表结构使用 Room 注解：`@Entity`、`@PrimaryKey`、`@Dao`、`@Query`、`@Insert`、`@Database`。
- 查询 SQL 写在 `LibraryDao` 的 `@Query` 中；不是手写 SQLiteOpenHelper，也不是运行时拼接建表 SQL。
- Room/KSP 根据 Entity 和 DAO 生成数据库实现代码。
- `GroupType` 不以整数序号保存，而是经 `Converters` 保存其枚举名字符串。
- 迁移 SQL 是 `LibraryDatabase.kt` 中明确写出的 `db.execSQL(...)`。

### 5.2 离线数据打包与首次启动

预置数据文件是 `app/src/main/assets/kpop_data.json`，不是预置 SQLite `.db` 文件。流程如下：

1. `KPopLibraryApp.onCreate()` 调用 `LibraryDatabase.get(this)` 创建/打开 `kpop_library.db`。
2. 在 `Dispatchers.IO` 中读取 `database_info` 和 `DatabaseSourcePreferences` 的 `database_settings/custom_database` 标记。
3. 当数据库没有元信息，或当前不是用户自定义数据库时，读取 asset JSON；如果已有 `databaseVersion` 大于等于 seed 版本，则不重导。
4. `DatabaseSeedLoader.load(assets)` 解析公司、组合、艺人和元信息；当前推荐的标签维护格式是 `artists[*].tags`。
5. 在一个 `database.withTransaction {}` 中按公司 → 组合 → 艺人 → 标签 → 艺人标签关系 → 元信息写入。
6. `artists[*].tags` 会被 trim、去重，并投影为 `Tag` + `ArtistTag`。不存在的标签会创建为 `category = "general"`、`emoji = null`。
7. 为兼容旧 JSON，Loader 仍接受顶层 `tags` 和 `artistTags`；新的 JSON 不必维护顶层关系数组。

用户确认导入自定义 JSON 后，`DatabaseSourcePreferences` 会记录 custom 状态；后续启动不会用 asset seed 覆盖它。修改 asset seed 后，已有安装通常需要清除应用数据或卸载重装才能测试全新 seed。

### 5.3 Room Migration

当前注册：`addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)`。

| 迁移 | 内容 |
|---|---|
| 1 → 2 | 创建 `favorites` 表：自增 `id`、`targetId`、`targetType`、`createdTime`；创建 `targetId, targetType` 唯一索引。 |
| 2 → 3 | 为 `groups` 添加 `companyId` 索引和 `(companyId, type)` 复合索引；为 `artists` 添加 `groupId`、`companyId` 索引。没有改变字段。 |
| 3 → 4 | 给 `artists` 添加 9 个可空 TEXT 字段：`chineseName`、`nationality`、`mbti`、`emoji`、`position`、`favoriteFood`、`favoriteColor`、`animalSymbol`、`funFacts`；创建 `tags`；创建带 Artist/Tag CASCADE 外键的 `artist_tags`；创建关系单列索引和 `(artistId, tagId)` 唯一索引。 |

当前仓库保存了 Room 导出的 `2.json`、`3.json`、`4.json`；没有 `1.json`。1→2 的迁移内容以源码中的 Migration 定义为准。

### 5.4 新增或更新 K-pop 组合的具体流程

推荐修改 `app/src/main/assets/kpop_data.json`，而不是直接改 SQLite 或在 UI 中写 SQL：

1. 确认并分配全局唯一、正数的公司/组合/艺人/标签 ID；不要复用已有 ID。
2. 如果是新公司，先在 `companies` 增加公司记录；组合的 `companyId` 必须引用它。
3. 在 `groups` 增加组合记录，`type` 只能是 `BOY`、`GIRL`、`MIXED`，并补齐所有非空字段。
4. 如果需要成员，在 `artists` 增加艺人记录：`groupId` 指向组合，`companyId` 必须与组合所属公司一致。Solo 艺人的 `groupId` 写 `null`，但 `companyId` 仍必须有效。
5. 如果要添加标签，在对应 `artists[*].tags` 中写标签名；不要把标签数组当成 `Artist` 数据库字段。启动 seed 导入会按名称复用或创建 `Tag`，再生成 `ArtistTag`。
6. 更新根对象的 `databaseVersion` 和 `lastUpdateDate`。只有 seed 版本高于当前 `database_info.databaseVersion` 时，非 custom 数据库才会重导。
7. 清除应用数据/卸载重装后测试首次导入；如果设备已有 custom JSON，asset 更新不会覆盖它。
8. 若通过应用内导入，则准备完整 JSON 快照并走“选择文件 → 严格校验 → 数量预览 → 用户确认 → Room 全量替换”流程。导入不是增量合并。

导入校验会检查：必需字段、正数且唯一 ID、公司/组合/艺人引用、艺人与组合的公司一致性、标签名唯一性、ArtistTag 的引用有效性和 `(artistId, tagId)` 关系不重复。导入事务失败会回滚。

## 6. 已知设计取舍或坑点

- **逻辑 FK 与真实 FK 不一致**：`Group.companyId`、`Artist.companyId`、`Artist.groupId` 和收藏的多态目标都没有 SQLite 外键。其完整性依赖 JSON 导入校验和调用顺序；直接写 DAO/SQLite 时可能产生孤儿记录。
- **标签是规范化关系**：数据库不在 `artists` 表保存标签数组；JSON 的 `artists[*].tags` 只是人工维护格式，边界层会转换成 `Tag`/`ArtistTag`。修改实体时不要把它重新塞回 Artist。
- **收藏使用多态字符串**：`favorites.targetType` 没有 enum 或 CHECK 约束，拼写错误不会被 SQLite 阻止。当前代码只按 `artist`、`group`、`company` 三种值连接和清理。
- **收藏没有实体 FK**：替换资料数据后收藏表不会自动级联清理；导入流程显式调用 `deleteInvalidFavorites()`，只删除指向不存在实体的收藏。
- **导入是全量替换**：导入会删除全部艺人标签、艺人、组合、公司、标签和数据库元信息，再按依赖顺序写入；它不是 merge。仍存在的收藏会保留，失效收藏才被删除。
- **asset seed 更新不是全量替换**：`KPopLibraryApp` 的启动导入使用 `REPLACE` 插入当前 seed，但不会清理 seed 中已经删除的公司、组合、艺人或标签；因此若要得到严格镜像，应使用清除应用数据后的首次导入，或走应用内 JSON 全量导入。
- **标签 ID 生成依赖 MAX(id)+1**：seed 导入通过 `nextTagId()` 取最大 ID 加一；它在当前单事务流程中足够，但不应把多个并发标签写入流程当成安全的通用 ID 生成器。
- **部分查询未充分索引**：公司、组合、艺人的关系列有索引，标签 `name` 没有索引；搜索使用 `LIKE '%' || query || '%'` 前缀通配，数据规模变大后可能无法有效利用普通索引。当前数据规模和 Wear 设备场景下采用了简单查询。
- **日期与自由文本都是 TEXT**：`birthday`、`debutDate`、`lastUpdateDate` 没有 SQLite 日期类型或格式约束；排序/比较依赖字符串格式，源码没有定义统一日期解析器。
- **扩展资料允许 NULL**：Artist 扩展字段缺失时存 `NULL`，UI 应按空值隐藏对应信息；不要用空字符串替代 NULL，除非同时确认数据契约和显示逻辑。
- **SQLite 空间/导入限制**：应用内 JSON 导入限制为 5,000,000 个字符，错误提示按 5 MB 表述；导出会把整库实体和关系读入内存后编码，不适合未经评估的大型数据库。
- **元信息是约定单行而非硬约束**：`database_info` 没有 CHECK 或触发器保证只有一行；DAO 和初始化代码通过固定 `id = 1` 实现单行语义。
- **Room schema 版本和资料版本独立**：新增数据通常只需提高 JSON 的 `databaseVersion`；改变表结构则必须增加 Room schema 版本、写 Migration 并更新 `app/schemas`。不能只提高其中一个来替代另一个。
