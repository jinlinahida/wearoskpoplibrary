package com.kpoplibrary.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class AlbumCover(val title: String, val bitmap: Bitmap, val rgb: Int)

/** 仅在首次展示专辑时读取索引。按字节位置取出单张缩略图，不解压整个图库。 */
internal class AlbumCovers(private val open: (String) -> InputStream) {
    private data class Entry(val offset: Long, val size: Int, val rgb: Int, val title: String)

    private val index by lazy {
        open("images/albums.tsv").bufferedReader().useLines { lines ->
            lines.associate { line ->
                val (id, offset, size, rgb, title) = line.split('\t', limit = 5)
                id.toLong() to Entry(offset.toLong(), size.toInt(), rgb.toInt(16), title)
            }
        }
    }

    // 128 × 128 × 4 字节 × 24 张，最多约 1.5 MiB。
    private val cache = LruCache<Long, AlbumCover>(24)

    fun cached(album: Album): AlbumCover? = cache.get(album.id)?.takeIf { it.title == album.title }

    suspend fun load(album: Album): AlbumCover? = withContext(Dispatchers.IO) {
        cached(album)?.let { return@withContext it }
        try {
            // 自定义数据库可能复用内置 ID，须同时匹配专辑名。
            val entry = index[album.id]?.takeIf { it.title == album.title } ?: return@withContext null
            val bytes = ByteArray(entry.size)
            DataInputStream(open("images/albums.zip")).use { stream ->
                if (stream.skip(entry.offset) != entry.offset) return@withContext null
                stream.readFully(bytes)
            }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
            AlbumCover(album.title, bitmap, entry.rgb).also { cache.put(album.id, it) }
        } catch (_: IOException) {
            null
        }
    }
}
