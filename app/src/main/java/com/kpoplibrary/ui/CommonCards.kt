package com.kpoplibrary.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonColors
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme

/**
 * 手表端平滑走马灯修饰符：**只用于列表行里的一行式名称**，详情正文不要用它。
 * - 文本未超出容器宽度时：完全静止，0 渲染开销；
 * - 文本超出容器宽度时：停留 1.2 秒后平滑向左循环滚动；
 * - 默认跟随设置里的「启用动画」开关，关闭时保持静止截断。
 */
@Composable
fun Modifier.wearMarquee(
    animationsEnabled: Boolean = LocalAnimationsEnabled.current,
    initialDelayMillis: Int = 1200,
    repeatDelayMillis: Int = 1200,
    iterations: Int = Int.MAX_VALUE,
): Modifier {
    return if (animationsEnabled) {
        this.basicMarquee(
            iterations = iterations,
            initialDelayMillis = initialDelayMillis,
            repeatDelayMillis = repeatDelayMillis,
        )
    } else {
        this
    }
}

val CardBorderColor: Color = Color(54, 54, 54, 255)
val CardBorderWidth: Dp = 0.4.dp
val CardBackgroundColor: Color = Color(38, 38, 38, 77)
val CardShape: Shape = RoundedCornerShape(12.dp)

private const val PRESS_SPRING_DAMPING = 0.5f
private const val PRESS_SPRING_STIFFNESS = 300f
private const val PRESS_SCALE_TARGET = 0.96f

/**
 * 紧凑灵动的触觉按压反馈修饰符：
 * - 按下时平滑缩放至 0.96f，松手 150ms 弹性回弹；
 * - 消除系统默认水波纹涟漪，联动触觉马达直驱。
 */
@Composable
fun Modifier.wearPressFeedback(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    hapticEnabled: Boolean = LocalHapticEnabled.current,
    intensity: HapticIntensity = LocalHapticIntensity.current,
): Modifier {
    if (!enabled) return this

    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) PRESS_SCALE_TARGET else 1.0f,
        animationSpec = spring(
            dampingRatio = PRESS_SPRING_DAMPING,
            stiffness = PRESS_SPRING_STIFFNESS,
            visibilityThreshold = 0.001f,
        ),
        label = "wearPressScale",
    )

    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** 无底色的文字和图标入口沿用应用按压、触感及无障碍反馈。 */
@Composable
internal fun Modifier.wearClickable(label: String? = null, onClick: () -> Unit): Modifier {
    val interactions = remember { MutableInteractionSource() }
    val context = LocalContext.current
    val intensity = LocalHapticIntensity.current
    val haptic = LocalHapticEnabled.current
    return wearPressFeedback(interactions, enabled = LocalAnimationsEnabled.current).clickable(
        interactionSource = interactions, indication = null, role = Role.Button, onClickLabel = label,
    ) {
        if (haptic) AppHaptics.click(context, intensity = intensity, enabled = true)
        onClick()
    }
}

object KPopCardDefaults {
    val borderStroke: BorderStroke
        get() = BorderStroke(
            width = CardBorderWidth,
            brush = Brush.linearGradient(
                colors = listOf(CardBorderColor, Color.Transparent),
                start = Offset.Zero,
                end = Offset.Infinite,
            ),
        )

    @Composable
    fun buttonColors(
        containerColor: Color = CardBackgroundColor,
        contentColor: Color = Color.White,
        disabledContainerColor: Color = CardBackgroundColor.copy(alpha = 0.2f),
        disabledContentColor: Color = Color.White.copy(alpha = 0.38f),
    ): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = containerColor,
        contentColor = contentColor,
        disabledContainerColor = disabledContainerColor,
        disabledContentColor = disabledContentColor,
    )
}

/**
 * 微光渐变边框 + 半透明底色的通用卡片按钮。
 */
@Composable
fun KPopCardButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = KPopCardDefaults.buttonColors(),
    border: BorderStroke? = KPopCardDefaults.borderStroke,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit,
) {
    val hapticEnabled = LocalHapticEnabled.current
    val intensity = LocalHapticIntensity.current
    val context = LocalContext.current

    Button(
        onClick = {
            if (hapticEnabled) {
                AppHaptics.click(context, intensity = intensity, enabled = true)
            }
            onClick()
        },
        modifier = modifier.wearPressFeedback(interactionSource, enabled = enabled),
        enabled = enabled,
        shape = shape,
        colors = colors,
        border = border,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

/**
 * 具有对角微光渐变边框和半透明暗色背景的展示卡片。
 */
@Composable
fun KPopCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Shape = CardShape,
    borderColor: Color = CardBorderColor,
    borderWidth: Dp = CardBorderWidth,
    backgroundColor: Color = CardBackgroundColor,
    innerPaddingValues: PaddingValues = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hapticEnabled = LocalHapticEnabled.current
    val intensity = LocalHapticIntensity.current
    val context = LocalContext.current

    val clickableModifier = if (onClick != null) {
        Modifier
            .wearPressFeedback(interactionSource, enabled = true)
            .clickable(
                indication = null,
                interactionSource = interactionSource,
                onClick = {
                    if (hapticEnabled) {
                        AppHaptics.click(context, intensity = intensity, enabled = true)
                    }
                    onClick()
                },
            )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(clickableModifier)
            .clip(shape)
            .border(
                width = borderWidth,
                shape = shape,
                brush = Brush.linearGradient(
                    listOf(borderColor, Color.Transparent),
                    start = Offset.Zero,
                    end = Offset.Infinite,
                ),
            )
            .background(color = backgroundColor)
            .padding(innerPaddingValues),
        contentAlignment = contentAlignment,
    ) {
        content()
    }
}

/** 日期和设置摘要需要同时读完两行，短标签随可用宽度调整字号，无需等待滚动。 */
@Composable
internal fun CompactCardLabels(
    title: String,
    subtitle: String,
    heading: TextStyle,
    modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Start,
) {
    val caption = MaterialTheme.typography.bodySmall
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        BasicText(
            text = title, modifier = Modifier.fillMaxWidth(),
            style = heading.copy(color = Color.White, textAlign = align),
            maxLines = 1, autoSize = TextAutoSize.StepBased(9.sp, heading.fontSize, .5.sp),
        )
        BasicText(
            text = subtitle, modifier = Modifier.fillMaxWidth(),
            style = caption.copy(color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = align),
            maxLines = 1, autoSize = TextAutoSize.StepBased(9.sp, caption.fontSize, .5.sp),
        )
    }
}
