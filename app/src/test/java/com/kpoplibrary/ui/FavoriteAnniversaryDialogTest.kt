package com.kpoplibrary.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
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
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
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

    private fun show(
        alert: FavoriteAlertInfo, fontScale: Float = 1f, appScale: Float = 1f, animations: Boolean = false,
    ) {
        val round = compose.activity.resources.configuration.isScreenRound
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density * appScale, fontScale * appScale),
                LocalHapticEnabled provides false, LocalAnimationsEnabled provides animations,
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

    private fun checkHidden() {
        listOf("知道了", "去看看", "查看纪念日", "查看详情").forEach {
            compose.onNodeWithText(it).assertDoesNotExist()
        }
    }

    private fun reveal() {
        checkHidden()
        compose.onRoot().performTouchInput { swipeDown() }
        compose.waitForIdle()
        assertEquals(0, opened + dismissed + behind)
        checkAction()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun rotatingScrollsOnlyTheListAndTapsInTheMarginStayInTheDialog() {
        val entries = List(5) { artist.copy(id = it.toLong(), name = "Artist $it") }
        show(FavoriteAlertInfo(entries, emptyList()))
        checkLabel("今日寿星", singleLine = true)
        checkLabel("· 5", singleLine = true)
        checkHidden()
        compose.onRoot().performRotaryScrollInput { rotateToScrollVertically(80f) }
        checkAction()
        val action = compose.onNodeWithText("查看纪念日")
        val position = action.fetchSemanticsNode().boundsInRoot
        compose.onRoot().performTouchInput {
            click(Offset(center.x, position.top - 4f))
            click(Offset(4f, center.y))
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
            // 比较同一坐标系中裁剪前后的宽高，包含用户设置的应用缩放。
            val bounds = compose.runOnIdle {
                val text = node.layoutInfo.coordinates
                text.findRootCoordinates().localBoundingBoxOf(text, clipBounds = false)
            }
            assertEquals(label, bounds.height, node.boundsInRoot.height, 1f)
            assertEquals(label, bounds.width, node.boundsInRoot.width, 1f)
        }
        assertFalse(
            "$label 文字布局 ${layout.size}，实际段落 ${layout.multiParagraph.width} × ${layout.multiParagraph.height}",
            layout.hasVisualOverflow,
        )
        assertEquals(label.length, layout.getLineEnd(layout.lineCount - 1))
    }

    private fun checkAction() {
        compose.onNodeWithText("知道了").assertDoesNotExist()
        compose.onNodeWithText("去看看").assertDoesNotExist()
        val screen = compose.activity.window.decorView
        val config = screen.resources.configuration
        val action = if (config.isScreenRound && config.screenWidthDp < 180) "查看详情" else "查看纪念日"
        checkLabel(action, singleLine = true)
        val target = compose.onNodeWithText(action).fetchSemanticsNode().boundsInRoot
        val label = compose.onNodeWithText(action, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val density = screen.resources.displayMetrics.density
        assertEquals(screen.width / 2f, target.center.x, 1f)
        assertTrue(target.center.y > screen.height * .66f)
        assertTrue("保留 48 dp 触控高度", target.height >= 48 * density - 1)
        assertTrue("入口文字与右侧箭头应整体居中", target.center.x - label.center.x in 3f * density..5f * density)
        if (config.isScreenRound) {
            assertTrue("底边入口每字至少 11 dp", label.width >= 11 * action.length * density - 1)
            val radius = screen.width / 2f
            listOf(label.bottomLeft, Offset(screen.width - label.left, label.bottom)).forEach { point ->
                assertTrue("底边文字被圆屏裁剪", hypot(point.x - radius, point.y - radius) <= radius)
            }
        }
    }

    @Test
    fun calendarLinkOnlyDrawsOneLineButIsTappableBelowTheText() {
        show(FavoriteAlertInfo(listOf(artist), emptyList()))
        reveal()
        val view = compose.activity.window.decorView
        val density = view.resources.displayMetrics.density
        val target = compose.onNodeWithText("查看纪念日").fetchSemanticsNode().boundsInRoot
        val frame = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { view.draw(Canvas(frame)) }
        // 底部除了文字和箭头，触控范围内不应出现整块底色或边框。
        val rows = (target.top.toInt() until target.bottom.toInt()).filter { y ->
            (0 until view.width).any { x -> frame.getPixel(x, y) != Color.BLACK }
        }
        assertTrue(rows.isNotEmpty())
        assertTrue("入口只画一行小字", rows.last() - rows.first() < 16 * density)
        val tap = Offset(target.center.x, target.bottom - 10 * density)
        assertTrue(tap.y > rows.last())
        compose.onRoot().performTouchInput { click(tap) }
        assertEquals(1, opened)
        assertEquals(0, dismissed + behind)
    }

    @Test
    fun accessibilityCanDismissWithoutOpeningTheCalendar() {
        show(FavoriteAlertInfo(listOf(artist), emptyList()))
        checkHidden()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
            .performSemanticsAction(SemanticsActions.Dismiss)
        assertEquals(1, dismissed)
        assertEquals(0, opened)
    }

    @Test
    fun accessibilityCanOpenTodayWithoutAVisualButtonOrTouchGesture() {
        show(FavoriteAlertInfo(listOf(artist), emptyList()))
        checkHidden()
        val actions = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
            .fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnIdle { assertTrue(actions.single { it.label == "查看纪念日" }.action()) }
        assertEquals(1, opened)
        assertEquals(0, dismissed)
    }

    @Test
    fun firstScreenHasOnlyTheGreetingAndRightSwipeDoesNotRevealAnything() {
        show(FavoriteAlertInfo(listOf(artist), emptyList()))
        checkHidden()
        compose.onRoot().performTouchInput {
            click(Offset(center.x, height * .85f))
            swipeRight(startX = 2f, endX = width - 2f, durationMillis = 360)
        }
        compose.waitForIdle()
        checkHidden()
        assertEquals(0, opened + behind)
        assertEquals(1, dismissed)
    }

    @Test
    fun scrollingDownAlsoRevealsTheLinkWhenTheGreetingFitsOnOneScreen() {
        show(FavoriteAlertInfo(listOf(artist), emptyList()), animations = true)
        checkHidden()
        val name = compose.onNodeWithText("Jiwoo")
        val start = name.fetchSemanticsNode().boundsInRoot.center.y
        compose.onRoot().performTouchInput { swipeUp() }
        compose.waitForIdle()
        checkAction()
        assertTrue(name.fetchSemanticsNode().boundsInRoot.center.y < start)
        assertEquals(0, opened + behind + dismissed)
    }

    @Test
    fun birthdayShowsNameAgeAndBiasThenRevealsTheLinkOnSwipeDown() {
        show(FavoriteAlertInfo(listOf(artist), emptyList()))
        checkLabel("Jiwoo")
        checkLabel("20 岁生日快乐！")
        compose.onNodeWithContentDescription("本命").assertIsDisplayed()
        reveal()
        compose.onNodeWithText("查看纪念日").performClick()
        assertEquals(1, opened)
        assertEquals(0, dismissed)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w160dp-h160dp-round-xhdpi")
    fun smallRoundAtLargeFontSupportsSwipeAndDoesNotShowPrematureLeapDayAge() {
        show(FavoriteAlertInfo(listOf(artist.copy(
            birthday = "2004-02-29", age = 21, isLeapDaySpecial = true, isBias = false,
        )), emptyList()), fontScale = 1.2f)
        checkLabel("Jiwoo")
        checkLabel("生日快乐！")
        compose.onNodeWithContentDescription("本命").assertDoesNotExist()
        reveal()
        compose.onRoot().performTouchInput { swipeRight(startX = 2f, endX = width - 2f, durationMillis = 360) }
        compose.waitForIdle()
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
        reveal()
        checkLabel(longName, singleLine = true)
        checkLabel("20 岁生日快乐！", singleLine = true)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w160dp-h160dp-round-xhdpi")
    fun longGroupNameCanWrapWithoutLosingTheAnniversaryOrTheActions() {
        val groupName = "TOMORROW X TOGETHER"
        val debut = group.copy(name = groupName, isBias = true)
        show(FavoriteAlertInfo(emptyList(), listOf(debut)), fontScale = 1.3f, appScale = 1.1f)
        checkLabel(groupName)
        checkLabel("出道 6 周年快乐！", singleLine = true)
        reveal()
        checkLabel(groupName)
        checkLabel("出道 6 周年快乐！", singleLine = true)
        val list = compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode()
        assertEquals(0f, list.config[SemanticsProperties.VerticalScrollAxisRange].maxValue(), 0f)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w184dp-h224dp-notround-xhdpi")
    fun squareShowsDebutCelebrationAndBackDismissesOnly() {
        show(FavoriteAlertInfo(emptyList(), listOf(group)))
        checkLabel("aespa")
        checkLabel("出道 6 周年快乐！")
        reveal()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(0, opened)
        assertEquals(1, dismissed)
    }

    @Test
    fun biasComesBeforeFavoritesEvenWhenGroupAndArtistHaveTheSameId() {
        val longName = "VERY LONG ARTIST NAME WITH MULTIPLE WORDS"
        show(FavoriteAlertInfo(listOf(artist.copy(name = longName, isBias = false)), listOf(group.copy(isBias = true))))
        compose.onNodeWithText("aespa").assertIsDisplayed()
        reveal()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(longName))
        checkLabel(longName)
        checkAction()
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
        reveal()
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("Mina · I.O.I"))
        checkLabel("Mina · I.O.I")
        list.performScrollToNode(hasText("Artist 9"))
        checkLabel("Artist 9", singleLine = true)
        checkAction()
    }

    @Test
    fun unknownAgeAndDebutYearZeroNeverProduceZeroYearLabels() {
        show(FavoriteAlertInfo(listOf(artist.copy(age = 0)), listOf(group.copy(anniversaryYears = 0))))
        checkLabel("生日快乐！")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("aespa"))
        checkLabel("出道快乐！")
    }
}
