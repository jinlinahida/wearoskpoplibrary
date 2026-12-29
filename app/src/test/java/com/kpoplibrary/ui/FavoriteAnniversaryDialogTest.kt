package com.kpoplibrary.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.wear.compose.material3.AppScaffold
import com.kpoplibrary.data.BirthdayUiModel
import com.kpoplibrary.data.DebutUiModel
import com.kpoplibrary.data.GroupType
import com.kpoplibrary.data.LibraryRoomTestApplication
import kotlin.math.hypot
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
@Config(sdk = [33], application = LibraryRoomTestApplication::class, qualifiers = "zh-rCN-w192dp-h192dp-round-xhdpi")
class FavoriteAnniversaryDialogTest {
    @get:Rule val compose = createLibraryComposeRule()
    private val artist = BirthdayUiModel(1, "Jiwoo", "", "2006-09-07", null, null, 20, true, isBias = true)
    private val group = DebutUiModel(1, "aespa", "", GroupType.GIRL, "2020-11-17", 6, true)
    private var opened = 0
    private var dismissed = 0
    private var behind = 0

    private fun show(alert: FavoriteAlertInfo, fontScale: Float = 1f, appScale: Float = 1f) {
        val round = compose.activity.resources.configuration.isScreenRound
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density * appScale, fontScale * appScale),
                LocalHapticEnabled provides false, LocalAnimationsEnabled provides false,
                LocalRoundMode provides round,
            ) {
                KPopTheme(ThemeColor.PURPLE) {
                    AppScaffold {
                        Box(Modifier.fillMaxSize().clickable { behind++ })
                        FavoriteAnniversaryDialog(alert, onGoToDaysMatter = { opened++ }, onDismiss = { dismissed++ })
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun rotatingScrollsOnlyTheListAndTapsInTheFooterGapStayInTheDialog() {
        val entries = List(5) { artist.copy(id = it.toLong(), name = "Artist $it") }
        show(FavoriteAlertInfo(entries, emptyList()))
        checkLabel("今日寿星", singleLine = true)
        checkLabel("· 5", singleLine = true)
        val action = compose.onNodeWithText("去看看")
        val position = action.fetchSemanticsNode().boundsInRoot
        compose.onRoot().performTouchInput {
            click(Offset(center.x, position.center.y))
            click(Offset(center.x, height - 4f))
        }
        compose.onRoot().performRotaryScrollInput { rotateToScrollVertically(110f) }
        val list = compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode()
        assertTrue(list.config[SemanticsProperties.VerticalScrollAxisRange].value() > 0f)
        assertEquals(position, action.fetchSemanticsNode().boundsInRoot)
        assertEquals(0, behind + opened + dismissed)
    }

    private fun checkLabel(label: String, singleLine: Boolean = false) {
        val node = compose.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        compose.runOnIdle { node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results) }
        val layout = results.single()
        if (singleLine) {
            assertEquals(label, 1, layout.lineCount)
            assertTrue(label, layout.size.height <= node.boundsInRoot.height + 1)
        }
        assertFalse(label, layout.hasVisualOverflow)
        assertEquals(label.length, layout.getLineEnd(layout.lineCount - 1))
    }

    private fun checkActions() {
        val view = compose.activity.window.decorView
        val radius = view.width / 2f
        val buttons = listOf("知道了", "去看看").map { label ->
            checkLabel(label, singleLine = true)
            val bounds = compose.onNodeWithText(label).fetchSemanticsNode().boundsInRoot
            if (view.resources.configuration.isScreenRound) {
                // 检查胶囊两侧圆心到屏幕中心的距离，确保整个触控按钮都落在圆屏内。
                val r = bounds.height / 2
                listOf(bounds.left + r, bounds.right - r).forEach { x ->
                    assertTrue(label, hypot(x - radius, bounds.center.y - radius) + r <= radius + 1)
                }
            }
            bounds
        }
        assertTrue(buttons[0].right < buttons[1].left)
        assertEquals(buttons[0].top, buttons[1].top, 1f)
    }

    @Test
    fun birthdayShowsNameAgeAndBiasWithTwoVisibleActions() {
        show(FavoriteAlertInfo(listOf(artist), emptyList()))
        checkLabel("Jiwoo")
        checkLabel("20 岁生日快乐！")
        compose.onNodeWithContentDescription("本命").assertIsDisplayed()
        checkActions()
        compose.onNodeWithText("去看看").performClick()
        assertEquals(1, opened)
        assertEquals(0, dismissed)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w160dp-h160dp-round-xhdpi")
    fun smallRoundAtLargeFontKeepsActionsAndDoesNotShowPrematureLeapDayAge() {
        show(FavoriteAlertInfo(listOf(artist.copy(
            birthday = "2004-02-29", age = 21, isLeapDaySpecial = true, isBias = false,
        )), emptyList()), fontScale = 1.2f)
        checkLabel("Jiwoo")
        checkLabel("生日快乐！")
        compose.onNodeWithContentDescription("本命").assertDoesNotExist()
        checkActions()
        compose.onNodeWithText("知道了").performClick()
        assertEquals(0, opened)
        assertEquals(1, dismissed)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w160dp-h160dp-round-xhdpi")
    fun longNameFitsWithBothSystemAndAppTextEnlarged() {
        val longName = "CHAEYOUNG"
        show(FavoriteAlertInfo(listOf(artist.copy(name = longName)), emptyList()), fontScale = 1.3f, appScale = 1.1f)
        checkLabel(longName, singleLine = true)
        checkLabel("20 岁生日快乐！", singleLine = true)
        checkActions()
    }

    @Test
    @Config(qualifiers = "zh-rCN-w160dp-h160dp-round-xhdpi")
    fun longGroupNameCanWrapWithoutLosingTheAnniversaryOrTheActions() {
        val groupName = "TOMORROW X TOGETHER"
        val debut = group.copy(name = groupName, isBias = true)
        show(FavoriteAlertInfo(emptyList(), listOf(debut)), fontScale = 1.3f, appScale = 1.1f)
        checkLabel(groupName)
        checkLabel("出道 6 周年快乐！", singleLine = true)
        val list = compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode()
        assertEquals(0f, list.config[SemanticsProperties.VerticalScrollAxisRange].maxValue(), 0f)
        checkActions()
    }

    @Test
    @Config(qualifiers = "zh-rCN-w184dp-h224dp-notround-xhdpi")
    fun squareShowsDebutCelebrationAndBackDismissesOnly() {
        show(FavoriteAlertInfo(emptyList(), listOf(group)))
        checkLabel("aespa")
        checkLabel("出道 6 周年快乐！")
        checkActions()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(0, opened)
        assertEquals(1, dismissed)
    }

    @Test
    fun biasComesBeforeFavoritesEvenWhenGroupAndArtistHaveTheSameId() {
        val longName = "VERY LONG ARTIST NAME WITH MULTIPLE WORDS"
        show(FavoriteAlertInfo(listOf(artist.copy(name = longName, isBias = false)), listOf(group.copy(isBias = true))))
        compose.onNodeWithText("aespa").assertIsDisplayed()
        checkActions()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(longName))
        checkLabel(longName)
        checkActions()
    }

    @Test
    fun sameNameBirthdaysIdentifyTheirGroupsAndTheLastEntryRemainsReachable() {
        val members = listOf("Gugudan", "I.O.I").mapIndexed { i, group ->
            artist.copy(id = i + 1L, name = "Mina", groupName = group, isBias = false)
        }
        val others = List(10) { artist.copy(id = it + 3L, name = "Artist $it", isBias = false) }
        show(FavoriteAlertInfo(members + others, emptyList()))
        checkLabel("· 12", singleLine = true)
        checkLabel("Mina · Gugudan")
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("Mina · I.O.I"))
        checkLabel("Mina · I.O.I")
        list.performScrollToNode(hasText("Artist 9"))
        checkLabel("Artist 9", singleLine = true)
        checkActions()
    }

    @Test
    fun unknownAgeAndDebutYearZeroNeverProduceZeroYearLabels() {
        show(FavoriteAlertInfo(listOf(artist.copy(age = 0)), listOf(group.copy(anniversaryYears = 0))))
        checkLabel("生日快乐！")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("aespa"))
        checkLabel("出道快乐！")
    }
}
