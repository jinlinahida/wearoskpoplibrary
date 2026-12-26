package com.kpoplibrary.data

import androidx.room.TypeConverter
import org.json.JSONArray
import org.json.JSONException

/** 只在没有独立记录的在团成员页引用团体歌单，避免把后续作品归到往届成员名下。 */
internal val Artist.groupWorksId: Long?
    get() = groupId?.takeIf {
        representativeWorks.isEmpty() && memberStatus == "CURRENT" && lifeStatus == "ALIVE"
    }

private val lineBreaks = Regex("[\\r\\n\\u2028\\u2029]+")
private val compactComma = Regex(",(?=\\S)")
private val compactSeparators = Regex("[，、;；\\r\\n]|,(?=\\S)")
private val spacedSeparators = Regex("[,，、;；\\r\\n]")

internal fun singleLineTitle(title: String): String =
    title.replace("\uFEFF", "").replace("\u200B", "").trim().replace(lineBreaks, " ")

/**
 * v25 及以前的预置库用无空格逗号分隔，逗号加空格属于歌名（如 Hey, Come On!）。
 * 兼容自定义库常用的逗号加空格、中文分隔符及换行。新数据直接读取 works 数组。
 */
internal fun parseLegacyWorks(text: String): List<String> {
    if (text.isBlank()) return emptyList()
    val separators = if (compactComma.containsMatchIn(text)) compactSeparators else spacedSeparators
    return text.splitToSequence(separators)
        .map(::singleLineTitle)
        .filter(String::isNotEmpty)
        .distinct()
        .toList()
}

class WorkTitleConverters {
    // 保留 v5 的 TEXT 列，旧库可直接读取。新写入的数组明确保留歌名内的标点。
    @TypeConverter fun fromWorks(titles: List<String>): String =
        if (titles.isEmpty()) "" else JSONArray(titles).toString()

    @TypeConverter fun toWorks(text: String): List<String> {
        if (text == "[]") return emptyList()
        if (!text.startsWith("[\"")) return parseLegacyWorks(text)
        return try {
            val array = JSONArray(text)
            List(array.length()) { array.getString(it) }
        } catch (_: JSONException) {
            parseLegacyWorks(text)
        }
    }
}
