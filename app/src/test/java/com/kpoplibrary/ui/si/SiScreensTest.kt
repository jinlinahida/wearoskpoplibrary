package com.kpoplibrary.ui.si

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.kpoplibrary.si.FakeSiTransport
import com.kpoplibrary.si.SiNewsCacheStore
import com.kpoplibrary.si.SiRequestRunner
import com.kpoplibrary.si.SiSettingsRepository
import com.kpoplibrary.si.SiUsageStore
import com.kpoplibrary.si.fakeSiClient
import com.kpoplibrary.si.saveTestProfile
import com.kpoplibrary.si.sseTextBody
import com.kpoplibrary.ui.KPopTheme
import com.kpoplibrary.ui.ThemeColor
import com.kpoplibrary.ui.WearTextField
import com.kpoplibrary.ui.createLibraryComposeRule
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SiScreensTest {
    @get:Rule
    val compose = createLibraryComposeRule()

    @Test
    fun `guide card shows title body and opens settings`() {
        var opened = false
        compose.setContent {
            KPopTheme(ThemeColor.PURPLE) {
                SiGuideCard(
                    title = "尚未配置 SI",
                    body = "请先添加服务商配置。",
                    onOpenSettings = { opened = true },
                )
            }
        }

        compose.onNodeWithText("尚未配置 SI").assertIsDisplayed()
        compose.onNodeWithText("请先添加服务商配置。").assertIsDisplayed()
        compose.onNodeWithText("去 SI 设置").performClick()

        assertTrue(opened)
    }

    @Test
    fun `sources card shows title and host without a link`() {
        compose.setContent {
            KPopTheme(ThemeColor.PURPLE) {
                SiSourcesCard(
                    listOf(
                        com.kpoplibrary.si.SiCitation("https://www.example.com/news", "Example")
                    )
                )
            }
        }

        compose.onNodeWithText("来源").assertIsDisplayed()
        compose.onNodeWithText("Example").assertIsDisplayed()
        compose.onNodeWithText("example.com").assertIsDisplayed()
    }

    @Test
    fun `wear text field shows placeholder and accepts input`() {
        compose.setContent {
            KPopTheme(ThemeColor.PURPLE) {
                var value by remember { mutableStateOf("") }
                WearTextField(
                    value = value,
                    onValueChange = { value = it },
                    placeholder = "输入你的问题",
                )
            }
        }

        compose.onNodeWithText("输入你的问题").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("hello")
        compose.onNodeWithText("hello").assertIsDisplayed()
    }

    @Test
    fun `news screen without profile shows guide and no input`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = SiNewsViewModel(
            app,
            SiRequestRunner(SiSettingsRepository(app), SiUsageStore(app)),
            SiNewsCacheStore(app),
        )
        compose.setContent {
            KPopTheme(ThemeColor.PURPLE) {
                SiNewsScreen(vm, openSiSettings = {})
            }
        }

        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("尚未配置 SI").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("尚未配置 SI").assertIsDisplayed()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
    }

    @Test
    fun `finishing a global draft waits for an explicit ask click`() = checkAskDraft(artistId = null)

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-mdpi")
    fun `finishing an artist draft waits for an explicit ask click`() = checkAskDraft(artistId = 7L)

    private fun checkAskDraft(artistId: Long?) = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val settings = SiSettingsRepository(app)
        settings.saveTestProfile()
        val profileId = checkNotNull(settings.activeProfile()).id
        try {
            val transport = FakeSiTransport().apply {
                enqueue(body = sseTextBody("FIRST-ANSWER"))
                enqueue(body = sseTextBody("SECOND-ANSWER"))
            }
            val runner = SiRequestRunner(
                settings, SiUsageStore(app), client = fakeSiClient(transport), decryptKey = { "test" },
            )
            val vm = SiAskViewModel(app, artistId, runner) { SiAskArtist("Artist", "ARTIST-CONTEXT") }
            compose.setContent {
                KPopTheme(ThemeColor.PURPLE) {
                    SiAskScreen(vm, openSiSettings = {}, openHistory = {})
                }
            }

            val list = compose.onNode(hasScrollToIndexAction())
            val input = compose.onNode(hasSetTextAction())
            listOf("FIRST-QUESTION", "FOLLOW-UP").forEachIndexed { index, question ->
                if (artistId != null) list.performScrollToNode(hasSetTextAction())
                val beforeEditing = vm.state.value
                input.performTextReplacement(question)
                input.performImeAction()
                compose.runOnIdle {
                    assertEquals(beforeEditing, vm.state.value)
                    assertEquals(question, vm.question.value)
                    assertEquals(index, transport.requestCount)
                }

                if (artistId == null) {
                    compose.onNodeWithContentDescription("发送").assertIsDisplayed().performClick()
                } else {
                    list.performScrollToNode(hasText("提问"))
                    compose.onNodeWithText("提问").performClick()
                }
                compose.waitUntil(10_000) {
                    compose.runOnIdle { vm.state.value is SiAskUiState.Completed }
                }
                assertEquals(index + 1, vm.history.value.turns)
                assertEquals(index + 1, transport.requestCount)
                assertTrue(transport.requests.last().body.contains(question))
                assertEquals(if (artistId == null) "" else question, vm.question.value)
            }
        } finally {
            settings.deleteProfile(profileId)
        }
    }

    @Test
    fun `ask screen without profile hides submit`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = SiAskViewModel(app, artistId = null)
        compose.setContent {
            KPopTheme(ThemeColor.PURPLE) {
                SiAskScreen(vm, openSiSettings = {}, openHistory = {})
            }
        }

        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("尚未配置 SI").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(0, compose.onAllNodesWithText("提问").fetchSemanticsNodes().size)
        compose.onNodeWithContentDescription("发送").assertDoesNotExist()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
    }
}
