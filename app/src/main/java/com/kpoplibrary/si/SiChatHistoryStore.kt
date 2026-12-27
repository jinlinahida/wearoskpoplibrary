package com.kpoplibrary.si

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private val Context.siChatHistory by preferencesDataStore(name = "si_chat_history")

/** 只读回看的最小数据集。不能用它恢复服务商会话或构造下一次请求。 */
internal data class SiHistoryTurn(
    val chatId: UUID,
    val turnId: Long,
    val savedAt: Long,
    val artistId: Long?,
    val artistName: String?,
    val question: String,
    val answer: String,
    val finishReason: SiFinishReason,
    val citations: List<SiCitation>,
) {
    override fun toString() = "SiHistoryTurn(chatId=$chatId, turnId=$turnId)"
}

internal data class SiHistoryChat(val id: UUID, val turns: List<SiHistoryTurn>)

internal class SiChatHistoryStore(
    private val dataStore: DataStore<Preferences>,
    private val cipher: SiTextCipher,
) {
    constructor(context: Context, cipher: SiTextCipher = SiKeyStoreCrypto.history) :
        this(context.applicationContext.siChatHistory, cipher)

    /** 首页显示所有对话，艺人页只显示该艺人。对话按最近更新排序，内部按提问顺序回看。 */
    fun chats(artistId: Long?): Flow<List<SiHistoryChat>> = dataStore.data.map { preferences ->
        decode(preferences[HISTORY])
            .filter { artistId == null || it.artistId == artistId }
            .groupBy { it.chatId }
            .map { (id, turns) -> SiHistoryChat(id, turns.asReversed()) }
    }.flowOn(Dispatchers.IO)

    suspend fun save(turn: SiHistoryTurn) {
        if (turn.answer.isBlank() || turn.finishReason == SiFinishReason.CONTENT_FILTER) return
        // 只写新完成的一轮。重新生成替换原轮次，清空后继续提问也不会把已删除的内容写回来。
        update { old ->
            listOf(turn) + old.filterNot { it.chatId == turn.chatId && it.turnId == turn.turnId }
        }
    }

    suspend fun delete(chatId: UUID) = update { old -> old.filterNot { it.chatId == chatId } }

    suspend fun clear(artistId: Long?) {
        if (artistId == null) {
            // 密钥失效时也能由用户明确清空，其他读写失败时保留原密文。
            dataStore.edit { it.remove(HISTORY) }
        } else {
            update { old -> old.filterNot { it.artistId == artistId } }
        }
    }

    private suspend fun update(change: (List<SiHistoryTurn>) -> List<SiHistoryTurn>) {
        withContext(Dispatchers.IO) {
            dataStore.edit { preferences ->
                val turns = change(decode(preferences[HISTORY]))
                if (turns.isEmpty()) preferences.remove(HISTORY)
                else preferences[HISTORY] = cipher.encrypt(encode(turns))
            }
        }
    }

    private fun decode(value: String?): List<SiHistoryTurn> {
        if (value == null) return emptyList()
        val array = JSONArray(cipher.decrypt(value))
        return List(array.length()) { index ->
            val item = array.getJSONObject(index)
            val sources = item.getJSONArray("sources")
            SiHistoryTurn(
                chatId = UUID.fromString(item.getString("chat")),
                turnId = item.getLong("turn"),
                savedAt = item.getLong("time"),
                artistId = if (item.isNull("artist")) null else item.getLong("artist"),
                artistName = item.optString("name").ifBlank { null },
                question = item.getString("question"),
                answer = item.getString("answer"),
                finishReason = SiFinishReason.valueOf(item.getString("finish")),
                citations = List(sources.length()) { i ->
                    val source = sources.getJSONObject(i)
                    SiCitation(source.getString("url"), source.optString("title").ifBlank { null })
                },
            )
        }
    }

    private fun encode(turns: List<SiHistoryTurn>): String = buildString {
        append('[')
        var remaining = MAX_BYTES - 2
        for (turn in turns.take(MAX_TURNS)) {
            val json = JSONObject().apply {
                put("chat", turn.chatId.toString())
                put("turn", turn.turnId)
                put("time", turn.savedAt)
                put("artist", turn.artistId)
                put("name", turn.artistName)
                put("question", turn.question)
                put("answer", turn.answer)
                put("finish", turn.finishReason.name)
                put("sources", JSONArray(turn.citations.map {
                    JSONObject().put("url", it.url).put("title", it.title)
                }))
            }.toString()
            remaining -= json.toByteArray().size + 1
            if (remaining < 0) {
                // 超大单轮不能覆盖所有旧记录。正常超限时按完整轮次淘汰最早的内容。
                check(length > 1)
                break
            }
            if (length > 1) append(',')
            append(json)
        }
        append(']')
    }

    companion object {
        const val MAX_TURNS = 100
        private const val MAX_BYTES = 1024 * 1024
        private val HISTORY = stringPreferencesKey("history_v1")
    }
}
