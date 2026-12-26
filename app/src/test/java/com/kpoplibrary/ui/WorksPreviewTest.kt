package com.kpoplibrary.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.wear.compose.foundation.rememberSwipeToDismissBoxState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import androidx.wear.compose.navigation.rememberSwipeDismissableNavHostState
import com.kpoplibrary.data.Album
import com.kpoplibrary.data.AlbumType
import com.kpoplibrary.data.CreditedAlbum
import com.kpoplibrary.data.Discography
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer

@OptIn(ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w192dp-h192dp-round-xhdpi")
class WorksPreviewTest {
    private val frames = BroadcastFrameClock()

    private val titles = listOf(
        "The 7th Sense (일곱 번째 감각)",
        "Hey, Come On!",
        "Make A Wish (Birthday Song)",
        "Universe (Let's Play Ball)",
    )
    private val releases = listOf("Lemon Tang", "FOCUS", "The Chase").mapIndexed { index, name ->
        CreditedAlbum(Album(index + 1L, name, "2025-10-20", AlbumType.EP, titles), "Hearts2Hearts", true)
    }

    @Test
    fun emptySearchKeepsCursorLayoutWhenFindingAlbumProfiles() {
        var query by mutableStateOf("")
        withWatch(content = { SearchField(query, { query = it }, {}) }) { view ->
            fun editor() = view.nodes().single { it.config.contains(SemanticsActions.SetText) }
            fun assertEditorLayout() {
                view.renderWatch()
                val layouts = mutableListOf<TextLayoutResult>()
                assertTrue(editor().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
                assertEquals(query, layouts.single().layoutInput.text.text)
            }
            assertEditorLayout()
            val start = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, view.width / 2f, view.height / 2f, 0)
                view.dispatchTouchEvent(event)
                event.recycle()
                advance(if (action == MotionEvent.ACTION_DOWN) 800 else 100)
            }
            for (name in listOf("Jennie", "", "Hearts2Hearts")) {
                assertTrue(editor().config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(name)))
                advance(100)
                assertEquals(name, query)
                assertEditorLayout()
            }
        }
    }

    @Test
    fun swipeInBothDirectionsAndOpenTheDisplayedAlbum() {
        var opened = 0L
        var directory = false
        withWatch(content = {
            AlbumPreview(Discography("Hearts2Hearts", releases, emptyList()), { directory = true }) { opened = it }
        }) { view ->
            assertTrue(view.nodes().any { it.text == "Lemon Tang" })
            view.swipe(left = true)
            assertTrue(view.nodes().any { it.text == "FOCUS" })
            assertEquals(0L, opened)
            view.click("FOCUS")
            assertEquals(2L, opened)
            view.swipe(left = false)
            assertTrue(view.nodes().any { it.text == "Lemon Tang" })
            view.click("全部专辑 ›")
            assertTrue(directory)
        }
    }

    @Test
    fun oneReleaseOpensDirectlyAndShowsTheGroupCreditOnAMemberProfile() {
        var opened = 0L
        withWatch(content = {
            AlbumPreview(Discography("Carmen", releases.take(1), emptyList()), { error("No directory") }) { opened = it }
        }) { view ->
            assertTrue(view.nodes().any { it.text == "团体 · Hearts2Hearts" })
            assertTrue(view.nodes().none { it.text == "全部专辑 ›" })
            view.click("Lemon Tang")
            assertEquals(1L, opened)
        }
    }

    @Test
    @Config(sdk = [33], qualifiers = "w192dp-h192dp-round-xhdpi")
    fun directoryFiltersAndReturnsToTheChosenCategory() {
        val single = releases.last().let { it.copy(album = it.album.copy(type = AlbumType.SINGLE)) }
        val catalog = Discography("Group", releases.take(2) + single, listOf("Hey, Come On!"))
        var selected by mutableStateOf<Long?>(null)
        withWatch(listScreen = true, content = {
            AppScaffold {
                val holder = rememberSaveableStateHolder()
                if (selected == null) {
                    holder.SaveableStateProvider("directory") {
                        AlbumDirectoryContent(catalog) { selected = it }
                    }
                } else {
                    AlbumTracks(single.album)
                }
            }
        }) { view ->
            view.renderWatch()
            view.assertSelectedTab("全部", 4)
            view.click("单曲")
            view.renderWatch()
            view.assertSelectedTab("单曲", 4)
            val visible = view.nodes().mapNotNull { it.text }
            assertTrue("Single filter, visible text $visible", "Lemon Tang" !in visible && "The Chase" in visible)
            view.click("The Chase")
            view.renderWatch()
            assertEquals(3L, selected)
            assertTrue(view.nodes().any { it.text == "单曲 · 4 首" })
            selected = null
            view.renderWatch()
            view.assertSelectedTab("单曲", 4)
            assertTrue(view.nodes().any { it.text == "单曲 · 1 张" })
            view.click("其他")
            view.renderWatch()
            view.assertSelectedTab("其他", 4)
            view.nodes().single { it.text == "Hey, Come On!" }.assertSingleLine()
            view.click("专辑")
            view.renderWatch()
            view.assertSelectedTab("专辑", 4)
            assertTrue(view.nodes().any { it.text == "Lemon Tang" })
            assertTrue(view.nodes().none { it.text == "The Chase" })
        }
    }

    @Test
    @Config(sdk = [33], qualifiers = "w192dp-h192dp-round-xhdpi")
    fun albumFiltersWorkWithoutMotionAndOmitEmptyCategories() {
        val single = releases.last().let { it.copy(album = it.album.copy(type = AlbumType.SINGLE)) }
        val catalog = Discography("Hearts2Hearts", releases.take(2) + single, emptyList())
        withWatch(animations = false, listScreen = true, content = {
            AppScaffold { AlbumDirectoryContent(catalog) {} }
        }) { view ->
            view.renderWatch()
            view.assertSelectedTab("全部", 3)
            assertTrue(view.nodes().none { it.text == "其他" })
            for (name in listOf("单曲", "专辑", "全部")) {
                view.click(name)
                view.renderWatch()
                view.assertSelectedTab(name, 3)
            }
            assertTrue(view.nodes().any { it.text == "全部专辑 · 3 张" })
        }
    }

    @Test
    @Config(sdk = [33], qualifiers = "w192dp-h192dp-round-xhdpi")
    fun swipingInsideTheProfileAndReturningFromTracksKeepsTheSelectedAlbum() {
        val catalog = Discography("Hearts2Hearts", releases, emptyList())
        lateinit var nav: NavHostController
        withWatch(listScreen = true, content = {
            nav = rememberSwipeDismissableNavController()
            val dismiss = rememberSwipeToDismissBoxState()
            CompositionLocalProvider(LocalDismissState provides dismiss) {
                AppScaffold {
                    SwipeDismissableNavHost(
                        navController = nav,
                        state = rememberSwipeDismissableNavHostState(dismiss),
                        startDestination = "groups",
                    ) {
                        composable("groups") { Text("Groups") }
                        composable("profile") {
                            val pager = rememberPagerState { releases.size }
                            WearList {
                                item { Text(catalog.name) }
                                detailEntries(listOf(AlbumSection("directory", catalog, pager))) { nav.navigate(it) }
                                item { Text("Info") }
                            }
                        }
                        composable("album/2") { AlbumTracks(releases[1].album) }
                    }
                }
            }
        }) { view ->
            nav.navigate("profile")
            view.renderWatch()
            view.swipe(left = true)
            view.renderWatch()
            view.click("FOCUS")
            view.renderWatch()
            assertEquals("album/2", nav.currentDestination?.route)
            assertTrue(nav.popBackStack())
            view.renderWatch()
            assertTrue(view.nodes().any { it.text == "FOCUS" })
            view.swipe(left = false)
            view.renderWatch()
            assertEquals("profile", nav.currentDestination?.route)
            assertTrue(view.nodes().any { it.text == "Lemon Tang" })
        }
    }

    @Test
    fun eachSongOccupiesOneFullLineIncludingPunctuation() {
        withWatch(content = {
            Column { titles.forEachIndexed { index, title -> TrackRow(index, title) } }
        }) { view ->
            val rows = titles.map { title -> view.nodes().single { it.text == title } }
            assertTrue(rows.zipWithNext().all { (a, b) -> a.boundsInRoot.bottom <= b.boundsInRoot.top })
            rows.forEach { it.assertSingleLine() }
        }
    }

    @Test
    fun legacyTitlesCanScrollManuallyWithAnimationsOff() {
        var opened = false
        withWatch(animations = false, content = {
            AlbumPreview(Discography("Artist", emptyList(), titles), { opened = true }) { error("No albums") }
        }) { view ->
            val nodes = view.nodes()
            nodes.single { it.text == titles.first() }.assertSingleLine()
            assertTrue(nodes.none { it.text == titles.last() })
            assertTrue(nodes.any {
                (it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)?.maxValue?.invoke() ?: 0f) > 0f
            })
            view.click("查看全部 ›")
            assertTrue(opened)
        }
    }

    private fun withWatch(
        animations: Boolean = true,
        listScreen: Boolean = false,
        content: @Composable () -> Unit,
        block: (ViewGroup) -> Unit,
    ) {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val controller = Robolectric.buildActivity(ComponentActivity::class.java)
        controller.get().setTheme(android.R.style.Theme_Material_NoActionBar_Fullscreen)
        controller.setup()
        // Robolectric 每个用例都会重建 Choreographer。为当前手表提供独立的帧时钟。
        val scope = CoroutineScope(Dispatchers.Main.immediate + frames)
        val recomposer = Recomposer(scope.coroutineContext)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        try {
            val activity = controller.get()
            activity.setContent(parent = recomposer) {
                CompositionLocalProvider(
                    LocalAnimationsEnabled provides animations,
                    LocalHapticEnabled provides false,
                    LocalRotaryEnabled provides false,
                ) {
                    KPopTheme(ThemeColor.PURPLE) {
                        val padding = if (listScreen) 0.dp else 10.dp
                        Box(Modifier.fillMaxSize().padding(horizontal = padding), contentAlignment = Alignment.Center) {
                            content()
                        }
                    }
                }
            }
            advance(100)
            val view = activity.findViewById<ViewGroup>(android.R.id.content)
            block(view)
        } finally {
            controller.pause().stop().destroy()
            recomposer.cancel()
            scope.cancel()
        }
    }

    private fun advance(ms: Long) {
        val looper = shadowOf(Looper.getMainLooper())
        for (elapsed in 0L until ms step 16L) {
            Snapshot.sendApplyNotifications()
            looper.idleFor(minOf(16L, ms - elapsed), TimeUnit.MILLISECONDS)
            frames.sendFrame(SystemClock.uptimeMillis() * 1_000_000L)
        }
    }

    private fun ViewGroup.renderWatch() {
        // 实际绘制才能刷新输入框的文字布局，以及 Wear 缩放列表的可见范围。
        val canvas = Canvas(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888))
        advance(500)
        repeat(4) {
            draw(canvas)
            advance(48)
        }
    }

    private fun ViewGroup.swipe(left: Boolean) {
        val start = SystemClock.uptimeMillis()
        for (i in 0..12) {
            val x = width * if (left) .84f - .68f * i / 12f else .16f + .68f * i / 12f
            val action = when (i) {
                0 -> MotionEvent.ACTION_DOWN
                12 -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, x, height * .55f, 0)
            dispatchTouchEvent(event)
            event.recycle()
            advance(16)
        }
        advance(600)
    }

    private fun ViewGroup.click(label: String) {
        val current = nodes()
        var node = requireNotNull(current.singleOrNull { it.text == label }) {
            "Expected $label on watch. Visible text ${current.mapNotNull { it.text }}"
        }
        while (!node.config.contains(SemanticsActions.OnClick)) node = requireNotNull(node.parent)
        assertTrue(node.config[SemanticsActions.OnClick].action!!.invoke())
    }

    private fun ViewGroup.assertSelectedTab(label: String, count: Int) {
        val tabs = nodes().filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab }
        assertEquals(count, tabs.size)
        val selected = tabs.single { it.config[SemanticsProperties.Selected] }
        assertTrue(selected.flatten().any { it.text == label })
        tabs.forEach { tab -> tab.flatten().single { it.text != null }.assertSingleLine() }
    }

    private fun ViewGroup.nodes(): List<SemanticsNode> {
        val root = (getChildAt(0) as ViewGroup).getChildAt(0) as ViewRootForTest
        return root.semanticsOwner.unmergedRootSemanticsNode.flatten()
    }

    private fun SemanticsNode.flatten(): List<SemanticsNode> = listOf(this) + children.flatMap { it.flatten() }
    private val SemanticsNode.text get() = config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text

    private fun SemanticsNode.assertSingleLine() {
        val layouts = mutableListOf<TextLayoutResult>()
        assertTrue(config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
        val layout = layouts.single()
        assertEquals(1, layout.lineCount)
        assertEquals(text!!.length, layout.getLineEnd(0))
        assertFalse(layout.isLineEllipsized(0))
        assertFalse(layout.didOverflowWidth)
    }
}
