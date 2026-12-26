package com.kpoplibrary.si.provider

import com.kpoplibrary.si.SiCitation
import com.kpoplibrary.si.SiUsage
import com.kpoplibrary.si.newsUrl
import com.kpoplibrary.si.optStringOrNull
import com.kpoplibrary.si.sourceExcerpt
import org.json.JSONArray
import org.json.JSONObject

internal fun JSONObject.searchCitation(url: String, previous: SiCitation? = null): SiCitation =
    SiCitation(
        url = url,
        title = optStringOrNull("title") ?: previous?.title,
        publishedAt = optStringOrNull("published_at") ?: optStringOrNull("publishedAt")
            ?: optStringOrNull("published_date") ?: optStringOrNull("publishTime")
            ?: optStringOrNull("date") ?: optStringOrNull("page_age") ?: previous?.publishedAt,
        snippet = sourceExcerpt(optStringOrNull("cited_text"), optStringOrNull("snippet"),
            optStringOrNull("summary"), previous?.snippet).ifBlank { null },
        site = optStringOrNull("site_name")?.take(80) ?: previous?.site,
    )

/** Returned pages provide dates, only the provider's citation stream decides which URLs were cited. */
internal class SiSearchMetadata {
    private val pages = mutableMapOf<String, SiCitation>()
    private val failed = mutableSetOf<String>()
    private val started = mutableSetOf<String>()

    fun addPage(page: JSONObject?) {
        if (page == null) return
        val url = newsUrl(page.optStringOrNull("url") ?: page.optStringOrNull("uri")) ?: return
        pages[url] = page.searchCitation(url, pages[url])
    }

    fun attach(citation: SiCitation): SiCitation {
        val source = pages[newsUrl(citation.url)] ?: return citation
        return citation.copy(
            title = source.title ?: citation.title,
            publishedAt = source.publishedAt ?: citation.publishedAt,
            snippet = sourceExcerpt(citation.snippet, source.snippet).ifBlank { null },
            site = source.site ?: citation.site,
        )
    }

    fun event(event: JSONObject?): String? {
        val call = event?.optJSONObject("call") ?: return null
        val step = event.optInt("step", 0)
        when (event.optString("type")) {
            "call_started" -> {
                started.add(callKey(step, call, 0))
                return call.optJSONObject("action")?.optJSONArray("queries")?.optString(0)?.takeIf { it.isNotBlank() }
            }
            "call_completed" -> record(step, call, 0)
        }
        return null
    }

    fun steps(steps: JSONArray?) {
        steps?.objects { i, step ->
            step.optJSONArray("calls")?.objects { j, call -> record(step.optInt("index", i), call, j) }
        }
    }

    private fun callKey(step: Int, call: JSONObject, index: Int) =
        call.optStringOrNull("id") ?: "$step-${call.optInt("index", index)}"

    private fun record(step: Int, call: JSONObject, index: Int) {
        when (call.optString("status")) {
            "failed" -> failed.add(callKey(step, call, index))
            "completed" -> {
                call.optJSONArray("sources")?.objects { _, source -> addPage(source) }
                addPage(call.optJSONObject("page"))
            }
        }
    }

    fun usage(usage: SiUsage?, citationCount: Int): SiUsage? {
        if (started.isEmpty() && failed.isEmpty() && pages.isEmpty() && citationCount == 0) return usage
        return (usage ?: SiUsage()).copy(
            toolCallsStarted = started.size,
            toolCallsFailed = failed.size,
            returnedSources = pages.size,
            citedSources = citationCount,
        )
    }
}

internal inline fun JSONArray.objects(visit: (Int, JSONObject) -> Unit) {
    for (index in 0 until length()) optJSONObject(index)?.let { visit(index, it) }
}
