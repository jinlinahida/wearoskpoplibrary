package com.kpoplibrary.si

import java.text.Normalizer
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal const val NEWS_MISSING_DATE = "来源缺少有效的发布日期"
internal const val NEWS_MISSING_EVIDENCE = "缺少来源或引文与原文不符"
internal const val NEWS_BAD_FORMAT = "摘要格式不完整"
internal const val NEWS_TRUNCATED = "摘要达到生成上限，未完整返回"
internal const val NEWS_TIME_UNVERIFIED = "来源未能证实进展日期"

internal enum class SiNewsRejection(val message: String? = null) {
    FORMAT(NEWS_BAD_FORMAT), TIME(NEWS_TIME_UNVERIFIED), EXPIRED, SCOPE,
    REFERENCE(NEWS_MISSING_EVIDENCE), SUBJECT("原文中的艺人或团体不匹配"),
    SOURCE("来源不足以支持这项结论"), STATUS("消息状态与来源不符"), SAFETY,
}

private class RejectedNews(val reason: SiNewsRejection) : RuntimeException()

internal data class SiNewsParsed(
    val items: List<SiNewsItem>,
    val returned: Map<SiNewsFeed, Int>,
    val rejections: Map<SiNewsFeed, Map<SiNewsRejection, Int>>,
    val incomplete: Boolean,
) {
    val rejected get() = rejections.filterValues { reasons -> reasons.keys.any { it.message != null } }.keys
}

