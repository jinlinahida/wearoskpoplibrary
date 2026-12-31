package com.kpoplibrary.si

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.siUsageDataStore by preferencesDataStore(name = "si_usage")

class SiUsageStore(private val context: Context) {
    val records: Flow<List<SiUsageRecord>> = context.siUsageDataStore.data
        .map { preferences -> SiUsageJsonCodec.decode(preferences[RECORDS].orEmpty()) }

    suspend fun recordStarted(record: SiUsageRecord) {
        context.siUsageDataStore.edit { preferences ->
            val current = SiUsageJsonCodec.decode(preferences[RECORDS].orEmpty())
            val updated = (current + record.copy(status = SiUsageStatus.STARTED))
                .pruned(System.currentTimeMillis())
            preferences[RECORDS] = SiUsageJsonCodec.encode(updated)
        }
    }

    suspend fun recordFinished(
        id: UUID,
        status: SiUsageStatus,
        finishedAt: Long,
        latencyMs: Long,
        usage: SiUsage?,
    ) {
        context.siUsageDataStore.edit { preferences ->
            val current = SiUsageJsonCodec.decode(preferences[RECORDS].orEmpty())
            val updated = current.map { record ->
                if (record.id == id) {
                    record.copy(
                        finishedAt = finishedAt,
                        status = status,
                        latencyMs = latencyMs,
                        usage = usage,
                    )
                } else {
                    record
                }
            }.pruned(finishedAt)
            preferences[RECORDS] = SiUsageJsonCodec.encode(updated)
        }
    }

    private fun List<SiUsageRecord>.pruned(now: Long): List<SiUsageRecord> =
        filter { now - it.startedAt <= RETENTION_MS }.takeLast(MAX_RECORDS)

    private companion object {
        const val RETENTION_MS = 90L * 24 * 60 * 60 * 1000
        const val MAX_RECORDS = 500
        val RECORDS = stringPreferencesKey("records_v1")
    }
}

internal object SiUsageSummarizer {
    fun summarize(
        records: List<SiUsageRecord>,
        nowMillis: Long,
        days: Int,
        zone: ZoneId = ZoneId.systemDefault(),
    ): SiUsageSummary {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val from = today.minusDays((days - 1).toLong()).atStartOfDay(zone).toInstant().toEpochMilli()
        val selected = records.filter { it.startedAt >= from }
        val withUsage = selected.mapNotNull { it.usage }.filter { it.independentSearchRequests == null }
        val searches = selected.sumOf { it.usage?.independentSearchRequests ?: 0L }
        return SiUsageSummary(
            totalRequests = selected.size,
            succeeded = selected.count { it.status == SiUsageStatus.SUCCEEDED },
            failed = selected.count { it.status == SiUsageStatus.FAILED },
            cancelled = selected.count { it.status == SiUsageStatus.CANCELLED },
            unfinished = selected.count { it.status == SiUsageStatus.STARTED },
            recordsWithUsage = withUsage.size,
            inputTokens = withUsage.sumOf { it.inputTokens ?: 0L },
            outputTokens = withUsage.sumOf { it.outputTokens ?: 0L },
            cachedInputTokens = withUsage.sumOf { it.cachedInputTokens ?: 0L },
            cacheWriteTokens = withUsage.sumOf { it.cacheWriteTokens ?: 0L },
            reasoningTokens = withUsage.sumOf { it.reasoningTokens ?: 0L },
            searchRequests = withUsage.sumOf { it.searchRequests ?: 0L },
            unknownSearchRequests = withUsage.count { it.searchRequests == null },
            byProvider = selected.groupingBy { it.providerId }.eachCount(),
            byModel = selected.groupingBy { it.model }.eachCount(),
            byFeature = selected.groupingBy { it.feature }.eachCount(),
            independentSearchRequests = searches,
            availableTokenCounts = buildSet {
                if (withUsage.any { it.inputTokens != null }) add("input")
                if (withUsage.any { it.outputTokens != null }) add("output")
                if (withUsage.any { it.cachedInputTokens != null }) add("cached")
                if (withUsage.any { it.cacheWriteTokens != null }) add("write")
                if (withUsage.any { it.reasoningTokens != null }) add("reasoning")
            },
        )
    }
}

