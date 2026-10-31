package com.kpoplibrary

import android.app.Application
import androidx.room.withTransaction
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.kpoplibrary.data.DatabaseSeedLoader
import com.kpoplibrary.data.DatabaseSourcePreferences
import com.kpoplibrary.data.ImageAssetManager
import com.kpoplibrary.data.LibraryDatabase
import com.kpoplibrary.data.ArtistTag
import com.kpoplibrary.data.Tag
import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class KPopLibraryApp : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this@KPopLibraryApp)
                    .maxSizePercent(0.15)
                    .build()
            }
            .crossfade(200)
            .respectCacheHeaders(false)
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        ImageAssetManager.init(assets)
        val database = LibraryDatabase.get(this)
        val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
            Log.e("KPopLibraryApp", "Uncaught exception in database initialization coroutine", throwable)
        }
        CoroutineScope(Dispatchers.IO + exceptionHandler).launch {
            try {
                val dao = database.libraryDao()
            val current = dao.databaseInfoValue()
            val customDatabase = DatabaseSourcePreferences.isCustom(this@KPopLibraryApp)
            // 自定义数据库被迁移清空后 current 为 null，此时必须重新播种，不能沿用 custom 标记。
            val needsSeed = current == null || !customDatabase
            if (needsSeed) {
                val seed = DatabaseSeedLoader.load(assets)
                if (current != null && current.databaseVersion >= seed.databaseInfo.databaseVersion) {
                    return@launch
                }
                if (current == null) {
                    DatabaseSourcePreferences.setCustom(this@KPopLibraryApp, false)
                }
                database.withTransaction {
                    if (DatabaseSourcePreferences.isCustom(this@KPopLibraryApp)) {
                        return@withTransaction
                    }
                    dao.deleteAllArtistAliases()
                    dao.insertCompanies(seed.companies)
                    dao.insertGroups(seed.groups)
                    dao.insertArtists(seed.artists)
                    dao.insertArtistAliases(seed.artistAliases)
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
        } catch (e: Throwable) {
            Log.e("KPopLibraryApp", "Failed to seed or update database on startup", e)
        }
    }
}
}
