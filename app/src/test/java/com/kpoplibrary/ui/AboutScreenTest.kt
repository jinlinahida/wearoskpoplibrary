package com.kpoplibrary.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.wear.compose.material3.AppScaffold
import com.kpoplibrary.BuildConfig
import com.kpoplibrary.R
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
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "zh-rCN-w192dp-h192dp-round-xhdpi")
class AboutScreenTest {
    @get:Rule val compose = createLibraryComposeRule()

    @Test fun roundAboutUsesLibraryIdentityAndKeepsTheDeveloperCardReadable() = checkPage()

    @Test
    @Config(qualifiers = "zh-rCN-w160dp-h160dp-round-xhdpi")
    fun smallRoundAboutStacksTheProfileAtLargeFontSize() = checkPage(fontScale = 1.2f)

    @Test
    @Config(qualifiers = "zh-rCN-w184dp-h224dp-notround-xhdpi")
    fun squareAboutUsesLeftAlignedTitle() = checkPage()

    private fun checkPage(fontScale: Float = 1f) {
        val round = compose.activity.resources.configuration.isScreenRound
        var closed = false
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
                LocalHapticEnabled provides false, LocalAnimationsEnabled provides false,
                LocalRoundMode provides round,
            ) {
                KPopTheme(ThemeColor.PURPLE) { AppScaffold { AboutScreen { closed = true } } }
            }
        }
        fun checkText(text: String, scroll: Boolean = true): TextLayoutResult {
            if (scroll) compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))
            val node = compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
            val layouts = mutableListOf<TextLayoutResult>()
            compose.runOnIdle { node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts) }
            return layouts.single().also {
                assertFalse(text, it.hasVisualOverflow)
                assertEquals(text.length, it.getLineEnd(it.lineCount - 1))
            }
        }
        val heading = checkText("关于应用", scroll = false)
        if (!round) assertEquals(0f, heading.getLineLeft(0), 1f)
        checkText("K-POP Library")
        checkText(BuildConfig.VERSION_NAME)
        val nameLayout = checkText("Glorious Aster")
        assertEquals(nameLayout.getLineForOffset(0), nameLayout.getLineForOffset("Glorious".lastIndex))
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithContentDescription("开发者头像").fetchSemanticsNodes().size == 1
        }
        val avatar = compose.onNodeWithContentDescription("开发者头像").fetchSemanticsNode().boundsInRoot
        val name = compose.onNodeWithText("Glorious Aster").fetchSemanticsNode().boundsInRoot
        if (fontScale > 1f) assertTrue(avatar.bottom < name.top) else assertTrue(avatar.right < name.left)
        val tagline = "All for hearts2hearts"
        val signature = checkText(tagline)
        assertEquals(signature.getLineForOffset(tagline.indexOf("hearts")), signature.getLineForOffset(tagline.lastIndex))
        checkText(compose.activity.getString(R.string.about_disclaimer_body))
        checkText(compose.activity.getString(R.string.about_data))
        checkText(compose.activity.getString(R.string.about_code_license))
        checkText(compose.activity.getString(R.string.about_font_license))
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("返回设置"))
        compose.onNodeWithText("返回设置").assertIsDisplayed().performClick()
        assertTrue(closed)
    }
}
