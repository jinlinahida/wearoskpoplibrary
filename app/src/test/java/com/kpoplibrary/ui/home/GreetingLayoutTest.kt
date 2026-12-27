package com.kpoplibrary.ui.home

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyColumnDefaults
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import com.kpoplibrary.R
import com.kpoplibrary.data.GreetingNames
import com.kpoplibrary.data.LibraryRoomTestApplication
import com.kpoplibrary.ui.KPopTheme
import com.kpoplibrary.ui.LocalRoundMode
import com.kpoplibrary.ui.ThemeColor
import com.kpoplibrary.ui.createLibraryComposeRule
import com.kpoplibrary.ui.home.animation.LineForm
import com.kpoplibrary.ui.home.animation.LinePlayer
import com.kpoplibrary.ui.home.animation.LineProgram
import com.kpoplibrary.ui.home.greeting.GreetingContext
import com.kpoplibrary.ui.home.greeting.GreetingEngine
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = LibraryRoomTestApplication::class, sdk = [34], qualifiers = "zh-rCN-w240dp-h240dp-notround-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GreetingLayoutTest {
    @get:Rule val compose = createLibraryComposeRule()

    @Test
    fun longWavesReachBothScreenEdgesThroughListInsetsAndScrollFade() {
        val base = LineProgram.create(Random(14))
        val wave = base.scenes.first { it.form == LineForm.SINE }
        val player = LinePlayer(LineProgram(listOf(wave), base.palette))
        val visit = HomeVisit(player, 27, LocalDateTime.of(2026, 12, 20, 20, 15), null,
            GreetingOptions(false, false, null))
        lateinit var state: ScalingLazyListState
        compose.setContent {
            CompositionLocalProvider(LocalRoundMode provides false, LocalReduceMotion provides false) {
                KPopTheme(ThemeColor.PURPLE) {
                    state = rememberScalingLazyListState(initialCenterItemIndex = 0)
                    ScalingLazyColumn(
                        modifier = Modifier.fillMaxSize().background(Color.Black), state = state, autoCentering = null,
                        scalingParams = ScalingLazyColumnDefaults.scalingParams(edgeScale = 1f, edgeAlpha = 1f),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        item(key = HERO_KEY) {
                            // Advance a fixed scene by hand so we can also inspect the translucent layer.
                            GreetingHero(visit, { _, _ -> }, state, pageActive = false, animate = true,
                                modifier = Modifier.fillMaxWidth().fillParentMaxHeight())
                        }
                        item { Spacer(Modifier.fillParentMaxHeight()) }
                    }
                }
            }
        }
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        fun checkEdges() {
            val art = compose.onNodeWithTag("greeting-lines").fetchSemanticsNode().boundsInRoot
            compose.runOnIdle { view.draw(Canvas(image)) }
            for (x in listOf(0, image.width - 1)) {
                val lit = art.top.toInt().coerceAtLeast(0) until art.bottom.toInt()
                assertTrue("wave stopped before x=$x in $art",
                    lit.any { y -> android.graphics.Color.blue(image.getPixel(x, y)) > 48 })
            }
        }
        compose.runOnIdle { repeat(3) { player.advance(50) } }
        checkEdges()
        compose.runOnIdle { repeat(8) { player.advance(50) } }
        checkEdges()
        compose.runOnIdle { state.dispatchRawDelta(image.height * .18f) }
        checkEdges()
    }

    @Test
    fun measuredChineseNamesAndEmojiFitAsWholeLinesOnRoundAndSquareWatches() {
        val today = LocalDateTime.of(2026, 12, 20, 20, 15)
        val sentence = GreetingContext(today, today.toLocalDate(), GreetingNames(listOf("哈啾")))
        val seed = (0..10000).first {
            GreetingEngine.choose(sentence, Random(it)) { text -> text }?.main == "晚上好，哈啾"
        }
        fun createVisit(source: GreetingContext, random: Int) =
            HomeVisit(LinePlayer(LineProgram.create(Random(14))), random, source.now,
                source.previous, GreetingOptions(true, true, null)).also { it.words = source }
        var visit by mutableStateOf(createVisit(sentence, seed))
        var diameter by mutableStateOf(192)
        var scale by mutableStateOf(1f)
        var round by mutableStateOf(true)
        lateinit var state: ScalingLazyListState
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, scale), LocalRoundMode provides round) {
                KPopTheme(ThemeColor.PURPLE) {
                    state = rememberScalingLazyListState(initialCenterItemIndex = 0)
                    ScalingLazyColumn(
                        modifier = Modifier.size(diameter.dp), state = state, autoCentering = null,
                        scalingParams = ScalingLazyColumnDefaults.scalingParams(edgeScale = 1f, edgeAlpha = 1f),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        item(key = HERO_KEY) {
                            GreetingHero(visit, { _, _ -> }, state, true, false,
                                Modifier.fillMaxWidth().fillParentMaxHeight())
                        }
                        item { Spacer(Modifier.fillParentMaxHeight()) }
                    }
                }
            }
        }
        compose.onNodeWithText("晚上好，哈啾").assertIsDisplayed()
        compose.onNodeWithText("今天想见谁？").assertIsDisplayed()
        val labels = hasAnyAncestor(hasTestTag(HERO_KEY)) and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)
        fun checkLayout() {
            val box = compose.onNodeWithTag(HERO_KEY).fetchSemanticsNode().boundsInRoot
            val art = compose.onNodeWithTag("greeting-lines").fetchSemanticsNode().boundsInRoot
            assertEquals(box.center.x, art.center.x, 1f)
            assertTrue(art.top >= box.top + box.height * .125f)
            val lines = compose.onAllNodes(labels).fetchSemanticsNodes().sortedBy { it.boundsInRoot.top }
            assertTrue(lines.size in 1..2)
            var bottom = art.bottom
            for (node in lines) {
                val line = node.boundsInRoot
                assertEquals(box.center.x, line.center.x, 1f)
                assertTrue("overlap at $line", line.top > bottom)
                assertTrue(line.bottom < box.top + box.height * .84f)
                if (round) {
                    val x = line.width * .5f
                    val y = maxOf(abs(line.top - box.center.y), abs(line.bottom - box.center.y))
                    assertTrue("unsafe chord at $line in $box", hypot(x, y) <= box.height * .5f)
                }
                val results = mutableListOf<TextLayoutResult>()
                compose.runOnIdle { node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results) }
                val layout = results.single()
                assertEquals(FontFamily(Font(R.font.greeting_regular)), layout.layoutInput.style.fontFamily)
                assertEquals(1, layout.lineCount)
                assertFalse(layout.hasVisualOverflow || layout.isLineEllipsized(0))
                bottom = line.bottom
            }
        }
        checkLayout()
        for (name in listOf("S2U", "ONCE", "민지")) {
            visit = createVisit(sentence.copy(names = GreetingNames(listOf(name))), seed)
            compose.onNodeWithText("晚上好，$name").assertIsDisplayed()
            checkLayout()
        }
        val longGreeting = "周日愉快，哈啾"
        val sunday = (0..10000).first {
            GreetingEngine.choose(sentence, Random(it)) { value -> value }?.main == longGreeting
        }
        visit = createVisit(sentence, sunday)
        val viewport = compose.onNodeWithTag(HERO_KEY).fetchSemanticsNode().boundsInRoot
        compose.runOnIdle { state.dispatchRawDelta(viewport.height * .44f) }
        val moving = compose.onNodeWithText(longGreeting).fetchSemanticsNode().boundsInRoot
        assertTrue(moving.top < viewport.height * .25f)
        assertTrue(hypot(moving.width / 2, viewport.center.y - moving.top) <= viewport.height / 2)
        compose.runOnIdle { state.dispatchRawDelta(-viewport.height) }
        val late = sentence.copy(now = today.withHour(2))
        val night = (0..10000).first {
            GreetingEngine.choose(late, Random(it)) { value -> value }?.main == "嗨，夜猫子 🥱"
        }
        visit = createVisit(late, night)
        compose.onNodeWithText("嗨，夜猫子 🥱").assertIsDisplayed()
        checkLayout()
        val longNames = sentence.copy(names = GreetingNames(
            listOf("A fandom name too wide for the smallest watch"), listOf("A long stage name")))
        for (size in listOf(160, 192, 227)) for (font in listOf(1f, 1.35f, 1.6f)) {
            diameter = size
            scale = font
            round = size != 192
            visit = createVisit(longNames, seed)
            checkLayout()
            visit = createVisit(sentence, seed)
            checkLayout()
        }
    }
}
