package com.kpoplibrary.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.InputStreamReader

data class DatabaseSnapshot(
    val databaseInfo: DatabaseInfo,
    val companies: List<Company>,
    val groups: List<Group>,
    val artists: List<Artist>,
    val artistAliases: List<ArtistAlias> = emptyList(),
    val tags: List<Tag>,
    val artistTags: List<ArtistTag>
)

data class DatabaseImportCounts(
    val companies: Int,
    val groups: Int,
    val artists: Int,
    val artistAliases: Int,
    val tags: Int,
    val artistTags: Int
)

class DatabaseImportException(message: String, cause: Throwable? = null) :
    IllegalArgumentException(message, cause)

object DatabaseSnapshotValidator {
    fun validate(snapshot: DatabaseSnapshot) {
        if (snapshot.databaseInfo.databaseVersion <= 0) {
            invalid("databaseVersion 必须大于 0")
        }
        if (snapshot.databaseInfo.lastUpdateDate.isBlank()) {
            invalid("lastUpdateDate 不能为空")
        }

        requireUniquePositiveIds("Company", snapshot.companies.map(Company::id))
        requireUniquePositiveIds("Group", snapshot.groups.map(Group::id))
        requireUniquePositiveIds("Artist", snapshot.artists.map(Artist::id))
        requireUniquePositiveIds("Tag", snapshot.tags.map(Tag::id))
        requireUniquePositiveIds("ArtistTag", snapshot.artistTags.map(ArtistTag::id))

        snapshot.companies.forEach {
            if (it.name.isBlank()) invalid("Company ${it.id} 的 name 不能为空")
        }
        snapshot.groups.forEach {
            if (it.name.isBlank()) invalid("Group ${it.id} 的 name 不能为空")
        }
        snapshot.artists.forEach {
            if (it.name.isBlank()) invalid("Artist ${it.id} 的 name 不能为空")
        }
        snapshot.artistAliases.forEach {
            if (it.artistId <= 0) invalid("ArtistAlias 的 artistId 必须大于 0")
            if (it.name.isBlank()) invalid("ArtistAlias 的 name 不能为空")
        }
        snapshot.tags.forEach {
            if (it.name.isBlank()) invalid("Tag ${it.id} 的 name 不能为空")
            if (it.category.isBlank()) invalid("Tag ${it.id} 的 category 不能为空")
        }

        val companyIds = snapshot.companies.mapTo(hashSetOf(), Company::id)
        val groupsById = snapshot.groups.associateBy(Group::id)
        val artistIds = snapshot.artists.mapTo(hashSetOf(), Artist::id)
        val tagIds = snapshot.tags.mapTo(hashSetOf(), Tag::id)

        snapshot.groups.forEach { group ->
            if (group.companyId !in companyIds) {
                invalid("Group ${group.id} 引用了不存在的 Company ${group.companyId}")
            }
        }
        snapshot.artists.forEach { artist ->
            if (artist.companyId !in companyIds) {
                invalid("Artist ${artist.id} 引用了不存在的 Company ${artist.companyId}")
            }
            artist.groupId?.let { groupId ->
                groupsById[groupId]
                    ?: invalid("Artist ${artist.id} 引用了不存在的 Group $groupId")
            }
        }

        val tagNames = hashSetOf<String>()
        snapshot.tags.forEach { tag ->
            if (!tagNames.add(tag.name)) invalid("Tag name 重复：${tag.name}")
        }
        val relations = hashSetOf<Pair<Long, Long>>()
        snapshot.artistTags.forEach { relation ->
            if (relation.artistId !in artistIds) {
                invalid("ArtistTag ${relation.id} 引用了不存在的 Artist ${relation.artistId}")
            }
            if (relation.tagId !in tagIds) {
                invalid("ArtistTag ${relation.id} 引用了不存在的 Tag ${relation.tagId}")
            }
            if (!relations.add(relation.artistId to relation.tagId)) {
                invalid("ArtistTag 关系重复：Artist ${relation.artistId} / Tag ${relation.tagId}")
            }
        }

        val aliasKeys = hashSetOf<Pair<Long, String>>()
        snapshot.artistAliases.forEach { alias ->
            if (alias.artistId !in artistIds) {
                invalid("ArtistAlias 引用了不存在的 Artist ${alias.artistId}")
            }
            if (!aliasKeys.add(alias.artistId to alias.name)) {
                invalid("ArtistAlias 重复：Artist ${alias.artistId} / ${alias.name}")
            }
        }
    }

