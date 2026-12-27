package com.kpoplibrary.ui.si

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme

@Composable
internal fun SiWave(modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val step = size.width / 11f
        val heights = listOf(.12f, .26f, .57f, .34f, .86f, .49f, .73f, .38f, .49f, .22f, .12f)
        heights.forEachIndexed { index, height ->
            val x = step * (index + .5f)
            val y = size.height * .5f * height
            drawLine(color, Offset(x, center.y - y), Offset(x, center.y + y),
                strokeWidth = step * .55f, cap = StrokeCap.Round)
        }
    }
}

internal enum class ChatIcon { Keyboard, More, Send, Stop, Retry, New, Sources, Expand, Collapse, Settings }

@Composable
internal fun ChatGlyph(icon: ChatIcon, tint: Color, modifier: Modifier = Modifier.size(20.dp)) {
    Canvas(modifier) {
        scale(size.minDimension / 24f, pivot = Offset.Zero) {
            val stroke = Stroke(width = 2f, cap = StrokeCap.Round)
            fun line(x: Float, y: Float, x2: Float, y2: Float) {
                drawLine(tint, Offset(x, y), Offset(x2, y2), stroke.width, StrokeCap.Round)
            }
            when (icon) {
                ChatIcon.Keyboard -> {
                    drawRoundRect(tint, Offset(1.5f, 5f), Size(21f, 14f), CornerRadius(3f),
                        style = Stroke(1.6f))
                    for (y in listOf(8.7f, 12f)) for (x in 0..4) {
                        drawCircle(tint, .9f, Offset(5f + x * 3.5f, y))
                    }
                    line(8f, 15.5f, 16f, 15.5f)
                }
                ChatIcon.More -> for (x in 0..2) drawCircle(tint, 2f, Offset(5f + x * 7f, 12f))
                ChatIcon.Settings -> {
                    line(3f, 7f, 12f, 7f)
                    line(18f, 7f, 21f, 7f)
                    drawCircle(tint, 3f, Offset(15f, 7f), style = stroke)
                    line(3f, 17f, 6f, 17f)
                    line(12f, 17f, 21f, 17f)
                    drawCircle(tint, 3f, Offset(9f, 17f), style = stroke)
                }
                ChatIcon.Send -> {
                    line(12f, 20f, 12f, 4f)
                    line(5f, 11f, 12f, 4f)
                    line(19f, 11f, 12f, 4f)
                }
                ChatIcon.Stop -> drawRoundRect(tint, Offset(5f, 5f), Size(14f, 14f), CornerRadius(3f))
                ChatIcon.Retry -> {
                    drawArc(tint, -154f, 300f, false, Offset(4f, 4f), Size(16f, 16f), style = stroke)
                    line(4f, 4f, 4f, 10f)
                    line(4f, 10f, 10f, 10f)
                }
                ChatIcon.New -> {
                    line(12f, 4f, 12f, 20f)
                    line(4f, 12f, 20f, 12f)
                }
                ChatIcon.Sources -> {
                    drawCircle(tint, 10f, Offset(12f, 12f), style = stroke)
                    drawOval(tint, Offset(7.5f, 2f), Size(9f, 20f), style = Stroke(1.6f))
                    line(3f, 12f, 21f, 12f)
                }
                ChatIcon.Expand, ChatIcon.Collapse -> {
                    val dy = if (icon == ChatIcon.Expand) 3f else -3f
                    line(6f, 12f - dy, 12f, 12f + dy)
                    line(18f, 12f - dy, 12f, 12f + dy)
                }
            }
        }
    }
}
