package com.kpoplibrary.si

object SiPromptBuilder {
    const val TEST_SYSTEM_PROMPT = "You are a connectivity test. Reply with OK only."
    const val TEST_USER_PROMPT = "Reply with OK."

    const val TEST_MAX_OUTPUT_TOKENS = 32
    const val NEWS_MAX_OUTPUT_TOKENS = 600
    const val CHAT_MAX_OUTPUT_TOKENS = 500
    const val REQUEST_TIMEOUT_MS = 60_000L
    const val MAX_QUESTION_LENGTH = 200

    /** 资讯分类固定为四项，解析与提示词共用。 */
    val NEWS_CATEGORIES: List<String> = listOf("回归/发行", "官宣/活动", "热点", "传闻")

    const val NEWS_SYSTEM_PROMPT = """你是 K-pop 资讯编辑。只汇总近 7 天的 K-pop 要闻，必须使用搜索结果核实。
严格按以下格式输出，不要输出其它说明文字：
## 回归/发行
- 标题：详情（YYYY-MM-DD）｜来源：来源名称
## 官宣/活动
- 标题：详情（YYYY-MM-DD）｜来源：来源名称
## 热点
- 标题：详情（YYYY-MM-DD）｜来源：来源名称
## 传闻
- 标题：详情（YYYY-MM-DD）｜来源：来源名称
每条必须附来源与日期；无法证实的内容必须放入「传闻」分类并标注「未证实」，不得编造。"""

    const val NEWS_USER_PROMPT = "汇总近 7 天 K-pop 回归/发行、官宣/活动、热点与传闻"

    const val CHAT_SYSTEM_PROMPT =
        "你是 K-pop 资讯助手。请用简体中文回答，优先使用搜索结果核实信息，无法确认时说明不确定，不得编造。"

    const val LOCAL_DATA_DISCLAIMER = "以下为本地资料，可能不完整或过时，请以搜索结果为准。"

    fun testConnection(): Pair<String, String> = TEST_SYSTEM_PROMPT to TEST_USER_PROMPT

    fun news(): Pair<String, String> = NEWS_SYSTEM_PROMPT to NEWS_USER_PROMPT

    fun chat(question: String, artistContext: String? = null): Pair<String, String> {
        val system = if (artistContext.isNullOrBlank()) {
            CHAT_SYSTEM_PROMPT
        } else {
            "$CHAT_SYSTEM_PROMPT\n$LOCAL_DATA_DISCLAIMER\n$artistContext"
        }
        return system to question
    }
}
