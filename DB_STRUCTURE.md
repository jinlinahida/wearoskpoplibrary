# 数据库结构交接文档

本文只描述本项目的本地数据库设计、数据导入/更新方式和数据库相关约束，供未接触过项目的 AI 编程助手直接使用。内容以当前源码和 `app/schemas/com.kpoplibrary.data.LibraryDatabase/10.json` 为准。

## 1. 数据库类型与版本

- 数据库：Android Room 2.6.1，底层为 SQLite。
- 数据库文件名：`kpop_library.db`。
- Room schema 版本为 `10`，定义在 `app/src/main/java/com/kpoplibrary/data/LibraryDatabase.kt` 的 `@Database(..., version = 10)`。
- Room 使用 KSP 生成实现代码；业务代码只维护 Entity、DAO、TypeConverter 和 Migration。
- `GroupType` 通过 `Converters` 转换为 SQLite `TEXT`，存储值为 `BOY`、`GIRL`、`MIXED`。
- 数据库共有 13 张表，分别为 `companies`、`groups`、`artists`、`artist_aliases`、`tags`、`artist_tags`、`database_info`、`favorites`、`library_source`、`timeline_events`、`albums`、`album_groups`、`album_artists`。
- `database_info.databaseVersion` 是资料数据版本，不是 Room schema 版本；两者不要混用。

## 2. 完整表结构

类型按 SQLite 存储类型列出。默认值和可空约束以 Room 导出的 schema 为准。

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
| `representativeWorks` | TEXT | 否 | 否 | 否 | 无 | 作品名列表，由 `WorkTitleConverters` 读写（见 5.5） |
| `description` | TEXT | 否 | 否 | 否 | 无 | 组合描述 |
| `generationIntl` | TEXT | 否 | 否 | 否 | 空串 | 国际世代 |
| `careerStatus` | TEXT | 否 | 否 | 否 | ACTIVE | 活动状态 |
| `statusDate`、`statusNote` | TEXT | 否 | 否 | 是 | 无 | 状态日期及说明 |
| `fandomName1` 至 `fandomName4` | TEXT | 否 | 否 | 是 | 无 | 粉丝名 |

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
| `representativeWorks` | TEXT | 否 | 否 | 否 | 无 | 作品名列表，由 `WorkTitleConverters` 读写（见 5.5） |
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
| `memberStatus`、`lifeStatus` | TEXT | 否 | 否 | 否 | CURRENT、ALIVE | 成员及生命状态 |
| `statusDate`、`statusNote`、`sourceUrl` | TEXT | 否 | 否 | 是 | 无 | 状态日期、说明及来源 |
| `fandomName1` 至 `fandomName4` | TEXT | 否 | 否 | 是 | 无 | 粉丝名 |
| `birthName`、`zodiac`、`chineseZodiac` | TEXT | 否 | 否 | 是 | 无 | 本名、星座及生肖 |
| `height`、`weight`、`bloodType` | TEXT | 否 | 否 | 是 | 无 | 身高、体重及血型 |
| `favoriteFruit`、`favoriteSnack` | TEXT | 否 | 否 | 是 | 无 | 喜欢的水果和零食 |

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
| `isBias` | INTEGER | 否 | 否 | 否 | 0 | 艺人或团体是否为本命 |

`targetId, targetType` 有唯一复合索引，收藏通过目标类型和身份字段迁移。

### 2.8 `albums` 专辑与曲目

| 字段 | SQLite 类型 | 约束及含义 |
|---|---|---|
| `id` | INTEGER | 正数主键，应用端使用 64 位 `Long` |
| `title` | TEXT | 非空发行名称 |
| `releaseDate` | TEXT | 有效的 `YYYY-MM-DD` 日期 |
| `type` | TEXT | `ALBUM`、`EP` 或 `SINGLE` |
| `tracks` | TEXT | 按碟号和曲序排列的非空 JSON 字符串数组，保留重复曲目 |

### 2.9 `album_groups` 与 `album_artists` 发行归属

