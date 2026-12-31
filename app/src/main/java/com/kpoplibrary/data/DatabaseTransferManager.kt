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
import java.time.LocalDate

data class DatabaseSnapshot(
    val databaseInfo: DatabaseInfo,
    val companies: List<Company>,
    val groups: List<Group>,
    val artists: List<Artist>,
    val artistAliases: List<ArtistAlias> = emptyList(),
    val tags: List<Tag>,
    val artistTags: List<ArtistTag>,
    val timelineEvents: List<TimelineEvent> = emptyList(),
    val albums: List<AlbumEntry> = emptyList(),
)

data class DatabaseImportCounts(
    val companies: Int,
    val groups: Int,
    val artists: Int,
    val artistAliases: Int,
    val tags: Int,
    val artistTags: Int,
    val timelineEvents: Int = 0,
    val albums: Int = 0,
    val tracks: Int = 0,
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
        requireUniquePositiveIds("Album", snapshot.albums.map { it.album.id })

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

        snapshot.albums.forEach { (album, groupIds, credits) ->
            val label = "Album ${album.id}"
            if (album.title.isBlank()) invalid("$label 的 title 不能为空")
            if (runCatching { LocalDate.parse(album.releaseDate) }.isFailure) {
                invalid("$label 的 releaseDate 必须是有效的 YYYY-MM-DD 日期")
            }
            if (album.tracks.isEmpty() || album.tracks.any(String::isBlank)) {
                invalid("$label 必须有曲目且歌曲名不能为空")
            }
            if (groupIds.isEmpty() && credits.isEmpty()) invalid("$label 缺少所属团体或艺人")
            requireUniquePositiveIds("$label.groupIds", groupIds)
            requireUniquePositiveIds("$label.artistIds", credits)
            groupIds.forEach { if (it !in groupsById) invalid("$label 引用了不存在的 Group $it") }
            credits.forEach { if (it !in artistIds) invalid("$label 引用了不存在的 Artist $it") }
        }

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

        snapshot.timelineEvents.forEach { event ->
            if (event.ownerType != "ARTIST" && event.ownerType != "GROUP") {
                invalid("TimelineEvent 的 ownerType 无效：${event.ownerType}")
            }
            if (event.ownerId <= 0) invalid("TimelineEvent 的 ownerId 必须大于 0")
            val ownerExists = if (event.ownerType == "ARTIST") {
                event.ownerId in artistIds
            } else {
                event.ownerId in groupsById.keys
            }
            if (!ownerExists) {
                invalid("TimelineEvent 引用了不存在的 ${event.ownerType} ${event.ownerId}")
            }
            if (event.dateText.isBlank()) invalid("TimelineEvent 的 dateText 不能为空")
            if (event.sortKey <= 0) invalid("TimelineEvent 的 sortKey 必须大于 0")
            if (event.title.isBlank()) invalid("TimelineEvent 的 title 不能为空")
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
                    representativeWorks = readWorks(item, path),
                    description = item.optionalString("description", path),
                    careerStatus = item.optionalString("careerStatus", path).ifBlank { "ACTIVE" },
                    statusDate = item.optionalNullableString("statusDate", path),
                    statusNote = item.optionalNullableString("statusNote", path),
                    fandomName1 = item.optionalFandomName("fandomName1", path),
                    fandomName2 = item.optionalFandomName("fandomName2", path),
                    fandomName3 = item.optionalFandomName("fandomName3", path),
                    fandomName4 = item.optionalFandomName("fandomName4", path)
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
                    representativeWorks = readWorks(item, path),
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
                    sourceUrl = item.optionalNullableString("sourceUrl", path),
                    fandomName1 = item.optionalFandomName("fandomName1", path),
                    fandomName2 = item.optionalFandomName("fandomName2", path),
                    fandomName3 = item.optionalFandomName("fandomName3", path),
                    fandomName4 = item.optionalFandomName("fandomName4", path),
                    birthName = item.optionalNullableString("birthName", path),
                    zodiac = item.optionalNullableString("zodiac", path),
                    chineseZodiac = item.optionalNullableString("chineseZodiac", path),
                    height = item.optionalNullableString("height", path),
                    weight = item.optionalNullableString("weight", path),
                    bloodType = item.optionalNullableString("bloodType", path),
                    favoriteFruit = item.optionalNullableString("favoriteFruit", path),
                    favoriteSnack = item.optionalNullableString("favoriteSnack", path)
                )
            }

            val timelineEvents = root.optJSONArray("timelineEvents")?.mapObjects("TimelineEvent") { item, path ->
                TimelineEvent(
                    id = 0,
                    ownerType = item.requiredString("ownerType", path),
                    ownerId = item.requiredLong("ownerId", path),
                    dateText = item.requiredString("dateText", path),
                    sortKey = item.requiredInt("sortKey", path),
                    title = item.requiredString("title", path),
                    description = item.optionalString("description", path),
                    category = item.optionalString("category", path)
                )
            } ?: emptyList()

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
                artistTags = topLevelRelations,
                timelineEvents = timelineEvents,
                albums = readAlbums(root),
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
        val groupsById = snapshot.groups.associateBy(Group::id)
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
                        putWorks(group.representativeWorks)
                        put("description", group.description)
                        put("careerStatus", group.careerStatus)
                        putNullable("statusDate", group.statusDate)
                        putNullable("statusNote", group.statusNote)
                        putNullable("fandomName1", group.fandomName1)
                        putNullable("fandomName2", group.fandomName2)
                        putNullable("fandomName3", group.fandomName3)
                        putNullable("fandomName4", group.fandomName4)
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
                        putWorks(artist.representativeWorks, groupsById[artist.groupWorksId])
                        put("description", artist.description)
                        put("memberStatus", artist.memberStatus)
                        put("lifeStatus", artist.lifeStatus)
                        putNullable("statusDate", artist.statusDate)
                        putNullable("statusNote", artist.statusNote)
                        putNullable("sourceUrl", artist.sourceUrl)
                        putNullable("fandomName1", artist.fandomName1)
                        putNullable("fandomName2", artist.fandomName2)
                        putNullable("fandomName3", artist.fandomName3)
                        putNullable("fandomName4", artist.fandomName4)
                        putNullable("birthName", artist.birthName)
                        putNullable("zodiac", artist.zodiac)
                        putNullable("chineseZodiac", artist.chineseZodiac)
                        putNullable("height", artist.height)
                        putNullable("weight", artist.weight)
                        putNullable("bloodType", artist.bloodType)
                        putNullable("favoriteFruit", artist.favoriteFruit)
                        putNullable("favoriteSnack", artist.favoriteSnack)
                    })
                }
            })
            put("albums", JSONArray().apply {
                snapshot.albums.forEach { (album, groups, artists) ->
                    put(JSONObject().apply {
                        put("id", album.id)
                        put("title", album.title)
                        put("releaseDate", album.releaseDate)
                        put("type", album.type.name)
                        put("tracks", JSONArray(album.tracks))
                        if (groups.isNotEmpty()) put("groupIds", JSONArray(groups))
                        if (artists.isNotEmpty()) put("artistIds", JSONArray(artists))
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
            put("timelineEvents", JSONArray().apply {
                snapshot.timelineEvents.forEach { event ->
                    put(JSONObject().apply {
                        put("ownerType", event.ownerType)
                        put("ownerId", event.ownerId)
                        put("dateText", event.dateText)
                        put("sortKey", event.sortKey)
                        put("title", event.title)
                        put("description", event.description)
                        put("category", event.category)
                    })
                }
            })
        }.toString()
    }

    internal fun readAlbums(root: JSONObject): List<AlbumEntry> {
        if (!root.has("albums")) return emptyList()
        return root.requiredArray("albums", "根对象").mapObjects("Album") { item, path ->
            val rawType = item.requiredString("type", path)
            val tracks = item.requiredArray("tracks", path)
            AlbumEntry(
                album = Album(
                    id = item.requiredLong("id", path),
                    title = singleLineTitle(item.requiredString("title", path)),
                    releaseDate = item.requiredString("releaseDate", path),
                    type = AlbumType.entries.find { it.name == rawType }
                        ?: invalid("$path.type 无效：$rawType"),
                    tracks = List(tracks.length()) { index ->
                        val title = tracks.get(index) as? String ?: invalid("$path.tracks[$index] 必须是字符串")
                        singleLineTitle(title)
                    },
                ),
                groupIds = item.optionalIds("groupIds", path),
                artistIds = item.optionalIds("artistIds", path),
            )
        }
    }

    private fun JSONObject.optionalIds(key: String, path: String): List<Long> {
        if (!has(key)) return emptyList()
        val values = requiredArray(key, path)
        return List(values.length()) { i ->
            when (val id = values.get(i)) {
                is Long -> id
                is Int -> id.toLong()
                else -> invalid("$path.$key[$i] 必须是整数")
            }
        }
    }

    internal fun readWorks(item: JSONObject, path: String): List<String> =
        if (item.has("works")) {
            item.optionalStringArray("works", path, ::singleLineTitle)
        } else {
            parseLegacyWorks(item.optionalString("representativeWorks", path))
        }

    private fun JSONObject.putWorks(titles: List<String>, group: Group? = null) {
        put("works", JSONArray(titles))
        // 兼容只读 representativeWorks 的旧版客户端，当前版本始终以数组为准。
        put("representativeWorks", (group?.representativeWorks ?: titles).joinToString(","))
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

    private fun JSONObject.optionalFandomName(key: String, path: String): String? =
        optionalNullableString(key, path)?.trim()?.takeIf { it.isNotBlank() }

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

    private fun JSONObject.optionalStringArray(
        key: String,
        path: String,
        normalize: (String) -> String = { it.trim() }
    ): List<String> {
        if (!has(key)) return emptyList()
        val array = optJSONArray(key) ?: invalid("$path.$key 必须是字符串数组")
        val result = ArrayList<String>(array.length())
        val seen = hashSetOf<String>()
        repeat(array.length()) { index ->
            val value = array.get(index)
            if (value !is String) {
                invalid("$path.$key[$index] 必须是字符串")
            }
            val trimmed = normalize(value)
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

internal data class DatabaseImportPreview(
    val target: DatabaseSnapshot,
    val source: DatabaseSnapshot?,
    val custom: Boolean,
    val previousSource: LibrarySource?,
    val decisions: List<FavoriteTransferDecision>
)

internal sealed interface DatabaseImportResult {
    data object Applied : DatabaseImportResult
    data class Changed(val preview: DatabaseImportPreview) : DatabaseImportResult
}

internal suspend fun LibraryDao.albumEntries(): List<AlbumEntry> {
    val groups = allAlbumGroups().groupBy(AlbumGroup::albumId, AlbumGroup::groupId)
    val artists = allAlbumArtists().groupBy(AlbumArtist::albumId, AlbumArtist::artistId)
    return allAlbums().map { AlbumEntry(it, groups[it.id].orEmpty(), artists[it.id].orEmpty()) }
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
                        throw DatabaseImportException("文件正文超过 ${MAX_JSON_CHARS / 10_000} 万字符限制")
                    }
                }
                result.toString()
            }
        } ?: throw DatabaseImportException("无法读取所选文件")
        return DatabaseJsonCodec.decode(text)
    }

    internal suspend fun preview(snapshot: DatabaseSnapshot) =
        DatabaseTransferLock.withLock {
            database.withTransaction { createPreview(snapshot, custom = true) }
        }

    private suspend fun readSnapshot(): DatabaseSnapshot? {
        val info = dao.databaseInfoValue() ?: return null
        return DatabaseSnapshot(info, dao.allCompanies(), dao.allGroups(), dao.allArtists(),
            dao.allArtistAliases(), dao.allTags(), dao.allArtistTags(), dao.allTimelineEvents(), dao.albumEntries())
    }

    private suspend fun createPreview(snapshot: DatabaseSnapshot, custom: Boolean): DatabaseImportPreview {
        val old = readSnapshot()
        val oldSource = dao.librarySource()
        val corrections = trustedBundledArtistNameCorrections(old, snapshot, oldSource, custom)
        return DatabaseImportPreview(snapshot, old, custom, oldSource,
            compareFavorites(dao.allFavorites(), old?.identities().orEmpty(), snapshot.identities(), corrections))
    }

    internal suspend fun apply(preview: DatabaseImportPreview, confirmRemoval: Boolean): DatabaseImportResult =
        DatabaseTransferLock.withLock {
            database.withTransaction {
                val latest = createPreview(preview.target, preview.custom)
                if (latest != preview) return@withTransaction DatabaseImportResult.Changed(latest)
                check(confirmRemoval || latest.decisions.none { it.newId == null })
                replaceData(latest)
                DatabaseImportResult.Applied
            }
        }

    private suspend fun replaceData(preview: DatabaseImportPreview) {
        val snapshot = preview.target
        val favorites = preview.decisions.mapNotNull { decision ->
            decision.newId?.let { decision.favorite.copy(targetId = it) }
        }
        dao.deleteAllFavorites()
        dao.deleteAllAlbums()
        dao.deleteAllArtistTags()
        dao.deleteAllArtistAliases()
        dao.deleteAllTimelineEvents()
        dao.deleteAllArtists()
        dao.deleteAllGroups()
        dao.deleteAllCompanies()
        dao.deleteAllTags()
        dao.deleteDatabaseInfo()
        dao.insertCompanies(snapshot.companies)
        dao.insertGroups(snapshot.groups)
        dao.insertArtists(snapshot.artists)
        dao.insertAlbums(snapshot.albums.map(AlbumEntry::album))
        dao.insertAlbumGroups(snapshot.albums.flatMap { entry ->
            entry.groupIds.map { AlbumGroup(it, entry.album.id) }
        })
        dao.insertAlbumArtists(snapshot.albums.flatMap { entry ->
            entry.artistIds.map { AlbumArtist(it, entry.album.id) }
        })
        dao.insertArtistAliases(snapshot.artistAliases.map { it.copy(id = 0) })
        dao.insertTimelineEvents(snapshot.timelineEvents.map { it.copy(id = 0) })
        dao.insertTags(snapshot.tags)
        dao.insertArtistTags(snapshot.artistTags)
        dao.insertDatabaseInfo(snapshot.databaseInfo)
        dao.restoreFavorites(favorites)
        val validTargets = LibraryIdentityIndex(snapshot.identities()).byId
        check(dao.allFavorites() == favorites && favorites.all {
            validTargets.containsKey(it.targetType to it.targetId)
        })
        dao.saveLibrarySource(LibrarySource(custom = preview.custom))
    }

    suspend fun export(uri: Uri): DatabaseImportCounts {
        val snapshot = DatabaseTransferLock.withLock {
            database.withTransaction { readSnapshot() }
        } ?: throw DatabaseImportException("数据库信息不存在，无法导出")
        val json = DatabaseJsonCodec.encode(snapshot)
        resolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use {
            it.write(json)
        } ?: throw DatabaseImportException("无法写入所选文件")
        return snapshot.counts()
    }

    internal suspend fun syncBundledSeedIfNeeded(): DatabaseImportPreview? =
        DatabaseTransferLock.withLock {
            val current = database.withTransaction {
                if (dao.librarySource() == null) {
                    dao.saveLibrarySource(LibrarySource(custom = DatabaseSourcePreferences.isCustom(appContext)))
                }
                dao.databaseInfoValue()
            }
            if (current != null && dao.librarySource()?.custom == true) return@withLock null
            if (current != null && current.databaseVersion >= DatabaseSeedLoader.version(appContext.assets)) {
                return@withLock null
            }
            val snapshot = DatabaseSeedLoader.loadSnapshot(appContext.assets)
            database.withTransaction {
                val preview = createPreview(snapshot, custom = false)
                if (preview.decisions.any { it.action != FavoriteTransferAction.KEEP }) {
                    preview
                } else {
                    replaceData(preview)
                    null
                }
            }
        }

    companion object {
        internal const val MAX_JSON_CHARS = 8_000_000
    }
}

object DatabaseSourcePreferences {
    private const val PREFERENCES_NAME = "database_settings"
    private const val CUSTOM_DATABASE_KEY = "custom_database"

    fun isCustom(context: Context): Boolean =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getBoolean(CUSTOM_DATABASE_KEY, false)

}

fun DatabaseSnapshot.counts() = DatabaseImportCounts(
    companies = companies.size,
    groups = groups.size,
    artists = artists.size,
    artistAliases = artistAliases.size,
    tags = tags.size,
    artistTags = artistTags.size,
    timelineEvents = timelineEvents.size,
    albums = albums.size,
    tracks = albums.sumOf { it.album.tracks.size },
)
