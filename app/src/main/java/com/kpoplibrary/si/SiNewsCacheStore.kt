package com.kpoplibrary.si

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

internal val Context.siNewsDataStore by preferencesDataStore(name = "si_news")

class SiNewsCacheStore(private val context: Context) {
    suspend fun loadToday(
        window: SiNewsWindow = SiNewsWindow(Instant.now(), ZoneId.systemDefault()),
    ): SiNewsDigest? {
        val preferences = context.siNewsDataStore.data.first()
        val raw = preferences[DIGEST_KEY] ?: preferences[LEGACY_DIGEST_KEY] ?: return null
        return runCatching { SiNewsJsonCodec.decode(raw).current(window) }.getOrNull()
    }

    suspend fun save(digest: SiNewsDigest, stillCurrent: () -> Boolean = { true }): Boolean {
        val encoded = SiNewsJsonCodec.encode(digest)
        var saved = false
        context.siNewsDataStore.edit { preferences ->
            if (stillCurrent()) {
                preferences.remove(stringPreferencesKey("digest_v1"))
                preferences.remove(LEGACY_DIGEST_KEY)
                preferences[DIGEST_KEY] = encoded
                saved = true
            }
        }
        return saved
    }

    private companion object {
        val DIGEST_KEY = stringPreferencesKey("digest_v3")
        val LEGACY_DIGEST_KEY = stringPreferencesKey("digest_v2")
    }
}

/** The wire answer and candidate snippets are intentionally absent from the cache schema. */
internal object SiNewsJsonCodec {
    fun encode(digest: SiNewsDigest): String = JSONObject().apply {
        put("version", 3)
        put("generatedAt", digest.generatedAt.toString())
        put("zone", digest.zone.id)
        put("dateKey", digest.dateKey.toString())
        put("profile", digest.profileId.toString())
        put("profileUpdatedAt", digest.profileUpdatedAt)
        put("provider", digest.providerId.id)
        put("model", digest.model)
        put("scope", digest.groupType)
        put("groups", JSONObject().apply {
            digest.groups.forEach { (feed, state) ->
                put(feed.name, JSONObject().apply {
                    put("updatedAt", state.updatedAt?.toString())
                    put("result", state.result.name)
                    put("failure", state.failure)
                })
            }
        })
        put("items", JSONArray(digest.items.map { encodeItem(it, digest.zone) }))
    }.toString()

    private fun encodeItem(item: SiNewsItem, zone: ZoneId): JSONObject {
        val sources = item.sources
        fun paragraph(part: SiNewsParagraph) = JSONObject().apply {
            put("text", part.text)
            put("refs", JSONArray(part.sources.map { ref -> sources.indexOfFirst { it.url == ref.url } }))
        }
        return JSONObject().apply {
            put("subjects", JSONArray(item.subjects))
            put("type", item.eventType)
            put("object", item.eventObject)
            put("category", item.category)
            put("feeds", JSONArray(item.feeds.map { it.name }))
            put("status", item.status.name)
            put("title", item.title)
            put("at", item.progress.encoded(zone))
            put("latest", paragraph(item.latest))
            put("origin", item.origin?.let(::paragraph))
            put("originDate", item.originDate?.encoded(zone))
            put("reply", item.reply?.let(::paragraph))
            put("activity", item.activity?.encoded(zone))
            put("disputed", item.disputed)
            put("sources", JSONArray(sources.map { ref ->
                JSONObject().apply {
                    put("id", ref.id)
                    put("url", ref.url)
                    put("title", ref.title)
                    put("published", ref.published.encoded(zone))
                    put("type", ref.type.name)
                    put("site", ref.site)
                }
            }))
        }
    }

