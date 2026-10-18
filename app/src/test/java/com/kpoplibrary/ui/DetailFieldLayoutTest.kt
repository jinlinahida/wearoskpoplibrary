package com.kpoplibrary.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 详情页字段布局决策：短字段同行、长文本整卡折行，任何情况下都不能截断。
 */
class DetailFieldLayoutTest {

    @Test
    fun `短值走同行布局`() {
        assertTrue(usesInlineLayout(DetailField("生日", "2006-09-07")))
        assertTrue(usesInlineLayout(DetailField("MBTI", "ISFJ-T")))
        assertTrue(usesInlineLayout(DetailField("代表 Emoji", "🍓")))
    }

    @Test
    fun `长度在阈值边界仍走同行`() {
        val value = "一".repeat(INLINE_MAX_VALUE_LENGTH)
        assertTrue(usesInlineLayout(DetailField("定位", value)))
    }

    @Test
    fun `超过阈值升级为整卡折行`() {
        val value = "一".repeat(INLINE_MAX_VALUE_LENGTH + 1)
        assertFalse(usesInlineLayout(DetailField("定位", value)))
    }

    @Test
    fun `长文本字段即使很短也保持整卡折行`() {
        assertFalse(usesInlineLayout(DetailField("简介", "秋水鹿眸", block = true)))
    }

    @Test
    fun `含换行的值不允许挤进单行`() {
        assertFalse(usesInlineLayout(DetailField("趣闻", "第一行\n第二行")))
    }

    @Test
    fun `无标签的纯正文走整卡折行`() {
        assertFalse(usesInlineLayout(DetailField("", "一段简介", block = false)))
        assertFalse(usesInlineLayout(DetailField("  ", "短", block = false)))
    }
}