internal object SiUsageJsonCodec {
    fun encode(records: List<SiUsageRecord>): String = JSONArray().apply {
        records.forEach { record ->
            put(JSONObject().apply {
                put("id", record.id.toString())
                put("startedAt", record.startedAt)
                put("finishedAt", record.finishedAt ?: JSONObject.NULL)
                put("feature", record.feature.name)
                put("providerId", record.providerId.id)
                put("model", record.model)
                put("status", record.status.name)
                put("latencyMs", record.latencyMs ?: JSONObject.NULL)
                put("usage", record.usage?.let(::encodeUsage) ?: JSONObject.NULL)
            })
        }
    }.toString()

    fun decode(raw: String): List<SiUsageRecord> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                SiUsageRecord(
                    id = UUID.fromString(item.getString("id")),
                    startedAt = item.getLong("startedAt"),
                    finishedAt = if (item.isNull("finishedAt")) null else item.getLong("finishedAt"),
                    feature = SiFeature.valueOf(item.getString("feature")),
                    providerId = SiProviderId.fromId(item.getString("providerId"))
                        ?: throw SiConfigurationException("未知 SI 服务商"),
                    model = item.getString("model"),
                    status = SiUsageStatus.valueOf(item.getString("status")),
                    latencyMs = if (item.isNull("latencyMs")) null else item.getLong("latencyMs"),
                    usage = item.optJSONObject("usage")?.let(::decodeUsage),
                )
            }
        }.getOrElse { throw SiConfigurationException("SI 用量记录损坏", it.cause) }
    }

    private fun encodeUsage(usage: SiUsage): JSONObject = JSONObject().apply {
        put("inputTokens", usage.inputTokens ?: JSONObject.NULL)
        put("outputTokens", usage.outputTokens ?: JSONObject.NULL)
        put("cachedInputTokens", usage.cachedInputTokens ?: JSONObject.NULL)
        put("cacheWriteTokens", usage.cacheWriteTokens ?: JSONObject.NULL)
        put("reasoningTokens", usage.reasoningTokens ?: JSONObject.NULL)
        put("searchRequests", usage.searchRequests ?: JSONObject.NULL)
        put("fetchRequests", usage.fetchRequests ?: JSONObject.NULL)
        put("totalTokens", usage.totalTokens ?: JSONObject.NULL)
        put("independentSearchRequests", usage.independentSearchRequests)
        put("toolCallsStarted", usage.toolCallsStarted)
        put("toolCallsFailed", usage.toolCallsFailed)
        put("returnedSources", usage.returnedSources)
        put("citedSources", usage.citedSources)
    }

    private fun decodeUsage(json: JSONObject): SiUsage = SiUsage(
        inputTokens = json.longOrNull("inputTokens"),
        outputTokens = json.longOrNull("outputTokens"),
        cachedInputTokens = json.longOrNull("cachedInputTokens"),
        cacheWriteTokens = json.longOrNull("cacheWriteTokens"),
        reasoningTokens = json.longOrNull("reasoningTokens"),
        searchRequests = json.longOrNull("searchRequests"),
        fetchRequests = json.longOrNull("fetchRequests"),
        totalTokens = json.longOrNull("totalTokens"),
        independentSearchRequests = json.longOrNull("independentSearchRequests"),
        toolCallsStarted = json.longOrNull("toolCallsStarted")?.toInt(),
        toolCallsFailed = json.longOrNull("toolCallsFailed")?.toInt(),
        returnedSources = json.longOrNull("returnedSources")?.toInt(),
        citedSources = json.longOrNull("citedSources")?.toInt(),
    )

    private fun JSONObject.longOrNull(key: String): Long? =
        if (has(key) && !isNull(key)) optLong(key) else null
}
