package com.kpoplibrary.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * 顶部环境光背景（Top Spotlight Ambient Background）。
 * - 纯黑底色保证 OLED 屏幕省电特性；
 * - 顶部居中半球状径向渐变，形成柔和自然的漫反射顶光，衬托卡片通透度；
 * - 联动 K-POP 主题色彩并支持平滑过渡与呼吸光晕。
 */
@Composable
fun TopSpotlightBackground(
    themeColor: ThemeColor,
    modifier: Modifier = Modifier,
    animationsEnabled: Boolean = true,
    backgroundColor: Color = Color.Black,
    ambientAlpha: Float = 0.42f,
    content: @Composable BoxScope.() -> Unit,
) {
    val targetColor = themeColor.primary
    val animatedColor by if (animationsEnabled) {
        animateColorAsState(
            targetValue = targetColor,
            animationSpec = tween(durationMillis = 500, easing = LinearOutSlowInEasing),
            label = "spotlightColorTransition",
        )
    } else {
        remember(targetColor) { mutableStateOf(targetColor) }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "spotlightBreathing")
    val breathingAlpha by if (animationsEnabled) {
        infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = 0.75f,
            animationSpec = infiniteRepeatable(
                animation = tween(easing = EaseInOutCubic, durationMillis = 2000),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "spotlightBreathingAlpha",
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }

    val currentAlpha = ambientAlpha * breathingAlpha
    val localDensity = LocalDensity.current
    var circleHeight by remember { mutableStateOf(0.dp) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor),
    ) {
        // 顶部光晕半圆：形成舞台漫反射光晕
        Box(
            modifier = Modifier
                .offset(y = circleHeight * -0.5f)
                .fillMaxWidth()
                .aspectRatio(1f)
                .alpha(currentAlpha)
                .background(
                    shape = CircleShape,
                    brush = Brush.radialGradient(
                        listOf(animatedColor, Color.Transparent),
                    ),
                )
                .onSizeChanged {
                    circleHeight = with(localDensity) { it.height.toDp() }
                },
        )
        content()
    }
}
