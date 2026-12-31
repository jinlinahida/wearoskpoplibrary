package com.kpoplibrary.data

import android.app.Application
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger

class LibraryRoomTestApplication : Application()

@RunWith(RobolectricTestRunner::class)
@Config(application = LibraryRoomTestApplication::class, sdk = [34])
class LibraryReliabilityRoomTest {
    private lateinit var app: Application
    private lateinit var db: LibraryDatabase
    private lateinit var dao: LibraryDao
    private lateinit var manager: DatabaseTransferManager

    @Before
    fun openDatabase() {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, LibraryDatabase::class.java)
            .allowMainThreadQueries().build()
        dao = db.libraryDao()
        manager = DatabaseTransferManager(app, db)
    }

    @After
    fun closeDatabase() = db.close()

    private fun sample(): DatabaseSnapshot {
        val bundled = DatabaseSeedLoader.loadSnapshot(app.assets)
        val artists = bundled.artists.filter { it.id == 1L || it.id == 2L }
        return bundled.copy(
            artists = artists,
            albums = emptyList(),
            timelineEvents = emptyList(),
            artistAliases = emptyList(),
            tags = emptyList(),
            artistTags = emptyList()
        )
    }

    private suspend fun install(snapshot: DatabaseSnapshot) {
        assertEquals(DatabaseImportResult.Applied, manager.apply(manager.preview(snapshot), false))
    }

    @Test
    fun biasRequiresExistingArtistOrGroupFavoriteAndConfirmedRemoval() = runBlocking {
        val repo = LibraryRepository(dao)
        suspend fun state(type: String) = repo.favoriteState(1, type).first()
        repo.setBias(1, "artist", true)
        assertEquals(FavoriteState.NONE, state("artist"))
        for (type in listOf("company", "group", "artist")) repo.setFavorite(1, type, true)
        val original = dao.allFavorites()
        repo.setBias(1, "artist", true)
        repo.setBias(1, "company", true)
        assertEquals(FavoriteState.BIAS, state("artist"))
        assertEquals(FavoriteState.FAVORITE, state("company"))
        assertEquals(FavoriteState.FAVORITE, state("group"))
        repo.setBias(1, "group", true)
        repo.setFavorite(1, "artist", true)
        repo.setFavorite(1, "artist", false)
        assertEquals(original.map { it.copy(isBias = it.targetType != "company") }, dao.allFavorites())
        repo.setBias(1, "artist", false)
        assertEquals(original.last(), dao.favorite(1, "artist").first())
        assertEquals(FavoriteState.BIAS, state("group"))
        repo.setFavorite(1, "group", false, confirmedBias = true)
        assertEquals(FavoriteState.NONE, state("group"))
        repo.setFavorite(1, "group", true)
        assertEquals(FavoriteState.FAVORITE, state("group"))
        repo.setFavorite(1, "artist", false)
        assertEquals(FavoriteState.NONE, state("artist"))
    }

    @Test
    fun filteredFavoritesAndLeapDayEventsKeepMultipleBiasesFirstWithinEachCategory() = runBlocking {
        val sample = sample()
        val repo = LibraryRepository(dao)
        val ids = (1L..4L)
        dao.insertGroups(ids.map { id ->
            sample.groups.first().copy(id = id, name = "Group $id", debutDate = "2020-02-29",
                type = if (id == 4L) GroupType.BOY else GroupType.GIRL)
        })
        dao.insertArtists(ids.map { id ->
            sample.artists.first().copy(id = id, name = "Artist $id", groupId = id, birthday = "2000-02-29")
        })
        for (type in listOf("artist", "group")) {
            for (id in 2L..4L) {
                repo.setFavorite(id, type, true)
                repo.setBias(id, type, id > 2)
            }
        }
        val visible = repo.favorites(kind = "GIRL").first()
        assertEquals(4, visible.size)
        assertEquals(setOf("artist", "group"), visible.filter { it.isBias }.map { it.targetType }.toSet())
        assertTrue(visible.all { it.isBias == (it.targetId == 3L) && it.targetId != 4L })
        assertEquals(4, repo.favorites().first().count { it.isBias })
        val date = LocalDate.of(2026, 2, 28)
        val birthdays = repo.todayBirthdays(date, "GIRL").first()
        val debuts = repo.todayDebuts(date, "GIRL").first()
        assertEquals(listOf(3L, 2L, 1L), birthdays.map { it.id })
        assertEquals(listOf(3L, 2L, 1L), debuts.map { it.id })
        assertEquals(listOf(true, false, false), birthdays.map { it.isBias })
        assertEquals(listOf(true, false, false), debuts.map { it.isBias })
        assertTrue(birthdays.first().isFavorite && birthdays.first().isLeapDaySpecial)
        assertTrue(debuts.first().isFavorite && debuts.first().isLeapDaySpecial)
    }

    @Test
    fun swappedIdsKeepFavoritesAndPhotosAttachedToTheirIdentity() = runBlocking {
        val before = sample()
        install(before)
        val original = listOf(
            Favorite(targetId = 1, targetType = "artist", createdTime = 40, isBias = true),
            Favorite(targetId = 2, targetType = "artist", createdTime = 50)
        )
        original.forEach { dao.insertFavorite(it) }
        val swapped = before.copy(artists = before.artists.map { it.copy(id = 3 - it.id) })
        val preview = manager.preview(swapped)
        assertEquals(listOf(2L, 1L), preview.decisions.map { it.newId })
        assertEquals(DatabaseImportResult.Applied, manager.apply(preview, false))
        assertEquals(listOf(2L, 1L), dao.allFavorites().map { it.targetId })
        assertEquals(listOf(40L, 50L), dao.allFavorites().map { it.createdTime })
        assertEquals(listOf(true, false), dao.allFavorites().map { it.isBias })

        ImageAssetManager.init(app.assets)
        val identities = swapped.identities()
        val jiwoo = swapped.artists.single { it.id == 2L }
        val carmen = swapped.artists.single { it.id == 1L }
        assertEquals("Jiwoo", jiwoo.name)
        assertTrue(ImageAssetManager.imagesFor(app.assets, jiwoo.identity(), identities)
            .any { it.endsWith("/1_1.webp") })
        assertTrue(ImageAssetManager.imagesFor(app.assets, carmen.identity(), identities).isEmpty())
    }

    @Test
    fun stalePreviewAndFailedFavoriteInsertDoNotReplaceData() = runBlocking {
        val before = sample()
        install(before)
        dao.insertFavorite(Favorite(targetId = 1, targetType = "artist", createdTime = 40))
        val target = before.copy(artists = before.artists.map { it.copy(id = 3 - it.id) })
        val stale = manager.preview(target)
        dao.insertFavorite(Favorite(targetId = 2, targetType = "artist", createdTime = 50))
        val refreshed = manager.apply(stale, false) as DatabaseImportResult.Changed
        assertEquals(2, refreshed.preview.decisions.size)
        dao.setBias(1, "artist", true)
        val promoted = manager.apply(refreshed.preview, false) as DatabaseImportResult.Changed
        assertTrue(promoted.preview.decisions.first().favorite.isBias)

        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_favorite BEFORE INSERT ON favorites BEGIN SELECT RAISE(ABORT, 'test'); END"
        )
        try {
            manager.apply(promoted.preview, false)
            fail("Expected write failure")
        } catch (_: android.database.sqlite.SQLiteException) {
            assertEquals(before.artists.sortedBy { it.id }, dao.allArtists())
            assertEquals(listOf(1L, 2L), dao.allFavorites().map { it.targetId })
            assertTrue(dao.allFavorites().first().isBias)
            assertEquals(LibrarySource(custom = true), dao.librarySource())
        }
    }

    @Test
    fun searchFiltersBeforeLimitAndPreservesUnassignedArtistsInAllMode() = runBlocking {
        val sample = sample()
        val group = sample.groups.first()
        val artist = sample.artists.first()
        dao.insertGroups(listOf(group.copy(id = 501, type = GroupType.BOY), group.copy(id = 502, type = GroupType.GIRL)))
        dao.insertArtists((1..30).map { artist.copy(id = it.toLong(), name = "Match $it", groupId = 501) } +
            artist.copy(id = 31, name = "Match Girl", groupId = 502) +
            artist.copy(id = 32, name = "Match Solo", groupId = null))
        val repo = LibraryRepository(dao)
        assertEquals(listOf(31L), repo.search("Match", "GIRL").artists.first().map { it.id })
        assertEquals(30, repo.search("Match", "BOY").artists.first().size)
        assertEquals(listOf(32L), repo.search("Match Solo").artists.first().map { it.id })
        assertTrue(repo.search("Match Solo", "GIRL").artists.first().isEmpty())
        dao.insertFavorite(Favorite(targetId = 1, targetType = "artist", createdTime = 1))
        dao.insertFavorite(Favorite(targetId = 31, targetType = "artist", createdTime = 2))
        assertEquals(listOf(31L), repo.favorites("artist", "GIRL").first().map { it.targetId })
        assertEquals(2, repo.favorites("artist").first().size)
        assertEquals(1, dao.groupCount("GIRL"))
        assertEquals(1, dao.artistCount("GIRL"))
        assertEquals(31L, dao.artistAtOffset(0, "GIRL")?.id)
    }

    @Test
    fun repositorySearchEscapesEveryNameAndAlias() = runBlocking {
        val sample = sample()
        val artist = sample.artists.first()
        val group = sample.groups.first()
        val company = sample.companies.first()
        dao.insertCompanies(listOf(company.copy(name = "Company!%_"), company.copy(id = -1, name = "AXB")))
        dao.insertGroups(listOf(group.copy(name = "A_B", koreanName = "그룹%B")))
        dao.insertArtists(listOf(
            artist.copy(name = "A_B", koreanName = "한글!B", chineseName = "中文%B"),
            artist.copy(id = -1, name = "AXB", koreanName = "", chineseName = null)
        ))
        dao.insertArtistAliases(listOf(
            ArtistAlias(artistId = artist.id, name = "A_B alias!%_\\'", kind = "FAN_TRANSLIT")
        ))
        val repository = LibraryRepository(dao)
        for (query in listOf("A_B", "%", "_", "!", "한글!B", "中文%B", "!%_\\'", "a_b")) {
            assertEquals(query, listOf(artist.id), repository.search(query).artists.first().map { it.id })
        }
        assertEquals(listOf(group.id), repository.search("_").groups.first().map { it.id })
        assertEquals(listOf(group.id), repository.search("그룹%").groups.first().map { it.id })
        assertEquals(listOf(company.id), repository.search("!%_").companies.first().map { it.id })
        assertTrue(repository.search("\\").companies.first().isEmpty())
    }

    @Test
    fun bundledUpgradeWaitsForConfirmationBeforeMovingFavorites() = runBlocking {
        val before = sample()
        val old = before.copy(
            databaseInfo = before.databaseInfo.copy(databaseVersion = before.databaseInfo.databaseVersion - 1),
            artists = before.artists.map { it.copy(id = 3 - it.id) }
        )
        install(old)
        dao.saveLibrarySource(LibrarySource(custom = false))
        dao.insertFavorite(Favorite(targetId = 2, targetType = "artist", createdTime = 10))
        val update = checkNotNull(manager.syncBundledSeedIfNeeded())
        assertEquals(FavoriteTransferAction.MOVE, update.decisions.single().action)
        assertEquals(old.databaseInfo, dao.databaseInfoValue())
        assertEquals(2L, dao.allFavorites().single().targetId)
        assertEquals(DatabaseImportResult.Applied, manager.apply(update, false))
        assertEquals(1L, dao.allFavorites().single().targetId)
        assertEquals(LibrarySource(custom = false), dao.librarySource())
    }

    @Test
    fun version31BundledUpgradeAddsTimelinesAndKeepsFavorites() = runBlocking {
        val bundled = DatabaseSeedLoader.loadSnapshot(app.assets)
        val original = bundled.copy(
            databaseInfo = bundled.databaseInfo.copy(databaseVersion = 31),
            timelineEvents = bundled.timelineEvents.filter {
                (it.ownerType == "GROUP" && it.ownerId in setOf(1L, 4L)) ||
                    (it.ownerType == "ARTIST" && it.ownerId in setOf(1L, 13L))
            }.filter { it.category == "出道" }
        )
        install(original)
        dao.saveLibrarySource(LibrarySource(custom = false))
        dao.insertFavorite(Favorite(targetId = 9, targetType = "artist", createdTime = 10, isBias = true))
        val favoritesBefore = dao.allFavorites()
        val repo = LibraryRepository(dao)
        assertTrue(repo.timelineEvents("ARTIST", 9).first().isEmpty())

        assertNull(manager.syncBundledSeedIfNeeded())
        assertEquals(bundled.databaseInfo, dao.databaseInfoValue())
        assertEquals(favoritesBefore, dao.allFavorites())
        for ((type, id) in listOf("GROUP" to 1L, "GROUP" to 4L, "GROUP" to 3L, "ARTIST" to 9L)) {
            val expected = bundled.timelineEvents.filter { it.ownerType == type && it.ownerId == id }
            val stored = repo.timelineEvents(type, id).first().map { it.copy(id = 0) }
            assertTrue(expected.isNotEmpty())
            assertEquals(expected, stored)
        }
    }

    @Test
    fun version32UpgradePopulatesFormerlyEmptyProfiles() = runBlocking {
        val bundled = DatabaseSeedLoader.loadSnapshot(app.assets)
        val artistId = 45L
        val groupId = 9L
        val original = bundled.copy(
            databaseInfo = bundled.databaseInfo.copy(databaseVersion = 32),
            timelineEvents = bundled.timelineEvents.filterNot {
                (it.ownerType == "ARTIST" && it.ownerId == artistId) ||
                    (it.ownerType == "GROUP" && it.ownerId == groupId)
            },
        )
        install(original)
        dao.saveLibrarySource(LibrarySource(custom = false))
        dao.insertFavorite(Favorite(targetId = artistId, targetType = "artist", createdTime = 10, isBias = true))
        val favoritesBefore = dao.allFavorites()
        assertTrue(dao.timelineEvents("ARTIST", artistId).first().isEmpty())
        assertTrue(dao.timelineEvents("GROUP", groupId).first().isEmpty())

        assertNull(manager.syncBundledSeedIfNeeded())
        assertEquals(bundled.databaseInfo, dao.databaseInfoValue())
        assertEquals(favoritesBefore, dao.allFavorites())
        assertEquals(bundled.timelineEvents.size, dao.allTimelineEvents().size)
        assertTrue(dao.timelineEvents("ARTIST", artistId).first().any { it.category == "个人作品" })
        assertTrue(dao.timelineEvents("GROUP", groupId).first().any { it.category == "巡演" })
    }

    @Test
    fun expandedBundledJsonFitsFileImportLimit() = runBlocking {
        val file = File.createTempFile("bundled-kpop-", ".json", app.cacheDir)
        try {
            app.assets.open("kpop_data.json").use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            val snapshot = manager.readAndValidate(Uri.fromFile(file))
            assertEquals(DatabaseSeedLoader.version(app.assets), snapshot.databaseInfo.databaseVersion)
            assertTrue(snapshot.timelineEvents.count { it.ownerType == "ARTIST" } >= snapshot.artists.size)
        } finally {
            file.delete()
        }
    }

    @Test
    fun versionFiveCustomDatabaseKeepsItsSourceAndFavorites() = checkMigration(5)

    @Test
    fun versionSixFavoritesStartAsOrdinaryAndPersistBiasAfterReopen() = checkMigration(6)

    @Test
    fun versionSevenMigratesToFandomNameSlots() = checkMigration(7)

    @Test
    fun versionEightMigratesToProfileFieldsAndTimeline() = checkMigration(8)

    @Test
    fun versionNineMigratesToAlbums() = checkMigration(9)

    private fun checkMigration(version: Int) = runBlocking {
        val schema = sequenceOf("schemas", "app/schemas").map {
            java.io.File(it, "com.kpoplibrary.data.LibraryDatabase/$version.json")
        }.first { it.exists() }
        val oldSchema = org.json.JSONObject(schema.readText()).getJSONObject("database")
        val file = app.getDatabasePath("migration-$version.db")
        file.parentFile?.mkdirs()
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file, null).use { legacy ->
            val entities = oldSchema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val table = entities.getJSONObject(i)
                val name = table.getString("tableName")
                legacy.execSQL(table.getString("createSql").replace("\${TABLE_NAME}", name))
                val indices = table.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) {
                    legacy.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", name))
                }
            }
            legacy.execSQL("INSERT INTO database_info VALUES (1, 1, '2026-01-01')")
            legacy.execSQL("INSERT INTO favorites (id, targetId, targetType, createdTime) VALUES (1, 8, 'artist', 123)")
            legacy.execSQL("INSERT INTO favorites (id, targetId, targetType, createdTime) VALUES (2, 8, 'group', 234)")
            legacy.execSQL("INSERT INTO favorites (id, targetId, targetType, createdTime) VALUES (3, 8, 'company', 345)")
            if (version >= 6) legacy.execSQL("INSERT INTO library_source VALUES (1, 1)")
            legacy.version = version
        }
        app.getSharedPreferences("database_settings", Application.MODE_PRIVATE).edit()
            .putBoolean("custom_database", version == 5).commit()
        val expected = listOf(Favorite(1, 8, "artist", 123), Favorite(2, 8, "group", 234), Favorite(3, 8, "company", 345))
        val migrated = LibraryDatabase.open(app, file.name)
        try {
            assertNull(DatabaseTransferManager(app, migrated).syncBundledSeedIfNeeded())
            assertEquals(LibrarySource(custom = true), migrated.libraryDao().librarySource())
            assertEquals(1, migrated.libraryDao().databaseInfoValue()?.databaseVersion)
            assertEquals(expected, migrated.libraryDao().allFavorites())
            migrated.libraryDao().setBias(8, "artist", true)
            if (version == 7) {
                migrated.libraryDao().insertGroups(listOf(
                    Group(1, "Group", "그룹", GroupType.GIRL, 1, "2026-01-01", "6",
                        representativeWorks = listOf("Song"), description = "Desc",
                        fandomName1 = "S2U", fandomName2 = "哈啾")
                ))
                assertEquals("S2U/哈啾", migrated.libraryDao().allGroups().single().fandomDisplayName)
            }
        } finally {
            migrated.close()
        }
        val reopened = LibraryDatabase.open(app, file.name)
        try {
            assertEquals(expected.map { it.copy(isBias = it.targetType == "artist") }, reopened.libraryDao().allFavorites())
        } finally {
            reopened.close()
        }
    }

    @Test
    fun repositorySearchMatchesFandomNameSlots() = runBlocking {
        val sample = sample()
        val group = sample.groups.first()
        val artist = sample.artists.first()
        dao.insertGroups(listOf(
            group.copy(id = 601, name = "Hearts2Hearts", koreanName = "하츠투하츠",
                fandomName1 = "S2U", fandomName2 = "哈啾")
        ))
        dao.insertArtists(listOf(
            artist.copy(id = 601, name = "Solo", groupId = null, fandomName1 = "ARMY", fandomName2 = "阿米")
        ))
        val repo = LibraryRepository(dao)
        assertEquals(listOf(601L), repo.search("S2U").groups.first().map { it.id })
        assertEquals(listOf(601L), repo.search("哈啾").groups.first().map { it.id })
        assertEquals(listOf(601L), repo.search("S2U", "GIRL").groups.first().map { it.id })
        assertTrue(repo.search("S2U", "BOY").groups.first().isEmpty())
        assertEquals(listOf(601L), repo.search("ARMY").artists.first().map { it.id })
        assertEquals(listOf(601L), repo.search("阿米").artists.first().map { it.id })
    }

    @Test
    fun startupFailureRetriesAndCanReuseOldData() = runBlocking {
        val attempts = AtomicInteger()
        val startup = LibraryStartup(app, { db }) {
            when (attempts.incrementAndGet()) {
                2 -> install(sample())
                else -> error("Simulated seed failure")
            }
            null
        }
        startup.start()
        withTimeout(15_000) { startup.state.first { it is LibraryStartupState.Unavailable } }
        startup.start()
        withTimeout(15_000) { startup.state.first { it == LibraryStartupState.Ready() } }
        startup.start()
        withTimeout(15_000) {
            startup.state.first { it == LibraryStartupState.Ready(updateFailed = true) }
        }
        assertNotNull(dao.databaseInfoValue())
        assertEquals(3, attempts.get())
    }
}
