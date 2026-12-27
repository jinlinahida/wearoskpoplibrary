package com.kpoplibrary.si

import android.os.SystemClock
import android.util.Log
import com.kpoplibrary.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal enum class SiNewsStage { SEARCHING, CHECKING, SUMMARIZING }

internal class SiNewsRefreshDiagnostics {
    private val started = SystemClock.elapsedRealtime()
    val feeds = SiNewsFeed.entries.associateWith { FeedCounts() }
    var outcome = "CANCELLED"
    var cache = "SKIPPED"

    data class FeedCounts(
        var raw: Int? = null,
        var dated: Int? = null,
        var invalid: Int? = null,
        var expired: Int? = null,
        var future: Int? = null,
        var withinWindow: Int? = null,
        var duplicates: Int? = null,
        var selected: Int? = null,
        var returned: Int? = null,
        var verified: Int? = null,
        var rejected: Map<SiNewsRejection, Int>? = null,
        var error: SiErrorCode? = null,
        var fresh: Int? = null,
        var retained: Int? = null,
    )

    fun log() {
        if (BuildConfig.DEBUG) {
            Log.d("SiNewsRefresh", "ms=${SystemClock.elapsedRealtime() - started} outcome=$outcome cache=$cache feeds=$feeds")
        }
    }
}

internal class SiNewsRefresh(private val runner: SiRequestRunner) {
    suspend fun run(
        profile: SiProfile,
        audience: SiNewsAudience,
        window: SiNewsWindow,
        previous: SiNewsDigest?,
        diagnostics: SiNewsRefreshDiagnostics,
        stage: (SiNewsStage) -> Unit,
    ): SiNewsDigest = withTimeoutOrNull(SiPromptBuilder.REQUEST_TIMEOUT_MS) {
        val failures = mutableMapOf<SiNewsFeed, SiError>()
        val emptySearches = mutableMapOf<SiNewsFeed, String?>()
        val official = profile.isOfficialDeepSeek()
        stage(SiNewsStage.SEARCHING)
        val candidates = if (official) {
            val results = runner.searchOfficialDeepSeekNews(
                profile, SiPromptBuilder.newsQueries(window, audience.groupType), window.zone,
            )
            stage(SiNewsStage.CHECKING)
            val selected = linkedMapOf<String, SiNewsSource>()
            val urls = mutableSetOf<String>()
            for ((feed, result) in results) {
                if (result.error != null) {
                    failures[feed] = result.error
                    continue
                }
                val counts = diagnostics.feeds.getValue(feed)
                val inWindow = result.sources.filter { window.contains(it.publishedAt, feed) }
                counts.raw = result.rawCount
                counts.dated = result.datedCount
                counts.invalid = result.invalidCount
                counts.expired = result.sources.count { it.publishedAt < window.start(feed) }
                counts.future = result.sources.count { it.publishedAt > window.now }
                counts.withinWindow = inWindow.size
                val valid = inWindow.sortedWith(
                    compareByDescending<SiNewsSource> { it.type == SiNewsSourceType.OFFICIAL }
                        .thenByDescending {
                            it.type == SiNewsSourceType.MEDIA ||
                                feed == SiNewsFeed.DISCUSSION && it.type == SiNewsSourceType.POST
                        }
                        .thenByDescending { it.relevance }.thenByDescending { it.publishedAt }
                )
                if (valid.isEmpty()) {
                    val reason = when {
                        result.missingDates -> NEWS_MISSING_DATE
                        result.sources.isEmpty() && (result.invalidCount ?: 0) > 0 -> NEWS_MISSING_EVIDENCE
                        else -> null
                    }
                    emptySearches[feed] = reason
                }
                val prefix = if (feed == SiNewsFeed.NEWS) "N" else "D"
                val unique = valid.distinctBy { it.url }.filterNot { it.url in urls }
                val accepted = unique.take(5)
                counts.duplicates = inWindow.size - unique.size
                counts.selected = accepted.size
                accepted.forEachIndexed { index, source ->
                    urls.add(source.url)
                    selected["$prefix${index + 1}"] = source
                }
            }
            selected
        } else null

        val fresh = if (candidates != null && candidates.isEmpty()) {
            diagnostics.feeds.values.forEach {
                it.returned = 0
                it.verified = 0
            }
            emptyList()
        } else {
            if (official) stage(SiNewsStage.SUMMARIZING)
            val prompts = SiPromptBuilder.news(window, audience.groupType, candidates)
            val outcome = runner.run(
                SiRunSpec(
                    feature = SiFeature.NEWS,
                    systemPrompt = prompts.first,
                    userPrompt = prompts.second,
                    enableSearch = !official,
                    maxOutputTokens = if (official) SiPromptBuilder.DEEPSEEK_DIGEST_MAX_OUTPUT_TOKENS
                        else SiPromptBuilder.NEWS_MAX_OUTPUT_TOKENS,
                    timeoutMs = SiPromptBuilder.REQUEST_TIMEOUT_MS,
                    expectedProfile = profile,
                )
            )
            if (outcome is SiRunOutcome.Failed) throw outcome.error
            outcome as SiRunOutcome.Completed
            if (outcome.finishReason == SiFinishReason.CONTENT_FILTER) {
                throw SiError(SiErrorCode.CONTENT_FILTERED, "内容被服务商过滤")
            }
            if (!official) {
                val callsStarted = outcome.usage?.toolCallsStarted ?: 0
                if (callsStarted > 0 && outcome.usage?.toolCallsFailed == callsStarted &&
                    outcome.citations.none { it.cited }) {
                    throw SiError(SiErrorCode.UNKNOWN, "搜索失败")
                }
                stage(SiNewsStage.CHECKING)
            }
            val evidence = candidates ?: nativeSources(outcome.citations, window)
            val parsed = withContext(Dispatchers.Default) {
                val parser = SiNewsParser(evidence, window, audience, nativeSearch = !official)
                val result = parser.parse(outcome.text, truncated = outcome.finishReason == SiFinishReason.LENGTH)
                // Never substitute rejected records, failed searches, or a truncated response.
                // Prefer a still-current verified digest to showing the same headline as an update.
                if (official && result.returned.isEmpty() && !result.incomplete &&
                    outcome.finishReason == SiFinishReason.STOP && SiNewsFeed.NEWS !in failures &&
                    previous?.current(window)?.sorted(SiNewsFeed.NEWS).isNullOrEmpty()
                ) result.copy(items = parser.officialReleaseHeadlines()) else result
            }
            for (feed in SiNewsFeed.entries) {
                val counts = diagnostics.feeds.getValue(feed)
                counts.returned = parsed.returned[feed] ?: 0
                counts.verified = parsed.items.count { SiPromptBuilder.newsFeed(it.category) == feed }
                counts.rejected = parsed.rejections[feed].orEmpty()
                if (feed !in failures && parsed.items.none { feed in it.feeds }) {
                    val reasons = parsed.rejections[feed].orEmpty()
                    val reason = when {
                        // 有完整条目时按其核验结果解释，无候选的另一组不受截断影响。
                        reasons.isNotEmpty() -> SiNewsRejection.entries.firstNotNullOfOrNull {
                            if (it in reasons) it.message else null
                        }
                        parsed.incomplete && feed !in emptySearches ->
                            if (outcome.finishReason == SiFinishReason.LENGTH) NEWS_TRUNCATED else NEWS_BAD_FORMAT
                        else -> null
                    }
                    if (reason != null) failures[feed] = SiError(SiErrorCode.INVALID_RESPONSE, reason)
                }
            }
            parsed.items
        }
        // N、D 是检索来源，并非分类。同一条带日期的报道可由另一组检索发现。
        // 只在确实没有已核实内容时报告缺少证据，保留真正的检索失败。
        for ((feed, reason) in emptySearches) {
            if (reason != null && fresh.none { feed in it.feeds } && feed !in failures) {
                failures[feed] = SiError(SiErrorCode.INVALID_RESPONSE, reason)
            }
        }
        failures.forEach { (feed, failure) -> diagnostics.feeds.getValue(feed).error = failure.code }
        if (failures.size == SiNewsFeed.entries.size) throw failures.values.first()
        combineNews(
            profile, audience.groupType, window, previous, fresh, failures.mapValues { it.value.message },
            unverified = failures.filterValues { it.code == SiErrorCode.INVALID_RESPONSE }.keys,
        )
    } ?: throw SiError(SiErrorCode.TIMEOUT, "刷新超时，请重试")

