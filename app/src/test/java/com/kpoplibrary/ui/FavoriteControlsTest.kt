package com.kpoplibrary.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.wear.compose.material3.AppScaffold
import com.kpoplibrary.data.BirthdayUiModel
import com.kpoplibrary.data.DebutUiModel
import com.kpoplibrary.data.FavoriteListItem
import com.kpoplibrary.data.FavoriteState
import com.kpoplibrary.data.GroupType
import com.kpoplibrary.data.LibraryRoomTestApplication
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = LibraryRoomTestApplication::class, sdk = [34], qualifiers = "w192dp-h192dp-round-mdpi")
class FavoriteControlsTest {
    @get:Rule val compose = createLibraryComposeRule()

    private fun scrollTo(text: String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    @Test
    fun detailSupportsDemotionAndOnlyRemovesBiasAfterConfirmation() {
        var state by mutableStateOf(FavoriteState.NONE)
        var type by mutableStateOf("artist")
        val removals = mutableListOf<Boolean>()
        compose.setContent {
            KPopTheme(ThemeColor.PURPLE) {
                CompositionLocalProvider(LocalHapticEnabled provides false) {
                    AppScaffold {
                        WearList {
                            favoriteControls(
                                title = "Jiwoo", type = type, state = state,
                                onAdd = { state = FavoriteState.FAVORITE },
                                onRemove = { removals += it; state = FavoriteState.NONE },
                                onBiasChange = { state = if (it) FavoriteState.BIAS else FavoriteState.FAVORITE }
                            )
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("♡ 设为本命").assertDoesNotExist()
        compose.onNodeWithText("☆ 收藏").performClick()
        compose.onNodeWithText("♡ 设为本命").assertIsDisplayed().performClick()
        compose.onNodeWithText("♥ 我的本命").assertIsDisplayed().performClick()
        compose.onNodeWithText("★ 已收藏").assertIsDisplayed()
        compose.onNodeWithText("♡ 设为本命").performClick()
        compose.onNodeWithText("★ 已收藏").performClick()
        compose.onNodeWithText("取消收藏？").assertIsDisplayed()
        compose.onNodeWithText("保留").performClick()
        compose.onNodeWithText("♥ 我的本命").assertIsDisplayed()
        assertEquals(emptyList<Boolean>(), removals)
        compose.onNodeWithText("★ 已收藏").performClick()
        compose.onNodeWithText("移除").performClick()
        compose.onNodeWithText("☆ 收藏").assertIsDisplayed()
        assertEquals(listOf(true), removals)
        compose.runOnIdle { type = "company" }
        compose.onNodeWithText("☆ 收藏").performClick()
        compose.onNodeWithText("♡ 设为本命").assertDoesNotExist()
        compose.onNodeWithText("★ 已收藏").performClick()
        assertEquals(listOf(true, false), removals)
        compose.runOnIdle { type = "group" }
        compose.onNodeWithText("☆ 收藏").performClick()
        compose.onNodeWithText("♡ 设为本命").performClick()
        compose.onNodeWithText("♥ 我的本命").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w227dp-h227dp-round-xhdpi")
    fun biasSectionUsesTypedRoutesAndDoesNotDuplicateRows() {
        val routes = mutableListOf<String>()
        val items = listOf(
            FavoriteListItem(1, "artist", "Jiwoo", true),
            FavoriteListItem(1, "group", "Hearts2Hearts", true),
            FavoriteListItem(1, "company", "SM", false)
        )
        var favorites by mutableStateOf(items)
        compose.setContent {
            KPopTheme(ThemeColor.PURPLE) {
                FavoritesList(favorites) { routes += it }
            }
        }
        compose.onNodeWithText("♥ 我的本命").assertIsDisplayed()
        scrollTo("♥ Jiwoo")
        compose.onNodeWithText("♥ Jiwoo").performClick()
        scrollTo("♥ Hearts2Hearts")
        compose.onNodeWithText("♥ Hearts2Hearts").performClick()
        scrollTo("SM")
        compose.onNodeWithText("SM").performClick()
        assertEquals(listOf("artist/1", "group/1", "company/1"), routes)
        compose.onAllNodesWithText("收藏艺人").assertCountEquals(0)
        compose.onAllNodesWithText("收藏团体").assertCountEquals(0)
        compose.runOnIdle { favorites = items.map { it.copy(isBias = false) } }
        scrollTo("收藏夹")
        compose.onNodeWithText("♥ 我的本命").assertDoesNotExist()
        scrollTo("收藏艺人")
        scrollTo("Jiwoo")
        scrollTo("收藏团体")
        scrollTo("Hearts2Hearts")
    }

    @Test
    fun oneDailyDialogSeparatesBiasesFromOtherFavorites() {
        val artist = BirthdayUiModel(1, "Jiwoo", "", "2006-09-07", null, null, 20, true, isBias = true)
        val group = DebutUiModel(1, "aespa", "", GroupType.GIRL, "2020-11-17", 6, true, isBias = true)
        val alert = FavoriteAlertInfo(
            listOf(artist, artist.copy(id = 2, name = "Carmen", isBias = false)),
            listOf(group, group.copy(id = 2, name = "IVE", isBias = false))
        )
        var opened = 0
        compose.setContent {
            KPopTheme(ThemeColor.PURPLE) {
                FavoriteAnniversaryDialog(alert, onGoToDaysMatter = { opened++ }, onDismiss = {})
            }
        }
        compose.onNodeWithText("今日纪念日").assertIsDisplayed()
        compose.onNodeWithText("查看纪念日").assertDoesNotExist()
        compose.onRoot().performTouchInput { swipeDown() }
        val actions = compose.onNodeWithText("查看纪念日").assertIsDisplayed()
        val position = actions.fetchSemanticsNode().boundsInRoot
        scrollTo("Jiwoo")
        compose.onNodeWithText("Jiwoo").assertContentDescriptionEquals("本命")
        scrollTo("aespa")
        compose.onNodeWithText("aespa").assertContentDescriptionEquals("本命")
        scrollTo("Carmen")
        scrollTo("IVE")
        assertEquals(position, actions.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
        actions.performClick()
        assertEquals(1, opened)
    }
}
