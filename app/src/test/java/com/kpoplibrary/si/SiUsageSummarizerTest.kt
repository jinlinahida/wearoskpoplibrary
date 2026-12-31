package com.kpoplibrary.si

import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SiUsageSummarizerTest {
    private val now = Instant.parse("2026-11-29T12:00:00Z").toEpochMilli()
    private val zone = ZoneId.of("UTC")

    @Test
    fun `summarizes today and seven days with unknown search counts`() {
        val today = Instant.parse("2026-11-29T10:00:00Z").toEpochMilli()
        val yesterday = Instant.parse("2026-11-28T10:00:00Z").toEpochMilli()
        val eightDaysAgo = Instant.parse("2026-11-21T10:00:00Z").toEpochMilli()
        val records = listOf(
            record(
                today,
                SiUsageStatus.SUCCEEDED,
                SiUsage(
                    inputTokens = 10,
                    outputTokens = 5,
                    searchRequests = 1,
                    cacheWriteTokens = 7,
                ),
            ),
            record(yesterday, SiUsageStatus.FAILED, null),
            record(today + 1_000, SiUsageStatus.CANCELLED, SiUsage(inputTokens = 3, searchRequests = null)),
            record(eightDaysAgo, SiUsageStatus.SUCCEEDED, SiUsage(inputTokens = 100)),
        )

        val todaySummary = SiUsageSummarizer.summarize(records, now, 1, zone)
        assertEquals(2, todaySummary.totalRequests)
        assertEquals(1, todaySummary.succeeded)
        assertEquals(1, todaySummary.cancelled)
        assertEquals(1, todaySummary.unknownSearchRequests)
        assertEquals(7, todaySummary.cacheWriteTokens)

        val weekSummary = SiUsageSummarizer.summarize(records, now, 7, zone)
        assertEquals(3, weekSummary.totalRequests)
        assertEquals(13, weekSummary.inputTokens)
        assertEquals(1, weekSummary.searchRequests)
        assertEquals(1, weekSummary.unknownSearchRequests)
    }

    @Test
    fun `json round trip preserves usage metadata`() {
        val record = record(
            now,
            SiUsageStatus.SUCCEEDED,
            SiUsage(inputTokens = 10, outputTokens = 5, searchRequests = 2, cacheWriteTokens = 4),
        ).copy(finishedAt = now + 100, latencyMs = 100)
        assertEquals(listOf(record), SiUsageJsonCodec.decode(SiUsageJsonCodec.encode(listOf(record))))
    }

    @Test
    fun independentSearchesNeverBecomeTokensOrBuiltInSearches() {
        val searches = listOf(
            record(now, SiUsageStatus.SUCCEEDED, SiUsage(independentSearchRequests = 1, returnedSources = 4)),
            record(now, SiUsageStatus.FAILED, SiUsage(independentSearchRequests = 1)),
        )
        val onlySearch = SiUsageSummarizer.summarize(searches, now, 1, zone)
        assertEquals(2, onlySearch.totalRequests)
        assertEquals(2L, onlySearch.independentSearchRequests)
        assertEquals(0, onlySearch.recordsWithUsage)
        assertEquals(emptySet<String>(), onlySearch.availableTokenCounts)
        val both = searches + record(now, SiUsageStatus.SUCCEEDED, SiUsage(
            inputTokens = 77, outputTokens = 18, searchRequests = 0, toolCallsStarted = 0, citedSources = 1
        ))
        val reloaded = SiUsageJsonCodec.decode(SiUsageJsonCodec.encode(both))
        assertEquals(both, reloaded)
        val summary = SiUsageSummarizer.summarize(reloaded, now, 1, zone)
        assertEquals(2L, summary.independentSearchRequests)
        assertEquals(0L, summary.searchRequests)
        assertEquals(0, summary.unknownSearchRequests)
        assertEquals(setOf("input", "output"), summary.availableTokenCounts)
        assertEquals(77L, summary.inputTokens)
        assertEquals(18L, summary.outputTokens)
    }

    private fun record(
        startedAt: Long,
        status: SiUsageStatus,
        usage: SiUsage?,
    ) = SiUsageRecord(
        id = UUID.randomUUID(),
        startedAt = startedAt,
        finishedAt = null,
        feature = SiFeature.TEST,
        providerId = SiProviderId.DEEPSEEK,
        model = "deepseek-flash",
        status = status,
        latencyMs = null,
        usage = usage,
    )
}
