package com.kpoplibrary.si

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SiNewsCacheStoreTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `digest saved today is returned after reload`() = runBlocking {
        SiNewsCacheStore(context).save(digest(dateKey = LocalDate.now().toString()))

        val loaded = SiNewsCacheStore(context).loadToday()

        assertEquals("回归标题", loaded?.items?.single()?.title)
        assertEquals("2026-12-01", loaded?.items?.single()?.date)
        assertEquals(listOf("https://example.com/a"), loaded?.citations?.map { it.url })
        assertEquals("deepseek-flash", loaded?.model)
    }

    @Test
    fun `digest from another day is treated as expired`() = runBlocking {
        val store = SiNewsCacheStore(context)
        store.save(digest(dateKey = LocalDate.now().minusDays(1).toString()))

        assertNull(store.loadToday())
    }

    @Test
    fun `codec round trips items citations and rumor flags`() {
        val original = digest(dateKey = "2026-12-05")

        val decoded = SiNewsJsonCodec.decode(SiNewsJsonCodec.encode(original))

        assertEquals(original, decoded)
    }

    @Test
    fun `corrupted json is rejected`() {
        assertThrows(Exception::class.java) { SiNewsJsonCodec.decode("{not-json") }
        assertThrows(Exception::class.java) { SiNewsJsonCodec.decode("""{"dateKey":"2026-12-05"}""") }
    }

    private fun digest(dateKey: String) = SiNewsDigest(
        generatedAt = 1_700_000_000_000L,
        dateKey = dateKey,
        items = listOf(SiNewsItem("回归/发行", "回归标题", "回归详情", "2026-12-01", false)),
        rawText = "## 回归/发行\n- 回归标题：回归详情（2026-12-01）",
        citations = listOf(SiCitation("https://example.com/a", "来源 A")),
        providerId = SiProviderId.DEEPSEEK,
        model = "deepseek-flash",
    )
}
