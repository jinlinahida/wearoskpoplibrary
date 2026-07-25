package com.kpoplibrary.data

import android.content.res.AssetManager
import org.json.JSONObject

data class DatabaseSeed(
    val databaseInfo: DatabaseInfo,
    val companies: List<Company>,
    val groups: List<Group>,
    val artists: List<Artist>,
    val artistTagNames: Map<Long, List<String>>,
    val legacyTags: List<Tag>,
    val legacyArtistTags: List<ArtistTag>
)

object DatabaseSeedLoader {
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
                    representativeWorks = item.optString("representativeWorks"),
                    description = item.optString("description")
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
                    representativeWorks = item.optString("representativeWorks"),
                    description = item.optString("description"),
                    chineseName = item.nullableString("chineseName"),
                    nationality = item.nullableString("nationality"),
                    mbti = item.nullableString("mbti"),
                    emoji = item.nullableString("emoji"),
                    position = item.nullableString("position"),
                    favoriteFood = item.nullableString("favoriteFood"),
                    favoriteColor = item.nullableString("favoriteColor"),
                    animalSymbol = item.nullableString("animalSymbol"),
                    funFacts = item.nullableString("funFacts")
                )
            }
        }
        return DatabaseSeed(
            databaseInfo = DatabaseInfo(
                databaseVersion = root.getInt("databaseVersion"),
                lastUpdateDate = root.getString("lastUpdateDate")
            ),
            companies = companies,
            groups = groups,
            artists = artists,
            artistTagNames = artistTagNames,
            legacyTags = legacyTags,
            legacyArtistTags = legacyArtistTags
        )
    }

    private fun JSONObject.nullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
}
