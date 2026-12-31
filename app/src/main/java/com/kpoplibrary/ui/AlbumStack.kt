package com.kpoplibrary.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.SwipeToDismissBoxState
import androidx.wear.compose.foundation.edgeSwipeToDismiss
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.kpoplibrary.data.Album
import com.kpoplibrary.data.AlbumType
import com.kpoplibrary.data.CreditedAlbum
import com.kpoplibrary.data.Discography
import kotlin.math.absoluteValue

internal val LocalDismissState = staticCompositionLocalOf<SwipeToDismissBoxState?> { null }

@Composable
internal fun Modifier.reserveBackEdge(): Modifier {
    val state = LocalDismissState.current
    // Wear OS 6 及以上由系统处理预测性返回。较早系统仅把左边缘留给导航。
    return if (state != null && Build.VERSION.SDK_INT < 36) edgeSwipeToDismiss(state, 20.dp) else this
}

internal data class AlbumSection(
    val route: String,
    val catalog: Discography?,
    val pager: PagerState,
) : DetailEntry

@Composable
internal fun rememberDiscography(vm: LibraryViewModel, owner: String, id: Long): Discography? =
    key(owner, id) {
        val source = remember(vm, owner, id) {
            if (owner == "group") vm.groupDiscography(id) else vm.artistDiscography(id)
        }
        val catalog by source.collectAsStateWithLifecycle(null)
        catalog
    }

@Composable
internal fun rememberAlbumSection(vm: LibraryViewModel, owner: String, id: Long): AlbumSection =
    key(owner, id) {
        val catalog = rememberDiscography(vm, owner, id)
        // 分页状态属于资料页，滚出可见范围或从曲目返回时仍保留选中的专辑。
        val pager = rememberPagerState { catalog?.releases?.size ?: 0 }
        AlbumSection("albums/$owner/$id", catalog, pager)
    }

internal val Album.typeLabel: String
    get() = when (type) {
        AlbumType.ALBUM -> "专辑"
        AlbumType.EP -> "EP"
        AlbumType.SINGLE -> "单曲"
    }

@Composable
internal fun AlbumPreview(
    catalog: Discography,
    onDirectory: () -> Unit,
    state: PagerState = rememberPagerState { catalog.releases.size },
    onAlbum: (Long) -> Unit,
) {
    val releases = catalog.releases
    if (releases.isEmpty()) {
        if (catalog.otherTracks.isNotEmpty()) LegacyTracks(catalog.otherTracks, onDirectory)
        return
    }
    val count = releases.size
    val animate = LocalAnimationsEnabled.current
    val layers = (count - 1).coerceAtMost(2)
    Column(modifier = Modifier.fillMaxWidth()) {
        if (count > 1 || catalog.otherTracks.isNotEmpty()) {
            KPopCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = onDirectory,
                innerPaddingValues = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                borderColor = Color.Transparent,
                backgroundColor = Color.Transparent,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val position = "${state.currentPage + 1}/$count"
                    val compact = count >= 100 || LocalDensity.current.fontScale > 1.15f
                    Text(
                        text = if (count > 1 && !compact) "‹ $position ›" else position,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "全部专辑 ›",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
            for (depth in layers downTo 1) {
                val behind = releases[(state.currentPage + depth) % count].album
                Spacer(
                    Modifier
                        .padding(bottom = ((layers - depth) * 5).dp)
                        .fillMaxWidth(1f - depth * 0.1f)
                        .height(32.dp)
                        .background(
                            lerp(Color(0xFF121217), rememberCover(behind).tone, if (depth == 1) .47f else .25f),
                            RoundedCornerShape(14.dp),
                        )
                )
            }
            HorizontalPager(
                state = state,
                key = { releases[it].album.id },
                modifier = Modifier.fillMaxWidth().padding(bottom = (layers * 5).dp).reserveBackEdge(),
                pageSpacing = 4.dp,
                userScrollEnabled = count > 1,
            ) { page ->
                val release = releases[page]
                AlbumFace(
                    release = release,
                    showRole = catalog.name != release.credit || !release.isGroup,
                    modifier = Modifier
                        .graphicsLayer {
                            if (animate) {
                                val offset = (state.currentPage - page) + state.currentPageOffsetFraction
                                val scale = 1f - offset.absoluteValue.coerceAtMost(1f) * .08f
                                scaleX = scale
                                scaleY = scale
                                rotationZ = offset * 3f
                            }
                        }
                        .semantics { stateDescription = "第 ${page + 1} 张，共 $count 张" },
                    onClick = { onAlbum(release.album.id) },
                )
            }
        }
    }
}

@Composable
private fun AlbumFace(
    release: CreditedAlbum,
    showRole: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val album = release.album
    val cover = rememberCover(album)
    val tone = cover.tone
    val color = albumAccent(tone)
    val compact = LocalDensity.current.fontScale > 1.05f
    val coverSize = if (compact) 40.dp else 48.dp
    val role = when {
        !showRole -> ""
        release.isGroup -> "团体 · "
        else -> "个人 · "
    }
    KPopCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        borderColor = tone.copy(alpha = .80f),
        backgroundColor = Color(0xFF17171D),
        innerPaddingValues = PaddingValues(0.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .background(albumBackground(tone))
                .padding(horizontal = 11.dp, vertical = if (compact) 6.dp else 8.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp),
        ) {
            Row(
                modifier = Modifier.heightIn(min = coverSize),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (cover != null) CoverImage(cover, coverSize)
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "$role${release.credit}",
                        style = MaterialTheme.typography.labelSmall,
                        color = color,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.wearMarquee(),
                    )
                    Text(
                        text = "${album.releaseDate.take(4)} · ${album.typeLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    if (compact) {
                        Text(
                            text = "${album.tracks.size} 首 · 查看 ›",
                            style = MaterialTheme.typography.bodySmall,
                            color = color,
                            maxLines = 1,
                        )
                    }
                }
            }
            Text(
                text = album.title,
                style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = if (LocalAnimationsEnabled.current) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().wearMarquee(),
            )
            if (!compact) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${album.tracks.size} 首",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("查看曲目 ›", style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
                }
            }
        }
    }
}
