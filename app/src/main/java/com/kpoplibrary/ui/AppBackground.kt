package com.kpoplibrary.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer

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
    animationsEnabled: Boolean = LocalAnimationsEnabled.current,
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor),
    ) {
        // 顶部光晕半圆：形成静态漫反射光晕，避免无限动画持续刷新消耗手表电量
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .graphicsLayer {
                    translationY = -size.height * 0.5f
                    alpha = ambientAlpha
                }
                .background(
                    shape = CircleShape,
                    brush = Brush.radialGradient(
                        listOf(animatedColor, Color.Transparent),
                    ),
                ),
        )
        content()
    }
}
