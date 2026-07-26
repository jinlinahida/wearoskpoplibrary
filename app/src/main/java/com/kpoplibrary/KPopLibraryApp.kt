package com.kpoplibrary

import android.app.Application
import androidx.room.withTransaction
import com.kpoplibrary.data.DatabaseSeedLoader
import com.kpoplibrary.data.DatabaseSourcePreferences
import com.kpoplibrary.data.LibraryDatabase
import com.kpoplibrary.data.ArtistTag
import com.kpoplibrary.data.Tag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class KPopLibraryApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val database = LibraryDatabase.get(this)
        CoroutineScope(Dispatchers.IO).launch {
            val dao = database.libraryDao()
            val current = dao.databaseInfoValue()
            val customDatabase = DatabaseSourcePreferences.isCustom(this@KPopLibraryApp)
            if (current == null || !customDatabase) {
                val seed = DatabaseSeedLoader.load(assets)
                if (current != null && current.databaseVersion >= seed.databaseInfo.databaseVersion) {
                    return@launch
                }
                database.withTransaction {
                    if (DatabaseSourcePreferences.isCustom(this@KPopLibraryApp)) {
                        return@withTransaction
                    }
                    dao.insertCompanies(seed.companies)
                    dao.insertGroups(seed.groups)
                    dao.insertArtists(seed.artists)
                    // Legacy definitions are still accepted, while new JSON only needs artist.tags.
                    dao.insertTags(seed.legacyTags)
                    val tagNames = seed.artistTagNames.values
                        .flatten()
                        .map(String::trim)
                        .filter(String::isNotBlank)
                        .distinct()
                    val tagIds = mutableMapOf<String, Long>()
                    var nextTagId = dao.nextTagId()
                    val createdTags = buildList {
                        tagNames.forEach { name ->
                            val existing = dao.tagByName(name)
                            if (existing != null) {
                                tagIds[name] = existing.id
                            } else {
                                val tag = Tag(
                                    id = nextTagId++,
                                    name = name,
                                    emoji = null,
                                    category = "general"
                                )
                                tagIds[name] = tag.id
                                add(tag)
                            }
                        }
                    }
                    dao.insertTags(createdTags)
                    val artistIds = seed.artists.map { it.id }
                    dao.deleteArtistTagsForArtists(artistIds)
                    val generatedArtistTags = seed.artistTagNames.flatMap { (artistId, names) ->
                        names.mapNotNull { tagIds[it]?.let { tagId -> ArtistTag(artistId = artistId, tagId = tagId) } }
                    }
                    dao.insertArtistTags(seed.legacyArtistTags + generatedArtistTags)
                    dao.insertDatabaseInfo(seed.databaseInfo)
                }
            }
        }
    }
}