    private fun requireUniquePositiveIds(type: String, ids: List<Long>) {
        val seen = hashSetOf<Long>()
        ids.forEach { id ->
            if (id <= 0) invalid("$type id 必须大于 0：$id")
            if (!seen.add(id)) invalid("$type id 重复：$id")
        }
    }

    private fun invalid(message: String): Nothing = throw DatabaseImportException(message)
}

object DatabaseJsonCodec {
    fun decode(text: String): DatabaseSnapshot {
        val root = try {
            val tokener = JSONTokener(text)
            val value = tokener.nextValue()
            if (value !is JSONObject) invalid("JSON 根节点必须是对象")
            if (tokener.nextClean() != 0.toChar()) invalid("JSON 根对象后存在多余内容")
            value
        } catch (error: JSONException) {
            throw DatabaseImportException("JSON 格式不合法：${error.message}", error)
        }

        try {
            val companies = root.requiredArray("companies", "根对象").mapObjects("Company") { item, path ->
                Company(
                    id = item.requiredLong("id", path),
                    name = item.requiredString("name", path),
                    description = item.optionalString("description", path)
                )
            }
            val groups = root.requiredArray("groups", "根对象").mapObjects("Group") { item, path ->
                val rawType = item.requiredString("type", path)
                val type = try {
                    GroupType.valueOf(rawType)
                } catch (_: IllegalArgumentException) {
                    invalid("$path.type 无效：$rawType")
                }
                val debutDate = item.optionalString("debutDate", path)
                Group(
                    id = item.requiredLong("id", path),
                    name = item.requiredString("name", path),
                    koreanName = item.optionalString("koreanName", path),
                    type = type,
                    companyId = item.requiredLong("companyId", path),
                    debutDate = debutDate,
                    generation = item.optionalString("generation", path),
                    generationIntl = item.optionalString("generationIntl", path)
                        .takeIf { it.isNotBlank() }
                        ?: DatabaseSeedLoader.deriveIntlGeneration(debutDate),
                    representativeWorks = item.optionalString("representativeWorks", path),
                    description = item.optionalString("description", path),
                    careerStatus = item.optionalString("careerStatus", path).ifBlank { "ACTIVE" },
                    statusDate = item.optionalNullableString("statusDate", path),
                    statusNote = item.optionalNullableString("statusNote", path)
                )
            }
            val embeddedTagNames = linkedMapOf<Long, List<String>>()
            val artists = root.requiredArray("artists", "根对象").mapObjects("Artist") { item, path ->
                val artistId = item.requiredLong("id", path)
                embeddedTagNames[artistId] = item.optionalStringArray("tags", path)
                Artist(
                    id = artistId,
                    name = item.requiredString("name", path),
                    koreanName = item.optionalString("koreanName", path),
                    birthday = item.optionalString("birthday", path),
                    debutDate = item.optionalString("debutDate", path),
                    groupId = item.optionalLong("groupId", path),
                    companyId = item.requiredLong("companyId", path),
                    representativeWorks = item.optionalString("representativeWorks", path),
                    description = item.optionalString("description", path),
                    chineseName = item.optionalNullableString("chineseName", path),
                    nationality = item.optionalNullableString("nationality", path),
                    mbti = item.optionalNullableString("mbti", path),
                    emoji = item.optionalNullableString("emoji", path),
                    position = item.optionalNullableString("position", path),
                    favoriteFood = item.optionalNullableString("favoriteFood", path),
                    favoriteColor = item.optionalNullableString("favoriteColor", path),
                    animalSymbol = item.optionalNullableString("animalSymbol", path),
                    funFacts = item.optionalNullableString("funFacts", path),
                    memberStatus = item.optionalString("memberStatus", path).ifBlank { "CURRENT" },
                    lifeStatus = item.optionalString("lifeStatus", path).ifBlank { "ALIVE" },
                    statusDate = item.optionalNullableString("statusDate", path),
                    statusNote = item.optionalNullableString("statusNote", path),
                    sourceUrl = item.optionalNullableString("sourceUrl", path)
                )
            }

            val tags = root.optJSONArray("tags")?.mapObjects("Tag") { item, path ->
                Tag(
                    id = item.requiredLong("id", path),
                    name = item.requiredString("name", path),
                    emoji = item.optionalNullableString("emoji", path),
                    category = item.optionalString("category", path).ifBlank { "general" }
                )
            }?.toMutableList() ?: mutableListOf()
            val topLevelRelations = root.optJSONArray("artistTags")?.mapObjects("ArtistTag") { item, path ->
                ArtistTag(
                    id = item.requiredLong("id", path),
                    artistId = item.requiredLong("artistId", path),
                    tagId = item.requiredLong("tagId", path)
                )
            }?.toMutableList() ?: mutableListOf()

            val tagIdsByName = tags.associate { it.name to it.id }.toMutableMap()
            var nextTagId = (tags.maxOfOrNull(Tag::id) ?: 0) + 1
            var nextRelationId = (topLevelRelations.maxOfOrNull(ArtistTag::id) ?: 0) + 1
            val knownRelations = topLevelRelations.mapTo(hashSetOf()) { it.artistId to it.tagId }
            embeddedTagNames.forEach { (artistId, names) ->
                names.forEach { name ->
                    val tagId = tagIdsByName.getOrPut(name) {
                        val id = nextTagId++
                        tags += Tag(id = id, name = name, emoji = null, category = "general")
                        id
                    }
                    if (knownRelations.add(artistId to tagId)) {
                        topLevelRelations += ArtistTag(
                            id = nextRelationId++,
                            artistId = artistId,
                            tagId = tagId
                        )
                    }
                }
            }

            val artistAliases = root.optJSONArray("artistAliases")?.mapObjects("ArtistAlias") { item, path ->
                ArtistAlias(
                    id = 0,
                    artistId = item.requiredLong("artistId", path),
                    name = item.requiredString("name", path).trim(),
                    kind = item.optionalString("kind", path).ifBlank { "FAN_TRANSLIT" },
                    language = item.optionalString("language", path).ifBlank { "zh" },
                    isPrimary = item.optionalBoolean("isPrimary", path) ?: false,
                    verified = item.optionalBoolean("verified", path) ?: true,
                    confidence = item.optionalString("confidence", path).ifBlank { "MEDIUM" },
                    source = item.optionalNullableString("source", path)
                )
            }?.toMutableList() ?: mutableListOf()

            val snapshot = DatabaseSnapshot(
                databaseInfo = DatabaseInfo(
                    databaseVersion = root.requiredInt("databaseVersion", "根对象"),
                    lastUpdateDate = root.requiredString("lastUpdateDate", "根对象")
                ),
                companies = companies,
                groups = groups,
                artists = artists,
                artistAliases = artistAliases,
                tags = tags,
                artistTags = topLevelRelations
            )
            DatabaseSnapshotValidator.validate(snapshot)
            return snapshot
        } catch (error: DatabaseImportException) {
            throw error
        } catch (error: JSONException) {
            throw DatabaseImportException("JSON 字段格式不合法：${error.message}", error)
        }
    }

