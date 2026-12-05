package com.kpoplibrary.si

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SiNewsParserTest {
    @Test
    fun `categories are fixed and match the prompt`() {
        assertEquals(listOf("回归/发行", "官宣/活动", "热点", "传闻"), SiPromptBuilder.NEWS_CATEGORIES)
        SiPromptBuilder.NEWS_CATEGORIES.forEach {
            assertTrue(SiPromptBuilder.NEWS_SYSTEM_PROMPT.contains("## $it"))
        }
        assertTrue(SiPromptBuilder.NEWS_SYSTEM_PROMPT.contains("近 7 天"))
        assertEquals(
            "汇总近 7 天 K-pop 回归/发行、官宣/活动、热点与传闻",
            SiPromptBuilder.NEWS_USER_PROMPT,
        )
    }

    @Test
    fun `chat prompt only adds the disclaimer when artist context exists`() {
        val global = SiPromptBuilder.chat("问题")
        assertEquals(SiPromptBuilder.CHAT_SYSTEM_PROMPT, global.first)
        assertEquals("问题", global.second)

        val withArtist = SiPromptBuilder.chat("问题", "艺人：IU")
        assertTrue(withArtist.first.contains(SiPromptBuilder.LOCAL_DATA_DISCLAIMER))
        assertTrue(withArtist.first.contains("艺人：IU"))
        assertEquals("问题", withArtist.second)
    }

    @Test
    fun `parses items grouped in fixed category order`() {
        val raw = """
            ## 热点
            - 热点标题：热点详情（2026-12-03）｜来源：A
            ## 回归/发行
            - 回归标题：回归详情（2026-12-01）｜来源：B
            - 发行标题：发行详情
        """.trimIndent()

        val items = SiNewsParser.parse(raw)

        assertEquals(listOf("回归/发行", "回归/发行", "热点"), items.map { it.category })
        assertEquals("回归标题", items[0].title)
        assertTrue(items[0].detail.contains("回归详情"))
        assertTrue(items[0].detail.contains("来源：B"))
        assertEquals("2026-12-01", items[0].date)
        assertFalse(items[0].isRumor)
        assertEquals("发行标题", items[1].title)
        assertNull(items[1].date)
    }

    @Test
    fun `ignores preamble lines outside the fixed structure`() {
        val raw = """
            以下是近 7 天要闻：
            ## 官宣/活动
            - 官宣标题：官宣详情（2026-12-02）
        """.trimIndent()

        val items = SiNewsParser.parse(raw)

        assertEquals(1, items.size)
        assertEquals("官宣/活动", items[0].category)
    }

    @Test
    fun `returns empty list when an item has no title`() {
        assertTrue(SiNewsParser.parse("## 热点\n- ：只有详情（2026-12-01）").isEmpty())
        assertTrue(SiNewsParser.parse("## 热点\n- （2026-12-01）").isEmpty())
    }

    @Test
    fun `returns empty list for unknown category or item before heading`() {
        assertTrue(SiNewsParser.parse("## 其它\n- 标题：详情").isEmpty())
        assertTrue(SiNewsParser.parse("- 标题：详情").isEmpty())
    }

    @Test
    fun `returns empty list for blank or plain text responses`() {
        assertTrue(SiNewsParser.parse("").isEmpty())
        assertTrue(SiNewsParser.parse("   ").isEmpty())
        assertTrue(SiNewsParser.parse("近 7 天 K-pop 方面没有可核实的要闻。").isEmpty())
    }

    @Test
    fun `marks rumor entries`() {
        val raw = """
            ## 传闻
            - 传闻标题：网传某团体回归（2026-12-02）
            ## 热点
            - 热点标题：已官宣的演出（2026-12-02）
        """.trimIndent()

        val items = SiNewsParser.parse(raw)

        assertTrue(items.first { it.category == "传闻" }.isRumor)
        assertFalse(items.first { it.category == "热点" }.isRumor)
    }

    @Test
    fun `extracts dates from both parenthesis styles`() {
        val raw = """
            ## 热点
            - 标题一：详情(2026-12-02)
            - 标题二：详情（2026-12-03）
        """.trimIndent()

        val items = SiNewsParser.parse(raw)

        assertEquals("2026-12-02", items[0].date)
        assertEquals("2026-12-03", items[1].date)
    }
}
