package com.kpoplibrary.si

import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal val newsWindow = SiNewsWindow(Instant.parse("2026-12-13T06:00:00Z"), ZoneId.of("Asia/Shanghai"))
internal val newsProfile = SiProfile(
    UUID.randomUUID(), SiProviderId.DEEPSEEK, SiProtocol.DEEPSEEK_CHAT,
    "https://api.deepseek.com", "deepseek-flash", "enc:v1:iv:cipher", 1L, 2L,
)
internal val tourSource = SiNewsSource(
    "https://www.jype.com/tour", "星屿团公布春季巡演", Instant.parse("2026-12-13T03:50:00Z"),
    "星屿团今天官宣明年一月春季巡演，首场为2027年1月12日。",
)
internal val discussionSource = SiNewsSource(
    "https://www.jype.com/updated", "星屿团否认演出阵容变化", Instant.parse("2026-12-13T05:20:00Z"),
    "星屿团官方明确否认了成员缺席，海报排版有误。",
)
internal val postSource = SiNewsSource(
    "https://www.reddit.com/r/music/post", "星屿团海报少了一人", Instant.parse("2026-12-12T06:00:00Z"),
    "星屿团新海报少了一名成员，粉丝在讨论是否缺席。",
)
internal fun newsParagraph(text: String, id: String, quote: String): JSONObject = JSONObject()
    .put("text", text).put("refs", JSONArray().put(id)).put("quote", quote)

internal fun tourJson() = JSONObject()
    .put("subjects", JSONArray().put("星屿团")).put("type", "巡演").put("object", "春季巡演")
    .put("title", "星屿团官宣春季巡演").put("category", "官宣与活动").put("status", "已确认")
    .put("at", "2026-12-13").put("activity", "2027-01-12")
    .put("latest", newsParagraph("明年一月开唱。", "N1", "星屿团今天官宣明年一月春季巡演"))

internal fun denialJson() = JSONObject()
    .put("subjects", JSONArray().put("星屿团")).put("type", "演出").put("object", "跨年海报")
    .put("title", "星屿团否认演出阵容变化").put("category", "事件进展").put("status", "已辟谣")
    .put("at", "2026-12-13T13:20:00+08:00")
    .put("latest", newsParagraph("全员照常出席。", "D1", "星屿团官方明确否认了成员缺席"))
    .put("reply", newsParagraph("公司称海报排版有误。", "D1", "星屿团官方明确否认了成员缺席，海报排版有误"))

internal fun newsResponse(vararg records: JSONObject) = JSONObject().put("items", JSONArray(records.toList())).toString()
internal fun searchResponse(vararg sources: SiNewsSource) = JSONObject().put("results", JSONArray(sources.map {
    JSONObject().put("url", it.url).put("title", it.title).put("date", it.publishedAt.toString()).put("summary", it.summary)
})).toString()

internal fun verifiedItems(): List<SiNewsItem> = SiNewsParser(
    mapOf("N1" to tourSource, "D1" to discussionSource, "D2" to postSource), newsWindow, SiNewsAudience(null),
).parse(newsResponse(tourJson(), denialJson())).items

internal fun verifiedDigest(profile: SiProfile = newsProfile, scope: String? = null) =
    combineNews(profile, scope, newsWindow, null, verifiedItems(), emptyMap())
