package com.kpoplibrary.si

import java.io.ByteArrayInputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class DeepSeekNewsSearchTest {
    @Test
    fun providerTimestampsAndDateOnlyMetadataRespectTheDeviceZone() {
        val zone = ZoneId.of("Asia/Shanghai")
        val instant = Instant.parse("2026-12-13T03:50:00Z")
        for (field in listOf(
            "  2026-12-13T11:50:00+08:00  ", "Sun, 13 Dec 2026 03:50:00 GMT",
            instant.epochSecond.toString(), instant.toEpochMilli().toString(),
        )) assertEquals(SiNewsTime(instant), SiNewsTime.publication(field, zone))
        for (field in listOf("2026-12-13", "Dec 13, 2026", "December 13, 2026")) {
            assertEquals(SiNewsTime(Instant.parse("2026-12-12T16:00:00Z"), dateOnly = true),
                SiNewsTime.publication(field, zone))
        }
        for (bad in listOf("yesterday", "2 hours ago", "Feb 29, 2026", "2026-12-13 20:30:45", "", null)) {
            assertEquals(null, SiNewsTime.publication(bad, zone))
        }
        assertEquals(null, SiNewsTime.parse(instant.epochSecond.toString(), zone))
    }

    @Test
    fun respectsLocalCalendarAndFortyEightHourBoundaries() {
        val now = Instant.parse("2026-12-13T06:00:00Z")
        fun source(date: String) = SiNewsSource("https://example.com/$date", "title", Instant.parse(date), "")
        val dates = listOf(
            source("2026-12-06T15:59:59Z"),
            source("2026-12-06T16:00:00Z"),
            source("2026-12-11T05:59:59Z"),
            source("2026-12-11T06:00:00Z"),
            source("2026-12-13T06:00:01Z"),
        )
        assertEquals(dates.subList(1, 4), SiNewsSourceWindow.news(dates, now, ZoneId.of("Asia/Shanghai")))
        assertEquals(listOf(dates[3]), SiNewsSourceWindow.discussions(dates, now))
    }
    @Test
    fun normalizesUrlsWithoutCollapsingDifferentArticlesOrAcceptingCredentials() {
        assertEquals("https://example.com/article?id=2", newsUrl("HTTPS://EXAMPLE.COM:443/article?id=2&utm_source=social#share"))
        assertEquals("http://example.com/2", newsUrl("http://example.com/a/../2"))
        listOf("file:///unknown", "https://user@example.com/page", "https://", "not a URL").forEach {
            assertEquals(null, newsUrl(it))
        }
    }

    @Test
    fun acceptsDatedSourcesAndOmitsInvalidSources() = runBlocking {
        var request: SiHttpRequest? = null
        val transport = object : SiTransport {
            override fun newCall(value: SiHttpRequest): SiHttpCall {
                request = value
                return object : SiHttpCall {
                    override fun execute() = SiHttpResponse(
                        200, "application/json",
                        ByteArrayInputStream(
                            """{"results":[
                                {"url":"https://example.com/news","title":"News","date":"2026-12-13T01:00:00Z","summary":"Summary"},
                                {"url":"https://example.com/unknown","title":"No date","date":null},
                                {"url":"file:///private","title":"Bad scheme","date":"2026-12-13T01:00:00Z"}
                            ]}""".toByteArray()
                        ),
                        {},
                    )
                    override fun cancel() = Unit
                }
            }
        }
        val results = DeepSeekNewsSearch(transport).search("test-key", "kpop after:2026-12-01")
        assertEquals(listOf("https://example.com/news"), results.sources.map { it.url })
        assertEquals(3, results.rawCount)
        assertEquals(2, results.datedCount)
        assertEquals(1, results.invalidCount)
        assertEquals(true, results.missingDates)
        assertEquals("https://api.deepseek.com/v1/tools/search", request?.url)
        assertEquals("Bearer test-key", request?.headers?.get("Authorization"))
    }
}
