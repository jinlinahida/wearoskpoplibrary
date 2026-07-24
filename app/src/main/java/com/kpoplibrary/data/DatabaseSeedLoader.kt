package com.kpoplibrary.data

import android.content.res.AssetManager
import org.json.JSONObject

data class DatabaseSeed(
    val databaseInfo: DatabaseInfo,
    val companies: List<Company>,
    val groups: List<Group>,
    val artists: List<Artist>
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
        val artists = root.getJSONArray("artists").let { array ->
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                Artist(
                    id = item.getLong("id"),
                    name = item.getString("name"),
                    koreanName = item.optString("koreanName"),
                    birthday = item.optString("birthday"),
                    debutDate = item.optString("debutDate"),
                    groupId = if (item.isNull("groupId")) null else item.getLong("groupId"),
                    companyId = item.getLong("companyId"),
                    representativeWorks = item.optString("representativeWorks"),
                    description = item.optString("description")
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
            artists = artists
        )
    }
}
