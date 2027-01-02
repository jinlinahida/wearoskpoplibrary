package com.kpoplibrary.si

import java.util.UUID

/**
 * 服务商原生会话状态。只存在内存中，toString 不输出内容。
 */
data class SiNativeState(
    val protocol: SiProtocol,
    val profileId: UUID,
    val payload: String,
) {
    override fun toString(): String =
        "SiNativeState(protocol=$protocol, profile=$profileId, length=${payload.length})"
}

data class SiTurn(
    val question: String,
    val answer: String,
    val citations: List<SiCitation> = emptyList(),
    val nativeState: SiNativeState? = null,
    val searchEnabled: Boolean = false,
)

/**
 * 有界多轮会话：最多保留 5 轮，问题与回答总字符不超过 4000。
 * 超出时从最旧整轮丢弃，原生状态随轮次一起丢弃。
 */
data class SiConversation(
    val profileId: UUID,
    val protocol: SiProtocol,
    val model: String,
    val turns: List<SiTurn> = emptyList(),
) {
    fun withTurn(turn: SiTurn): SiConversation {
        var result = turns + turn
        while (result.size > MAX_TURNS ||
            result.sumOf { it.question.length + it.answer.length } > MAX_HISTORY_CHARS
        ) {
            result = result.drop(1)
        }
        return copy(turns = result)
    }

    fun matches(profile: SiProfile, model: String): Boolean =
        profileId == profile.id && protocol == profile.protocol && this.model == model

    /** 关闭搜索时只回传搜索轮次的文字，避免重放依赖工具定义的原生调用。 */
    fun historyFor(profile: SiProfile, model: String, enableSearch: Boolean = false): List<SiTurn> {
        if (!matches(profile, model)) return emptyList()
        return turns.map { turn ->
            val native = turn.nativeState
            val searchToolsAllowed = enableSearch || !turn.searchEnabled
            if (native != null && (!searchToolsAllowed || native.protocol != protocol || native.profileId != profileId)) {
                turn.copy(nativeState = null)
            } else {
                turn
            }
        }
    }

    fun recentQuestions(limit: Int = RECENT_QUESTIONS): List<String> =
        turns.map { it.question }.takeLast(limit)

    companion object {
        const val MAX_TURNS = 5
        const val MAX_HISTORY_CHARS = 4000
        const val RECENT_QUESTIONS = 3
    }
}
