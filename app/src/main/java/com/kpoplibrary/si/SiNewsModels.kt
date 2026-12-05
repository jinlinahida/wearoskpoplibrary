package com.kpoplibrary.si

data class SiNewsItem(
    val category: String,
    val title: String,
    val detail: String,
    val date: String?,
    val isRumor: Boolean,
)

data class SiNewsDigest(
    val generatedAt: Long,
    val dateKey: String,
    val items: List<SiNewsItem>,
    val rawText: String,
    val citations: List<SiCitation>,
    val providerId: SiProviderId,
    val model: String,
)

/**
 * 解析模型按固定格式输出的资讯摘要。
 * 结构异常（未知分类、条目缺少标题、条目出现在分类标题之前）时返回空列表，由 UI 降级展示原文。
 */
object SiNewsParser {
    private val DATE_PATTERN = Regex("[（(](\\d{4}-\\d{2}-\\d{2})[）)]")
    private val RUMOR_MARKERS = listOf("传闻", "网传", "未证实", "未经证实")
    private val TITLE_SEPARATORS = charArrayOf('：', '｜', '|')

    fun parse(rawText: String): List<SiNewsItem> {
        if (rawText.isBlank()) return emptyList()
        val byCategory = LinkedHashMap<String, MutableList<SiNewsItem>>()
        var currentCategory: String? = null
        var sawCategory = false
        for (rawLine in rawText.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("## ")) {
                val name = line.removePrefix("## ").trim()
                if (name !in SiPromptBuilder.NEWS_CATEGORIES) return emptyList()
                currentCategory = name
                sawCategory = true
                continue
            }
            if (line.startsWith("- ")) {
                val category = currentCategory ?: return emptyList()
                val item = parseItem(category, line.removePrefix("- ").trim()) ?: return emptyList()
                byCategory.getOrPut(category) { mutableListOf() }.add(item)
            }
        }
        if (!sawCategory) return emptyList()
        return SiPromptBuilder.NEWS_CATEGORIES.flatMap { byCategory[it].orEmpty() }
    }

    private fun parseItem(category: String, content: String): SiNewsItem? {
        val date = DATE_PATTERN.find(content)?.groupValues?.get(1)
        val body = DATE_PATTERN.replace(content, " ").replace(Regex("\\s+"), " ").trim()
        val separator = body.indexOfFirst { it in TITLE_SEPARATORS }
        val title = if (separator >= 0) body.substring(0, separator).trim() else body
        val detail = if (separator >= 0) body.substring(separator + 1).trim() else ""
        if (title.isBlank()) return null
        return SiNewsItem(
            category = category,
            title = title,
            detail = detail,
            date = date,
            isRumor = RUMOR_MARKERS.any { body.contains(it) },
        )
    }
}
