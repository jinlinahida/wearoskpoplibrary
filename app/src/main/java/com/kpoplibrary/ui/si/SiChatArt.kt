package com.kpoplibrary.ui.si

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme

@Composable
internal fun SiChatMark(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val bubble = remember {
        Path().apply {
            fillType = PathFillType.EvenOdd
            moveTo(22f, 6f)
            cubicTo(10.6f, 6f, 2f, 13.4f, 2f, 23.5f)
            cubicTo(2f, 28.4f, 4.1f, 32.6f, 7.8f, 35.7f)
            cubicTo(7.7f, 38.4f, 6.7f, 40.7f, 5.3f, 42.8f)
            cubicTo(4.7f, 43.8f, 5.4f, 44.8f, 6.7f, 44.6f)
            cubicTo(10.9f, 44f, 14.2f, 42.5f, 17.1f, 40.2f)
            cubicTo(18.7f, 40.6f, 20.4f, 40.8f, 22f, 40.8f)
            cubicTo(33.4f, 40.8f, 42f, 33.4f, 42f, 23.5f)
            cubicTo(42f, 13.4f, 33.4f, 6f, 22f, 6f)
            close()
            sparkle(22f, 23.5f, 11.6f)
        }
    }
    val glint = remember { Path().apply { sparkle(39f, 8.5f, 7.7f) } }
    val fill = remember(colors) {
        Brush.linearGradient(
            listOf(lerp(colors.primary, Color.White, .72f), colors.primary, colors.primaryDim),
            start = Offset(8f, 5f), end = Offset(35f, 40f),
        )
    }
    Canvas(modifier) {
        scale(size.minDimension / 48f, pivot = Offset.Zero) {
            drawPath(bubble, fill)
            drawPath(glint, Color.Black, style = Stroke(4f))
            drawPath(glint, colors.primary)
        }
    }
}

private fun Path.sparkle(x: Float, y: Float, r: Float) {
    val bend = r * .25f
    moveTo(x, y - r)
    cubicTo(x + bend, y - bend, x + bend, y - bend, x + r, y)
    cubicTo(x + bend, y + bend, x + bend, y + bend, x, y + r)
    cubicTo(x - bend, y + bend, x - bend, y + bend, x - r, y)
    cubicTo(x - bend, y - bend, x - bend, y - bend, x, y - r)
    close()
}

internal enum class ChatIcon { Keyboard, More, Send, Stop, Retry, New, History, Sources, Expand, Collapse, Settings }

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
                ChatIcon.History -> {
                    drawArc(tint, -167f, 304f, false, Offset(3f, 3f), Size(18f, 18f), style = stroke)
                    line(3f, 5f, 3f, 10f)
                    line(3f, 10f, 8f, 10f)
                    line(12f, 7f, 12f, 12f)
                    line(12f, 12f, 15.5f, 14f)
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
