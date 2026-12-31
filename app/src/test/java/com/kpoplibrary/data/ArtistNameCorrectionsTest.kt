package com.kpoplibrary.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = LibraryRoomTestApplication::class, sdk = [34])
class ArtistNameCorrectionsTest {
    private lateinit var app: Application
    private lateinit var database: LibraryDatabase
    private lateinit var manager: DatabaseTransferManager
    private val dao get() = database.libraryDao()

    @Before
    fun openDatabase() {
        app = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(app, LibraryDatabase::class.java)
            .allowMainThreadQueries().build()
        manager = DatabaseTransferManager(app, database)
    }

    @After
    fun closeDatabase() = database.close()

    private val expectedNames = mapOf(
        805L to "Yeonsu", 806L to "Seowon", 807L to "Sena", 808L to "Chaeeun", 809L to "Seungchae",
        822L to "Insooni", 823L to "Park Mi-kyung", 824L to "Shin Hyo-beom", 825L to "Lee Eun-mi",
        838L to "XUEYAO", 839L to "DIDI", 840L to "EMMA",
        841L to "MOMONA", 842L to "RINON", 843L to "AYANE", 844L to "MIU", 845L to "SUZU",
        846L to "KOKONA", 847L to "SHIZUKU", 848L to "KEIKO", 849L to "RAN", 850L to "TSUZUMI",
        851L to "COCORO",
    )

    private fun legacySnapshot(bundled: DatabaseSnapshot): DatabaseSnapshot {
        val resource = requireNotNull(javaClass.classLoader?.getResourceAsStream("artist-names-v30.json"))
        val fixture = JSONObject(resource.bufferedReader().use { it.readText() })
        val rows = fixture.getJSONArray("artists")
        val previous = (0 until rows.length()).associate { index ->
            val row = rows.getJSONObject(index)
            row.getLong("id") to row
        }
        assertEquals(expectedNames.keys, previous.keys)
        val artists = bundled.artists.filter { it.id in previous || it.id == 1L }.map { artist ->
            val row = previous[artist.id] ?: return@map artist
            fun optional(key: String) = if (row.isNull(key)) "" else row.getString(key)
            artist.copy(
                name = row.getString("name"),
                koreanName = optional("koreanName"),
                birthday = optional("birthday"),
                debutDate = row.getString("debutDate"),
                groupId = row.getLong("groupId"),
                companyId = row.getLong("companyId"),
                chineseName = null,
                birthName = null,
            )
        }
        return bundled.copy(
            databaseInfo = bundled.databaseInfo.copy(databaseVersion = fixture.getInt("databaseVersion")),
            artists = artists,
            artistAliases = emptyList(),
            tags = emptyList(),
            artistTags = emptyList(),
            timelineEvents = emptyList(),
            albums = emptyList(),
        )
    }

    private suspend fun installOld(snapshot: DatabaseSnapshot, custom: Boolean) {
        assertEquals(DatabaseImportResult.Applied, manager.apply(manager.preview(snapshot), false))
        dao.saveLibrarySource(LibrarySource(custom = custom))
    }

    @Test
    fun bundledUpgradePreservesFavoritesAndNamesRemainSearchable() = runBlocking {
        val bundled = DatabaseSeedLoader.loadSnapshot(app.assets)
        assertTrue(bundled.databaseInfo.databaseVersion >= 31)
        val old = legacySnapshot(bundled)
        installOld(old, custom = false)
        expectedNames.keys.sorted().forEachIndexed { index, id ->
            dao.insertFavorite(Favorite(targetId = id, targetType = "artist", createdTime = 100L + index,
                isBias = index % 2 == 0))
        }
        dao.insertFavorite(Favorite(targetId = 1, targetType = "artist", createdTime = 10, isBias = true))
        val favoritesBefore = dao.allFavorites()

        assertNull(manager.syncBundledSeedIfNeeded())
        assertEquals(bundled.databaseInfo, dao.databaseInfoValue())
        assertEquals(favoritesBefore, dao.allFavorites())
        assertEquals(expectedNames, dao.allArtists().filter { it.id in expectedNames }.associate { it.id to it.name })

        val repo = LibraryRepository(dao)
        for ((query, id, expected) in listOf(
            Triple("Sena", 807L, "Sena"), Triple("林汭拏", 807L, "Sena"),
            Triple("세나", 807L, "Sena"), Triple("임예나", 807L, "Sena"),
            Triple("MOMONA", 841L, "MOMONA"), Triple("笠原桃奈", 841L, "MOMONA"),
            Triple("Kasahara Momona", 841L, "MOMONA"), Triple("高見文寧", 843L, "AYANE"),
            Triple("曾雪瑶", 838L, "XUEYAO"), Triple("雪瑶", 838L, "XUEYAO"),
            Triple("娣娣", 839L, "DIDI"), Triple("Insooni", 822L, "Insooni"),
        )) {
            val result = repo.search(query).artists.first().firstOrNull { it.id == id }
            assertEquals("Search for $query", expected, result?.name)
        }
        assertEquals("刘雨昕", requireNotNull(dao.artist(664).first()).name)
        assertEquals("乔一鱼", requireNotNull(dao.artist(832).first()).name)
        assertEquals("Sena", dao.members(135).first().single { it.id == 807L }.name)
        assertEquals("AYANE", repo.favorites("artist").first().single { it.targetId == 843L }.targetName)
        assertEquals("AYANE", repo.todayBirthdays(java.time.LocalDate.of(2026, 5, 15)).first()
            .single { it.id == 843L }.name)
        assertEquals("林汭拏", requireNotNull(dao.artist(807).first()).chineseName)
        assertEquals("임예나", requireNotNull(dao.artist(807).first()).birthName)
        assertEquals("高見文寧", requireNotNull(dao.artist(843).first()).birthName)

        ImageAssetManager.init(app.assets)
        val identities = dao.allArtists().map { it.identity() }
        val jiwoo = requireNotNull(dao.artist(1).first())
        assertTrue(ImageAssetManager.imagesFor(app.assets, jiwoo.identity(), identities)
            .any { it.endsWith("/1_1.webp") })
        assertTrue(ImageAssetManager.imagesFor(app.assets, requireNotNull(dao.artist(807).first()).identity(), identities)
            .isEmpty())
    }