internal class SiNewsParser(
    private val candidates: Map<String, SiNewsSource>,
    private val window: SiNewsWindow,
    private val audience: SiNewsAudience,
    private val nativeSearch: Boolean = false,
) {
    private val byUrl = candidates.entries.associate { it.value.url to it.key }

    fun parse(raw: String, truncated: Boolean = false): SiNewsParsed {
        val text = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val array = runCatching { JSONObject(text).getJSONArray("items") }.getOrNull()
        val records: List<JSONObject?> = if (array == null) completeRecords(text) else
            List(array.length()) { array.optJSONObject(it) }
        if (array == null && records.isEmpty()) {
            throw SiError(SiErrorCode.INVALID_RESPONSE, if (truncated) NEWS_TRUNCATED else NEWS_BAD_FORMAT)
        }
        val returned = mutableMapOf<SiNewsFeed, Int>()
        val rejected = mutableMapOf<SiNewsFeed, MutableMap<SiNewsRejection, Int>>()
        val items = records.mapNotNull { record ->
            val feed = record?.optString("category")?.let(SiPromptBuilder::newsFeed)
            val feeds = if (feed == null) SiNewsFeed.entries else listOf(feed)
            feeds.forEach { returned[it] = (returned[it] ?: 0) + 1 }
            val reason = try {
                if (record == null || feed == null) reject(SiNewsRejection.FORMAT)
                return@mapNotNull parseRecord(record, feed)
            } catch (error: RejectedNews) {
                error.reason
            } catch (_: JSONException) {
                SiNewsRejection.FORMAT
            } catch (_: IllegalArgumentException) {
                SiNewsRejection.FORMAT
            } catch (_: ClassCastException) {
                SiNewsRejection.FORMAT
            }
            feeds.forEach {
                val counts = rejected.getOrPut(it) { mutableMapOf() }
                counts[reason] = (counts[reason] ?: 0) + 1
            }
            null
        }
        return SiNewsParsed(items, returned, rejected, truncated || array == null)
    }

    private fun reject(reason: SiNewsRejection): Nothing = throw RejectedNews(reason)

    /** A publisher's own dated release headline can stand alone when the model returned no items. */
    fun officialReleaseHeadlines(): List<SiNewsItem> = candidates.mapNotNull { (id, source) ->
        val title = source.title.trim()
        if (!id.startsWith("N") || source.type != SiNewsSourceType.OFFICIAL ||
            !window.contains(source.publishedAt, SiNewsFeed.NEWS) || title.length !in 6..80 ||
            title.contains("://") || dates(title).isNotEmpty() ||
            listOf(retrospective, planned, unreliable, forbidden, privateSubject, seriousAccusation, denial,
                pendingResponse, uncertainHeadline).any { it.containsMatchIn(source.text) }
        ) return@mapNotNull null
        val group = audience.headlineGroup(title) ?: return@mapNotNull null
        val action = title.drop(group.length).trim()
        if (!releaseToday.containsMatchIn(action)) return@mapNotNull null
        val reference = source.reference(id)
        val day = source.publishedAt.atZone(window.zone).toLocalDate()
        val progress = SiNewsTime(day.atStartOfDay(window.zone).toInstant(), dateOnly = true)
        val subjects = listOf(group)
        if (checkRelease(source, subjects, title, progress) != null) return@mapNotNull null
        SiNewsItem(
            subjects, "发行", action, "回归速报", setOf(SiNewsFeed.NEWS), SiNewsStatus.CONFIRMED,
            title, SiNewsParagraph("官方发布 · 标题原文", listOf(reference)), progress,
        )
    }

    // Only complete top-level records inside the items array may survive a truncated response.
    private fun completeRecords(text: String): List<JSONObject> {
        val prefix = Regex("""^\{\s*"items"\s*:\s*\[""").find(text) ?: return emptyList()
        val result = mutableListOf<JSONObject>()
        var depth = 0
        var start = -1
        var quoted = false
        var escaped = false
        for (i in prefix.range.last + 1 until text.length) {
            val c = text[i]
            if (quoted) {
                if (escaped) escaped = false
                else if (c == '\\') escaped = true
                else if (c == '"') quoted = false
            } else if (c == '{') {
                if (depth++ == 0) start = i
            } else if (depth == 0) {
                if (!c.isWhitespace() && c != ',') break
            } else if (c == '"') quoted = true
            else if (c == '}' && --depth == 0) {
                runCatching { JSONObject(text.substring(start, i + 1)) }.getOrNull()?.let(result::add)
            }
        }
        return result
    }

    private fun parseRecord(json: JSONObject, primary: SiNewsFeed): SiNewsItem {
        val category = json.field("category")
        val status = json.field("status").let { label ->
            SiNewsStatus.entries.firstOrNull { it.label == label } ?: reject(SiNewsRejection.STATUS)
        }
        val subjects = json.getJSONArray("subjects").strings().distinct()
        val title = json.field("title", 80)
        val type = json.field("type", 50)
        val eventObject = json.field("object", 100)
        require(normalizeNewsName(type).isNotBlank() && normalizeNewsName(eventObject).isNotBlank())
        val progress = time(json, "at") ?: reject(SiNewsRejection.TIME)
        if (!window.contains(progress.instant, primary)) reject(SiNewsRejection.EXPIRED)
        val latest = paragraph(json.getJSONObject("latest"))
        val origin = json.optionalParagraph("origin")
        val reply = json.optionalParagraph("reply")
        val originDate = time(json, "originDate")
        if (originDate != null && (origin == null || originDate.instant > progress.instant)) reject(SiNewsRejection.TIME)
        val headline = "$title ${latest.value.text}"
        val allText = listOfNotNull(headline, origin?.value?.text, reply?.value?.text).joinToString(" ")
        if (forbidden.containsMatchIn(allText)) reject(SiNewsRejection.SAFETY)
        if (!audience.accepts(subjects, headline)) reject(SiNewsRejection.SCOPE)
        if (subjects.none { audience.supported(listOf(it), headline) }) reject(SiNewsRejection.SUBJECT)
        if (status == SiNewsStatus.RUMOR || status == SiNewsStatus.SPECULATION) {
            if (!publicActivity.containsMatchIn(allText) || seriousAccusation.containsMatchIn(allText)) reject(SiNewsRejection.SAFETY)
            if (latest.evidence.any { unreliable.containsMatchIn(it.text) }) reject(SiNewsRejection.SAFETY)
        }
        val relevant = latest.evidence.filter { audience.supported(subjects, it.text) }
        if (relevant.isEmpty()) reject(SiNewsRejection.SUBJECT)
        val inWindow = relevant.filter { window.contains(it.publishedAt, primary) }
        if (inWindow.isEmpty()) reject(SiNewsRejection.EXPIRED)
        val dated = inWindow.filter { window.supports(progress, SiNewsTime(it.publishedAt, it.dateOnly)) &&
            supportsDate(it, progress) }
        if (dated.isEmpty()) reject(SiNewsRejection.TIME)
        val direct = if (category == "回归速报") {
            if (retrospective.containsMatchIn(headline)) reject(SiNewsRejection.EXPIRED)
            val checks = dated.associateWith { checkRelease(it, subjects, latest.quote, progress) }
            checks.filterValues { it == null }.keys.toList().ifEmpty {
                reject(checks.values.filterNotNull().firstOrNull { it.message != null } ?: SiNewsRejection.EXPIRED)
            }
        } else dated
        if (category == "小道消息" && status !in listOf(SiNewsStatus.RUMOR, SiNewsStatus.SPECULATION)) {
            reject(SiNewsRejection.STATUS)
        }
        if (status in listOf(SiNewsStatus.RUMOR, SiNewsStatus.SPECULATION) && primary == SiNewsFeed.NEWS) {
            reject(SiNewsRejection.STATUS)
        }
        val disputed = json.optBoolean("disputed")
        val sources = listOfNotNull(latest, origin, reply).flatMap { it.value.sources }.distinctBy { it.url }
        if (disputed && (sources.size < 2 || origin == null && reply == null)) reject(SiNewsRejection.STATUS)
        if (privateSubject.containsMatchIn(allText) &&
            (status !in listOf(SiNewsStatus.CONFIRMED, SiNewsStatus.REPORTED, SiNewsStatus.DENIED) ||
                direct.none { it.type == SiNewsSourceType.MEDIA || it.type == SiNewsSourceType.OFFICIAL })) reject(SiNewsRejection.SAFETY)
        if (reply != null && reply.evidence.none { it.directStatement() && audience.supported(subjects, it.text) }) reject(SiNewsRejection.SOURCE)
        val checkedTitle = when (status) {
            SiNewsStatus.CONFIRMED -> {
                if (direct.none { it.directStatement() } || pendingResponse.containsMatchIn(latest.quote)) reject(SiNewsRejection.SOURCE)
                title
            }
            SiNewsStatus.DENIED -> {
                if (direct.none { it.directStatement() && denial.containsMatchIn(it.text) } ||
                    !(denial.containsMatchIn(title) || correction.containsMatchIn(title)) ||
                    !denial.containsMatchIn(latest.quote)) reject(SiNewsRejection.STATUS)
                title
            }
            SiNewsStatus.REPORTED -> {
                val editor = direct.firstOrNull { it.type == SiNewsSourceType.MEDIA } ?: reject(SiNewsRejection.SOURCE)
                val name = editor.site ?: editor.reference("").domain
                if (title.contains(name, true)) title else "$name 报道 · $title"
            }
            SiNewsStatus.RUMOR -> {
                if (direct.none { it.type == SiNewsSourceType.POST } || "网传" !in title ||
                    !unconfirmed.containsMatchIn(latest.value.text)) reject(SiNewsRejection.STATUS)
                title
            }
            SiNewsStatus.SPECULATION -> {
                if ("有粉丝猜测" !in latest.value.text || sources.size < 2 ||
                    sources.none { it.type == SiNewsSourceType.POST } || origin == null) reject(SiNewsRejection.STATUS)
                title
            }
        }
        val activity = time(json, "activity")?.takeIf { activity ->
            direct.any { source ->
                if (category == "回归速报") scheduleSupports(source, subjects, latest.quote, activity)
                else mentionsDate(source, activity)
            }
        }
        val feeds = if (json.optBoolean("both") && status !in listOf(SiNewsStatus.RUMOR, SiNewsStatus.SPECULATION))
            SiNewsFeed.entries.toSet() else setOf(primary)
        val checkedLatest = latest.value.copy(sources = latest.value.sources.filter { ref ->
            direct.any { it.url == ref.url }
        })
        return SiNewsItem(
            subjects, type, eventObject, category, feeds, status, checkedTitle,
            checkedLatest, progress, origin?.value, originDate, reply?.value, activity, disputed,
        ).forWindow(window) ?: reject(SiNewsRejection.EXPIRED)
    }

    private data class CheckedParagraph(
        val value: SiNewsParagraph, val evidence: List<SiNewsSource>, val quote: String,
    )

    private fun JSONObject.optionalParagraph(key: String) =
        if (isNull(key)) null else paragraph(getJSONObject(key))

    private fun paragraph(json: JSONObject): CheckedParagraph {
        val text = json.field("text", 240)
        val quote = citationText(json.field("quote", 140))
        if (quote.length < 6) reject(SiNewsRejection.REFERENCE)
        val refs = when (val value = json.opt("refs")) {
            is JSONArray -> value.strings()
            is String -> listOf(value.trim())
            else -> reject(SiNewsRejection.REFERENCE)
        }
        val ids = refs.map { reference ->
            if (nativeSearch) byUrl[newsUrl(reference)] ?: reject(SiNewsRejection.REFERENCE)
            else reference.removeSurrounding("[", "]").uppercase()
        }.distinct()
        val sources = ids.associateWith { candidates[it] ?: reject(SiNewsRejection.REFERENCE) }
        val evidence = sources.filterValues {
            citationText(it.title).contains(quote, ignoreCase = true) ||
                citationText(it.summary).contains(quote, ignoreCase = true)
        }
        if (evidence.isEmpty()) reject(SiNewsRejection.REFERENCE)
        return CheckedParagraph(
            SiNewsParagraph(text, evidence.map { (id, source) -> source.reference(id) }),
            evidence.values.toList(), quote,
        )
    }

    // 仅统一排版差异。引文仍须在同一来源的标题或摘要中连续出现，不能拼接或改写。
    private fun citationText(value: String) = Normalizer.normalize(value, Normalizer.Form.NFC)
        .replace(whitespace, " ").trim()
        .replace('“', '"').replace('”', '"').replace('‘', '\'').replace('’', '\'')
        .replace('，', ',').replace('：', ':').replace('（', '(').replace('）', ')')

    private fun supportsDate(source: SiNewsSource, progress: SiNewsTime): Boolean =
        source.publishedAt.atZone(window.zone).toLocalDate() == progress.instant.atZone(window.zone).toLocalDate() ||
            mentionsDate(source, progress)

    private data class Mention(val year: Int?, val yearOffset: Int?, val month: Int, val day: Int?) {
        fun interval(defaultYear: Int, publishedYear: Int = defaultYear): ClosedRange<LocalDate>? = runCatching {
            val monthOfYear = YearMonth.of(year ?: yearOffset?.let { publishedYear + it } ?: defaultYear, month)
            if (day == null) monthOfYear.atDay(1)..monthOfYear.atEndOfMonth()
            else monthOfYear.atDay(day).let { it..it }
        }.getOrNull()
    }

    private fun dates(text: String): List<Mention> = datePattern.findAll(text).mapNotNull { match ->
        fun group(name: String) = match.groups[name]?.value
        val month = group("month")?.toIntOrNull() ?: monthNames[group("han")]
            ?: group("english")?.let { name ->
                Month.values().firstOrNull { it.name.startsWith(name.take(3), ignoreCase = true) }?.value
            } ?: return@mapNotNull null
        Mention(
            (group("year") ?: group("englishYear"))?.toIntOrNull(),
            group("relativeYear")?.let { if (it in setOf("去年", "작년")) -1 else 1 }, month,
            (group("day") ?: group("eastDay") ?: group("hanDay") ?: group("englishDay"))?.toIntOrNull(),
        )
    }.toList()

    private fun mentionsDate(source: SiNewsSource, time: SiNewsTime): Boolean {
        val date = time.instant.atZone(window.zone).toLocalDate()
        val year = source.publishedAt.atZone(window.zone).year
        return dates(source.text).any {
            it.day != null && kotlin.math.abs(date.year - year) <= 1 && it.interval(date.year, year)?.start == date
        }
    }

    private fun releaseClauses(source: SiNewsSource, subjects: List<String>, quote: String): List<String> {
        val parts = (listOf(source.title) + source.summary.split(clauseBreak))
            .map(String::trim).filter(String::isNotEmpty)
        return parts.filterIndexed { index, part ->
            audience.supported(subjects, part) || citationText(part).contains(quote, ignoreCase = true) ||
                (index > 0 && scheduleLead.containsMatchIn(part) && audience.supported(subjects, parts[index - 1]))
        }.distinct()
    }

    private fun scheduleSupports(
        source: SiNewsSource, subjects: List<String>, quote: String, activity: SiNewsTime,
    ): Boolean {
        val date = activity.instant.atZone(window.zone).toLocalDate()
        val published = source.publishedAt.atZone(window.zone).toLocalDate()
        return releaseClauses(source, subjects, quote).any { clause ->
            planned.containsMatchIn(clause) && dates(clause).any { mention ->
                val first = mention.interval(published.year)?.start
                val year = published.year + if (first != null && first < published) 1 else 0
                mention.day != null && mention.interval(year, published.year)?.start == date && date >= published
            }
        }
    }

    private fun checkRelease(
        source: SiNewsSource, subjects: List<String>, quote: String, progress: SiNewsTime,
    ): SiNewsRejection? {
        val clauses = releaseClauses(source, subjects, quote)
        val published = source.publishedAt.atZone(window.zone).toLocalDate()
        val eventDate = progress.instant.atZone(window.zone).toLocalDate()
        val start = window.newsStart.atZone(window.zone).toLocalDate()
        val actions = clauses.filter { release.containsMatchIn(it) || announcement.containsMatchIn(it) }
        if (actions.isEmpty()) return SiNewsRejection.SOURCE
        val currentAnnouncement = actions.any { clause ->
            if (retrospective.containsMatchIn(clause)) return@any false
            // In “12月13日宣布将于1月12日发行”, only the second date is a schedule.
            val announcementPart = planned.find(clause)?.let { clause.take(it.range.first) } ?: clause
            announcement.containsMatchIn(announcementPart) &&
                (announcedToday.containsMatchIn(announcementPart) && eventDate == published ||
                    dates(announcementPart).any {
                        it.day != null && it.interval(eventDate.year, published.year)?.start == eventDate
                    })
        }
        if (currentAnnouncement) return null
        if (clauses.any { retrospective.containsMatchIn(it) }) return SiNewsRejection.EXPIRED
        val releases = actions.filterNot { planned.containsMatchIn(it) }
        val releaseDates = releases.flatMap(::dates).mapNotNull {
            val year = published.year - if (it.month > published.monthValue) 1 else 0
            it.interval(year, published.year)
        }
        if (releaseDates.any { it.endInclusive < start }) return SiNewsRejection.EXPIRED
        if (releases.isEmpty() || clauses.any { planned.containsMatchIn(it) } ||
            releaseDates.any { it.start > eventDate } ||
            releaseDates.any { eventDate !in it }) return SiNewsRejection.TIME
        return null
    }

    private fun SiNewsSource.directStatement() = type == SiNewsSourceType.OFFICIAL ||
        type == SiNewsSourceType.MEDIA && statement.containsMatchIn(text)

    private fun time(json: JSONObject, field: String): SiNewsTime? =
        if (json.isNull(field)) null else SiNewsTime.parse(json.getString(field), window.zone) ?: reject(SiNewsRejection.TIME)

    private fun JSONObject.field(key: String, max: Int = 60): String {
        val value = (get(key) as String).trim()
        require(value.length in 1..max && !value.contains("://") && value != "null")
        return value
    }

    private fun JSONArray.strings(): List<String> {
        require(length() in 1..10)
        return List(length()) { (get(it) as String).trim().also { value -> require(value.isNotEmpty()) } }
    }

    private companion object {
        val whitespace = Regex("""[\s\p{Z}]+""")
        val uncertainHeadline = Regex(
            "网传|传闻|未确认|取消|推迟|延期|计划|将发布|即将|否認|疑似|猜测|传言|[?？]|不再|并未|" +
                "rumou?r|speculat|cancel|postpone|delay|alleged|expected|\\bwill\\b|추측|루머|취소|연기",
            RegexOption.IGNORE_CASE,
        )
        private const val releaseWork = "(?:新歌|新曲|新单曲|单曲|新专辑|专辑|迷你专辑)"
        // The action and relative date must occur together in the title. Publication alone never suffices.
        val releaseToday = Regex(
            """^(?:(?:今天|今日)(?:正式|惊喜)?(?:发行|发布|推出|公开)(?:了)?$releaseWork\s*《[^》]+》|오늘\s*(?:신곡|새 앨범|싱글).{1,40}발매|today (?:releases?|drops?) (?:a )?(?:new )?(?:single|album|EP)\b.+)""",
            RegexOption.IGNORE_CASE,
        )
        val forbidden = Regex("匿名爆料|匿名截图|私联|住址|私生饭|跟踪行程|开盒|隐私泄露|全网热议|未成年.{0,12}(恋情|交往|私生活)")
        val privateSubject = Regex("恋爱|恋情|绯闻|交往|约会|私生活|婚变|出轨")
        val publicActivity = Regex("回归|发行|合作|预告|活动|舞台|演出|海报|节目|曲目|巡演|签售|代言|出道|造型|物料|专辑|单曲|新歌|阵容")
        val seriousAccusation = Regex("犯罪|偷税|霸凌|性侵|吸毒|诈骗|贿赂|暴力|骚扰|虐待")
        val unreliable = Regex("匿名爆料|搬运截图|匿名投稿|网传截图|anonymous tip|匿名举报|익명 제보", RegexOption.IGNORE_CASE)
        val release = Regex("回归|发布|预告|发行|新歌|曲目|(?:推出|公开)了?$releaseWork|컴백|공개|발매|티저|release|comeback|teaser|tracklist|drops?", RegexOption.IGNORE_CASE)
        val unconfirmed = Regex("未获确认|未证实|未经证实|未确认|尚未官宣")
        val correction = Regex("照常|如期|全员出席|无变动|未变|属误会|排版错误")
        val denial = Regex("否认|辟谣|澄清不实|不属实|并非|更正|撤回|不实|误传|denie[sd]|denial|refut|false|correction|부인|사실무근|정정|사실이 아", RegexOption.IGNORE_CASE)
        val statement = Regex("官方|所属社|经纪公司|主办方|本人|发声明|公司.{0,8}(表示|回应|否认)|official|agency|label|statement|organizer|소속사|공식|주최", RegexOption.IGNORE_CASE)
        val pendingResponse = Regex("正在了解|正在调查|尚在核实|正在核实|확인 중|looking into|investigating", RegexOption.IGNORE_CASE)
        val retrospective = Regex("回顾|重温|盘点|重新上榜|再度上榜|旧作|周年回看|回顧|throwback|recap|retrospective|re-enters|회고|재조명", RegexOption.IGNORE_CASE)
        val monthNames = listOf("一月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "十一月", "十二月")
            .mapIndexed { i, label -> label to i + 1 }.toMap()
        val datePattern = Regex(
            """(?<!\d)(?:(?<year>\d{4})\s*[-/年년]\s*|(?<relativeYear>去年|明年|작년|내년)\s*)?(?:(?<month>0?[1-9]|1[0-2])\s*(?:[-/](?<day>\d{1,2})(?!\d)|[月월](?:\s*(?<eastDay>\d{1,2})\s*[日号일])?)|(?<han>十[一二]?月|[一二三四五六七八九]月)(?:\s*(?<hanDay>\d{1,2})\s*[日号])?)|\b(?<english>jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.?\s+(?<englishDay>\d{1,2})(?:st|nd|rd|th)?\b(?:,?\s+(?<englishYear>\d{4}))?""",
            RegexOption.IGNORE_CASE,
        )
        val clauseBreak = Regex("""[。！？；;\n，]|(?<=[a-z])\.\s+|,(?!\s*\d{4})""", RegexOption.IGNORE_CASE)
        val announcement = Regex("官宣|宣布|公布|发布预告|公开预告|발표|공개|announc(?:es?|ed)|unveil(?:s|ed)?", RegexOption.IGNORE_CASE)
        val today = Regex("今天|今日|当天|本日|오늘|당일|\\btoday\\b", RegexOption.IGNORE_CASE)
        val announcedToday = Regex(
            "(?:${today.pattern})[^0-9。！？]{0,12}(?:${announcement.pattern})|" +
                "(?:${announcement.pattern})[^0-9。！？]{0,8}(?:${today.pattern})",
            RegexOption.IGNORE_CASE,
        )
        val scheduleLead = Regex("^(?:将于|定于|预计|发行日|发售日|回归日|발매일|공개일|release date|scheduled)", RegexOption.IGNORE_CASE)
        val planned = Regex("将于|定于|预计|计划|发行日|发售日|回归日|预定|예정|발매일|공개일|scheduled|upcoming|due (?:on|in)|will (?:be released|release|drop)|release date|releases? on|drops? on", RegexOption.IGNORE_CASE)
    }
}
