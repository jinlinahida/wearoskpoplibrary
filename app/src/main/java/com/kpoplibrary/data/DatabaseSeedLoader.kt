package com.kpoplibrary.data

import android.content.res.AssetManager
import android.util.JsonReader
import org.json.JSONObject

data class DatabaseSeed(
    val databaseInfo: DatabaseInfo,
    val companies: List<Company>,
    val groups: List<Group>,
    val artists: List<Artist>,
    val artistAliases: List<ArtistAlias>,
    val artistTagNames: Map<Long, List<String>>,
    val legacyTags: List<Tag>,
    val legacyArtistTags: List<ArtistTag>,
    val timelineEvents: List<TimelineEvent> = emptyList(),
    val albums: List<AlbumEntry>,
)

object DatabaseSeedLoader {
    /** 日常启动仅读取版本号，避免重复解析整个曲库。 */
    fun version(assets: AssetManager, fileName: String = "kpop_data.json"): Int {
        JsonReader(assets.open(fileName).bufferedReader()).use { reader ->
            reader.beginObject()
            while (reader.hasNext()) {
                if (reader.nextName() == "databaseVersion") return reader.nextInt()
                reader.skipValue()
            }
            throw DatabaseImportException("预置库缺少 databaseVersion")
        }
    }

    fun loadSnapshot(assets: AssetManager, fileName: String = "kpop_data.json"): DatabaseSnapshot {
        return assets.open(fileName).use { loadSnapshot(it) }
    }

    fun loadSnapshot(input: java.io.InputStream): DatabaseSnapshot {
        val json = input.bufferedReader(Charsets.UTF_8).use { it.readText() }
        return DatabaseJsonCodec.decode(json)
    }