    private fun nativeSources(citations: List<SiCitation>, window: SiNewsWindow): Map<String, SiNewsSource> {
        val cited = citations.filter { it.cited }
        if (cited.isEmpty()) return emptyMap()
        val candidates = cited.mapNotNull { citation ->
            val url = newsUrl(citation.url) ?: return@mapNotNull null
            val time = SiNewsTime.publication(citation.publishedAt, window.zone) ?: return@mapNotNull null
            val title = citation.title?.takeIf { it.isNotBlank() && it != citation.url } ?: return@mapNotNull null
            SiNewsSource(url, title.take(240), time.instant, citation.snippet.orEmpty().take(300), time.dateOnly, citation.site)
        }.distinctBy { it.url }
        if (candidates.isEmpty()) {
            val reason = if (cited.none { SiNewsTime.publication(it.publishedAt, window.zone) != null })
                NEWS_MISSING_DATE else NEWS_MISSING_EVIDENCE
            throw SiError(SiErrorCode.INVALID_RESPONSE, reason)
        }
        return candidates.filter { it.publishedAt <= window.now }.mapIndexed { index, source -> "C$index" to source }.toMap()
    }
}

internal fun combineNews(
    profile: SiProfile,
    groupType: String?,
    window: SiNewsWindow,
    previous: SiNewsDigest?,
    fresh: List<SiNewsItem>,
    failures: Map<SiNewsFeed, String>,
    unverified: Set<SiNewsFeed> = emptySet(),
): SiNewsDigest {
    val old = previous?.takeIf { it.matches(profile, groupType) }?.current(window)
    val stories = mutableListOf<SiNewsItem>()
    fun add(item: SiNewsItem) {
        val index = stories.indexOfFirst { it.sameEvent(item) }
        if (index < 0) stories.add(item) else stories[index] = merge(stories[index], item)
    }
    val oldCards = old?.items.orEmpty()
    fresh.mapNotNull { it.forWindow(window) }.forEach { item ->
        val feeds = item.feeds - failures.keys
        val superseded = item.status in unconfirmedStatuses &&
            oldCards.any { it.status == SiNewsStatus.DENIED && it.sameEvent(item) }
        if (feeds.isNotEmpty() && !superseded) add(item.copy(feeds = feeds))
    }
    val newStories = stories.mapNotNull { it.forWindow(window) }
    stories.clear()
    stories.addAll(newStories)
    val updated = newStories.flatMap { it.feeds }.toSet()
    val groups = SiNewsFeed.entries.associateWith { feed ->
        val result = when (feed) {
            in unverified -> SiNewsFeedResult.UNVERIFIED
            in failures -> SiNewsFeedResult.FAILED
            in updated -> SiNewsFeedResult.UPDATED
            else -> SiNewsFeedResult.NO_NEW_ITEMS
        }
        val time = if (feed in updated) window.now else old?.groups?.get(feed)?.updatedAt
        SiNewsFeedState(time, result, failures[feed])
    }
    for (cached in oldCards) {
        val retained = cached.feeds - updated
        if (retained.isEmpty()) continue
        val same = newStories.firstOrNull { it.sameEvent(cached) }
        if (same != null) {
            val superseded = same.status == SiNewsStatus.DENIED ||
                (same.reply != null && cached.status in unconfirmedStatuses)
            if (!superseded) {
                // Retain the shared feed only if the new card still has valid evidence for it.
                add(same.copy(feeds = retained))
            }
        } else add(cached.copy(feeds = retained))
    }
    val digest = SiNewsDigest(
        generatedAt = window.now,
        zone = window.zone,
        profileId = profile.id,
        profileUpdatedAt = profile.updatedAt,
        providerId = profile.providerId,
        model = profile.resolvedModel(),
        groupType = groupType,
        groups = groups,
        items = stories.mapNotNull { it.forWindow(window) },
    )
    val top = SiNewsFeed.entries.associateWith { digest.sorted(it).take(3).toSet() }
    return digest.copy(items = digest.items.mapNotNull { item ->
        val feeds = item.feeds.filterTo(mutableSetOf()) { item in top.getValue(it) }
        if (feeds.isEmpty()) null else item.copy(feeds = feeds)
    }).current(window) ?: digest
}

