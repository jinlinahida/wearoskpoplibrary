package com.kpoplibrary.si

import java.io.IOException
import java.net.URI
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Search summaries and ranking signals live only until the model response has been checked. */
internal data class SiNewsSource(
    val url: String,
    val title: String,
    val publishedAt: Instant,
    val summary: String,
    val dateOnly: Boolean = false,
    val site: String? = null,
    val relevance: Double = 0.0,
    val authority: Int = -1,
) {
    val text get() = "$title $summary"
    val type: SiNewsSourceType get() {
        val uri = URI(url)
        val host = uri.host.lowercase().removePrefix("www.")
        fun matches(domains: Set<String>) = domains.any { host == it || host.endsWith(".$it") }
        return when {
            matches(OFFICIAL) -> SiNewsSourceType.OFFICIAL
            (host == "weverse.io" || host.endsWith(".weverse.io")) &&
                uri.path.split('/').any { it == "notice" || it == "artist" } -> SiNewsSourceType.OFFICIAL
            matches(COMMUNITIES) -> if (uri.path.trim('/').isEmpty()) SiNewsSourceType.OTHER else SiNewsSourceType.POST
            matches(EDITORS) || (!site.isNullOrBlank() && (authority >= 3 || EDITOR_NAME.containsMatchIn(site))) ->
                SiNewsSourceType.MEDIA
            else -> SiNewsSourceType.OTHER
        }
    }

    fun reference(id: String) = SiNewsReference(id, url, title, SiNewsTime(publishedAt, dateOnly), type, site)

    private companion object {
        val OFFICIAL = setOf(
            "smtown.com", "jype.com", "ygfamily.com", "hybecorp.com", "starship-ent.com",
            "cubeent.co.kr", "pledis.co.kr", "bighitmusic.com", "livenation.com", "ticketmaster.com",
        )
        val COMMUNITIES = setOf(
            "weverse.io", "x.com", "twitter.com", "reddit.com", "weibo.com", "weibo.cn", "douban.com",
            "theqoo.net", "pann.nate.com", "instagram.com", "youtube.com", "tiktok.com", "dcinside.com",
        )
        val EDITOR_NAME = Regex("新闻|通讯社|时报|日报|뉴스|일보|News|Press|Times|Journal", RegexOption.IGNORE_CASE)
        val EDITORS = setOf(
            "soompi.com", "yonhapnews.co.kr", "yna.co.kr", "koreaherald.com", "koreatimes.co.kr",
            "koreajoongangdaily.joins.com", "billboard.com", "rollingstone.com", "newsis.com",
            "news.naver.com", "entertain.naver.com", "osen.co.kr", "starnewskorea.com", "dispatch.co.kr",
            "news1.kr", "xportsnews.com", "sportschosun.com", "newsen.com", "mk.co.kr", "hankyung.com",
        )
    }
}

internal fun newsUrl(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val uri = runCatching { URI(raw.trim()).normalize() }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase()
    if (scheme !in listOf("http", "https") || uri.host.isNullOrBlank() || uri.userInfo != null) return null
    if (uri.port !in -1..65535) return null
    val port = when {
        uri.port == -1 || scheme == "https" && uri.port == 443 || scheme == "http" && uri.port == 80 -> ""
        else -> ":${uri.port}"
    }
    val query = uri.rawQuery.orEmpty().split('&').filterNot {
        it.isBlank() || it.startsWith("utm_", true) || it.substringBefore('=') in listOf("fbclid", "gclid")
    }.joinToString("&")
    return "$scheme://${uri.host.lowercase()}$port${uri.rawPath.orEmpty().ifEmpty { "/" }}" +
        if (query.isEmpty()) "" else "?$query"
}

/** Keep the query-specific snippet even when the long summary starts with boilerplate. */
internal fun sourceExcerpt(vararg fields: String?, limit: Int = 300): String = buildString {
    for (field in fields) {
        val text = field?.trim()?.takeIf { it.isNotEmpty() } ?: continue
        if (contains(text)) continue
        if (isNotEmpty()) append('\n')
        val end = minOf(text.length, limit - length)
        append(text, 0, end)
        if (length == limit) {
            if (last().isHighSurrogate()) deleteCharAt(lastIndex)
            break
        }
    }
}

