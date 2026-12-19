package com.kpoplibrary.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.kpoplibrary.R
import com.kpoplibrary.ui.home.greeting.Greeting
import com.kpoplibrary.ui.home.greeting.GreetingEngine
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

// Home only. The subset pairs light CJK strokes and centered punctuation with serif names.
// Keep measurement and Wear Text on the same face, with system fallback for emoji.
private val greetingTypeface = FontFamily(Font(R.font.greeting_regular))

internal data class GreetingLine(val text: String, val style: TextStyle, val top: Dp)

internal data class GreetingLayout(
    val greeting: Greeting,
    val main: GreetingLine,
    val supporting: GreetingLine?
)

@Composable
internal fun rememberGreetingLayout(
    visit: HomeVisit,
    width: Dp,
    height: Dp,
    diameter: Dp,
    round: Boolean
): GreetingLayout? {
    val request = visit.words ?: return null
    val density = LocalDensity.current
    val type = MaterialTheme.typography.bodyLarge
    val measurer = rememberTextMeasurer()
    return remember(request, visit, type, measurer, width, height, diameter, round, density) {
        with(density) {
            val d = diameter.value
            val gap = (d * .019f).coerceIn(3f, 5f).dp
            val primary = (d * .101f).coerceIn(18f, 21f)
            val secondary = (d * .084f).coerceIn(15f, 17f)
            fun style(size: Float, color: Color) = type.copy(
                fontFamily = greetingTypeface, fontSynthesis = FontSynthesis.None,
                color = color, fontWeight = FontWeight.Normal, textAlign = TextAlign.Center,
                fontSize = size.sp, lineHeight = (size * 1.18f).sp, letterSpacing = 0.sp
            )

            // Measure the whole sentence, including the actual name and any fallback emoji font.
            // The narrower chord at the bottom edge of each line is the limiting width on a watch.
            fun layout(text: Greeting, reduction: Float): GreetingLayout? {
                val title = style(primary - reduction, Color(0xFFF5F5F5))
                val subtitle = style(secondary - reduction * .65f, Color(0xFFA6A6A6))
                val first = measurer.singleLine(text.main, title)
                val second = text.supporting?.let { measurer.singleLine(it, subtitle) }
                val firstHeight = first.height.toDp()
                val secondHeight = second?.height?.toDp() ?: 0.dp
                val block = firstHeight + if (second == null) 0.dp else gap + secondHeight
                val center = height * .5f + diameter * if (second != null) .14f else .109f
                val top = minOf(center - block * .5f, height * .5f + diameter * .308f - block)
                fun fits(px: Int, bottom: Dp): Boolean {
                    val y = ((bottom - height * .5f) / (diameter * .5f)).coerceIn(0f, 1f)
                    val chord = if (round) diameter * sqrt(1f - y * y) - 8.dp else width
                    return px <= min(width.toPx() - 2f, chord.toPx())
                }
                if (!fits(first.width, top + firstHeight) || top < height * .5f - diameter * .082f) return null
                if (second != null && !fits(second.width, top + block)) return null
                return GreetingLayout(
                    text, GreetingLine(text.main, title, top),
                    text.supporting?.let { GreetingLine(it, subtitle, top + firstHeight + gap) }
                )
            }

            GreetingEngine.choose(request, Random(visit.textSeed)) { text ->
                layout(text, 0f) ?: layout(text, 1.5f)
            } ?: GreetingLayout(
                Greeting.Short, GreetingLine(Greeting.Short.main, style(16f, Color(0xFFF5F5F5)), height * .51f), null
            )
        }
    }
}

private fun TextMeasurer.singleLine(text: String, style: TextStyle) =
    measure(text, style, softWrap = false, maxLines = 1).size

@Composable
internal fun GreetingText(line: GreetingLine, modifier: Modifier) {
    Text(text = line.text, style = line.style, modifier = modifier, softWrap = false, maxLines = 1)
}
