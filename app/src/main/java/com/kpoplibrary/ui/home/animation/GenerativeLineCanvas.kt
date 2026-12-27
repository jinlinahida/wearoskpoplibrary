package com.kpoplibrary.ui.home.animation

import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Owned by the visit, not by the lazy item. It has no running job of its own. */
@Stable
internal class LinePlayer(val program: LineProgram) {
    var millis by mutableLongStateOf(0L)
        private set

    fun advance(deltaMillis: Long) {
        millis += deltaMillis.coerceIn(0L, 66L)
    }
}

@Composable
internal fun GenerativeLineCanvas(player: LinePlayer, animated: Boolean, modifier: Modifier) {
    Spacer(modifier.drawWithCache {
        val radius = (size.height * .5f).coerceAtLeast(1f)
        val halfSpan = size.width * .5f / radius
        val geometry = if (animated) LineGeometry(halfSpan) else null
        val gradient = LinearGradient(
            -radius * 1.32f, -radius * .6f, radius * 1.32f, radius * .6f,
            player.program.palette.colors, null, Shader.TileMode.MIRROR
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            shader = gradient
        }
        val path = Path()
        val unit = 1.dp.toPx()
        val still = if (animated) null else LineFrame().apply {
            sample(player.program.scenes.first().copy(form = LineForm.BLOOM, petals = 7, phase = .48f), 0, halfSpan)
        }
        onDrawBehind {
            val elapsed = if (animated) player.millis else 0L
            val frame = still ?: geometry!!.frame(player.program, elapsed)
            val t = elapsed * .00056f
            // Offset the coordinate system, then compensate the path. The gradient moves
            // without changing its local matrix (which can invalidate the native shader).
            val dx = radius * (.73f * sin(t) + frame.sweep * 2.4f * sin(t * 3.1f))
            val dy = radius * .21f * cos(t)

            val canvas = drawContext.canvas.nativeCanvas
            canvas.save()
            canvas.translate(center.x + dx, center.y + dy)
            for (i in 0 until frame.count) {
                val line = frame.lines[i]
                if (line.alpha < .004f) continue
                val xy = line.xy
                paint.alpha = (255f * line.alpha).roundToInt()
                paint.strokeWidth = unit * line.width
                paint.style = Paint.Style.STROKE
                path.rewind()
                path.moveTo(xy[0] * radius - dx, xy[1] * radius - dy)
                if (!line.straight) {
                    // Join adjacent samples at their midpoint with a shared tangent. Even a
                    // tightly wound helix stays smooth without increasing the sample count.
                    for (j in 1 until SEGMENTS) {
                        val x = xy[2 * j]
                        val y = xy[2 * j + 1]
                        path.quadTo(
                            x * radius - dx, y * radius - dy,
                            (x + xy[2 * j + 2]) * (.5f * radius) - dx,
                            (y + xy[2 * j + 3]) * (.5f * radius) - dy
                        )
                    }
                }
                path.lineTo(xy[2 * SEGMENTS] * radius - dx, xy[2 * SEGMENTS + 1] * radius - dy)
                canvas.drawPath(path, paint)
                if (line.startDot == 0f && line.endDot == 0f) continue
                paint.style = Paint.Style.FILL
                if (line.startDot > 0f) canvas.drawCircle(
                    xy[0] * radius - dx, xy[1] * radius - dy, line.startDot * unit, paint
                )
                if (line.endDot > 0f) canvas.drawCircle(
                    xy[2 * SEGMENTS] * radius - dx, xy[2 * SEGMENTS + 1] * radius - dy, line.endDot * unit, paint
                )
            }
            canvas.restore()
        }
    })
}
