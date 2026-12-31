package com.kpoplibrary.si

import java.net.URI
import java.text.Normalizer
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import java.util.UUID

enum class SiNewsFeed { NEWS, DISCUSSION }

enum class SiNewsStatus(val label: String) {
    CONFIRMED("已确认"), REPORTED("媒体报道"), RUMOR("网传"), SPECULATION("粉丝推测"), DENIED("已辟谣")
}

enum class SiNewsSourceType { OFFICIAL, MEDIA, POST, OTHER }

/** A date without a time is compared at the start of the local day and never shown as midnight. */
data class SiNewsTime(val instant: Instant, val dateOnly: Boolean = false) {
    fun encoded(zone: ZoneId): String =
        if (dateOnly) instant.atZone(zone).toLocalDate().toString() else instant.toString()

    companion object {
        private val shortDates = listOf("MMM d, uuuu", "MMMM d, uuuu").map {
            DateTimeFormatter.ofPattern(it, Locale.ENGLISH).withResolverStyle(ResolverStyle.STRICT)
        }

        /** Only provider metadata can use these formats. Never infer publication from a model's text. */
        internal fun publication(value: String?, zone: ZoneId): SiNewsTime? {
            val raw = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            parse(raw, zone)?.let { return it }
            if (raw.length in setOf(10, 13) && raw.all { it in '0'..'9' }) {
                val number = raw.toLong()
                return SiNewsTime(if (raw.length == 10) Instant.ofEpochSecond(number) else Instant.ofEpochMilli(number))
            }
            for (format in shortDates) {
                val day = runCatching { LocalDate.parse(raw, format) }.getOrNull() ?: continue
                return SiNewsTime(day.atStartOfDay(zone).toInstant(), dateOnly = true)
            }
            return runCatching {
                SiNewsTime(OffsetDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant())
            }.getOrNull()
        }

        fun parse(value: String?, zone: ZoneId): SiNewsTime? {
            if (value.isNullOrBlank()) return null
            return runCatching {
                if (value.length == 10) SiNewsTime(LocalDate.parse(value).atStartOfDay(zone).toInstant(), true)
                else SiNewsTime(OffsetDateTime.parse(value).toInstant())
            }.getOrNull()
        }
    }
}

data class SiNewsReference(
    val id: String,
    val url: String,
    val title: String,
    val published: SiNewsTime,
    val type: SiNewsSourceType,
    val site: String?,
) {
    val domain: String get() = URI(url).host.removePrefix("www.")
}

data class SiNewsParagraph(val text: String, val sources: List<SiNewsReference>)

data class SiNewsItem(
    val subjects: List<String>,
    val eventType: String,
    val eventObject: String,
    val category: String,
    val feeds: Set<SiNewsFeed>,
    val status: SiNewsStatus,
    val title: String,
    val latest: SiNewsParagraph,
    val progress: SiNewsTime,
    val origin: SiNewsParagraph? = null,
    val originDate: SiNewsTime? = null,
    val reply: SiNewsParagraph? = null,
    val activity: SiNewsTime? = null,
    val disputed: Boolean = false,
) {
    val eventId: String get() = listOf(
        subjects.map(::normalizeNewsName).sorted().joinToString("+"),
        normalizeNewsName(eventType), normalizeNewsName(eventObject),
    ).joinToString("|")

    val sources: List<SiNewsReference> get() =
        listOfNotNull(latest, origin, reply).flatMap { it.sources }.distinctBy { it.url }

    val statusText: String get() = when {
        disputed -> "${status.label} · 说法有分歧"
        reply != null && status != SiNewsStatus.DENIED -> "${status.label} · 已回应"
        else -> status.label
    }

    fun validFor(feed: SiNewsFeed, window: SiNewsWindow): Boolean = feed in feeds &&
        window.contains(progress.instant, feed) && latest.sources.any {
            window.contains(it.published.instant, feed) && window.supports(progress, it.published)
        }

    fun forWindow(window: SiNewsWindow): SiNewsItem? {
        val kept = feeds.filterTo(mutableSetOf()) { validFor(it, window) }
        return if (kept.isEmpty()) null else copy(feeds = kept)
    }
}

