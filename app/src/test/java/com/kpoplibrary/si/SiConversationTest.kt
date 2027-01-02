package com.kpoplibrary.si

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SiConversationTest {
    private val profileId = UUID.randomUUID()
    private val profile = SiProfile(
        id = profileId,
        providerId = SiProviderId.CLAUDE,
        protocol = SiProtocol.ANTHROPIC_MESSAGES,
        baseUrl = "https://api.anthropic.com",
        model = "claude-sonnet-5-5",
        encryptedApiKey = "enc:v1:iv:cipher",
        createdAt = 1L,
        updatedAt = 1L,
    )
    private val conversation = SiConversation(
        profileId = profileId,
        protocol = SiProtocol.ANTHROPIC_MESSAGES,
        model = "claude-sonnet-5-5",
    )

    @Test
    fun `keeps at most five turns and drops the oldest`() {
        var current = conversation
        repeat(7) { index ->
            current = current.withTurn(turn("Q$index", "A$index"))
        }

        assertEquals(SiConversation.MAX_TURNS, current.turns.size)
        assertEquals("Q2", current.turns.first().question)
        assertEquals("Q6", current.turns.last().question)
    }

    @Test
    fun `drops oldest turns when total characters exceed the limit`() {
        val longAnswer = "x".repeat(SiConversation.MAX_HISTORY_CHARS / 2 - 10)
        val current = conversation
            .withTurn(turn("Q1", longAnswer))
            .withTurn(turn("Q2", longAnswer))
            .withTurn(turn("Q3", longAnswer))

        assertEquals(2, current.turns.size)
        assertEquals("Q2", current.turns.first().question)
        assertTrue(current.turns.sumOf { it.question.length + it.answer.length } <= SiConversation.MAX_HISTORY_CHARS)
    }

    @Test
    fun `history is only valid for the same profile protocol and model`() {
        val current = conversation.withTurn(turn("Q", "A"))

        assertTrue(current.matches(profile, "claude-sonnet-5-5"))
        assertEquals(1, current.historyFor(profile, "claude-sonnet-5-5").size)
        assertFalse(current.matches(profile, "other-model"))
        assertTrue(current.historyFor(profile, "other-model").isEmpty())
    }

    @Test
    fun `native state from another profile is downgraded to plain text`() {
        val foreign = SiNativeState(
            protocol = SiProtocol.OPENAI_RESPONSES,
            profileId = UUID.randomUUID(),
            payload = "[]",
        )
        val current = conversation.withTurn(turn("Q", "A", foreign))

        val history = current.historyFor(profile, "claude-sonnet-5-5")

        assertEquals(1, history.size)
        assertEquals(null, history.single().nativeState)
        assertEquals("A", history.single().answer)
    }

    @Test
    fun `a plain follow up retains the previous search answer without its tool state`() {
        val native = SiNativeState(profile.protocol, profileId, """[{"type":"server_tool_use"}]""")
        val searched = turn("查消息", "有一张新专辑", native).copy(searchEnabled = true)
        val ordinary = turn("聊聊吧", "你好", native)
        val current = conversation.withTurn(searched).withTurn(ordinary)

        val history = current.historyFor(profile, conversation.model)
        assertEquals(searched.answer, history.first().answer)
        assertNull(history.first().nativeState)
        assertEquals(native, history.last().nativeState)
        assertEquals(native, current.historyFor(profile, conversation.model, enableSearch = true).first().nativeState)
    }

    @Test
    fun `recent questions returns the last three`() {
        var current = conversation
        repeat(5) { index -> current = current.withTurn(turn("Q$index", "A$index")) }

        assertEquals(listOf("Q2", "Q3", "Q4"), current.recentQuestions())
    }

    @Test
    fun `native state toString does not leak payload`() {
        val state = SiNativeState(
            protocol = SiProtocol.ANTHROPIC_MESSAGES,
            profileId = profileId,
            payload = "SECRET-PAYLOAD",
        )

        assertFalse(state.toString().contains("SECRET-PAYLOAD"))
        assertTrue(state.toString().contains("length=14"))
    }

    private fun turn(question: String, answer: String, nativeState: SiNativeState? = null) =
        SiTurn(question, answer, emptyList(), nativeState)
}
