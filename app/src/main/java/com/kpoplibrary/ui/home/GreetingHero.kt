package com.kpoplibrary.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import com.kpoplibrary.ui.LocalAnimationsEnabled
import com.kpoplibrary.ui.LocalRoundMode
import com.kpoplibrary.ui.home.animation.GenerativeLineCanvas
import com.kpoplibrary.ui.home.animation.smooth
import kotlin.math.sin
import kotlin.math.sqrt

internal const val HERO_KEY = "greeting-hero"
private const val MIN_ART_SCALE = .85f

@Composable
internal fun GreetingHero(
    visit: HomeVisit?,
    onShown: (HomeVisit, String) -> Unit,
    list: ScalingLazyListState,
    pageActive: Boolean,
    animate: Boolean,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier.testTag(HERO_KEY), contentAlignment = Alignment.TopCenter) {
        if (visit == null) return@BoxWithConstraints

        // The list keeps its 10dp horizontal insets on both sides, including on square displays.
        val viewportHeight = maxHeight
        val viewportWidth = maxWidth + 20.dp
        val diameter = minOf(viewportHeight, viewportWidth)
        val round = LocalRoundMode.current
        val layout = rememberGreetingLayout(visit, maxWidth, maxHeight, diameter, round)
        val scroll by remember(list) {
            derivedStateOf {
                // Wear reports item centers relative to the center of the viewport. Prefetched
                // items can still be composed outside the viewport.
                val hero = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == HERO_KEY }
                if (hero == null || hero.size <= 0) 1f
                else (-hero.offset.toFloat() / hero.size).coerceIn(0f, 1f)
            }
        }
        val motion = animate && LocalAnimationsEnabled.current && systemMotionAllowed()
        val player = visit.animation
        val firstLine = layout?.main?.top ?: maxHeight * .52f
        val available = firstLine - (maxHeight - diameter) * .5f - diameter * .193f
        val artHeight = minOf(diameter * .325f, available.coerceAtLeast(diameter * .17f))
        val idealCenter = maxHeight * .5f - diameter * if (layout?.supporting != null) .15f else .114f
        val artTop = minOf(idealCenter - artHeight * .5f, firstLine - diameter * .022f - artHeight)
        val artBottom = (artTop + artHeight) / maxHeight
        val textBottom = (layout?.supporting?.top ?: firstLine) / maxHeight
        val artVisible by remember(list, artBottom) { derivedStateOf { scroll < artBottom } }
        val textVisible by remember(list, textBottom) { derivedStateOf { scroll < textBottom } }
        val active = screenInteractive() && pageActive
        // Stop as soon as the drawing itself has left the viewport, even when a prefetched
        // item or the chevron still occupies part of the list.
        PlayWhileVisible(player, active && motion && artVisible)
        LaunchedEffect(active, textVisible, visit, layout?.greeting?.id) {
            if (active && textVisible && layout != null) onShown(visit, layout.greeting.id)
        }
        val intro by remember(player, motion, list, artBottom) {
            derivedStateOf { if (motion && artVisible) player.millis.coerceAtMost(420L).toFloat() else 420f }
        }
        GenerativeLineCanvas(
            player = player,
            animated = motion,
            modifier = Modifier
                .offset(y = artTop)
                // Keep the translucent layer wide enough to cover both list insets even
                // when scrolling scales it down. Only the height sets the motif size.
                .requiredSize(width = viewportWidth / MIN_ART_SCALE, height = artHeight)
                .testTag("greeting-lines")
                .graphicsLayer {
                    val enter = smooth(intro / 320f)
                    alpha = (.3f + .7f * enter) * (1f - smooth(scroll / .65f))
                    translationY = (1f - enter) * 3.dp.toPx()
                    scaleX = 1f - smooth(scroll / artBottom) * (1f - MIN_ART_SCALE)
                    scaleY = scaleX
                }
        )
        if (layout != null) {
            val trail by remember(list) { derivedStateOf { .06f * smooth(scroll / .55f) } }
            @Composable
            fun line(value: GreetingLine, delay: Int) {
                // Place the text before applying opacity. Moving it inside a translucent
                // layer can clip the baseline on software-rendered watch canvases.
                GreetingText(value, Modifier.offset {
                    IntOffset(0, (value.top + diameter * trail).roundToPx())
                }.graphicsLayer {
                    val enter = smooth((intro - delay) / 300f)
                    val d = diameter.toPx()
                    val h = viewportHeight.toPx()
                    translationY = (1f - enter) * 3.dp.toPx()
                    val top = ((value.top + diameter * trail).toPx() + translationY - h * scroll - (h - d) * .5f) / d
                    val fade = enter * (1f - smooth((scroll - .16f) / .66f))
                    if (round) {
                        // The safe chord narrows again near twelve o'clock. Fade the entire line
                        // before either end of a wide name can cross the physical screen edge.
                        val y = top.coerceIn(0f, .5f)
                        val width = 2f * d * sqrt(y * (1f - y)) - 8.dp.toPx()
                        val fit = width / size.width.coerceAtLeast(1f)
                        scaleX = minOf(1f - .13f * smooth((.32f - y) / .25f), fit).coerceAtLeast(.75f)
                        scaleY = scaleX
                        alpha = fade * smooth(y / .15f) * smooth((fit - .75f) / .15f)
                    } else {
                        alpha = fade * smooth(top / .12f)
                    }
                })
            }
            line(layout.main, 15)
            layout.supporting?.let { line(it, 95) }
        }
        Canvas(
            Modifier.offset(y = maxHeight * .88f - 4.dp).size(12.dp, 8.dp)
                .graphicsLayer {
                    alpha = .32f * smooth(intro / 350f) * (1f - smooth(scroll / .13f))
                    translationY = if (motion && scroll < .13f) sin(player.millis * .0026f) * 1.25.dp.toPx() else 0f
                }
        ) {
            val tip = Offset(center.x, size.height * .73f)
            val y = size.height * .31f
            drawLine(Color.White, Offset(size.width * .13f, y), tip, 1.dp.toPx(), StrokeCap.Round)
            drawLine(Color.White, tip, Offset(size.width * .87f, y), 1.dp.toPx(), StrokeCap.Round)
        }
    }
}