    fun encode(snapshot: DatabaseSnapshot): String {
        DatabaseSnapshotValidator.validate(snapshot)
        return JSONObject().apply {
            put("databaseVersion", snapshot.databaseInfo.databaseVersion)
            put("lastUpdateDate", snapshot.databaseInfo.lastUpdateDate)
            put("companies", JSONArray().apply {
                snapshot.companies.forEach { company ->
                    put(JSONObject().apply {
                        put("id", company.id)
                        put("name", company.name)
                        put("description", company.description)
                    })
                }
            })
            put("groups", JSONArray().apply {
                snapshot.groups.forEach { group ->
                    put(JSONObject().apply {
                        put("id", group.id)
                        put("name", group.name)
                        put("koreanName", group.koreanName)
                        put("type", group.type.name)
                        put("companyId", group.companyId)
                        put("debutDate", group.debutDate)
                        put("generation", group.generation)
                        put("generationIntl", group.generationIntl)
                        put("representativeWorks", group.representativeWorks)
                        put("description", group.description)
                        put("careerStatus", group.careerStatus)
                        putNullable("statusDate", group.statusDate)
                        putNullable("statusNote", group.statusNote)
                    })
                }
            })
            put("artists", JSONArray().apply {
                snapshot.artists.forEach { artist ->
                    put(JSONObject().apply {
                        put("id", artist.id)
                        put("name", artist.name)
                        putNullable("chineseName", artist.chineseName)
                        put("koreanName", artist.koreanName)
                        putNullable("nationality", artist.nationality)
                        putNullable("mbti", artist.mbti)
                        putNullable("emoji", artist.emoji)
                        putNullable("position", artist.position)
                        putNullable("favoriteFood", artist.favoriteFood)
                        putNullable("favoriteColor", artist.favoriteColor)
                        putNullable("animalSymbol", artist.animalSymbol)
                        putNullable("funFacts", artist.funFacts)
                        put("birthday", artist.birthday)
                        put("debutDate", artist.debutDate)
                        putNullable("groupId", artist.groupId)
                        put("companyId", artist.companyId)
                        put("representativeWorks", artist.representativeWorks)
                        put("description", artist.description)
                        put("memberStatus", artist.memberStatus)
                        put("lifeStatus", artist.lifeStatus)
                        putNullable("statusDate", artist.statusDate)
                        putNullable("statusNote", artist.statusNote)
                        putNullable("sourceUrl", artist.sourceUrl)
                    })
                }
            })
            put("artistAliases", JSONArray().apply {
                snapshot.artistAliases.forEach { alias ->
                    put(JSONObject().apply {
                        put("artistId", alias.artistId)
                        put("name", alias.name)
                        put("kind", alias.kind)
                        put("language", alias.language)
                        put("isPrimary", alias.isPrimary)
                        put("verified", alias.verified)
                        put("confidence", alias.confidence)
                        putNullable("source", alias.source)
                    })
                }
            })
            put("tags", JSONArray().apply {
                snapshot.tags.forEach { tag ->
                    put(JSONObject().apply {
                        put("id", tag.id)
                        put("name", tag.name)
                        putNullable("emoji", tag.emoji)
                        put("category", tag.category)
                    })
                }
            })
            put("artistTags", JSONArray().apply {
                snapshot.artistTags.forEach { relation ->
                    put(JSONObject().apply {
                        put("id", relation.id)
                        put("artistId", relation.artistId)
                        put("tagId", relation.tagId)
                    })
                }
            })
        }.toString(2)
    }

