package com.kpoplibrary.data

import android.content.res.AssetManager
import android.util.Log

object ImageAssetManager {
    private const val TAG = "ImageAssetManager"
    private const val ARTISTS_DIR = "images/artists"
    private const val GROUPS_DIR = "images/groups"

    private val FILE_REGEX = Regex("""^(\d+)(?:_(\d+))?\.(webp|png|jpg|jpeg)$""", RegexOption.IGNORE_CASE)

    @Volatile
    private var isInitialized = false

    private var artistImages: Map<Long, List<String>> = emptyMap()
    private var groupImages: Map<Long, List<String>> = emptyMap()

    fun init(assets: AssetManager) {
        if (isInitialized) return
        synchronized(this) {
            if (isInitialized) return
            try {
                artistImages = indexDirectory(assets, ARTISTS_DIR)
                groupImages = indexDirectory(assets, GROUPS_DIR)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to scan asset image directories: ${e.message}")
            } finally {
                isInitialized = true
            }
        }
    }

    fun getArtistImages(artistId: Long): List<String> = artistImages[artistId].orEmpty()

    fun getGroupImages(groupId: Long): List<String> = groupImages[groupId].orEmpty()

    private var bundledIdentities: LibraryIdentityIndex? = null

    @Synchronized
    internal fun imagesFor(assets: AssetManager, identity: LibraryIdentity,
                           current: List<LibraryIdentity>): List<String> {
        if (LibraryIdentityIndex(current).uniqueMatch(identity) != identity) return emptyList()
        if (artistImages.isEmpty() && groupImages.isEmpty()) return emptyList()
        val bundled = bundledIdentities ?: try {
            LibraryIdentityIndex(DatabaseSeedLoader.loadSnapshot(assets).identities()).also {
                bundledIdentities = it
            }
        } catch (error: Exception) {
            Log.w(TAG, "Unable to verify bundled image identity", error)
            return emptyList()
        }
        val match = bundled.uniqueMatch(identity) ?: return emptyList()
        return when (match.type) {
            "artist" -> getArtistImages(match.id)
            "group" -> getGroupImages(match.id)
            else -> emptyList()
        }
    }

    private fun indexDirectory(assets: AssetManager, dir: String): Map<Long, List<String>> {
        val files = try {
            assets.list(dir)?.toList() ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
        return indexFiles(files, dir)
    }

    internal fun indexFiles(files: List<String>, dir: String): Map<Long, List<String>> {
        data class ParsedEntry(val id: Long, val order: Int, val path: String)

        val parsed = mutableListOf<ParsedEntry>()
        for (filename in files) {
            val match = FILE_REGEX.matchEntire(filename) ?: continue
            val id = match.groupValues[1].toLongOrNull() ?: continue
            val order = match.groupValues[2].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
            val path = "file:///android_asset/$dir/$filename"
            parsed.add(ParsedEntry(id, order, path))
        }

        return parsed
            .groupBy { it.id }
            .mapValues { (_, entries) ->
                entries.sortedWith(compareBy({ it.order }, { it.path })).map { it.path }
            }
    }
}