    @Test
    fun nameCorrectionsRequireBothVerifiedBundledRecords() {
        val target = DatabaseSeedLoader.loadSnapshot(app.assets)
        val original = legacySnapshot(target)
        val expected = expectedNames.keys.associateWith { it }
        for (version in 13..30) {
            val old = original.copy(databaseInfo = original.databaseInfo.copy(databaseVersion = version))
            assertEquals(expected, trustedBundledArtistNameCorrections(old, target, LibrarySource(custom = false), false))
        }
        val next = target.copy(databaseInfo = target.databaseInfo.copy(
            databaseVersion = target.databaseInfo.databaseVersion + 1
        ))
        assertEquals(expected, trustedBundledArtistNameCorrections(target, next, LibrarySource(custom = false), false))
        assertTrue(trustedBundledArtistNameCorrections(original, target, LibrarySource(custom = true), false).isEmpty())
        assertTrue(trustedBundledArtistNameCorrections(original, target, null, false).isEmpty())
        assertTrue(trustedBundledArtistNameCorrections(original, target, LibrarySource(custom = false), true).isEmpty())
        assertTrue(trustedBundledArtistNameCorrections(original.copy(databaseInfo = original.databaseInfo.copy(databaseVersion = 12)),
            target, LibrarySource(custom = false), false).isEmpty())
        assertTrue(trustedBundledArtistNameCorrections(original, target.copy(databaseInfo = target.databaseInfo.copy(databaseVersion = 30)),
            LibrarySource(custom = false), false).isEmpty())

        fun alteredOld(change: (Artist) -> Artist) = original.copy(artists = original.artists.map {
            if (it.id == 807L) change(it) else it
        })
        for (altered in listOf(
            alteredOld { it.copy(name = "另一位艺人") },
            alteredOld { it.copy(groupId = 1) },
            alteredOld { it.copy(companyId = 1) },
            alteredOld { it.copy(birthday = "2001-01-01") },
            alteredOld { it.copy(koreanName = "다른이름") },
        )) {
            assertFalse(trustedBundledArtistNameCorrections(altered, target, LibrarySource(custom = false), false).containsKey(807))
        }
        val wrongTarget = target.copy(artists = target.artists.map {
            if (it.id == 807L) it.copy(name = "Different artist") else it
        })
        assertFalse(trustedBundledArtistNameCorrections(original, wrongTarget, LibrarySource(custom = false), false).containsKey(807))
        val changedGroup = original.copy(groups = original.groups.map {
            if (it.id == 135L) it.copy(name = "Different group") else it
        })
        assertFalse(trustedBundledArtistNameCorrections(changedGroup, target, LibrarySource(custom = false), false).containsKey(807))
        val changedCompany = target.copy(companies = target.companies.map {
            if (it.id == 71L) it.copy(name = "Different company") else it
        })
        assertFalse(trustedBundledArtistNameCorrections(original, changedCompany, LibrarySource(custom = false), false).containsKey(807))
    }

    @Test
    fun changedOrCustomSourceStillRequiresConfirmation() = runBlocking {
        val target = DatabaseSeedLoader.loadSnapshot(app.assets)
        val old = legacySnapshot(target).let { snapshot ->
            snapshot.copy(artists = snapshot.artists.map { if (it.id == 807L) it.copy(groupId = 1) else it })
        }
        installOld(old, custom = false)
        dao.insertFavorite(Favorite(targetId = 807, targetType = "artist", createdTime = 42, isBias = true))
        val pending = requireNotNull(manager.syncBundledSeedIfNeeded())
        assertEquals(FavoriteTransferAction.REMOVE_ON_CONFIRMATION, pending.decisions.single().action)
        assertEquals(old.databaseInfo, dao.databaseInfoValue())
        assertEquals("林汭拏", requireNotNull(dao.artist(807).first()).name)
        assertEquals(807L, dao.allFavorites().single().targetId)
        assertTrue(dao.allFavorites().single().isBias)

        dao.insertArtists(listOf(legacySnapshot(target).artists.single { it.id == 807L }))
        dao.saveLibrarySource(LibrarySource(custom = true))
        assertNull(manager.syncBundledSeedIfNeeded())
        val imported = manager.preview(target)
        assertEquals(FavoriteTransferAction.REMOVE_ON_CONFIRMATION, imported.decisions.single().action)
        assertNotNull(dao.favorite(807, "artist").first())
    }
}