    fun load(assets: AssetManager, fileName: String = "kpop_data.json"): DatabaseSeed {
        val json = assets.open(fileName).bufferedReader().use { it.readText() }
        val root = JSONObject(json)

        val companies = root.getJSONArray("companies").let { array ->
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                Company(
                    id = item.getLong("id"),
                    name = item.getString("name"),
                    description = item.optString("description")
                )
            }
        }
        val groups = root.getJSONArray("groups").let { array ->
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                Group(
                    id = item.getLong("id"),
                    name = item.getString("name"),
                    koreanName = item.optString("koreanName"),
                    type = GroupType.valueOf(item.getString("type")),
                    companyId = item.getLong("companyId"),
                    debutDate = item.optString("debutDate"),
                    generation = item.optString("generation"),
                    generationIntl = item.optString("generationIntl")
                        .takeIf { it.isNotBlank() }
                        ?: deriveIntlGeneration(item.optString("debutDate")),
                    representativeWorks = DatabaseJsonCodec.readWorks(item, "Group[$index]"),
                    description = item.optString("description"),
                    careerStatus = item.optString("careerStatus", "ACTIVE"),
                    statusDate = item.nullableString("statusDate"),
                    statusNote = item.nullableString("statusNote"),
                    fandomName1 = item.nullableString("fandomName1"),
                    fandomName2 = item.nullableString("fandomName2"),
                    fandomName3 = item.nullableString("fandomName3"),
                    fandomName4 = item.nullableString("fandomName4")
                )
            }
        }
        // Keep parsing the old top-level arrays so older JSON files remain importable.
        val legacyTags = root.optJSONArray("tags")?.let { array ->
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                Tag(item.getLong("id"), item.getString("name"), item.nullableString("emoji"), item.optString("category"))
            }
        } ?: emptyList()
        val legacyArtistTags = root.optJSONArray("artistTags")?.let { array ->
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                ArtistTag(id = item.optLong("id", 0), artistId = item.getLong("artistId"), tagId = item.getLong("tagId"))
            }
        } ?: emptyList()
        val artistTagNames = mutableMapOf<Long, List<String>>()
        val artists = root.getJSONArray("artists").let { array ->
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                val artistId = item.getLong("id")
                artistTagNames[artistId] = item.optJSONArray("tags")?.let { tags ->
                    List(tags.length()) { tagIndex -> tags.optString(tagIndex).trim() }
                        .filter { it.isNotBlank() }
                        .distinct()
                } ?: emptyList()
                Artist(
                    id = artistId,
                    name = item.getString("name"),
                    koreanName = item.optString("koreanName"),
                    birthday = item.optString("birthday"),
                    debutDate = item.optString("debutDate"),
                    groupId = if (item.isNull("groupId")) null else item.getLong("groupId"),
                    companyId = item.getLong("companyId"),
                    representativeWorks = DatabaseJsonCodec.readWorks(item, "Artist[$index]"),
                    description = item.optString("description"),
                    chineseName = item.nullableString("chineseName"),
                    nationality = item.nullableString("nationality"),
                    mbti = item.nullableString("mbti"),
                    emoji = item.nullableString("emoji"),
                    position = item.nullableString("position"),
                    favoriteFood = item.nullableString("favoriteFood"),
                    favoriteColor = item.nullableString("favoriteColor"),
                    animalSymbol = item.nullableString("animalSymbol"),
                    funFacts = item.nullableString("funFacts"),
                    memberStatus = item.optString("memberStatus", "CURRENT"),
                    lifeStatus = item.optString("lifeStatus", "ALIVE"),
                    statusDate = item.nullableString("statusDate"),
                    statusNote = item.nullableString("statusNote"),
                    sourceUrl = item.nullableString("sourceUrl"),
                    fandomName1 = item.nullableString("fandomName1"),
                    fandomName2 = item.nullableString("fandomName2"),
                    fandomName3 = item.nullableString("fandomName3"),
                    fandomName4 = item.nullableString("fandomName4"),
                    birthName = item.nullableString("birthName"),
                    zodiac = item.nullableString("zodiac"),
                    chineseZodiac = item.nullableString("chineseZodiac"),
                    height = item.nullableString("height"),
                    weight = item.nullableString("weight"),
                    bloodType = item.nullableString("bloodType"),
                    favoriteFruit = item.nullableString("favoriteFruit"),
                    favoriteSnack = item.nullableString("favoriteSnack")
                )
            }
        }
        val timelineEvents = root.optJSONArray("timelineEvents")?.let { array ->
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                TimelineEvent(
                    id = 0,
                    ownerType = item.getString("ownerType"),
                    ownerId = item.getLong("ownerId"),
                    dateText = item.getString("dateText"),
                    sortKey = item.getInt("sortKey"),
                    title = item.getString("title"),
                    description = item.optString("description"),
                    category = item.optString("category")
                )
            }
        } ?: emptyList()
        val artistAliases = root.optJSONArray("artistAliases")?.let { array ->
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                ArtistAlias(
                    id = 0,
                    artistId = item.getLong("artistId"),
                    name = item.getString("name").trim(),
                    kind = item.optString("kind", "FAN_TRANSLIT"),
                    language = item.optString("language", "zh"),
                    isPrimary = item.optBoolean("isPrimary", false),
                    verified = item.optBoolean("verified", true),
                    confidence = item.optString("confidence", "MEDIUM"),
                    source = item.nullableString("source")
                )
            }.filter { it.name.isNotBlank() && it.artistId > 0 }
        } ?: emptyList()
        return DatabaseSeed(
            databaseInfo = DatabaseInfo(
                databaseVersion = root.getInt("databaseVersion"),
                lastUpdateDate = root.getString("lastUpdateDate")
            ),
            companies = companies,
            groups = groups,
            artists = artists,
            artistAliases = artistAliases,
            artistTagNames = artistTagNames,
            legacyTags = legacyTags,
            legacyArtistTags = legacyArtistTags,
            timelineEvents = timelineEvents,
            albums = DatabaseJsonCodec.readAlbums(root),
        )
    }

    private fun JSONObject.nullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    /** 缺少国际口径时，按出道年份回退到通行的五代划分。 */
    fun deriveIntlGeneration(debutDate: String): String {
        val year = debutDate.take(4).toIntOrNull() ?: return ""
        return when {
            year <= 2002 -> "1"
            year <= 2011 -> "2"
            year <= 2017 -> "3"
            year <= 2022 -> "4"
            else -> "5"
        }
    }
}
