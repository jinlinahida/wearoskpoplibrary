package com.kpoplibrary.ui.si

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.kpoplibrary.si.SiNewsCacheStore
import com.kpoplibrary.si.SiRequestRunner
import com.kpoplibrary.si.SiSettingsRepository
import com.kpoplibrary.si.SiUsageStore
import com.kpoplibrary.ui.KPopTheme
import com.kpoplibrary.ui.ThemeColor
import com.kpoplibrary.ui.WearTextField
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
    val compose = createAndroidComposeRule<ComponentActivity>()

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
    fun `ask screen without profile hides submit`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = SiAskViewModel(app, artistId = null)
        compose.setContent {
            KPopTheme(ThemeColor.PURPLE) {
                SiAskScreen(vm, openSiSettings = {})
            }
        }

        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("尚未配置 SI").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(0, compose.onAllNodesWithText("提问").fetchSemanticsNodes().size)
    }
}
