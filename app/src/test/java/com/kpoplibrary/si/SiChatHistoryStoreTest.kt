package com.kpoplibrary.si

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.kpoplibrary.data.LibraryRoomTestApplication
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = LibraryRoomTestApplication::class, sdk = [34])
class SiChatHistoryStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val file get() = File(folder.root, "si_chat_history.preferences_pb")
    private val cipher = testHistoryCipher()
    private var scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val chatId = UUID.randomUUID()

    private fun store(key: SiTextCipher = cipher): SiChatHistoryStore {
        val preferences = PreferenceDataStoreFactory.create(scope = scope) { file }
        return SiChatHistoryStore(preferences, key)
    }

    private suspend fun reopen(key: SiTextCipher = cipher): SiChatHistoryStore {
        scope.coroutineContext.job.cancelAndJoin()
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        return store(key)
    }

    @After
    fun close() = runBlocking { scope.coroutineContext.job.cancelAndJoin() }

    private fun turn(number: Long, chat: UUID = chatId) = SiHistoryTurn(
        chatId = chat, turnId = number, savedAt = 1000L + number,
        artistId = null, artistName = null, question = "私密问题-$number", answer = "ANSWER-$number",
        finishReason = SiFinishReason.STOP, citations = emptyList(),
    )

    @Test
    fun reopeningTheFileRecoversOnlyDisplayFieldsAndTheFileContainsNoPlaintext() = runBlocking {
        val store = store()
        val citation = SiCitation("https://example.org/song", "歌曲来源", snippet = "原始搜索结果")
        val record = turn(1).copy(
            artistId = 7, artistName = "Artist-S", citations = listOf(citation),
            finishReason = SiFinishReason.LENGTH, answer = "ANSWER-1\n🎵 这是完整的第二段。",
        )
        store.save(record)
        val disk = file.readText(Charsets.UTF_8)
        listOf("私密问题", "ANSWER-1", "Artist-S", "example.org", "歌曲来源", chatId.toString()).forEach {
            assertFalse(disk.contains(it))
        }
        assertTrue(disk.contains("enc:v1:"))
        assertFalse(record.toString().contains(record.question))
        val opened = reopen()
        val saved = opened.chats(null).first().single().turns.single()
        assertEquals(record.copy(citations = listOf(citation.copy(snippet = null))), saved)
    }

    @Test
    fun newestChatFirstAndRegenerationReplacesOnlyItsOwnTurn() = runBlocking {
        val other = UUID.randomUUID()
        val store = store()
        store.save(turn(1))
        store.save(turn(2))
        store.save(turn(1, other))
        assertEquals(listOf(other, chatId), store.chats(null).first().map { it.id })
        store.save(turn(2).copy(answer = "重新生成"))
        val chats = store.chats(null).first()
        assertEquals(listOf(chatId, other), chats.map { it.id })
        assertEquals(listOf("ANSWER-1", "重新生成"), chats.first().turns.map { it.answer })
        store.delete(chatId)
        store.save(turn(3))
        assertEquals(listOf(turn(3)), store.chats(null).first().first().turns)
        store.clear(null)
        assertTrue(reopen().chats(null).first().isEmpty())
    }

    @Test
    fun artistClearIsScopedAndEmptyAndFilteredRepliesAreExcluded() = runBlocking {
        val store = store()
        val artistA = turn(1, UUID.randomUUID()).copy(artistId = 7, artistName = "A")
        val artistB = turn(1, UUID.randomUUID()).copy(artistId = 8, artistName = "B")
        store.save(turn(1))
        store.save(artistA)
        store.save(artistB)
        store.save(turn(2).copy(answer = "  "))
        store.save(turn(3).copy(finishReason = SiFinishReason.CONTENT_FILTER))
        assertEquals(listOf(artistA), store.chats(7).first().single().turns)
        store.clear(7)
        assertTrue(store.chats(7).first().isEmpty())
        assertEquals(listOf(artistB, turn(1)), reopen().chats(null).first().flatMap { it.turns })
    }

    @Test
    fun keyLossNeverOverwritesTheOldCiphertextAndExplicitClearStillWorks() = runBlocking {
        store().save(turn(1))
        val before = file.readBytes()
        val lost = reopen(testHistoryCipher())
        assertTrue(runCatching { lost.chats(null).first() }.isFailure)
        assertTrue(runCatching { lost.save(turn(2)) }.isFailure)
        assertTrue(before.contentEquals(file.readBytes()))
        assertEquals(turn(1), reopen().chats(null).first().single().turns.single())
        val unavailable = reopen(SiTextCipher { error("Keystore unavailable") })
        unavailable.clear(null)
        assertTrue(runCatching { unavailable.save(turn(2)) }.isFailure)
        assertTrue(reopen().chats(null).first().isEmpty())
    }

    @Test
    fun byteLimitKeepsWholeTurnsAndASingleOversizeWriteCannotEraseTheArchive() = runBlocking {
        val store = store()
        val text = "星".repeat(180_000)
        val latest = turn(2).copy(answer = text)
        store.save(turn(1).copy(answer = text))
        store.save(latest)
        assertEquals(listOf(latest), store.chats(null).first().single().turns)
        assertTrue(runCatching { store.save(turn(3).copy(answer = text + text)) }.isFailure)
        assertEquals(listOf(latest), reopen().chats(null).first().single().turns)
    }

    @Test
    fun retainedRoundsAreBoundedAndConcurrentWritersDoNotLoseEachOther() = runBlocking {
        val store = store()
        for (n in 1L..SiChatHistoryStore.MAX_TURNS + 1L) store.save(turn(n))
        val turns = store.chats(null).first().single().turns
        assertEquals(SiChatHistoryStore.MAX_TURNS, turns.size)
        assertEquals(2L, turns.first().turnId)
        store.clear(null)
        val ids = List(4) { UUID.randomUUID() }
        ids.map { launch { store.save(turn(1, it)) } }.forEach { it.join() }
        assertEquals(ids.toSet(), store.chats(null).first().map { it.id }.toSet())
    }
}
