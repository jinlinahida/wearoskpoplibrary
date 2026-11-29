package com.kpoplibrary.si

object SiPromptBuilder {
    const val TEST_SYSTEM_PROMPT = "You are a connectivity test. Reply with OK only."
    const val TEST_USER_PROMPT = "Reply with OK."

    fun testConnection(): Pair<String, String> = TEST_SYSTEM_PROMPT to TEST_USER_PROMPT
}