    private fun JSONObject.requiredArray(key: String, path: String): JSONArray {
        if (!has(key)) invalid("$path 缺少必需字段 $key")
        return optJSONArray(key) ?: invalid("$path.$key 必须是数组")
    }

    private fun JSONObject.requiredString(key: String, path: String): String {
        if (!has(key)) invalid("$path 缺少必需字段 $key")
        val value = get(key)
        if (value !is String) invalid("$path.$key 必须是字符串")
        return value
    }

    private fun JSONObject.requiredNullableString(key: String, path: String): String? {
        if (!has(key)) invalid("$path 缺少必需字段 $key")
        return optionalNullableString(key, path)
    }

    private fun JSONObject.optionalNullableString(key: String, path: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = get(key)
        if (value !is String) invalid("$path.$key 必须是字符串或 null")
        return value
    }

    /** 读可选字符串；旧版本导出的文件缺少新字段时返回空串。 */
    private fun JSONObject.optionalString(key: String, path: String): String {
        if (!has(key) || isNull(key)) return ""
        val value = get(key)
        if (value !is String) invalid("$path.$key 必须是字符串")
        return value
    }

    private fun JSONObject.optionalLong(key: String, path: String): Long? {
        if (!has(key) || isNull(key)) return null
        return requiredLong(key, path)
    }