    fun decode(raw: String): SiNewsDigest {
        val json = JSONObject(raw)
        val version = json.getInt("version")
        require(version == 2 || version == 3)
        val zone = ZoneId.of(json.getString("zone"))
        val generated = Instant.parse(json.getString("generatedAt"))
        val window = SiNewsWindow(generated, zone)
        require(window.today.toString() == json.getString("dateKey"))
        val items = json.getJSONArray("items")
        require(items.length() <= 6)
        val scope = json.optStringOrNull("scope")
        require(scope == null || scope in setOf("GIRL", "BOY"))
        val decoded = List(items.length()) { decodeItem(items.getJSONObject(it), window) }
        return SiNewsDigest(
            generatedAt = generated,
            zone = zone,
            profileId = UUID.fromString(json.getString("profile")),
            profileUpdatedAt = json.getLong("profileUpdatedAt"),
            providerId = requireNotNull(SiProviderId.fromId(json.getString("provider"))),
            model = json.getString("model"),
            groupType = scope,
            groups = SiNewsFeed.entries.associateWith { feed ->
                val group = json.getJSONObject("groups").getJSONObject(feed.name)
                val updated = group.optStringOrNull("updatedAt")?.let(Instant::parse)
                val failure = group.optStringOrNull("failure")
                val hasItems = decoded.any { feed in it.feeds }
                require(updated == null || updated <= generated && updated.atZone(zone).toLocalDate() == window.today)
                val result = if (version == 3) SiNewsFeedResult.valueOf(group.getString("result"))
                else when {
                    failure != null -> SiNewsFeedResult.FAILED
                    hasItems -> SiNewsFeedResult.UPDATED
                    else -> SiNewsFeedResult.NO_NEW_ITEMS
                }
                require((result in setOf(SiNewsFeedResult.FAILED, SiNewsFeedResult.UNVERIFIED)) == (failure != null))
                require(!hasItems || updated != null)
                require(result != SiNewsFeedResult.UPDATED || hasItems)
                SiNewsFeedState(if (version == 2 && !hasItems) null else updated, result, failure)
            },
            items = decoded,
        )
    }

    private fun decodeItem(json: JSONObject, window: SiNewsWindow): SiNewsItem {
        val list = json.getJSONArray("sources")
        val sources = List(list.length()) { index ->
            val source = list.getJSONObject(index)
            val time = requireNotNull(SiNewsTime.parse(source.getString("published"), window.zone))
            require(time.instant <= window.now)
            SiNewsReference(
                source.getString("id").also { require(it.isNotBlank()) },
                requireNotNull(newsUrl(source.getString("url"))),
                source.getString("title").also { require(it.isNotBlank()) },
                time, SiNewsSourceType.valueOf(source.getString("type")), source.optStringOrNull("site"),
            )
        }
        fun paragraph(part: JSONObject): SiNewsParagraph {
            val refs = part.getJSONArray("refs")
            val text = part.getString("text")
            require(refs.length() > 0 && text.isNotBlank())
            return SiNewsParagraph(text, List(refs.length()) { sources[refs.getInt(it)] })
        }
        fun time(key: String) = json.optStringOrNull(key)?.let { requireNotNull(SiNewsTime.parse(it, window.zone)) }
        val subjects = json.getJSONArray("subjects")
        val feeds = json.getJSONArray("feeds")
        val item = SiNewsItem(
            subjects = List(subjects.length()) { subjects.getString(it).also { name -> require(name.isNotBlank()) } },
            eventType = json.getString("type"),
            eventObject = json.getString("object"),
            category = json.getString("category"),
            feeds = List(feeds.length()) { SiNewsFeed.valueOf(feeds.getString(it)) }.toSet(),
            status = SiNewsStatus.valueOf(json.getString("status")),
            title = json.getString("title"),
            latest = paragraph(json.getJSONObject("latest")),
            progress = requireNotNull(time("at")),
            origin = json.optJSONObject("origin")?.let(::paragraph),
            originDate = time("originDate"),
            reply = json.optJSONObject("reply")?.let(::paragraph),
            activity = time("activity"),
            disputed = json.getBoolean("disputed"),
        )
        require(item.subjects.isNotEmpty() && item.title.isNotBlank() && item.category in SiPromptBuilder.NEWS_CATEGORIES)
        return requireNotNull(item.forWindow(window))
    }
}