internal fun SiProfile.resolvedModel(): String =
    model ?: SiProviderPresets.find(providerId).defaultModel ?: "未知"

internal fun SiNewsDigest.matches(profile: SiProfile, scope: String?) =
    profileId == profile.id && profileUpdatedAt == profile.updatedAt &&
        providerId == profile.providerId && model == profile.resolvedModel() && groupType == scope

private val unconfirmedStatuses = setOf(SiNewsStatus.RUMOR, SiNewsStatus.SPECULATION)

private fun SiNewsItem.sameEvent(other: SiNewsItem): Boolean {
    if (eventId == other.eventId) return true
    if (subjects.map(::normalizeNewsName).intersect(other.subjects.map(::normalizeNewsName).toSet()).isEmpty()) return false
    val linked = sources.any { source -> other.sources.any { it.url == source.url } }
    return linked && normalizeNewsName(eventObject) == normalizeNewsName(other.eventObject)
}

private fun merge(a: SiNewsItem, b: SiNewsItem): SiNewsItem {
    val (winner, earlier) = when {
        a.status == SiNewsStatus.DENIED && b.status != SiNewsStatus.DENIED -> a to b
        b.status == SiNewsStatus.DENIED && a.status != SiNewsStatus.DENIED -> b to a
        a.reply != null && b.status in unconfirmedStatuses -> a to b
        b.reply != null && a.status in unconfirmedStatuses -> b to a
        a.progress.instant == b.progress.instant && a.origin != null && b.origin == null -> a to b
        a.progress.instant >= b.progress.instant && a.reply != null -> a to b
        a.progress.instant > b.progress.instant -> a to b
        else -> b to a
    }
    val background = earlier.takeIf { it.progress.instant <= winner.progress.instant && it.latest != winner.latest }
    return winner.copy(
        feeds = winner.feeds + earlier.feeds,
        origin = winner.origin ?: background?.origin ?: background?.latest,
        originDate = if (winner.origin != null) winner.originDate else background?.originDate ?: background?.progress,
        reply = winner.reply ?: if (winner.status == SiNewsStatus.DENIED) winner.latest else null,
    )
}
