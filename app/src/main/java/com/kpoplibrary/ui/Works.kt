package com.kpoplibrary.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.kpoplibrary.data.Album
import com.kpoplibrary.data.AlbumType
import com.kpoplibrary.data.CreditedAlbum
import com.kpoplibrary.data.Discography
import kotlinx.coroutines.flow.map

private const val PREVIEW_SIZE = 3

/** 兼容只有歌名的自定义库，不虚构专辑归属。 */
@Composable
internal fun LegacyTracks(titles: List<String>, open: () -> Unit) {
    val hasMore = titles.size > PREVIEW_SIZE
    KPopCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = if (hasMore) open else null,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = "已收录歌曲 · ${titles.size} 首",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
            titles.take(PREVIEW_SIZE).forEachIndexed { index, title -> TrackRow(index, title) }
            if (hasMore) {
                Text(
                    text = "查看全部 ›",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
internal fun AlbumDirectory(vm: LibraryViewModel, owner: String, id: Long, open: (String) -> Unit) {
    val catalog = rememberDiscography(vm, owner, id)
    if (catalog == null) {
        WearList { item { WearLoadingIndicator("正在加载…") } }
        return
    }
    AlbumDirectoryContent(catalog) { open("album/$it") }
}

private enum class ReleaseFilter(val label: String) {
    ALL("全部"), ALBUMS("专辑"), SINGLES("单曲"), OTHER("其他")
}

@Composable
internal fun AlbumDirectoryContent(catalog: Discography, onAlbum: (Long) -> Unit) {
    val filters = remember(catalog) {
        buildList {
            add(ReleaseFilter.ALL)
            val singles = catalog.releases.count { it.album.type == AlbumType.SINGLE }
            if (singles in 1 until catalog.releases.size) {
                add(ReleaseFilter.ALBUMS)
                add(ReleaseFilter.SINGLES)
            }
            if (catalog.releases.isNotEmpty() && catalog.otherTracks.isNotEmpty()) add(ReleaseFilter.OTHER)
        }
    }
    var selection by rememberSaveable { mutableStateOf(ReleaseFilter.ALL) }
    val filter = selection.takeIf { it in filters } ?: ReleaseFilter.ALL
    val selectedIndex = filters.indexOf(filter)
    val albums = remember(catalog, filter) {
        when (filter) {
            ReleaseFilter.ALL -> catalog.releases
            ReleaseFilter.ALBUMS -> catalog.releases.filter { it.album.type != AlbumType.SINGLE }
            ReleaseFilter.SINGLES -> catalog.releases.filter { it.album.type == AlbumType.SINGLE }
            ReleaseFilter.OTHER -> emptyList()
        }
    }
    val heading = when (filter) {
        ReleaseFilter.ALL -> if (albums.isEmpty()) "已收录歌曲" else "全部专辑 · ${albums.size} 张"
        ReleaseFilter.ALBUMS -> "专辑与 EP · ${albums.size} 张"
        ReleaseFilter.SINGLES -> "单曲 · ${albums.size} 张"
        ReleaseFilter.OTHER -> "其他收录 · ${catalog.otherTracks.size} 首"
    }
    // 切换类别从筛选结果的第一张开始，避免沿用上个类别的列表位置。
    key(filter) {
        WearList(state = rememberHeaderListState()) {
            item(key = "directory-header") { GlassTabsHeader(catalog.name, heading) }
            if (filters.size > 1) {
                item(key = "directory-filter") {
                    GlassTabs(filters.map { it.label }, selectedIndex) { selection = filters[it] }
                }
            }
            if (catalog.isEmpty) item { Text("暂无作品") }
            items(count = albums.size, key = { albums[it].album.id }) { index ->
                val release = albums[index]
                DirectoryCard(release) { onAlbum(release.album.id) }
            }
            if (catalog.otherTracks.isNotEmpty() && (filter == ReleaseFilter.ALL || filter == ReleaseFilter.OTHER)) {
                if (albums.isNotEmpty()) {
                    item(key = "other-header") {
                        ListHeader { Text("其他收录歌曲", style = MaterialTheme.typography.titleSmall) }
                    }
                }
                trackRows(catalog.otherTracks)
            }
        }
    }
}

@Composable
private fun DirectoryCard(release: CreditedAlbum, onClick: () -> Unit) {
    val album = release.album
    val cover = rememberCover(album)
    val tone = cover.tone
    KPopCard(modifier = Modifier.fillMaxWidth(), onClick = onClick, innerPaddingValues = PaddingValues(0.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(albumBackground(tone)).padding(9.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (cover != null) CoverImage(cover, 36.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                ScrollingTitle(release.credit, MaterialTheme.typography.bodySmall, color = albumAccent(tone))
                ScrollingTitle(album.title, MaterialTheme.typography.labelMedium)
                ScrollingTitle(
                    title = "${album.releaseDate.take(4)} · ${album.typeLabel} · ${album.tracks.size} 首",
                    style = MaterialTheme.typography.bodySmall,
                    color = albumAccent(tone),
                )
            }
        }
    }
}

private data class LoadedAlbum(val album: Album?)

@Composable
internal fun AlbumScreen(vm: LibraryViewModel, id: Long) {
    val result by remember(vm, id) { vm.album(id).map(::LoadedAlbum) }.collectAsStateWithLifecycle(null)
    val album = result?.album
    if (album != null) {
        AlbumTracks(album)
        return
    }
    WearList {
        item {
            if (result == null) WearLoadingIndicator("正在加载…") else Text("未找到该专辑")
        }
    }
}

@Composable
internal fun AlbumTracks(album: Album) {
    val cover = rememberCover(album)
    val tone = cover.tone
    val state = rememberScalingLazyListState(
        initialCenterItemIndex = 0,
        initialCenterItemScrollOffset = with(LocalDensity.current) { 26.dp.roundToPx() },
    )
    WearList(state = state) {
        item(key = "album-header") {
            KPopCard(
                modifier = Modifier.fillMaxWidth(),
                innerPaddingValues = PaddingValues(0.dp),
                borderColor = tone.copy(alpha = .6f),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().background(albumBackground(tone)).padding(9.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (cover != null) CoverImage(cover, 42.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        ScrollingTitle(album.title, MaterialTheme.typography.labelMedium)
                        Text(album.releaseDate, style = MaterialTheme.typography.bodySmall, color = albumAccent(tone))
                        Text(
                            "${album.typeLabel} · ${album.tracks.size} 首",
                            style = MaterialTheme.typography.bodySmall,
                            color = albumAccent(tone),
                        )
                    }
                }
            }
        }
        trackRows(album.tracks, albumAccent(tone))
    }
}

private fun ScalingLazyListScope.trackRows(titles: List<String>, accent: Color? = null) {
    items(count = titles.size, key = { index -> "track-$index" }) { index ->
        KPopCard(modifier = Modifier.fillMaxWidth()) {
            TrackRow(index, titles[index], accent ?: MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
internal fun TrackRow(index: Int, title: String, accent: Color = MaterialTheme.colorScheme.primary) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = (index + 1).toString().padStart(2, '0'),
            style = MaterialTheme.typography.labelSmall,
            color = accent,
        )
        ScrollingTitle(title, MaterialTheme.typography.bodyMedium, Modifier.weight(1f))
    }
}

/** 标点属于标题本身。关闭动画时可以手动横向滑动读到末尾。 */
@Composable
internal fun ScrollingTitle(
    title: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
) = key(title) {
    val scroll = if (LocalAnimationsEnabled.current) {
        Modifier.wearMarquee()
    } else {
        Modifier.reserveBackEdge().horizontalScroll(rememberScrollState())
    }
    Text(
        text = title,
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
        modifier = modifier.then(scroll),
    )
}
