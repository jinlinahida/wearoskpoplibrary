package com.kpoplibrary.si

import java.time.Instant
import java.time.ZoneId
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SiNewsParserTest {
    private val sources = mapOf("N1" to tourSource, "D1" to discussionSource, "D2" to postSource)
    private val parser get() = SiNewsParser(sources, newsWindow, SiNewsAudience(null))

    @Test
    fun allScopeUsesKnownAliasesToCheckTranslatedNamesWithoutAcceptingAmbiguousMembers() {
        val group = SiNewsAudience.Entry(1, "GIRL", true, setOf("星屿团", "Star Isles", "별섬"))
        val a = SiNewsAudience.Entry(1, "GIRL", false, setOf("小星", "수아"), 3)
        val b = SiNewsAudience.Entry(2, "GIRL", false, setOf("小星", "예나"), 8)
        val all = SiNewsAudience(null, listOf(group, a, b))
        assertTrue(all.supported(listOf("星屿团"), "별섬 오늘 공개"))
        assertTrue(all.supported(listOf("Star Isles"), "星屿团公布巡演"))
        assertFalse(all.supported(listOf("小星"), "수아 오늘 공개"))
        assertTrue(all.supported(listOf("小星", "星屿团"), "별섬 수아 오늘 공개"))
        assertFalse(all.supported(listOf("IVE"), "LIVE show"))
        assertTrue(all.supported(listOf("新团"), "新团公开舞台"))
    }

    @Test
    fun datedAnnouncementAndLaterScheduledReleaseInOneSentenceKeepSeparateDates() {
        val headline = "星屿团12月13日宣布将于明年1月12日发行新歌"
        val source = tourSource.copy(title = headline, summary = "")
        val record = tourJson().put("category", "回归速报").put("title", "星屿团官宣回归")
            .put("latest", newsParagraph("星屿团将于明年1月12日发行新歌。", "N1", headline))
        val parsed = SiNewsParser(mapOf("N1" to source), newsWindow, SiNewsAudience(null)).parse(newsResponse(record))
        assertEquals("2026-12-13", parsed.items.single().progress.encoded(newsWindow.zone))
        assertEquals("2027-01-12", parsed.items.single().activity?.encoded(newsWindow.zone))
    }

    @Test
    fun headlineOnlyRequiresARecentFirstPartyStatementWithAnExplicitReleaseAndKnownGroup() {
        val audience = SiNewsAudience("GIRL", listOf(
            SiNewsAudience.Entry(1L, "GIRL", true, setOf("星屿团", "Star Isles")),
            SiNewsAudience.Entry(2L, "BOY", true, setOf("北海团")),
        ))
        val good = tourSource.copy(title = "星屿团今日正式发行新专辑《星河》", summary = "")
        fun stories(source: SiNewsSource, id: String = "N1") =
            SiNewsParser(mapOf(id to source), newsWindow, audience).officialReleaseHeadlines()
        assertEquals(good.title, stories(good).single().title)
        for (title in listOf("星屿团今日推出新专辑《星河》", "星屿团今天公开了新曲《星河》")) {
            assertEquals(title, stories(good.copy(title = title)).single().title)
        }
        assertTrue(stories(good, "D1").isEmpty())
        for (bad in listOf(
            good.copy(url = "https://www.reddit.com/r/music/sample"),
            good.copy(url = "https://www.jype.com.example.org/release"),
            good.copy(url = "https://www.soompi.com/article/1"),
            good.copy(publishedAt = newsWindow.now.plusSeconds(1)),
            good.copy(publishedAt = newsWindow.newsStart.minusSeconds(1)),
            good.copy(title = "北海团今日正式发行新专辑《星河》"),
            good.copy(title = "新团今日正式发行新专辑《星河》"),
            good.copy(title = "星屿团正式发行新专辑《星河》"),
            good.copy(title = "星屿团今日正式发行新专辑《星河》？"),
            good.copy(title = "星屿团今日正式发行新专辑《星河》", summary = "官方辟谣"),
            good.copy(title = "星屿团今日正式发行新专辑《星河》", summary = "回顾往年活动"),
            good.copy(title = "星屿团计划明年发行新专辑《星河》"),
        )) assertTrue(bad.title, stories(bad).isEmpty())
    }

    @Test
    fun concreteTimeZoneAndScopeAreSentWithoutPrivateLibraryOrRawLinks() {
        val queries = SiPromptBuilder.newsQueries(newsWindow, "GIRL")
        assertTrue(queries.getValue(SiNewsFeed.NEWS).contains("after:2026-12-06 before:2026-12-14"))
        assertTrue(queries.getValue(SiNewsFeed.DISCUSSION).contains("after:2026-12-10 before:2026-12-14"))
        assertTrue(queries.values.all { it.length <= 128 && it.contains("女团") })
        val (system, user) = SiPromptBuilder.news(newsWindow, "GIRL", sources)
        assertTrue(SiPromptBuilder.NEWS_CATEGORIES.all { it in system })
        assertTrue("2026-12-07T00:00" in user && "2026-12-11T14:00" in user && "Asia/Shanghai" in user)
        assertTrue("女团" in user && "N1" in user && tourSource.title in user)
        assertFalse(user.contains("jype.com"))
        assertEquals(1500, SiPromptBuilder.NEWS_MAX_OUTPUT_TOKENS)
        val global = SiPromptBuilder.chat("问题")
        assertEquals(SiPromptBuilder.CHAT_SYSTEM_PROMPT, global.first)
        assertEquals("问题", global.second)
        assertTrue(SiPromptBuilder.LOCAL_DATA_DISCLAIMER in SiPromptBuilder.chat("问题", "艺人：IU").first)
    }

    @Test
    fun rejectsOldRetrospectivesEvenWhenNewlyPublishedAndAllowsFutureTour() {
        val july = tourSource.copy(title = "i-dle 回顾七月发行", summary = "i-dle 7月发行的专辑再次上榜")
        val records = listOf(
            tourJson().put("at", "2026-07-15"),
            tourJson().put("at", "2026-03-20").put("subjects", JSONArray().put("BLACKPINK")),
            tourJson().put("subjects", JSONArray().put("i-dle")).put("title", "i-dle 发行新专辑")
                .put("category", "回归速报").put("latest", newsParagraph("今日回归", "N2", july.summary)),
            tourJson(),
        )
        val result = SiNewsParser(sources + ("N2" to july), newsWindow, SiNewsAudience(null))
            .parse(newsResponse(*records.toTypedArray()))
        val tour = result.items.single()
        assertEquals("星屿团官宣春季巡演", tour.title)
        assertTrue(tour.activity!!.instant > newsWindow.now)
        assertTrue(tour.progress.dateOnly)
        assertEquals("2026-12-13", tour.progress.encoded(newsWindow.zone))
    }

    @Test
    fun malformedOrUncitedTextNeverFallsBackAndOnlyCompleteItemsSurviveTruncation() {
        listOf("", "## 热点\n- 7 月回归", "去年回归").forEach {
            assertThrows(SiError::class.java) { parser.parse(it) }
        }
        val partial = parser.parse("""{"items":[${tourJson()},{"title":"未完成""")
        assertTrue(partial.incomplete)
        assertEquals(1, partial.items.size)
        assertTrue(parser.parse(newsResponse()).items.isEmpty())
        val bad = listOf(
            tourJson().put("latest", newsParagraph("虚构", "N99", tourSource.title)),
            tourJson().put("latest", newsParagraph("虚构", "N1", "出处没有这句话")),
            tourJson().put("latest", newsParagraph("虚构", "N1", tourSource.title).put("refs", JSONArray())),
            tourJson().put("at", "2026-02-29"),
            tourJson().put("at", "2026-12-14"),
            tourJson().put("at", "2026-12-13T13:59:00+08:00"),
            tourJson().put("status", "已辟谣"),
            tourJson().put("category", "未分类"),
            tourJson().put("title", "匿名爆料"),
            tourJson().put("title", "私联住址"),
            tourJson().put("subjects", JSONArray().put("无关艺人")),
            tourJson().put("origin", newsParagraph("补充", "N9", tourSource.title)),
        )
        assertTrue(parser.parse(newsResponse(*bad.toTypedArray())).items.isEmpty())
        assertEquals(setOf(SiNewsFeed.NEWS), parser.parse(newsResponse(bad.first())).rejected)
        assertTrue(parser.parse(newsResponse(tourJson().put("at", "2026-07-01"))).rejected.isEmpty())
    }

    @Test
    fun citationMatchingToleratesTypographyButNotEditsOrUnrelatedSourceIds() {
        val source = tourSource.copy(summary = "星屿团公布“春季巡演”安排，包含\u00a012 场。")
        val parser = SiNewsParser(mapOf("N1" to source), newsWindow, SiNewsAudience(null))
        fun parse(quote: String, ref: String = "[n1]"): SiNewsParsed {
            val latest = newsParagraph("巡演有 12 场。", "N1", quote).put("refs", ref)
            return parser.parse(newsResponse(tourJson().put("latest", latest)))
        }
        val quote = "星屿团公布\"春季巡演\"安排,包含 12 场"
        assertEquals(source.url, parse(quote).items.single().sources.single().url)
        assertTrue(parse(quote.replace("12", "21")).items.isEmpty())
        assertTrue(parse(quote, "N2").items.isEmpty())
        assertTrue(parse(quote, "N1,D1").items.isEmpty())
        assertTrue(parse("巡演 星屿团公布").items.isEmpty())
    }

    @Test
    fun rumorRequiresIdentifiablePublicClueAndDiscussionAndDenialWins() {
        val quote = "星屿团新海报少了一名成员"
        val origin = newsParagraph("新版海报少了一人。", "D2", quote)
        val speculation = denialJson().apply {
            remove("reply")
            put("title", "星屿团海报少了一人")
            put("category", "小道消息")
            put("status", "粉丝推测")
            put("at", "2026-12-12")
            put("latest", newsParagraph("有粉丝猜测可能缺席。", "D2", quote))
            put("origin", origin)
        }
        assertTrue(parser.parse(newsResponse(speculation)).items.isEmpty())
        val poster = postSource.copy(url = "https://www.jype.com/poster", title = "星屿团海报公开")
        speculation.put("origin", newsParagraph("首张海报已经发布。", "D3", poster.title))
        val fresh = SiNewsParser(sources + ("D3" to poster), newsWindow, SiNewsAudience(null))
            .parse(newsResponse(speculation, denialJson(), denialJson())).items
        assertEquals(3, fresh.size)
        val result = combineNews(newsProfile, null, newsWindow, null, fresh, emptyMap())
        val story = result.items.single()
        assertEquals(SiNewsStatus.DENIED, story.status)
        assertTrue(story.title.contains("否认"))
        assertEquals(poster.url, story.origin!!.sources.single().url)
        assertEquals(discussionSource.url, story.reply!!.sources.single().url)
        val repeat = combineNews(newsProfile, null, newsWindow, result, fresh.take(1), emptyMap())
        assertEquals(SiNewsStatus.DENIED, repeat.items.single().status)
    }

    @Test
    fun communityPostsCannotConfirmStoriesOrLeakExtraReferences() {
        val fan = tourSource.copy(url = "https://weverse.io/example/fanpost/42")
        val notice = tourSource.copy(url = "https://weverse.io/example/notice/42")
        assertEquals(SiNewsSourceType.POST, fan.type)
        assertEquals(SiNewsSourceType.OFFICIAL, notice.type)
        assertTrue(SiNewsParser(mapOf("N1" to fan), newsWindow, SiNewsAudience(null))
            .parse(newsResponse(tourJson())).items.isEmpty())
        val extra = tourJson()
        extra.getJSONObject("latest").getJSONArray("refs").put("D1")
        val result = parser.parse(newsResponse(extra)).items.single()
        assertEquals(listOf(tourSource.url), result.sources.map { it.url })
        val invented = tourJson().put("activity", "2027-06-28")
        assertNull(parser.parse(newsResponse(invented)).items.single().activity)
        val pending = tourSource.copy(summary = "星屿团公司表示正在调查，请等候回应")
        val wrong = tourJson().put("latest", newsParagraph("活动已确认。", "N1", pending.summary))
        assertTrue(SiNewsParser(mapOf("N1" to pending), newsWindow, SiNewsAudience(null))
            .parse(newsResponse(wrong)).items.isEmpty())
    }

    @Test
    fun newlyPublishedArticleCannotReviveOldReleasesInOtherDateFormats() {
        listOf("7月", "七月", "2026-07-10", "7월", "July 10").forEach { month ->
            val text = "i-dle $month 发布回归单曲"
            val source = tourSource.copy(title = text, summary = text)
            val item = tourJson().put("subjects", JSONArray().put("i-dle")).put("title", "i-dle 发行单曲")
                .put("category", "回归速报").put("latest", newsParagraph("发行单曲。", "N1", text))
            val result = SiNewsParser(mapOf("N1" to source), newsWindow, SiNewsAudience(null)).parse(newsResponse(item))
            assertTrue(month, result.items.isEmpty())
        }
    }

    @Test
    fun distinguishesRecentAnnouncementsFromOldDatesAndFutureSchedules() {
        fun parse(title: String, summary: String = "", activity: String? = null): SiNewsParsed {
            val source = tourSource.copy(title = title, summary = summary)
            val item = tourJson().put("category", "回归速报")
                .put("latest", newsParagraph("星屿团的最新回归动态。", "N1", title))
                .put("activity", activity)
            return SiNewsParser(mapOf("N1" to source), newsWindow, SiNewsAudience(null)).parse(newsResponse(item))
        }

        val january = parse("星屿团今天官宣新歌", "发行日为1月12日。", "2027-01-12")
        assertEquals("2027-01-12", january.items.single().activity?.encoded(newsWindow.zone))
        assertEquals(1, parse("星屿团12月13日宣布回归", "预计明年1月发歌。").items.size)
        assertEquals(1, parse("星屿团 announced today", "Release date January 12.").items.size)
        assertEquals(1, parse("星屿团 오늘 공개", "1월 12일 발매 예정。").items.size)
        assertNull(parse("星屿团今天官宣新歌", "发行日为2028年1月12日。", "2027-01-12")
            .items.single().activity)
        listOf("2025年12月13日", "去年12月13日", "2026-12-06", "December 13, 2025").forEach { old ->
            assertTrue(old, parse("星屿团 $old 发行回归单曲", "另有团体12月13日发布新歌。").items.isEmpty())
        }
        val schedule = parse("星屿团预计1月12日发行新歌")
        assertEquals(mapOf(SiNewsRejection.TIME to 1), schedule.rejections[SiNewsFeed.NEWS])
    }

    @Test
    fun newDenialFromOtherFeedSuppressesRetainedSpeculation() {
        val denial = verifiedItems().last()
        val oldRumor = denial.copy(status = SiNewsStatus.RUMOR, reply = null)
        val old = combineNews(newsProfile, null, newsWindow, null, listOf(oldRumor), emptyMap())
        val next = newsWindow.copy(now = newsWindow.now.plusSeconds(60))
        for (errors in listOf(emptyMap(), mapOf(SiNewsFeed.DISCUSSION to "超时"))) {
            val digest = combineNews(newsProfile, null, next, old,
                listOf(denial.copy(feeds = setOf(SiNewsFeed.NEWS))), errors)
            assertEquals(SiNewsStatus.DENIED, digest.items.single().status)
            assertEquals(setOf(SiNewsFeed.NEWS), digest.items.single().feeds)
        }
    }

    @Test
    fun emptyAndFailedGroupsRetainOldCardsAndTimestamps() {
        val previous = verifiedDigest()
        val next = newsWindow.copy(now = newsWindow.now.plusSeconds(1000))
        val partial = combineNews(newsProfile, null, next, previous, emptyList(),
            mapOf(SiNewsFeed.DISCUSSION to "超时"))
        assertEquals(2, partial.items.size)
        assertEquals(SiNewsFeedResult.FAILED, partial.groups.getValue(SiNewsFeed.DISCUSSION).result)
        assertEquals(SiNewsFeedResult.NO_NEW_ITEMS, partial.groups.getValue(SiNewsFeed.NEWS).result)
        assertTrue(partial.groups.values.all { it.updatedAt == newsWindow.now })
        assertEquals(partial.items, combineNews(newsProfile, null, next, partial, emptyList(), emptyMap()).items)
        assertTrue(combineNews(newsProfile, "BOY", next, previous, emptyList(),
            mapOf(SiNewsFeed.DISCUSSION to "超时")).items.isEmpty())
    }

    @Test
    fun groupAndMemberAliasesMustResolveToOneMatchingGroup() {
        val audience = SiNewsAudience("GIRL", listOf(
            SiNewsAudience.Entry(1L, "GIRL", true, setOf("星屿团", "STAR-X")),
            SiNewsAudience.Entry(1L, "GIRL", false, setOf("林月", "小月", "Luna")),
            SiNewsAudience.Entry(2L, "BOY", true, setOf("山川团")),
            SiNewsAudience.Entry(2L, "BOY", false, setOf("Luna")),
            SiNewsAudience.Entry(3L, "MIXED", true, setOf("组合团")),
            SiNewsAudience.Entry(null, null, false, setOf("独唱")),
            SiNewsAudience.Entry(4L, "GIRL", true, setOf("(G)I-DLE", "(여자)아이들")),
        ))
        assertTrue(audience.accepts(listOf("star x", "Luna"), "星屿团成员"))
        assertTrue(audience.supported(listOf("小月"), "林月参加新节目"))
        assertTrue(audience.accepts(listOf("i-dle"), "i-dle 公开预告"))
        assertTrue(audience.supported(listOf("i-dle"), "아이들 컴백"))
        assertFalse(audience.accepts(listOf("Luna"), "重名"))
        assertFalse(audience.accepts(listOf("星屿团", "山川团"), "两团合作"))
        assertFalse(audience.accepts(listOf("星屿团"), "星屿团与山川团合作"))
        for (unknown in listOf("独唱", "组合团", "新团", "山川团", "公司")) {
            assertFalse(audience.accepts(listOf(unknown), "动态"))
        }
        assertTrue(SiNewsAudience(null).accepts(listOf("新团"), "动态"))
        assertFalse(SiNewsAudience(null).supported(listOf("IVE"), "LIVE show"))
        assertTrue(SiNewsAudience(null).supported(listOf("IVE"), "IVE新歌发布"))
    }

    @Test
    fun exclusiveDatesCrossYearAndLocalMidnight() {
        val zone = ZoneId.of("Asia/Shanghai")
        val window = SiNewsWindow(Instant.parse("2027-01-01T06:00:00Z"), zone)
        assertEquals(Instant.parse("2026-12-25T16:00:00Z"), window.newsStart)
        assertFalse(window.contains(SiNewsTime.parse("2026-12-30", zone)!!.instant, SiNewsFeed.DISCUSSION))
        assertTrue(window.contains(SiNewsTime.parse("2026-12-31", zone)!!.instant, SiNewsFeed.DISCUSSION))
        assertNull(SiNewsTime.parse("2026-02-30", zone))
        assertNull(SiNewsTime.parse("unknown", zone))
    }

    @Test
    fun feedLimitsAndSortingPreserveDistinctActivitiesAndSharedEvents() {
        val (tour, denial) = verifiedItems()
        val stories = (0..4).flatMap { i ->
            listOf(tour.copy(eventObject = "活动$i"), denial.copy(eventObject = "海报$i"))
        }
        val digest = combineNews(newsProfile, null, newsWindow, null, stories, emptyMap())
        assertEquals(6, digest.items.size)
        assertEquals(3, digest.sorted(SiNewsFeed.NEWS).size)
        assertEquals(3, digest.sorted(SiNewsFeed.DISCUSSION).size)
        assertEquals(SiNewsStatus.DENIED, digest.sorted(null)[0].status)
        assertEquals(SiNewsStatus.CONFIRMED, digest.sorted(null)[1].status)
        val shared = combineNews(newsProfile, null, newsWindow, null, listOf(
            tour, tour.copy(feeds = setOf(SiNewsFeed.DISCUSSION)),
        ), emptyMap())
        assertEquals(1, shared.sorted(null).size)
        assertEquals(2, shared.items.single().feeds.size)
    }
}
