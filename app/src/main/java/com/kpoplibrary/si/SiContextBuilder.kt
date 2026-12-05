package com.kpoplibrary.si

import com.kpoplibrary.data.Artist
import com.kpoplibrary.data.ArtistAlias
import com.kpoplibrary.data.Company
import com.kpoplibrary.data.Group

/**
 * 只把艺人的公开身份锚点拼成上下文，不包含简介、代表作、喜好、标签或任何用户行为数据。
 */
object SiContextBuilder {
    const val MAX_CONTEXT_LENGTH = 600

    private val CHINESE_ALIAS_KINDS =
        setOf("OFFICIAL_HANJA", "OFFICIAL_CN", "STAGE_CN", "FAN_TRANSLIT")

    fun artistContext(
        artist: Artist,
        group: Group?,
        company: Company?,
        aliases: List<ArtistAlias>,
    ): String {
        val chineseNames = (
            listOfNotNull(artist.chineseName?.takeIf { it.isNotBlank() }) +
                aliases
                    .filter { it.verified && it.language == "zh" && it.kind in CHINESE_ALIAS_KINDS }
                    .map { it.name }
            ).distinct()

        val primary = buildList {
            val koreanName = artist.koreanName.takeIf { it.isNotBlank() }
            add("艺人：" + artist.name + if (koreanName == null) "" else "（$koreanName）")
            group?.let { add("所属团体：${it.name}") }
        }
        val secondary = buildList {
            if (chineseNames.isNotEmpty()) add("中文名：" + chineseNames.joinToString(" / "))
            company?.let { add("所属公司：${it.name}") }
            artist.birthday.takeIf { it.isNotBlank() }?.let { add("生日：$it") }
            artist.debutDate.takeIf { it.isNotBlank() }?.let { add("出道日期：$it") }
            artist.position?.takeIf { it.isNotBlank() }?.let { add("定位：$it") }
            statusLine(artist, group)?.let { add("状态：$it") }
        }

        val builder = StringBuilder(primary.joinToString("\n").take(MAX_CONTEXT_LENGTH))
        for (line in secondary) {
            val addition = if (builder.isEmpty()) line else "\n$line"
            if (builder.length + addition.length > MAX_CONTEXT_LENGTH) break
            builder.append(addition)
        }
        return builder.toString()
    }

    private fun statusLine(artist: Artist, group: Group?): String? {
        val labels = buildList {
            if (artist.memberStatus == "FORMER") add("已退团")
            if (artist.lifeStatus == "DECEASED") add("已故")
            when (group?.careerStatus) {
                "HIATUS" -> add("团体暂停活动")
                "DISBANDED" -> add("团体已解散")
            }
        }
        return labels.takeIf { it.isNotEmpty() }?.joinToString("、")
    }
}
