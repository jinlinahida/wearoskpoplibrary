package com.kpoplibrary.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import com.kpoplibrary.R

@Composable
internal fun BiasHeart() {
    val label = stringResource(R.string.celebration_bias)
    Canvas(Modifier.size(13.dp).semantics { contentDescription = label }) {
        scale(size.width / 20f, pivot = Offset.Zero) {
            drawPath(Path().apply {
                moveTo(10f, 18f)
                cubicTo(7f, 16f, 1f, 11f, 1f, 7f)
                cubicTo(1f, 1f, 8f, 0f, 10f, 5f)
                cubicTo(12f, 0f, 19f, 1f, 19f, 7f)
                cubicTo(19f, 11f, 13f, 16f, 10f, 18f)
                close()
            }, ThemeColor.PINK.primary)
        }
    }
}

/** 108 × 64 的矢量插画，跟随应用配色，不依赖网络、艺人照片或系统表情字体。 */
@Composable
internal fun CelebrationArt(birthday: Boolean, height: Dp) {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.height(height).aspectRatio(108f / 64f, matchHeightConstraintsFirst = true)) {
        scale(size.height / 64f, pivot = Offset.Zero) {
            val gold = Color(0xFFFFD88A)
            val rose = ThemeColor.PINK.primary
            sparkle(19f, 28f, 6f, gold)
            sparkle(87f, 18f, 5f, colors.primary)
            sparkle(91f, 43f, 4f, gold)
            drawLine(rose, Offset(29f, 12f), Offset(32f, 16f), 2.8f, StrokeCap.Round)
            drawLine(rose, Offset(96f, 31f), Offset(100f, 29f), 2.8f, StrokeCap.Round)
            drawLine(colors.primary, Offset(14f, 46f), Offset(18f, 42f), 2.8f, StrokeCap.Round)
            drawCircle(colors.primary, 1.6f, Offset(8f, 21f))
            drawCircle(gold, 1.5f, Offset(73f, 10f))
            if (birthday) cake(colors.primary, colors.primaryDim, colors.primaryContainer)
            else award(colors.primary, colors.primaryDim, gold)
        }
    }
}

private fun DrawScope.sparkle(x: Float, y: Float, r: Float, color: Color) {
    drawPath(Path().apply {
        moveTo(x, y - r)
        quadraticTo(x + r * .18f, y - r * .18f, x + r, y)
        quadraticTo(x + r * .18f, y + r * .18f, x, y + r)
        quadraticTo(x - r * .18f, y + r * .18f, x - r, y)
        quadraticTo(x - r * .18f, y - r * .18f, x, y - r)
        close()
    }, color)
}

private fun DrawScope.cake(light: Color, mid: Color, dark: Color) {
    // 蛋糕托、夹层和奶油。
    drawRoundRect(light, Offset(25f, 55f), Size(58f, 4f), CornerRadius(2f))
    drawRoundRect(
        Brush.linearGradient(listOf(light, mid, dark), Offset(35f, 33f), Offset(80f, 65f)),
        Offset(31f, 30f), Size(46f, 25f), CornerRadius(3f),
    )
    drawRect(Color.White.copy(alpha = .62f), Offset(31f, 45f), Size(46f, 3f))
    drawPath(Path().apply {
        moveTo(30f, 31f)
        quadraticTo(30f, 25f, 36f, 25f)
        lineTo(72f, 25f)
        quadraticTo(78f, 25f, 78f, 31f)
        lineTo(78f, 35f)
        cubicTo(78f, 41f, 70f, 41f, 70f, 35f)
        cubicTo(70f, 31f, 64f, 31f, 64f, 35f)
        lineTo(64f, 38f)
        cubicTo(64f, 44f, 56f, 44f, 56f, 38f)
        cubicTo(56f, 33f, 50f, 33f, 50f, 37f)
        cubicTo(50f, 42f, 42f, 42f, 42f, 36f)
        cubicTo(42f, 31f, 37f, 31f, 37f, 35f)
        cubicTo(37f, 40f, 30f, 40f, 30f, 35f)
        close()
    }, Brush.verticalGradient(listOf(Color.White, Color(0xFFFFEBF2)), 25f, 43f))
    // 斜纹蜡烛与烛光。
    drawRoundRect(light, Offset(51f, 15f), Size(6f, 10f), CornerRadius(1f))
    drawLine(dark, Offset(51f, 20f), Offset(57f, 17f), 1.7f)
    drawLine(dark, Offset(51f, 24f), Offset(57f, 21f), 1.7f)
    drawCircle(Brush.radialGradient(
        listOf(Color(0x57FFB759), Color.Transparent), Offset(54f, 9f), 16f
    ), 16f, Offset(54f, 9f))
    drawPath(Path().apply {
        moveTo(54f, 1f)
        cubicTo(53f, 4f, 49f, 6f, 50f, 10f)
        cubicTo(51f, 15f, 59f, 14f, 58f, 8f)
        quadraticTo(57f, 4f, 54f, 1f)
    }, Brush.verticalGradient(listOf(Color(0xFFFFF6CC), Color(0xFFFFB54D)), 1f, 13f))
}

private fun DrawScope.award(light: Color, mid: Color, gold: Color) {
    drawPath(Path().apply {
        moveTo(39f, 33f)
        lineTo(69f, 33f)
        lineTo(76f, 57f)
        lineTo(66f, 54f)
        lineTo(60f, 62f)
        lineTo(54f, 43f)
        lineTo(48f, 62f)
        lineTo(42f, 54f)
        lineTo(32f, 57f)
        close()
    }, Brush.verticalGradient(listOf(mid, light), 42f, 62f))
    drawCircle(Brush.linearGradient(listOf(Color.White, light), Offset(39f, 9f), Offset(66f, 47f)),
        21f, Offset(54f, 26f))
    drawCircle(mid, 17f, Offset(54f, 26f))
    drawPath(Path().apply {
        moveTo(54f, 12f)
        lineTo(58f, 21f)
        lineTo(68f, 22f)
        lineTo(61f, 29f)
        lineTo(63f, 39f)
        lineTo(54f, 34f)
        lineTo(45f, 39f)
        lineTo(47f, 29f)
        lineTo(40f, 22f)
        lineTo(50f, 21f)
        close()
    }, Brush.verticalGradient(listOf(Color.White, gold), 12f, 39f))
}
