package com.kpoplibrary.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import com.kpoplibrary.data.Album
import com.kpoplibrary.data.AlbumCover
import com.kpoplibrary.data.AlbumCovers

internal val LocalAlbumCovers = staticCompositionLocalOf<AlbumCovers?> { null }

@Composable
internal fun rememberCover(album: Album): AlbumCover? {
    val source = LocalAlbumCovers.current ?: return null
    return key(source, album.id, album.title) {
        val cover by produceState(source.cached(album)) {
            if (value == null) value = source.load(album)
        }
        cover
    }
}

internal val AlbumCover?.tone: Color
    @Composable get() = this?.let { Color(it.rgb or 0xff000000.toInt()) }
        ?: MaterialTheme.colorScheme.primary

// 深色渐变保留封面的色相。文字用浅色，亮色封面也有稳定的对比度。
internal fun albumBackground(tone: Color): Brush = Brush.linearGradient(
    listOf(lerp(Color(0xff101014), tone, .39f), lerp(Color(0xff101014), tone, .09f))
)

internal fun albumAccent(tone: Color): Color = lerp(tone, Color.White, .70f)

@Composable
internal fun CoverImage(cover: AlbumCover, size: Dp) {
    val shape = RoundedCornerShape(size * .14f)
    Image(
        bitmap = cover.bitmap.asImageBitmap(),
        contentDescription = null,
        modifier = Modifier.size(size).clip(shape).border(.5.dp, Color.White.copy(alpha = .2f), shape),
    )
}
