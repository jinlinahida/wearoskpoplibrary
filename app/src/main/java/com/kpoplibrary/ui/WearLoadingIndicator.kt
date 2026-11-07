package com.kpoplibrary.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text

/**
 * Google 官方标准 Material 3 Expressive 形状变形加载动画组件。
 * 在标准圆角四芒星、正圆、圆角八角花形、平滑四边形之间进行无缝流变，呈现纯粹几何美学。
 */
@Composable
fun ExpressiveShapeMorphingLoader(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    animationsEnabled: Boolean = LocalAnimationsEnabled.current,
) {
    val shape1Sparkle = remember {
        RoundedPolygon.star(
            numVerticesPerRadius = 4,
            innerRadius = 0.5f,
            rounding = CornerRounding(0.2f),
        )
    }
    val shape2Circle = remember {
        RoundedPolygon.circle(numVertices = 16)
    }
    val shape3Scallop = remember {
        RoundedPolygon.star(
            numVerticesPerRadius = 8,
            innerRadius = 0.75f,
            rounding = CornerRounding(0.15f),
        )
    }
    val shape4Squircle = remember {
        RoundedPolygon(
            numVertices = 4,
            rounding = CornerRounding(0.35f),
        )
    }

    val morphs = remember {
        listOf(
            Morph(shape1Sparkle, shape2Circle),
            Morph(shape2Circle, shape3Scallop),
            Morph(shape3Scallop, shape4Squircle),
            Morph(shape4Squircle, shape1Sparkle),
        )
    }

    val rawProgressState = if (animationsEnabled) {
        val infiniteTransition = rememberInfiniteTransition(label = "expressive_shape_morph")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 4f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "morph_progress",
        )
    } else {
        null
    }

    Canvas(modifier = modifier.size(size)) {
        val rawProgress = rawProgressState?.value ?: 0f
        val rotationDegrees = rawProgress * 90f
        val stage = rawProgress.toInt().coerceIn(0, morphs.size - 1)
        val stageFraction = rawProgress - stage
        val morphProgress = FastOutSlowInEasing.transform(stageFraction)
        val currentMorph = morphs[stage]

        val minDim = this.size.minDimension
        val scaleRadius = (minDim / 2f) * 0.9f
        val centerX = this.size.width / 2f
        val centerY = this.size.height / 2f

        val path = currentMorph.toPath(progress = morphProgress).asComposePath()

        withTransform({
            translate(left = centerX, top = centerY)
            rotate(degrees = rotationDegrees, pivot = Offset.Zero)
            scale(scaleX = scaleRadius, scaleY = scaleRadius, pivot = Offset.Zero)
        }) {
            drawPath(path = path, color = color)
        }
    }
}

/**
 * Wear OS 统一加载页/指示组件。
 */
@Composable
fun WearLoadingIndicator(
    label: String,
    modifier: Modifier = Modifier,
    animationsEnabled: Boolean = LocalAnimationsEnabled.current,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            ExpressiveShapeMorphingLoader(
                size = 36.dp,
                animationsEnabled = animationsEnabled,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
