package com.kpoplibrary.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class GreetingNamesTest {
    private val group = GreetingFavorite(false, "Group", null, null, null, null, null, null)
    private val artist = group.copy(groupName = null)

    @Test
    fun invalidSlotsAndMissingArtistsLeaveAnEmptyPool() {
        val invalid = listOf(null, "", " ", "NuLl", "暂无", "n/a", "--", "?", "{artist}",
            "http://bad", "#123", "name\nname", "ONCE 💗", "Sana ☀️", "x".repeat(100))
        for (name in invalid) {
            val values = listOf(group.copy(fandomName1 = name), artist.copy(artistName = name))
            assertEquals("input=$name", GreetingNames(), values.greetingNames())
        }
    }

    @Test
    fun allSlotsDeduplicateWithoutLosingCaseSpecialCharactersOrNumericFandoms() {
        val values = listOf(
            group.copy(fandomName1 = "  WIZ*ONE ", fandomName2 = " ST☆RLIGHT/42 ",
                fandomName3 = "L.O.Λ.E", fandomName4 = "Me U"),
            group.copy(isBias = true, fandomName1 = "wiz*one", fandomName2 = "42、Me U"),
            artist.copy(artistName = "Jiwoo", chineseName = "崔志宇"),
            artist.copy(isBias = true, artistName = " jiwoo "),
            artist.copy(artistName = "null", chineseName = "志宇")
        ).greetingNames()
        assertEquals(listOf("WIZ*ONE", "ST☆RLIGHT", "42", "L.O.Λ.E", "Me U"), values.fandoms)
        assertEquals(listOf("Jiwoo", "志宇"), values.artists)
        assertEquals(listOf("WIZ*ONE", "42", "Me U"), values.biasFandoms)
        assertEquals(listOf("Jiwoo"), values.biasArtists)
    }

    @Test
    fun specialNicknameOnlySupplementsAnExistingHearts2HeartsFandom() {
        val heart = group.copy(groupName = "Hearts2Hearts", isBias = true, fandomName1 = "S2U")
        val expected = listOf("S2U", "哈啾")
        assertEquals(expected, listOf(heart).greetingNames().biasFandoms)
        assertEquals(expected, listOf(heart.copy(fandomName2 = "哈啾")).greetingNames().fandoms)
        assertEquals(listOf("S2U"), listOf(group.copy(fandomName1 = "S2U")).greetingNames().fandoms)
        assertTrue(listOf(heart.copy(fandomName1 = null)).greetingNames().fandoms.isEmpty())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = LibraryRoomTestApplication::class, sdk = [34])
class GreetingNamesRoomTest {
    @Test
    fun batchLookupUsesFavoriteTypeBiasAndExistingFilterWithBundledNames() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val seed = DatabaseSeedLoader.loadSnapshot(app.assets)
        val hearts = seed.groups.single { it.name == "Hearts2Hearts" }
        val tws = seed.groups.single { it.name == "TWS" }
        val girl = seed.artists.first { it.groupId == hearts.id }
        val boy = seed.artists.first { it.groupId == tws.id }
        val db = Room.inMemoryDatabaseBuilder(app, LibraryDatabase::class.java).build()
        try {
            val dao = db.libraryDao()
            val repo = LibraryRepository(dao)
            dao.insertGroups(listOf(hearts, tws))
            dao.insertArtists(listOf(girl.copy(id = hearts.id, fandomName1 = "ArtistFans"), boy.copy(id = tws.id)))
            repo.setFavorite(hearts.id, "company", true)
            repo.setFavorite(-99, "group", true)
            assertEquals(GreetingNames(), repo.greetingNames(null))
            for (type in listOf("artist", "group")) {
                repo.setFavorite(hearts.id, type, true)
                repo.setFavorite(tws.id, type, true)
            }
            repo.setBias(hearts.id, "group", true)
            repo.setBias(tws.id, "artist", true)
            assertEquals(GreetingNames(listOf("S2U", "哈啾"), listOf(girl.name), listOf("S2U", "哈啾")),
                repo.greetingNames("GIRL"))
            assertEquals(GreetingNames(listOf("42"), listOf(boy.name), biasArtists = listOf(boy.name)),
                repo.greetingNames("BOY"))
            val all = repo.greetingNames(null)
            assertEquals(setOf("S2U", "哈啾", "42"), all.fandoms.toSet())
            assertEquals(setOf(girl.name, boy.name), all.artists.toSet())
        } finally {
            db.close()
        }
    }
}
