package com.kpoplibrary.si

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SiNewsCacheStoreTest {
    private val store get() = SiNewsCacheStore(ApplicationProvider.getApplicationContext<Context>())

    @Test
    fun savesOnlyVerifiedStructuredFields() = runBlocking {
        val result = verifiedDigest()
        assertEquals(2, result.items.size)
        store.save(result)
        assertEquals(result, store.loadToday(newsWindow))
        val encoded = SiNewsJsonCodec.encode(result)
        assertFalse(encoded.contains("rawText"))
        assertFalse(encoded.contains("quote"))
        assertFalse(encoded.contains(tourSource.summary))
        assertEquals(result, SiNewsJsonCodec.decode(encoded))
    }

    @Test
    fun cacheExpiresOnMidnightZoneOrConfigChange() = runBlocking {
        val digest = verifiedDigest()
        store.save(digest)
        assertNull(store.loadToday(newsWindow.copy(now = Instant.parse("2026-12-13T16:00:00Z"))))
        assertNull(store.loadToday(newsWindow.copy(zone = ZoneId.of("UTC"))))
        assertNull(store.loadToday(newsWindow.copy(now = newsWindow.now.minusSeconds(1))))
        assertFalse(digest.matches(newsProfile.copy(id = UUID.randomUUID()), null))
        assertFalse(digest.matches(newsProfile.copy(model = "new"), null))
        assertFalse(digest.matches(newsProfile.copy(updatedAt = newsProfile.updatedAt + 1), null))
        assertFalse(digest.matches(newsProfile, "GIRL"))
    }

    @Test
    fun migratesVersionTwoGroupsAndReplacesLegacyKeyOnlyAfterSuccessfulSave() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val v2 = stringPreferencesKey("digest_v2")
        val v3 = stringPreferencesKey("digest_v3")
        val source = verifiedDigest()
        val legacy = JSONObject(SiNewsJsonCodec.encode(source.copy(items = source.sorted(SiNewsFeed.NEWS))))
            .put("version", 2)
        val groups = legacy.getJSONObject("groups")
        SiNewsFeed.entries.forEach { groups.getJSONObject(it.name).remove("result") }
        val discussion = groups.getJSONObject(SiNewsFeed.DISCUSSION.name)
        val empty = SiNewsJsonCodec.decode(legacy.toString())
        assertEquals(SiNewsFeedState(null, SiNewsFeedResult.NO_NEW_ITEMS), empty.groups[SiNewsFeed.DISCUSSION])
        discussion.put("failure", "搜索超时")
        context.siNewsDataStore.edit { it.remove(v3); it[v2] = legacy.toString() }
        try {
            val migrated = store.loadToday(newsWindow)!!
            assertEquals(SiNewsFeedResult.FAILED, migrated.groups[SiNewsFeed.DISCUSSION]?.result)
            assertEquals(source.sorted(SiNewsFeed.NEWS), migrated.items)
            assertFalse(store.save(migrated) { false })
            assertEquals(migrated, store.loadToday(newsWindow))
            assertTrue(store.save(migrated))
            assertEquals(migrated, store.loadToday(newsWindow))
            context.siNewsDataStore.edit { assertNull(it[v2]); it[v3] = "invalid" }
            assertNull(store.loadToday(newsWindow))
        } finally {
            context.siNewsDataStore.edit { it.remove(v2); it.remove(v3) }
        }
        Unit
    }

    @Test
    fun legacyCorruptAndFabricatedReferencesAreRejected() {
        assertThrows(Exception::class.java) { SiNewsJsonCodec.decode("{not-json") }
        assertThrows(Exception::class.java) {
            SiNewsJsonCodec.decode("""{"version":1,"rawText":"旧回归消息","items":[]}""")
        }
        val corrupted = JSONObject(SiNewsJsonCodec.encode(verifiedDigest()))
        corrupted.getJSONArray("items").getJSONObject(0).getJSONObject("latest").getJSONArray("refs").put(0, 888)
        assertThrows(Exception::class.java) { SiNewsJsonCodec.decode(corrupted.toString()) }
    }

    @Test
    fun staleWriterDoesNotOverwriteNewerDigest() = runBlocking {
        val stored = verifiedDigest(scope = "BOY")
        store.save(stored)
        store.save(verifiedDigest(scope = "GIRL")) { false }
        assertEquals(stored, store.loadToday(newsWindow))
    }

    @Test
    fun discussionAndItsSourceExpireAtTheInclusiveFortyEightHourBoundary() {
        val digest = verifiedDigest()
        val base = digest.items.last()
        val time = SiNewsTime(newsWindow.discussionStart)
        val edge = base.copy(progress = time, latest = base.latest.copy(sources =
            base.latest.sources.map { it.copy(published = time) }))
        val digestAtLimit = digest.copy(items = listOf(edge))
        assertEquals(newsWindow.now.plusMillis(1), digestAtLimit.nextExpiry())
        assertEquals(1, digestAtLimit.current(newsWindow)?.items?.size)
        assertTrue(digestAtLimit.current(newsWindow.copy(now = newsWindow.now.plusMillis(1)))!!.items.isEmpty())
    }
}