- `album_groups(groupId, albumId)` 使用两个非空 INTEGER 字段组成联合主键，分别引用 `groups.id` 和 `albums.id`。
- `album_artists(artistId, albumId)` 同理，分别引用 `artists.id` 和 `albums.id`。
- 两个表的外键均启用 `ON DELETE CASCADE`，另建 `albumId` 索引。联合主键可直接用于从资料页查找相关专辑。
- 曲目不单独建表。按位置读取曲名，标点、括号和不同位置的同名歌曲不会影响曲序。

### 2.10 别名、时间线与资料来源

- `artist_aliases` 按 `artistId` 关联艺人，记录别名、类别、语言、首选标志、核实情况、置信度和出处。删除艺人时级联删除别名。
- `timeline_events` 按 `ownerType` 和 `ownerId` 关联艺人或团体。每条事件包含 `dateText`、`sortKey`、`title`、`description` 和 `category`。
- `library_source` 保存单行 `id = 1` 和 `custom`。自定义库不自动导入新版预置资料。

## 3. 表间关联关系

```mermaid
erDiagram
    COMPANIES ||--o{ GROUPS : "逻辑 companyId"
    COMPANIES ||--o{ ARTISTS : "逻辑 companyId"
    GROUPS o|--o{ ARTISTS : "逻辑 groupId，可为空"
    ARTISTS ||--o{ ARTIST_TAGS : "真实 FK CASCADE"
    TAGS ||--o{ ARTIST_TAGS : "真实 FK CASCADE"
    GROUPS ||--o{ ALBUM_GROUPS : "FK CASCADE"
    ARTISTS ||--o{ ALBUM_ARTISTS : "FK CASCADE"
    ALBUMS ||--o{ ALBUM_GROUPS : "FK CASCADE"
    ALBUMS ||--o{ ALBUM_ARTISTS : "FK CASCADE"
    ARTISTS ||..o{ FAVORITES : "多态 targetType=artist"
    GROUPS ||..o{ FAVORITES : "多态 targetType=group"
    COMPANIES ||..o{ FAVORITES : "多态 targetType=company"
```

- 公司与组合：一对多，`groups.companyId` 指向公司的业务 ID；Entity 未声明 `ForeignKey`，所以 SQLite 不会自动阻止孤儿组合。
- 公司与艺人：一对多，`artists.companyId` 是逻辑引用。它表示艺人的所属公司，即使艺人是 Solo 也必须有公司。
- 一个组合可以关联多位艺人。`artists.groupId` 为空时可作为 Solo 艺人展示。导入时分别检查组合和公司引用。个人经纪公司可以与团体所属公司不同。
- 艺人与标签：多对多，通过 `artist_tags` 拆分为两个一对多关系。
- 收藏：逻辑上的多态关联，不是 SQLite 外键。`targetType + targetId` 标识一个公司、组合或艺人目标；表级唯一索引保证同一目标不会有重复收藏。
- 一张专辑可以关联多个团体或多位艺人。成员资料页通过所属团体读取共享发行，无需为每位成员复制专辑。

## 4. Entity / DAO 结构

### 4.1 Entity 与数据库文件

专辑实体在 `data/Albums.kt`，其他实体在 `data/Entities.kt`。

| 表 | Entity | 备注 |
|---|---|---|
| `companies` | `Company` | `id` 手动提供，不自增 |
| `groups` | `Group` | `type: GroupType` 由 `Converters` 存为 TEXT |
| `artists` | `Artist` | `groupId` 和部分扩展字段可为空 |
| `artist_aliases` | `ArtistAlias` | 艺人别名 |
| `timeline_events` | `TimelineEvent` | 艺人和团体时间线 |
| `library_source` | `LibrarySource` | 预置或自定义资料标志 |
| `tags` | `Tag` | `emoji` 可为空 |
| `artist_tags` | `ArtistTag` | `id` 自增；`artistId/tagId` 为真实 FK |
| `database_info` | `DatabaseInfo` | 约定只保存 `id = 1` |
| `favorites` | `Favorite` | `id` 自增；多态目标无 FK |
| `albums` | `Album` | `tracks` 由 `WorkTitleConverters` 读写 |
| `album_groups` | `AlbumGroup` | 团体发行归属 |
| `album_artists` | `AlbumArtist` | 个人发行归属 |