enum class SiNewsFeedResult { UPDATED, NO_NEW_ITEMS, UNVERIFIED, FAILED }

data class SiNewsFeedState(
    val updatedAt: Instant?,
    val result: SiNewsFeedResult,
    val failure: String? = null,
)

data class SiNewsDigest(
    val generatedAt: Instant,
    val zone: ZoneId,
    val profileId: UUID,
    val profileUpdatedAt: Long,
    val providerId: SiProviderId,
    val model: String,
    val groupType: String?,
    val groups: Map<SiNewsFeed, SiNewsFeedState>,
    val items: List<SiNewsItem>,
) {
    val dateKey: LocalDate get() = generatedAt.atZone(zone).toLocalDate()

    fun current(window: SiNewsWindow): SiNewsDigest? {
        if (zone != window.zone || window.today != dateKey || generatedAt > window.now) return null
        val currentItems = items.mapNotNull { it.forWindow(window) }
        val currentGroups = groups.mapValues { (feed, group) ->
            if (group.result == SiNewsFeedResult.UPDATED && currentItems.none { feed in it.feeds }) {
                group.copy(result = SiNewsFeedResult.NO_NEW_ITEMS)
            } else group
        }
        return copy(items = currentItems, groups = currentGroups)
    }

    fun nextExpiry(): Instant {
        val midnight = dateKey.plusDays(1).atStartOfDay(zone).toInstant()
        val deadlines = items.filter { SiNewsFeed.DISCUSSION in it.feeds }.map { item ->
            val lastSupport = item.latest.sources.maxOf { it.published.instant }
            minOf(item.progress.instant, lastSupport).plus(Duration.ofHours(48)).plusMillis(1)
        }
        return minOf(midnight, deadlines.minOrNull() ?: midnight)
    }

    fun sorted(feed: SiNewsFeed?): List<SiNewsItem> {
        val news = items.filter { SiNewsFeed.NEWS in it.feeds }.sortedByDescending { it.progress.instant }
        val discussion = items.filter { SiNewsFeed.DISCUSSION in it.feeds }.sortedWith(
            compareBy<SiNewsItem> {
                when {
                    it.status == SiNewsStatus.DENIED -> 0
                    it.reply != null -> 1
                    it.status in listOf(SiNewsStatus.SPECULATION, SiNewsStatus.RUMOR) -> 3
                    else -> 2
                }
            }.thenByDescending { it.progress.instant }
        )
        if (feed != null) return if (feed == SiNewsFeed.NEWS) news else discussion
        val ordered = items.sortedWith(
            compareByDescending<SiNewsItem> { it.status == SiNewsStatus.DENIED }
                .thenByDescending { it.progress.instant }
        )
        val first = ordered.firstOrNull() ?: return emptyList()
        val other = if (SiNewsFeed.NEWS in first.feeds) discussion else news
        val second = other.firstOrNull { it != first } ?: return ordered
        return listOf(first, second) + ordered.filter { it != first && it != second }
    }
}

data class SiNewsWindow(val now: Instant, val zone: ZoneId) {
    val today: LocalDate = now.atZone(zone).toLocalDate()
    val newsStart: Instant = today.minusDays(6).atStartOfDay(zone).toInstant()
    val discussionStart: Instant = now.minus(Duration.ofHours(48))
    fun start(feed: SiNewsFeed): Instant = if (feed == SiNewsFeed.NEWS) newsStart else discussionStart
    fun contains(instant: Instant, feed: SiNewsFeed): Boolean = instant in start(feed)..now

    fun supports(progress: SiNewsTime, publication: SiNewsTime): Boolean =
        if (progress.dateOnly || publication.dateOnly) {
            progress.instant.atZone(zone).toLocalDate() <= publication.instant.atZone(zone).toLocalDate()
        } else progress.instant <= publication.instant
}

internal fun normalizeNewsName(raw: String): String =
    Normalizer.normalize(raw, Normalizer.Form.NFKC).lowercase().filter { it.isLetterOrDigit() }