    private fun JSONObject.optionalBoolean(key: String, path: String): Boolean? {
        if (!has(key) || isNull(key)) return null
        val value = get(key)
        if (value !is Boolean) invalid("$path.$key 必须是布尔值")
        return value
    }

    private fun JSONObject.requiredLong(key: String, path: String): Long {
        if (!has(key)) invalid("$path 缺少必需字段 $key")
        val value = get(key)
        if (value !is Number) invalid("$path.$key 必须是整数")
        val number = value.toDouble()
        if (!number.isFinite() || number % 1.0 != 0.0) invalid("$path.$key 必须是整数")
        return value.toLong()
    }

    private fun JSONObject.requiredInt(key: String, path: String): Int {
        val value = requiredLong(key, path)
        if (value !in Int.MIN_VALUE..Int.MAX_VALUE) invalid("$path.$key 超出整数范围")
        return value.toInt()
    }

    private fun JSONObject.requiredNullableLong(key: String, path: String): Long? {
        if (!has(key)) invalid("$path 缺少必需字段 $key")
        return if (isNull(key)) null else requiredLong(key, path)
    }

    private fun JSONObject.optionalStringArray(key: String, path: String): List<String> {
        if (!has(key)) return emptyList()
        val array = optJSONArray(key) ?: invalid("$path.$key 必须是字符串数组")
        val result = ArrayList<String>(array.length())
        val seen = hashSetOf<String>()
        repeat(array.length()) { index ->
            val value = array.get(index)
            if (value !is String) {
                invalid("$path.$key[$index] 必须是字符串")
            }
            val trimmed = value.trim()
            if (trimmed.isNotBlank() && seen.add(trimmed)) {
                result += trimmed
            }
        }
        return result
    }

    private inline fun <T> JSONArray.mapObjects(
        type: String,
        transform: (JSONObject, String) -> T
    ): List<T> = List(length()) { index ->
        val value = get(index)
        if (value !is JSONObject) invalid("$type[$index] 必须是对象")
        transform(value, "$type[$index]")
    }

    private fun JSONObject.putNullable(key: String, value: Any?) {
        put(key, value ?: JSONObject.NULL)
    }

    private fun invalid(message: String): Nothing = throw DatabaseImportException(message)
}

val DatabaseTransferLock = Mutex()

internal suspend fun replaceAllDataWithSnapshot(
    database: LibraryDatabase,
    snapshot: DatabaseSnapshot
) {
    val dao = database.libraryDao()
    database.withTransaction {
        dao.deleteAllArtistTags()
        dao.deleteAllArtistAliases()
        dao.deleteAllArtists()
        dao.deleteAllGroups()
        dao.deleteAllCompanies()
        dao.deleteAllTags()
        dao.deleteDatabaseInfo()

        dao.insertCompanies(snapshot.companies)
        dao.insertGroups(snapshot.groups)
        dao.insertArtists(snapshot.artists)
        dao.insertArtistAliases(snapshot.artistAliases.map { it.copy(id = 0) })
        dao.insertTags(snapshot.tags)
        dao.insertArtistTags(snapshot.artistTags)
        dao.insertDatabaseInfo(snapshot.databaseInfo)
        dao.deleteInvalidFavorites()
    }
}