数据库入口、TypeConverter、Migration 和 Room 数据库单例在 `app/src/main/java/com/kpoplibrary/data/LibraryDatabase.kt`；数据库单例通过 `LibraryDatabase.get(context)` 创建。

### 4.2 DAO

DAO 接口在 `app/src/main/java/com/kpoplibrary/data/Daos.kt`，接口名为 `LibraryDao`。Room 根据注解生成实现。

主要查询方法：

- 搜索：`searchArtists()`、`searchGroups()`、`searchCompanies()`；按名称/韩文名称匹配，最多返回 30 条。
- 详情：`artist()`、`group()`、`company()`、`tag()`。
- `artistAlbums(artistId)` 与 `groupAlbums(groupId)` 读取相应发行，`album(id)` 读取单张专辑。
- 标签关系：`tags()`、`artistTags(artistId)`、`artistsByTag(tagId)`、`tagByName()`、`nextTagId()`。
- 层级浏览：`members(groupId)`、`companyGroups(companyId)`、`companyCategoryCounts(companyId)`、`groupsByGeneration()`。
- 分页：`pagedCompanies()`、`pagedGroups(companyId, type)`、`pagedSoloArtists(companyId)`，返回 `PagingSource`；`LibraryRepository` 再包装成 `Pager`。
- 随机发现：`groupCount()`、`artistCount()`、`companyCount()` 以及按 offset 取记录的 `groupAtOffset()`、`artistAtOffset()`、`companyAtOffset()`。
- 导出使用 `databaseInfoValue()`、`allCompanies()`、`allGroups()`、`allArtists()`、`allArtistAliases()`、`allTags()` 和 `allArtistTags()`。`albumEntries()` 将专辑和两张归属表拼回 JSON 中的发行记录。
- 收藏：`favorite()`、`favorites(targetType, kind)`、`setBias()`、`insertFavorite()`、`removeFavorite()`。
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

1. `KPopLibraryApp.onCreate()` 调用 `LibraryStartup.start()`，后台打开 `kpop_library.db`。
2. 读取 `database_info` 和 `library_source`，若首次升级缺少来源记录，沿用旧的 `database_settings/custom_database` 标记。
3. 已有自定义库时跳过更新。内置库先用 `JsonReader` 读取资源文件开头的 `databaseVersion`，已是最新版便跳过全文解析。
4. `DatabaseSeedLoader.loadSnapshot(assets)` 通过 `DatabaseJsonCodec` 解析公司、组合、艺人、专辑和元信息。当前推荐的标签维护格式是 `artists[*].tags`。
5. 在一个 `database.withTransaction {}` 中按公司 → 组合 → 艺人 → 专辑及归属 → 艺人别名 → 时间线 → 标签 → 艺人标签关系 → 元信息写入。
6. `artists[*].tags` 会被 trim、去重，并投影为 `Tag` + `ArtistTag`。不存在的标签会创建为 `category = "general"`、`emoji = null`。
7. 为兼容旧 JSON，Loader 仍接受顶层 `tags` 和 `artistTags`；新的 JSON 不必维护顶层关系数组。

用户确认导入自定义 JSON 后，资料和 `library_source.custom` 同事务写入。升级预置库时若需要移动或删除收藏，应用会等待用户确认。

### 5.3 Room Migration

`LibraryDatabase.get()` 已注册从版本 1 到版本 10 的全部逐级迁移。