internal object SiNewsSourceWindow {
    fun news(sources: List<SiNewsSource>, now: Instant, zone: ZoneId): List<SiNewsSource> =
        valid(sources, SiNewsWindow(now, zone), SiNewsFeed.NEWS)

    fun discussions(sources: List<SiNewsSource>, now: Instant): List<SiNewsSource> =
        valid(sources, SiNewsWindow(now, ZoneId.of("UTC")), SiNewsFeed.DISCUSSION)

    fun valid(sources: List<SiNewsSource>, window: SiNewsWindow, feed: SiNewsFeed) =
        sources.filter { window.contains(it.publishedAt, feed) }.distinctBy { it.url }
}

internal data class SiNewsSearchResult(
    val sources: List<SiNewsSource> = emptyList(),
    val error: SiError? = null,
    val missingDates: Boolean = false,
    val rawCount: Int? = null,
    val datedCount: Int? = null,
    val invalidCount: Int? = null,
)

internal class DeepSeekNewsSearch(private val transport: SiTransport = OkHttpSiTransport()) {
    private companion object {
        // 在一次检索内多核对一些带日期的来源，送入模型的仍是每组最多 5 条。
        const val RESULT_LIMIT = 20
        // 官方检索的 snippet 通常为 100–200 字，summary 为 600–800 字。
        const val EXCERPT_LIMIT = 1_024
    }

    suspend fun search(apiKey: String, query: String, zone: ZoneId = ZoneId.systemDefault()): SiNewsSearchResult =
        withContext(Dispatchers.IO) {
            require(query.isNotBlank() && query.length <= 128)
            val call = transport.newCall(
                SiHttpRequest(
                    url = "https://api.deepseek.com/v1/tools/search",
                    headers = mapOf(
                        "Authorization" to "Bearer $apiKey",
                        "Content-Type" to "application/json",
                    ),
                    body = JSONObject().put("query", query).put("count", RESULT_LIMIT).toString(),
                    timeoutMs = 20_000,
                )
            )
            val cancellation = call.cancelWithParent()
            try {
                currentCoroutineContext().ensureActive()
                call.execute().use { response ->
                    // 筛选切换时阻塞中的调用仍可能交回响应。只关闭它，避免解析旧筛选的结果。
                    currentCoroutineContext().ensureActive()
                    if (response.status !in 200..299) {
                        val http = errorFromHttpResponse(response.status, response.body, apiKey)
                        throw SiError(http.code, "搜索失败（HTTP ${response.status}）")
                    }
                    val body = response.body.bufferedReader().use { it.readText() }
                    currentCoroutineContext().ensureActive()
                    val results = JSONObject(body).getJSONArray("results")
                    var undated = false
                    var dated = 0
                    var invalid = 0
                    val sources = buildList {
                        for (index in 0 until minOf(RESULT_LIMIT, results.length())) {
                            val item = results.optJSONObject(index)
                            val time = SiNewsTime.publication(item?.optStringOrNull("date"), zone)
                            if (time != null) dated++
                            val url = newsUrl(item?.optStringOrNull("url"))
                            val title = item?.optStringOrNull("title")?.trim()?.takeIf(String::isNotEmpty)?.take(240)
                            if (item == null || url == null || title == null) {
                                invalid++
                                continue
                            }
                            if (time == null) {
                                undated = true
                                continue
                            }
                            add(SiNewsSource(
                                url, title, time.instant,
                                sourceExcerpt(item.optStringOrNull("snippet"), item.optStringOrNull("summary"),
                                    limit = EXCERPT_LIMIT),
                                time.dateOnly, item.optStringOrNull("site_name")?.take(80),
                                item.optDouble("rerank_score", 0.0), item.optInt("authority", -1),
                            ))
                        }
                    }
                    SiNewsSearchResult(sources, missingDates = undated, rawCount = results.length(),
                        datedCount = dated, invalidCount = invalid)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: IOException) {
                currentCoroutineContext().ensureActive()
                throw mapProviderIOException(error)
            } catch (error: SiError) {
                throw error
            } catch (error: Exception) {
                throw SiError(SiErrorCode.INVALID_RESPONSE, "搜索结果格式无效", error)
            } finally {
                cancellation.complete()
            }
        }
}