class DatabaseTransferManager(
    context: Context,
    private val database: LibraryDatabase
) {
    private val appContext = context.applicationContext
    private val resolver: ContentResolver = context.contentResolver
    private val dao = database.libraryDao()

    suspend fun readAndValidate(uri: Uri): DatabaseSnapshot {
        val text = resolver.openInputStream(uri)?.use { input ->
            InputStreamReader(input, Charsets.UTF_8).use { reader ->
                val result = StringBuilder()
                val buffer = CharArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    result.append(buffer, 0, count)
                    if (result.length > MAX_JSON_CHARS) {
                        throw DatabaseImportException("文件超过 5 MB 限制")
                    }
                }
                result.toString()
            }
        } ?: throw DatabaseImportException("无法读取所选文件")
        return DatabaseJsonCodec.decode(text)
    }

    suspend fun apply(snapshot: DatabaseSnapshot) {
        DatabaseSnapshotValidator.validate(snapshot)
        DatabaseTransferLock.withLock {
            val wasCustom = DatabaseSourcePreferences.isCustom(appContext)
            if (!DatabaseSourcePreferences.setCustom(appContext, true)) {
                throw DatabaseImportException("无法保存自定义数据库状态")
            }
            try {
                replaceAllDataWithSnapshot(database, snapshot)
            } catch (error: Throwable) {
                DatabaseSourcePreferences.setCustom(appContext, wasCustom)
                throw error
            }
        }
    }

    suspend fun export(uri: Uri): DatabaseImportCounts {
        val snapshot = DatabaseTransferLock.withLock {
            database.withTransaction {
                val info = dao.databaseInfoValue()
                    ?: throw DatabaseImportException("数据库信息不存在，无法导出")
                DatabaseSnapshot(
                    databaseInfo = info,
                    companies = dao.allCompanies(),
                    groups = dao.allGroups(),
                    artists = dao.allArtists(),
                    artistAliases = dao.allArtistAliases(),
                    tags = dao.allTags(),
                    artistTags = dao.allArtistTags()
                )
            }
        }
        val json = DatabaseJsonCodec.encode(snapshot)
        resolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use {
            it.write(json)
        } ?: throw DatabaseImportException("无法写入所选文件")
        return snapshot.counts()
    }

    companion object {
        private const val MAX_JSON_CHARS = 5_000_000

        suspend fun syncBundledSeedIfNeeded(
            context: Context,
            database: LibraryDatabase
        ) {
            DatabaseTransferLock.withLock {
                val dao = database.libraryDao()
                val current = dao.databaseInfoValue()
                val isCustom = DatabaseSourcePreferences.isCustom(context)
                // 自定义数据库且非空时，不覆盖用户导入的数据
                if (current != null && isCustom) {
                    return
                }
                val snapshot = DatabaseSeedLoader.loadSnapshot(context.assets)
                if (current != null && current.databaseVersion >= snapshot.databaseInfo.databaseVersion) {
                    return
                }
                replaceAllDataWithSnapshot(database, snapshot)
                if (current == null) {
                    DatabaseSourcePreferences.setCustom(context, false)
                }
            }
        }
    }
}

object DatabaseSourcePreferences {
    private const val PREFERENCES_NAME = "database_settings"
    private const val CUSTOM_DATABASE_KEY = "custom_database"

    fun isCustom(context: Context): Boolean =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getBoolean(CUSTOM_DATABASE_KEY, false)

    fun setCustom(context: Context, custom: Boolean): Boolean =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(CUSTOM_DATABASE_KEY, custom)
            .commit()
}

fun DatabaseSnapshot.counts() = DatabaseImportCounts(
    companies = companies.size,
    groups = groups.size,
    artists = artists.size,
    artistAliases = artistAliases.size,
    tags = tags.size,
    artistTags = artistTags.size
)