| 迁移 | 内容 |
|---|---|
| 1 → 2 | 创建 `favorites` 表：自增 `id`、`targetId`、`targetType`、`createdTime`；创建 `targetId, targetType` 唯一索引。 |
| 2 → 3 | 为 `groups` 添加 `companyId` 索引和 `(companyId, type)` 复合索引；为 `artists` 添加 `groupId`、`companyId` 索引。没有改变字段。 |
| 3 → 4 | 给 `artists` 添加 9 个可空 TEXT 字段：`chineseName`、`nationality`、`mbti`、`emoji`、`position`、`favoriteFood`、`favoriteColor`、`animalSymbol`、`funFacts`；创建 `tags`；创建带 Artist/Tag CASCADE 外键的 `artist_tags`；创建关系单列索引和 `(artistId, tagId)` 唯一索引。 |
| 4 → 5 | 增加艺人别名表、国际世代及团体和艺人状态字段。 |
| 5 → 6 | 添加资料来源表 `library_source`。 |
| 6 → 7 | 增加收藏的本命标记，兼容没有资料来源表的早期专辑测试版。 |
| 7 → 8 | 为团体和艺人增加粉丝名字段。 |
| 8 → 9 | 新增艺人资料字段及时间线表。 |
| 9 → 10 | 创建专辑表、两张归属表和索引，保留原收藏、资料和作品名列。早期测试版已有的专辑继续保留。 |

当前仓库保存了 Room 导出的 `2.json` 至 `10.json`。1→2 的迁移内容以源码中的 Migration 定义为准。

### 5.4 新增或更新 K-pop 组合的具体流程

推荐修改 `app/src/main/assets/kpop_data.json`，而不是直接改 SQLite 或在 UI 中写 SQL：

1. 分配公司、组合、艺人、标签 ID，每个 ID 必须是正整数且在各自表内唯一。已有实体保留原 ID，以便匹配发行和收藏。
2. 如果是新公司，先在 `companies` 增加公司记录；组合的 `companyId` 必须引用它。
3. 在 `groups` 增加组合记录，`type` 只能是 `BOY`、`GIRL`、`MIXED`，并补齐所有非空字段。
4. 在 `artists` 增加成员记录，`groupId` 指向组合，`companyId` 指向艺人所属公司。Solo 艺人的 `groupId` 写 `null`，`companyId` 仍必须有效。按下一节补充专辑及曲目。
5. 如果要添加标签，在对应 `artists[*].tags` 中写标签名；不要把标签数组当成 `Artist` 数据库字段。启动 seed 导入会按名称复用或创建 `Tag`，再生成 `ArtistTag`。
6. 更新根对象的 `databaseVersion` 和 `lastUpdateDate`。只有 seed 版本高于当前 `database_info.databaseVersion` 时，非 custom 数据库才会重导。
7. 在空白模拟器上测试首次导入，并在已有资料的测试环境核对升级和收藏保留情况。自定义库会跳过内置资料更新。
8. 若通过应用内导入，则准备完整 JSON 快照并走“选择文件 → 严格校验 → 数量预览 → 用户确认 → Room 全量替换”流程。导入不是增量合并。

导入时会检查必需字段、ID、公司与组合引用、艺人引用、专辑归属、曲目和日期格式，以及标签名和关联记录的唯一性。导入事务失败会回滚。

### 5.5 录入专辑和曲目

预置资料 v30 的根对象含有可选的 `albums` 数组。每条记录提供唯一 ID、发行名、日期、类型、按序曲目，以及非空的 `groupIds` 或 `artistIds`。允许同时提供两组归属。每个 ID 在同一归属数组中只能出现一次，必须指向已录入的实体。导入会在替换本地数据库前检查这些规则。

```json
{
  "albums": [
    {
      "id": 1841828519,
      "groupIds": [1],
      "title": "FOCUS",
      "releaseDate": "2025-10-20",
      "type": "EP",
      "tracks": ["FOCUS", "Apple Pie", "Pretty Please", "Flutter", "Blue Moon"]
    }
  ]
}
```

成员页先列个人发行，再列团体发行。同一专辑只出现一次。已离团或已故的成员如有 `statusDate`，团体发行仅展示到该日期，比较精度与所录年份、年月或日一致。团体署名只说明专辑的归属，不代表每位成员参与了每首歌。

内置封面通过专辑 ID 和标题关联，JSON 导入导出只传输文字资料。图库更新方法见 [专辑目录维护](docs/album-catalog.md)。

### 5.6 未归类歌曲与旧库兼容

可在 `groups[*]` 或 `artists[*]` 中用 `works` 数组保留旧歌单。歌名里的逗号、顿号和分号都属于歌名。与已收录曲目未匹配的名称列在专辑目录末尾。只有歌名的旧库预览前三首，更多歌曲可点「查看全部」。

