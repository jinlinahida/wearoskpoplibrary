package com.kpoplibrary.ui.si

import android.app.Application
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.kpoplibrary.si.*
import java.io.ByteArrayInputStream
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SiNewsViewModelTest {
    private lateinit var app: Application
    private lateinit var settings: SiSettingsRepository
    private lateinit var usage: SiUsageStore
    private lateinit var cache: SiNewsCacheStore
    private val models = mutableListOf<SiNewsViewModel>()
    private val filter = MutableStateFlow<String?>(null)
    private var now = newsWindow.now
    private var zone = newsWindow.zone

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        app = ApplicationProvider.getApplicationContext()
        settings = SiSettingsRepository(app)
        usage = SiUsageStore(app)
        cache = SiNewsCacheStore(app)
        settings.settings.first().profiles.forEach { settings.deleteProfile(it.id) }
    }

    @After
    fun tearDown() = runBlocking {
        models.forEach { it.viewModelScope.cancel() }
        settings.settings.first().profiles.forEach { settings.deleteProfile(it.id) }
        Dispatchers.resetMain()
    }

    private class NewsTransport(
        var news: String = searchResponse(tourSource),
        var discussion: String = searchResponse(discussionSource),
        var answer: String = sseTextBody(newsResponse(tourJson(), denialJson()), usage = usageJson()),
    ) : SiTransport {
        val requests = CopyOnWriteArrayList<SiHttpRequest>()
        var newsStatus = 200
        var discussionStatus = 200
        var chatStatus = 200
        var waitForBoth: CountDownLatch? = null
        var block: CountDownLatch? = null
        val cancelled = CountDownLatch(2)
        val blockedBytesRead = CopyOnWriteArrayList<Int>()

        override fun newCall(request: SiHttpRequest): SiHttpCall {
            requests.add(request)
            val search = request.url.endsWith("/tools/search")
            val isNews = search && "comeback" in request.body
            val (status, body) = when {
                isNews -> newsStatus to news
                search -> discussionStatus to discussion
                else -> chatStatus to answer
            }
            return object : SiHttpCall {
                override fun execute(): SiHttpResponse {
                    if (search) {
                        waitForBoth?.let { gate ->
                            gate.countDown()
                            check(gate.await(5, TimeUnit.SECONDS)) { "searches must run concurrently" }
                        }
                        block?.let { it.await(8, TimeUnit.SECONDS) }
                    }
                    val bytes = body.toByteArray()
                    val input = ByteArrayInputStream(bytes)
                    return SiHttpResponse(status, "application/json", input) {
                        if (search && block != null) blockedBytesRead.add(bytes.size - input.available())
                    }
                }
                override fun cancel() {
                    cancelled.countDown()
                }
            }
        }
    }

    private suspend fun create(
        transport: SiTransport,
        client: SiClient = fakeAllSiClient(transport),
        decrypt: (String) -> String = { "test-key" },
    ): SiNewsViewModel {
        val runner = SiRequestRunner(settings, usage, client, decrypt, newsTransport = transport)
        val vm = SiNewsViewModel(app, runner, cache, filter, { now }, { zone }) { scope ->
            SiNewsAudience(scope, listOf(
                SiNewsAudience.Entry(1, "GIRL", true, setOf("星屿团", "仅存本机的别名")),
                SiNewsAudience.Entry(2, "BOY", true, setOf("北海团")),
            ))
        }
        models.add(vm)
        await(vm) { it != SiNewsUiState.Loading }
        return vm
    }

    private suspend fun await(vm: SiNewsViewModel, condition: (SiNewsUiState) -> Boolean) =
        withTimeout(10_000) { vm.state.first(condition) }

    private suspend fun refresh(vm: SiNewsViewModel): SiNewsUiState {
        vm.refresh()
        return await(vm) { it !is SiNewsUiState.Refreshing && it != SiNewsUiState.Loading }
    }

    @Test
    fun officialSummaryKeepsDatedSnippetEvenWhenSearchAlsoReturnsBoilerplate() = runBlocking {
        settings.saveTestProfile()
        val payload = JSONObject(searchResponse(tourSource))
        payload.getJSONArray("results").getJSONObject(0)
            .put("snippet", tourSource.summary)
            .put("summary", "公司动态 · ".repeat(80))
        val transport = NewsTransport(
            news = payload.toString(), discussion = searchResponse(),
            answer = sseTextBody(newsResponse(tourJson())),
        )
        val vm = create(transport)
        val digest = (refresh(vm) as SiNewsUiState.Ready).digest
        assertEquals(1, digest.items.size)
        assertEquals(tourSource.url, digest.items.single().sources.single().url)
        assertEquals(digest, cache.loadToday(newsWindow))
        assertEquals(3, transport.requests.size)
        val payloadSent = JSONObject(transport.requests.last().body)
        val prompt = payloadSent.getJSONArray("messages").getJSONObject(1).getString("content")
        assertTrue(prompt.contains(tourSource.summary))
        assertTrue(prompt.contains("2026-12-13T11:50"))
        assertFalse(prompt.contains(tourSource.url))
        assertEquals("disabled", payloadSent.getJSONObject("thinking").getString("type"))
        assertEquals("json_object", payloadSent.getJSONObject("response_format").getString("type"))
        assertFalse(payloadSent.has("tools"))
    }

    @Test
    fun longSearchSummaryKeepsTheDatedEvidenceAfterTheSnippetAcrossRefreshes() = runBlocking {
        settings.saveTestProfile()
        val payload = JSONObject(searchResponse(tourSource))
        payload.getJSONArray("results").getJSONObject(0)
            .put("snippet", "往期活动与购票说明。".repeat(12))
            .put("summary", "主办单位与联系方式。".repeat(50) + tourSource.summary)
        val transport = NewsTransport(
            news = payload.toString(), discussion = searchResponse(),
            answer = sseTextBody(newsResponse(tourJson())),
        )
        val vm = create(transport)
        repeat(2) {
            now = now.plusSeconds(60)
            val digest = (refresh(vm) as SiNewsUiState.Ready).digest
            assertEquals(SiNewsFeedResult.UPDATED, digest.groups.getValue(SiNewsFeed.NEWS).result)
            assertEquals(now, digest.groups.getValue(SiNewsFeed.NEWS).updatedAt)
            assertEquals("明年一月开唱。", digest.items.single().latest.text)
            assertEquals(digest, cache.loadToday(newsWindow.copy(now = now)))
            val prompt = JSONObject(transport.requests.last().body).getJSONArray("messages").getJSONObject(1)
                .getString("content")
            assertTrue(prompt.contains(tourSource.summary))
        }
        assertEquals(6, transport.requests.size)
    }

    @Test
    fun verifiedSourceBeyondTenUndatedResultsIsAvailableWithoutAnotherSearch() = runBlocking {
        settings.saveTestProfile()
        val payload = JSONObject(searchResponse(*Array(11) { tourSource }))
        val results = payload.getJSONArray("results")
        for (i in 0 until 10) results.getJSONObject(i).put("date", JSONObject.NULL)
        val transport = NewsTransport(
            news = payload.toString(), discussion = searchResponse(),
            answer = sseTextBody(newsResponse(tourJson())),
        )
        val result = refresh(create(transport)) as SiNewsUiState.Ready
        assertEquals(SiNewsFeedResult.UPDATED, result.digest.groups.getValue(SiNewsFeed.NEWS).result)
        assertEquals(tourSource.url, result.digest.items.single().sources.single().url)
        assertEquals(3, transport.requests.size)
    }

    @Test
    fun aDatedStoryFoundByTheOtherQuerySurvivesAnUndatedBatchButNotAnHttpFailure() = runBlocking {
        settings.saveTestProfile()
        val record = tourJson()
        record.getJSONObject("latest").put("refs", JSONArray().put("D1"))
        val transport = NewsTransport(
            news = """{"results":[{"title":"巡演","url":"https://example.org/no-date","date":null}]}""",
            discussion = searchResponse(tourSource),
            answer = sseTextBody(newsResponse(record)),
        )
        val vm = create(transport)
        val digest = (refresh(vm) as SiNewsUiState.Ready).digest
        val news = digest.groups.getValue(SiNewsFeed.NEWS)
        assertEquals(SiNewsFeedResult.UPDATED, news.result)
        assertNull(news.failure)
        assertEquals(tourSource.url, digest.items.single().sources.single().url)
        now = now.plusSeconds(60)
        transport.newsStatus = 429
        val retained = (refresh(vm) as SiNewsUiState.Ready).digest
        assertEquals(SiNewsFeedResult.FAILED, retained.groups.getValue(SiNewsFeed.NEWS).result)
        assertEquals(news.updatedAt, retained.groups.getValue(SiNewsFeed.NEWS).updatedAt)
        assertEquals(digest.items, retained.items)
    }

    @Test
    fun outputLimitKeepsVerifiedCompleteStoriesAndNeverDisplaysTheCutOffRecord() = runBlocking {
        settings.saveTestProfile()
        val old = verifiedDigest(settings.activeProfile()!!)
        cache.save(old)
        val transport = NewsTransport(answer = sseTextBody("""{"items":[{"title":"半条""", "length"))
        val vm = create(transport)
        val failed = refresh(vm) as SiNewsUiState.Error
        assertEquals(NEWS_TRUNCATED, failed.error.message)
        assertEquals(old, failed.retained)
        assertEquals(old, cache.loadToday(newsWindow))
        now = now.plusSeconds(60)
        val partial = """{"items":[${tourJson()},{"title":"半条"""
        transport.answer = sseTextBody(partial, "length")
        val digest = (refresh(vm) as SiNewsUiState.Ready).digest
        assertEquals(now, digest.groups.getValue(SiNewsFeed.NEWS).updatedAt)
        val discussion = digest.groups.getValue(SiNewsFeed.DISCUSSION)
        assertEquals(NEWS_TRUNCATED, discussion.failure)
        assertEquals(newsWindow.now, discussion.updatedAt)
        assertEquals(old.items, digest.items)
        assertFalse(SiNewsJsonCodec.encode(digest).contains("半条"))
        transport.discussion = searchResponse()
        val noCandidates = (refresh(vm) as SiNewsUiState.Ready).digest
        assertEquals(SiNewsFeedResult.NO_NEW_ITEMS, noCandidates.groups.getValue(SiNewsFeed.DISCUSSION).result)
        assertEquals(9, transport.requests.size)
    }

    @Test
    fun verifiedMediaIsNotCrowdedOutByPagesThatCannotSupportNews() = runBlocking {
        settings.saveTestProfile()
        val sources = (1..5).map { tourSource.copy(url = "https://example.org/$it", title = "资料页$it") }
        val article = tourSource.copy(url = "https://www.soompi.com/article/55")
        val transport = NewsTransport(
            news = searchResponse(*(sources + article).toTypedArray()), discussion = searchResponse(),
            answer = sseTextBody(newsResponse(tourJson().put("status", "媒体报道"))),
        )
        val result = refresh(create(transport)) as SiNewsUiState.Ready
        assertEquals(article.url, result.digest.items.single().sources.single().url)
        assertEquals(3, transport.requests.size)
    }

    @Test
    fun emptySummaryCanShowAnExplicitOfficialReleaseButNeverGuessFromOnlyAPublicationDate() = runBlocking {
        settings.saveTestProfile()
        val headline = "星屿团今天正式发布新单曲《星河》"
        val official = tourSource.copy(title = headline, summary = "")
        val transport = NewsTransport(
            news = searchResponse(official), discussion = searchResponse(), answer = sseTextBody(newsResponse()),
        )
        val vm = create(transport)
        val digest = (refresh(vm) as SiNewsUiState.Ready).digest
        val item = digest.items.single()
        assertEquals(headline, item.title)
        assertEquals(SiNewsStatus.CONFIRMED, item.status)
        assertEquals(official.url, item.sources.single().url)
        assertEquals(digest, cache.loadToday(newsWindow))
        assertEquals(3, transport.requests.size)
        now = now.plusSeconds(60)
        transport.news = searchResponse(official.copy(title = "星屿团将于明年1月发布新单曲"))
        val next = (refresh(vm) as SiNewsUiState.Ready).digest
        assertEquals(listOf(item), next.items)
        assertEquals(newsWindow.now, next.groups.getValue(SiNewsFeed.NEWS).updatedAt)
        assertEquals(SiNewsFeedResult.NO_NEW_ITEMS, next.groups.getValue(SiNewsFeed.NEWS).result)
        assertEquals(6, transport.requests.size)
    }

    @Test
    fun missingNativePublicationDataCannotBeSuppliedByTheModel() = runBlocking {
        settings.saveTestProfile(baseUrl = "https://example.com/v1")
        val annotation = urlCitation(tourSource.url, tourSource.title)
        val data = tourJson().put("latest", newsParagraph("明年一月开唱。", tourSource.url, tourSource.title))
        val transport = NewsTransport(answer = sseTextBody(newsResponse(data), annotations = JSONArray().put(annotation)))
        val vm = create(transport)
        assertEquals(NEWS_MISSING_DATE, (refresh(vm) as SiNewsUiState.Error).error.message)
        annotation.getJSONObject("url_citation").put("published_at", "2026-12-13T03:50:00Z")
        transport.answer = sseTextBody(newsResponse(data), annotations = JSONArray().put(annotation))
        val ready = refresh(vm) as SiNewsUiState.Ready
        assertEquals(tourSource.url, ready.digest.items.single().sources.single().url)
        assertTrue(transport.requests.all { it.url == "https://example.com/v1/chat/completions" })
    }

    @Test
    fun noRequestsOnOpenOrReadingCachedDigestAndExpiryHidesIt() = runBlocking {
        settings.saveTestProfile()
        val profile = settings.activeProfile()!!
        cache.save(verifiedDigest(profile))
        val transport = NewsTransport()
        val vm = create(transport)
        val ready = vm.state.value as SiNewsUiState.Ready
        assertTrue(ready.fromCache)
        assertEquals(2, ready.digest.items.size)
        vm.revalidate()
        zone = ZoneId.of("UTC")
        vm.revalidate()
        await(vm) { it == SiNewsUiState.Empty }
        zone = newsWindow.zone
        vm.revalidate()
        await(vm) { it is SiNewsUiState.Ready }
        now = Instant.parse("2026-12-13T16:00:00Z")
        vm.revalidate()
        assertEquals(SiNewsUiState.Empty, vm.state.value)
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun parallelSearchSingleSummaryAndLocalOnlyViewsAreAccountedFor() = runBlocking {
        val model = settings.saveTestProfile(baseUrl = "https://api.deepseek.com/v1/chat/completions")
        val transport = NewsTransport().apply { waitForBoth = CountDownLatch(2) }
        filter.value = "GIRL"
        val vm = create(transport)
        vm.refresh()
        repeat(6) { vm.refresh() }
        val done = await(vm) { it !is SiNewsUiState.Refreshing }
        assertTrue(done.toString(), done is SiNewsUiState.Ready)
        val digest = (done as SiNewsUiState.Ready).digest
        assertFalse(done.fromCache)
        assertEquals(2, digest.items.size)
        assertEquals(1, digest.sorted(SiNewsFeed.NEWS).size)
        assertEquals(1, digest.sorted(SiNewsFeed.DISCUSSION).size)
        assertEquals(digest, cache.loadToday(newsWindow))
        assertEquals(3, transport.requests.size)
        val queries = transport.requests.filter { it.url.endsWith("/tools/search") }
        assertEquals(2, queries.size)
        assertTrue(queries.all { JSONObject(it.body).getInt("count") == 20 && it.timeoutMs == 20_000L })
        assertTrue(transport.requests.all { "女团" in it.body && "仅存本机的别名" !in it.body && "test-key" !in it.body })
        val summary = JSONObject(transport.requests.single { it.url.endsWith("/chat/completions") }.body)
        assertFalse(summary.has("tools"))
        assertEquals(3072, summary.getInt("max_tokens"))
        val records = usage.records.first().filter { it.model == model }
        assertEquals(3, records.size)
        assertEquals(2L, records.sumOf { it.usage?.independentSearchRequests ?: 0L })
        assertTrue(records.all { it.status == SiUsageStatus.SUCCEEDED })
        assertEquals(0L, records.single { it.usage?.inputTokens != null }.usage?.searchRequests)
    }

    @Test
    fun retrievalDeduplicatesAndLimitsBothFeedsAndNeverRetriesMissingDates() = runBlocking {
        settings.saveTestProfile()
        val bulkNews = (1..9).map { tourSource.copy(url = "https://www.jype.com/$it", title = "新闻$it", summary = "甲".repeat(450)) }
        val bulkTalk = (1..9).map { postSource.copy(url = "https://www.reddit.com/$it", title = "讨论$it") }
        val duplicate = bulkNews.first().copy(url = "https://www.jype.com/1?utm_source=copy#share", title = "重复转载")
        val transport = NewsTransport(
            searchResponse(*bulkNews.toTypedArray()), searchResponse(duplicate, *bulkTalk.toTypedArray()),
            sseTextBody(newsResponse()),
        )
        val vm = create(transport)
        val ready = refresh(vm) as SiNewsUiState.Ready
        assertTrue(ready.digest.items.isEmpty())
        val messages = JSONObject(transport.requests.last().body).getJSONArray("messages")
        val prompt = messages.getJSONObject(messages.length() - 1).getString("content")
        val candidates = JSONArray(prompt.substringAfterLast('\n'))
        assertEquals(10, candidates.length())
        val ids = List(10) { candidates.getJSONObject(it).getString("id") }
        assertEquals(listOf("N1", "N2", "N3", "N4", "N5", "D1", "D2", "D3", "D4", "D5"), ids)
        assertEquals(450, candidates.getJSONObject(0).getString("summary").length)
        assertFalse(prompt.contains("重复转载"))
        transport.news = """{"results":[{"title":"旧闻","url":"https://example.com/a","date":null}]}"""
        transport.discussion = transport.news
        val error = refresh(vm) as SiNewsUiState.Error
        assertEquals(NEWS_MISSING_DATE, error.error.message)
        assertEquals(5, transport.requests.size)
        assertEquals(ready.digest, error.retained)
    }

    @Test
    fun emptySearchSkipsSummaryAndDoesNotInventAnUpdateTime() = runBlocking {
        settings.saveTestProfile()
        val transport = NewsTransport(news = searchResponse(), discussion = searchResponse())
        val result = refresh(create(transport)) as SiNewsUiState.Ready
        assertTrue(result.digest.items.isEmpty())
        assertTrue(result.digest.groups.values.all {
            it.result == SiNewsFeedResult.NO_NEW_ITEMS && it.updatedAt == null && it.failure == null
        })
        assertEquals(2, transport.requests.size)
        assertEquals(result.digest, cache.loadToday(newsWindow))
    }

    @Test
    fun staleAndFutureSearchResultsNeverReachAModelOrCache() = runBlocking {
        settings.saveTestProfile()
        val old = searchResponse(
            tourSource.copy(title = "i-dle 七月回归", publishedAt = Instant.parse("2026-07-01T00:00:00Z")),
            tourSource.copy(title = "BLACKPINK 回归", publishedAt = Instant.parse("2026-03-20T00:00:00Z")),
            discussionSource.copy(publishedAt = now.plusSeconds(1)),
        )
        val transport = NewsTransport(old, old)
        val result = refresh(create(transport)) as SiNewsUiState.Ready
        assertTrue(result.digest.items.isEmpty())
        assertEquals(2, transport.requests.size)
        assertTrue(cache.loadToday(newsWindow)!!.items.isEmpty())
    }

    @Test
    fun oneFailureAndSuccessfulEmptyBothKeepOriginalTimestamp() = runBlocking {
        settings.saveTestProfile()
        cache.save(verifiedDigest(settings.activeProfile()!!))
        now = now.plusSeconds(300)
        val transport = NewsTransport(news = searchResponse()).apply { discussionStatus = 429 }
        val result = refresh(create(transport)) as SiNewsUiState.Ready
        assertEquals(2, result.digest.items.size)
        val news = result.digest.groups.getValue(SiNewsFeed.NEWS)
        assertEquals(SiNewsFeedResult.NO_NEW_ITEMS, news.result)
        assertEquals(newsWindow.now, news.updatedAt)
        assertNull(news.failure)
        val group = result.digest.groups.getValue(SiNewsFeed.DISCUSSION)
        assertEquals(newsWindow.now, group.updatedAt)
        assertTrue("429" in group.failure!!)
        assertEquals(2, transport.requests.size)
    }

    @Test
    fun nextMonthAnnouncement() = runBlocking {
        settings.saveTestProfile()
        val transport = NewsTransport(discussion = searchResponse())
        val vm = create(transport)
        fun setup(date: String) {
            val quote = "星屿团今天官宣新歌回归"
            transport.news = searchResponse(tourSource.copy(title = quote, summary = "$quote，发行日为${date}。"))
            val record = tourJson().put("category", "回归速报").put("type", "回归").put("object", "新歌")
                .put("title", quote).put("latest", newsParagraph(quote, "N1", quote))
            record.remove("activity")
            transport.answer = sseTextBody(newsResponse(record))
        }
        setup("12月20日")
        val first = refresh(vm) as SiNewsUiState.Ready
        assertEquals(1, first.digest.items.size)
        now = now.plusSeconds(60)
        setup("1月12日")
        val next = refresh(vm) as SiNewsUiState.Ready
        assertEquals(now, next.digest.groups.getValue(SiNewsFeed.NEWS).updatedAt)
        assertEquals(1, next.digest.items.size)
        assertEquals(SiNewsFeedResult.UPDATED, next.digest.groups.getValue(SiNewsFeed.NEWS).result)
        assertEquals(next.digest, cache.loadToday(newsWindow.copy(now = now)))
    }

    @Test
    fun successfulEmptyAndUnverifiedReferenceBothKeepVerifiedCards() = runBlocking {
        settings.saveTestProfile()
        val previous = verifiedDigest(settings.activeProfile()!!, "GIRL")
        cache.save(previous)
        filter.value = "GIRL"
        val fake = tourJson().put("latest", newsParagraph("无效", "N10", tourSource.title))
        val transport = NewsTransport(answer = sseTextBody(newsResponse(fake)))
        val vm = create(transport)
        val partial = refresh(vm) as SiNewsUiState.Ready
        assertEquals(NEWS_MISSING_EVIDENCE, partial.digest.groups.getValue(SiNewsFeed.NEWS).failure)
        assertEquals(SiNewsFeedResult.UNVERIFIED, partial.digest.groups.getValue(SiNewsFeed.NEWS).result)
        assertEquals(2, partial.digest.items.size)
        val outside = tourJson().put("subjects", JSONArray().put("北海团")).put("title", "北海团巡演")
        transport.answer = sseTextBody(newsResponse(outside))
        repeat(2) {
            now = now.plusSeconds(60)
            val result = refresh(vm) as SiNewsUiState.Ready
            assertEquals(2, result.digest.items.size)
            assertTrue(result.digest.groups.values.all {
                it.result == SiNewsFeedResult.NO_NEW_ITEMS && it.failure == null && it.updatedAt == newsWindow.now
            })
            assertEquals(result.digest, cache.loadToday(newsWindow.copy(now = now)))
        }
    }

    @Test
    fun parseOrHttpFailureDoesNotReplaceGoodCacheOrShowRawText() = runBlocking {
        settings.saveTestProfile()
        val previous = verifiedDigest(settings.activeProfile()!!)
        cache.save(previous)
        val transport = NewsTransport(answer = sseTextBody("## 旧闻\n- i-dle 七月回归"))
        val vm = create(transport)
        val error = refresh(vm) as SiNewsUiState.Error
        assertEquals(NEWS_BAD_FORMAT, error.error.message)
        assertEquals(previous, error.retained)
        assertFalse(error.toString().contains("七月回归"))
        assertEquals(previous, cache.loadToday(newsWindow))
        transport.newsStatus = 429
        transport.discussionStatus = 429
        val http = refresh(vm) as SiNewsUiState.Error
        assertEquals(SiErrorCode.RATE_LIMITED, http.error.code)
        assertEquals(5, transport.requests.size)
        assertEquals(previous, http.retained)
    }

    @Test
    fun onlyOfficialOriginMaySendIndependentSearchRequests() = runBlocking {
        for (base in listOf("https://api.deepseek.com.evil.example", "https://api.deepseek.com:8443", "https://example.com/v1",
            "https://api.deepseek.com/proxy", "https://api.deepseek.com@elsewhere.example")) {
            assertFalse(newsProfile.copy(baseUrl = base).isOfficialDeepSeek())
        }
        settings.saveTestProfile(baseUrl = "https://example.com/v1")
        val transport = NewsTransport(answer = sseTextBody(
            newsResponse(tourJson()), annotations = JSONArray().put(urlCitation(tourSource.url, tourSource.title)),
        ))
        val result = refresh(create(transport)) as SiNewsUiState.Error
        assertEquals(NEWS_MISSING_DATE, result.error.message)
        assertEquals("https://example.com/v1/chat/completions", transport.requests.single().url)
        assertTrue("deepseek_web_search" in transport.requests.single().body)
    }

    @Test
    fun verifiedNativeCitationsMatchExplicitReferencesOnly() = runBlocking {
        settings.saveTestProfile(baseUrl = "https://example.com/v1")
        val data = tourJson().put("latest", newsParagraph("明年一月开唱。", tourSource.url, tourSource.title))
        val transport = NewsTransport()
        val client = SiClient(mapOf(SiProtocol.DEEPSEEK_CHAT to object : SiProviderAdapter {
            override val protocol = SiProtocol.DEEPSEEK_CHAT
            override fun stream(request: SiRequest): Flow<SiEvent> = flow {
                assertTrue(request.enableSearch)
                emit(SiEvent.Completed(newsResponse(data), listOf(
                    SiCitation(tourSource.url, tourSource.title, tourSource.publishedAt.toString()),
                    SiCitation(discussionSource.url, discussionSource.title, discussionSource.publishedAt.toString(), cited = false),
                ), null, SiFinishReason.STOP))
            }
        }))
        val result = refresh(create(transport, client)) as SiNewsUiState.Ready
        assertEquals(tourSource.url, result.digest.items.single().sources.single().url)
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun changeOfFilterCancelsBlockedSearchAndPreventsLateWrites() = runBlocking {
        val model = settings.saveTestProfile()
        val gate = CountDownLatch(1)
        val both = CountDownLatch(2)
        val transport = NewsTransport().apply { waitForBoth = both; block = gate }
        filter.value = "GIRL"
        val vm = create(transport)
        vm.refresh()
        try {
            assertTrue(both.await(5, TimeUnit.SECONDS))
            filter.value = "BOY"
            await(vm) { it == SiNewsUiState.Empty && vm.currentFilter == "BOY" }
            assertTrue(transport.cancelled.await(5, TimeUnit.SECONDS))
        } finally {
            gate.countDown()
        }
        val records = withTimeout(10_000) {
            usage.records.first { list -> list.count { it.model == model && it.status != SiUsageStatus.STARTED } == 2 }
        }
        assertEquals(listOf(SiUsageStatus.CANCELLED, SiUsageStatus.CANCELLED),
            records.filter { it.model == model }.map { it.status })
        assertEquals(listOf(0, 0), transport.blockedBytesRead)
        assertEquals(2, transport.requests.size)
        assertEquals(SiNewsUiState.Empty, vm.state.value)
        assertFalse(cache.loadToday(newsWindow)?.profileId == settings.activeProfile()!!.id)
    }

    @Test
    fun cancelRestoresPreviousStateAndChangingModelInvalidatesIt() = runBlocking {
        val model = settings.saveTestProfile()
        val profile = settings.activeProfile()!!
        cache.save(verifiedDigest(profile))
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val client = SiClient(mapOf(SiProtocol.DEEPSEEK_CHAT to object : SiProviderAdapter {
            override val protocol = SiProtocol.DEEPSEEK_CHAT
            override fun stream(request: SiRequest): Flow<SiEvent> = flow {
                started.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    stopped.complete(Unit)
                }
            }
        }))
        val vm = create(NewsTransport(), client)
        val before = vm.state.value
        vm.refresh()
        withTimeout(10_000) { started.await() }
        vm.cancel()
        assertEquals(before, vm.state.value)
        withTimeout(5_000) { stopped.await() }
        val records = withTimeoutOrNull(10_000) {
            usage.records.first { list -> list.any { it.model == model && it.status == SiUsageStatus.CANCELLED } }
        } ?: usage.records.first()
        assertEquals(listOf(SiUsageStatus.SUCCEEDED, SiUsageStatus.SUCCEEDED, SiUsageStatus.CANCELLED),
            records.filter { it.model == model }.map { it.status })
        settings.saveProfile(profile.copy(model = "changed"))
        await(vm) { it == SiNewsUiState.Empty }
        assertNull(vm.state.value.digestOrNull())
    }

    @Test
    fun missingBrokenAndUnsupportedProfilesDoNotMakeRequests() = runBlocking {
        val transport = NewsTransport()
        assertEquals(SiNewsUiState.NoProfile, create(transport).state.value)
        settings.saveTestProfile()
        assertEquals(SiNewsUiState.NeedsRepair, create(transport) { throw SiSecureStorageException("unavailable") }.state.value)
        settings.saveTestProfile(SiProviderId.CUSTOM, SiProtocol.OPENAI_CHAT, "https://example.com/v1")
        assertEquals(SiNewsUiState.SearchUnsupported, create(transport).state.value)
        assertTrue(transport.requests.isEmpty())
    }
}
