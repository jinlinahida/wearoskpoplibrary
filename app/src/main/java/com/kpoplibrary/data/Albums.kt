package com.kpoplibrary.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverters

enum class AlbumType { ALBUM, EP, SINGLE }

@Entity(tableName = "albums")
data class Album(
    @PrimaryKey val id: Long,
    val title: String,
    val releaseDate: String,
    val type: AlbumType,
    /** 按碟号、曲序保存。不同位置可以有同名歌曲。 */
    @field:TypeConverters(WorkTitleConverters::class)
    val tracks: List<String>,
)

@Entity(
    tableName = "album_groups",
    primaryKeys = ["groupId", "albumId"],
    foreignKeys = [
        ForeignKey(Group::class, ["id"], ["groupId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(Album::class, ["id"], ["albumId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("albumId")],
)
data class AlbumGroup(val groupId: Long, val albumId: Long)

@Entity(
    tableName = "album_artists",
    primaryKeys = ["artistId", "albumId"],
    foreignKeys = [
        ForeignKey(Artist::class, ["id"], ["artistId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(Album::class, ["id"], ["albumId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("albumId")],
)
data class AlbumArtist(val artistId: Long, val albumId: Long)

data class AlbumEntry(
    val album: Album,
    val groupIds: List<Long> = emptyList(),
    val artistIds: List<Long> = emptyList(),
)

data class CreditedAlbum(val album: Album, val credit: String, val isGroup: Boolean)

data class Discography(
    val name: String,
    val releases: List<CreditedAlbum>,
    val otherTracks: List<String>,
) {
    val isEmpty get() = releases.isEmpty() && otherTracks.isEmpty()
}

private fun String.titleKey() = lowercase().filter { it.isLetterOrDigit() }.ifEmpty { this }

internal fun discography(
    artist: Artist?,
    group: Group?,
    personalAlbums: List<Album>,
    groupAlbums: List<Album>,
): Discography {
    // 状态日期可以精确到年、月或日，只按已知精度比较。
    val cutoff = artist?.takeIf { it.memberStatus != "CURRENT" || it.lifeStatus != "ALIVE" }
        ?.statusDate?.takeIf { it.isNotBlank() }
    val releases = buildList {
        if (artist != null) {
            personalAlbums.forEach { add(CreditedAlbum(it, artist.name, isGroup = false)) }
        }
        if (group != null) {
            groupAlbums.forEach {
                if (cutoff == null || it.releaseDate.take(cutoff.length) <= cutoff) {
                    add(CreditedAlbum(it, group.name, isGroup = true))
                }
            }
        }
    }.distinctBy { it.album.id }
    val legacy = if (artist == null || artist.groupWorksId != null) {
        group?.representativeWorks.orEmpty()
    } else {
        artist.representativeWorks
    }
    val identified = buildSet {
        releases.forEach { (album) ->
            add(album.title.titleKey())
            album.tracks.forEach { add(it.titleKey()) }
        }
    }
    return Discography(
        name = artist?.name ?: group?.name.orEmpty(),
        releases = releases,
        otherTracks = legacy.filterNot { it.titleKey() in identified },
    )
}