```json
{
  "works": ["T.O.P (Twinkling of Paradise)", "Hey, Come On!", "Wild Eyes"]
}
```

- 有独立歌单的艺人直接使用自己的数组。无独立条目时，只有 `memberStatus = CURRENT` 且 `lifeStatus = ALIVE` 的成员会引用 `groupId` 对应的团体歌单。退团和已故成员应单独维护参与时期的曲目。无可展示的曲目时隐藏卡片。
- 导入会去掉首尾空白、空项和完全相同的重复曲名，把单个数组元素内的换行替换为空格。旧 JSON 仍可用 `representativeWorks` 文本。新旧字段同时存在时以 `works` 数组为准，包括空数组。
- 沿用 Room v5 的 `representativeWorks` 列，类型为 `TEXT`，空列表存空串，新列表存 JSON 数组文本。转换器可直接读取旧版逗号分隔的文本。旧格式对歌名内的分隔符有歧义，新增曲目请使用数组。
- 导出同时提供 `works` 数组和供旧客户端读取的 `representativeWorks` 文本。引用团体的成员在数组中保留空列表，兼容文本中写入对应的团体歌名。

## 6. 已知设计取舍或坑点

- **逻辑 FK 与真实 FK 不一致**：`Group.companyId`、`Artist.companyId`、`Artist.groupId` 和收藏的多态目标都没有 SQLite 外键。其完整性依赖 JSON 导入校验和调用顺序；直接写 DAO/SQLite 时可能产生孤儿记录。
- **标签是规范化关系**：数据库不在 `artists` 表保存标签数组；JSON 的 `artists[*].tags` 只是人工维护格式，边界层会转换成 `Tag`/`ArtistTag`。修改实体时不要把它重新塞回 Artist。
- **收藏使用多态字符串**：`favorites.targetType` 没有 enum 或 CHECK 约束，拼写错误不会被 SQLite 阻止。当前代码只按 `artist`、`group`、`company` 三种值连接和清理。
- **收藏没有实体 FK**。艺人按名称、韩文名和生日匹配，团体按名称、韩文名和出道日匹配，公司按名称匹配。缺少唯一匹配时需要确认才能移除收藏。
- **导入是全量替换**。校验通过后，事务内替换资料、时间线、专辑和归属，按迁移预览恢复收藏及本命标记。
- **预置库升级**使用 `DatabaseTransferManager.syncBundledSeedIfNeeded`，已有自定义库不会自动替换。
- 解析艺人的内嵌标签时，`DatabaseJsonCodec` 先按标签名复用已有 ID。新标签从当前 JSON 顶层标签最大 ID 加一开始分配。
- **部分查询未充分索引**：公司、组合、艺人的关系列有索引，标签 `name` 没有索引；搜索使用 `LIKE '%' || query || '%'` 前缀通配，数据规模变大后可能无法有效利用普通索引。当前数据规模和 Wear 设备场景下采用了简单查询。
- **日期与自由文本都是 TEXT**：`birthday`、`debutDate`、`lastUpdateDate` 没有 SQLite 日期类型或格式约束；排序/比较依赖字符串格式，源码没有定义统一日期解析器。
- **扩展资料允许 NULL**：Artist 扩展字段缺失时存 `NULL`，UI 应按空值隐藏对应信息；不要用空字符串替代 NULL，除非同时确认数据契约和显示逻辑。
- **SQLite 空间/导入限制**：应用内 JSON 导入限制为 5,000,000 个字符，错误提示按 5 MB 表述；导出会把整库实体和关系读入内存后编码，不适合未经评估的大型数据库。
- **元信息是约定单行而非硬约束**：`database_info` 没有 CHECK 或触发器保证只有一行；DAO 和初始化代码通过固定 `id = 1` 实现单行语义。
- **Room schema 版本和资料版本独立**：新增数据通常只需提高 JSON 的 `databaseVersion`；改变表结构则必须增加 Room schema 版本、写 Migration 并更新 `app/schemas`。不能只提高其中一个来替代另一个。
