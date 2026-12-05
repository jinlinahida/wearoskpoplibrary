package com.kpoplibrary.si

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.siNewsDataStore by preferencesDataStore(name = "si_news")

/** 资讯摘要缓存：只保留当天一份，跨天视为过期。 */
class SiNewsCacheStore(private val context: Context) {
    val digest: Flow<SiNewsDigest?> = context.siNewsDataStore.data.map { preferences ->
        decodeQuietly(preferences[DIGEST_KEY])
    }

    suspend fun loadToday(today: LocalDate = LocalDate.now()): SiNewsDigest? =
        digest.first()?.takeIf { it.dateKey == today.toString() }

    suspend fun save(digest: SiNewsDigest) {
        context.siNewsDataStore.edit { preferences ->
            preferences[DIGEST_KEY] = SiNewsJsonCodec.encode(digest)
        }
    }

    private fun decodeQuietly(raw: String?): SiNewsDigest? {
        if (raw.isNullOrBlank()) return null
        return runCatching { SiNewsJsonCodec.decode(raw) }
            .onFailure { error -> Log.w(TAG, "si news cache decode failed: ${error.javaClass.simpleName}") }
            .getOrNull()
    }

    private companion object {
        const val TAG = "SiNewsCache"
        val DIGEST_KEY = stringPreferencesKey("digest_v1")
    }
}

internal object SiNewsJsonCodec {
    fun encode(digest: SiNewsDigest): String = JSONObject().apply {
        put("generatedAt", digest.generatedAt)
        put("dateKey", digest.dateKey)
        put("rawText", digest.rawText)
        put("providerId", digest.providerId.id)
        put("model", digest.model)
        put("items", JSONArray().apply {
            digest.items.forEach { item ->
                put(JSONObject().apply {
                    put("category", item.category)
                    put("title", item.title)
                    put("detail", item.detail)
                    put("date", item.date ?: JSONObject.NULL)
                    put("isRumor", item.isRumor)
                })
            }
        })
        put("citations", JSONArray().apply {
            digest.citations.forEach { citation ->
                put(JSONObject().apply {
                    put("url", citation.url)
                    put("title", citation.title ?: JSONObject.NULL)
                })
            }
        })
    }.toString()

    fun decode(raw: String): SiNewsDigest {
        val json = JSONObject(raw)
        val providerId = SiProviderId.fromId(json.getString("providerId"))
            ?: throw SiConfigurationException("未知 SI 服务商")
        val items = json.getJSONArray("items")
        val citations = json.getJSONArray("citations")
        return SiNewsDigest(
            generatedAt = json.getLong("generatedAt"),
            dateKey = json.getString("dateKey"),
            items = List(items.length()) { index ->
                val item = items.getJSONObject(index)
                SiNewsItem(
                    category = item.getString("category"),
                    title = item.getString("title"),
                    detail = item.getString("detail"),
                    date = if (item.isNull("date")) null else item.getString("date"),
                    isRumor = item.optBoolean("isRumor"),
                )
            },
            rawText = json.getString("rawText"),
            citations = List(citations.length()) { index ->
                val citation = citations.getJSONObject(index)
                SiCitation(
                    url = citation.getString("url"),
                    title = if (citation.isNull("title")) null else citation.getString("title"),
                )
            },
            providerId = providerId,
            model = json.getString("model"),
        )
    }
}
