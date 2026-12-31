package com.kpoplibrary.data

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AlbumsTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val assets = File("src/main/assets").let { if (it.exists()) it else File("app", it.path) }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun coversAreSeekableOfflineCachedAndScopedToTheMatchingAlbum() = runBlocking {
        val covers = AlbumCovers { File(assets, it).inputStream() }
        val album = Album(1841828519L, "FOCUS", "2025-10-20", AlbumType.EP, listOf("FOCUS"))
        val cover = requireNotNull(covers.load(album))
        assertEquals(128, cover.bitmap.width)
        assertEquals(128, cover.bitmap.height)
        assertSame(cover, covers.load(album))
        assertNull(covers.load(album.copy(title = "Different custom release")))
        assertNull(covers.load(album.copy(id = 42L)))
        val other = Album(6779521284L, "Lemon Tang", "2026-06-22", AlbumType.EP, listOf("Lemon Tang"))
        assertTrue(cover.rgb != requireNotNull(covers.load(other)).rgb)
    }

    @Test
    fun bundledReleaseIndexCoversEveryAlbumAndProfile() {
        val snapshot = File(assets, "kpop_data.json").inputStream().use(DatabaseSeedLoader::loadSnapshot)
        val titles = snapshot.albums.associate { it.album.id to it.album.title }
        val index = File(assets, "images/albums.tsv").readLines()
        assertEquals(titles.size, index.size)
        assertEquals(titles, index.associate { it.substringBefore('\t').toLong() to it.substringAfterLast('\t') })
        ZipFile(File(assets, "images/albums.zip")).use { zip ->
            assertEquals(titles.keys, zip.entries().asSequence().map { it.name.substringBefore('.').toLong() }.toSet())
        }

        val groups = snapshot.groups.associateBy(Group::id)
        val groupAlbums = snapshot.albums.flatMap { entry -> entry.groupIds.map { it to entry.album } }
            .groupBy({ it.first }, { it.second })
        val personal = snapshot.albums.flatMap { entry -> entry.artistIds.map { it to entry.album } }
            .groupBy({ it.first }, { it.second })
        assertEquals(groups.keys, groupAlbums.keys)
        snapshot.artists.forEach { artist ->
            val catalog = discography(
                artist, groups[artist.groupId], personal[artist.id].orEmpty(), groupAlbums[artist.groupId].orEmpty()
            )
            assertTrue("No releases for ${artist.id} ${artist.name}", catalog.releases.isNotEmpty())
        }
    }

    private val seed = """
        {
          "databaseVersion":26, "lastUpdateDate":"2026-12-24",
          "companies":[{"id":1,"name":"Label"}],
          "groups":[{"id":1,"name":"Group","koreanName":"그룹","debutDate":"2022-03-10","companyId":1,"type":"GIRL","works":["Extra","ONE, TWO"]}],
          "artists":[{"id":1,"name":"Member","koreanName":"멤버","birthday":"2000-02-05","companyId":1,"groupId":1},
                     {"id":2,"name":"Former","companyId":1,"groupId":1,"memberStatus":"FORMER","statusDate":"2024-04"},
                     {"id":3,"name":"Solo","companyId":1}],
          "albums":[
            {"id":5,"groupIds":[1],"title":"First","releaseDate":"2024-04-10","type":"EP","tracks":["One, Two","Intro","Intro"]},
            {"id":6,"groupIds":[1],"title":"New","releaseDate":"2025-09-10","type":"ALBUM","tracks":["Three"]},
            {"id":7,"groupIds":[1],"title":"Single","releaseDate":"2026-01-02","type":"SINGLE","tracks":["Four"]},
            {"id":6821845774,"artistIds":[1,3],"title":"Duet","releaseDate":"2023-12-01","type":"SINGLE","tracks":["Five、Six"]}
          ]
        }
    """.trimIndent()

    @Test
    fun importPreservesRepeatedSongTitlesAndLongIds() {
        val snapshot = DatabaseJsonCodec.decode(seed)
        assertEquals(listOf("One, Two", "Intro", "Intro"), snapshot.albums.first().album.tracks)
        assertEquals(6821845774L, snapshot.albums.last().album.id)
        assertEquals(4, snapshot.counts().albums)
        assertEquals(6, snapshot.counts().tracks)
        assertEquals(snapshot, DatabaseJsonCodec.decode(DatabaseJsonCodec.encode(snapshot)))
        val padded = seed.replace("First", "\uFEFFFirst").replace("One, Two", "One,\u200B Two")
        assertEquals(snapshot, DatabaseJsonCodec.decode(padded))
    }

    @Test
    fun rejectsBrokenAlbumsBeforeReplacingData() {
        val cases = listOf(
            seed.replace("\"id\":6", "\"id\":5"),
            seed.replace("\"artistIds\":[1,3]", "\"artistIds\":[1,1]"),
            seed.replace("\"artistIds\":[1,3]", "\"artistIds\":[1,99]"),
            seed.replace("\"artistIds\":[1,3]", "\"artistIds\":[1,\"3\"]"),
            seed.replace("\"artistIds\":[1,3]", "\"artistIds\":[]"),
            seed.replace("\"groupIds\":[1]", "\"groupIds\":[99]"),
            seed.replace("2024-04-10", "2024-02-31"),
            seed.replace("\"EP\"", "\"UNKNOWN\""),
            seed.replace("[\"Four\"]", "[]"),
            seed.replace("[\"Four\"]", "[\"  \"]"),
            seed.replace("[\"Four\"]", "[4]"),
            seed.replace("\"First\"", "\"\""),
        )
        cases.forEach { raw ->
            assertThrows(DatabaseImportException::class.java) { DatabaseJsonCodec.decode(raw) }
        }
    }

    @Test
    fun profilesShareGroupAlbumsAndRespectCreditAndMembershipDates() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        try {
            val snapshot = DatabaseJsonCodec.decode(seed)
            replaceAllDataWithSnapshot(database, snapshot)
            val dao = database.libraryDao()
            val repo = LibraryRepository(dao)
            val group = repo.groupDiscography(1).first()
            val member = repo.artistDiscography(1).first()
            assertEquals(listOf(6L, 5L, 7L), group.releases.map { it.album.id })
            assertEquals(listOf("Extra"), group.otherTracks)
            assertEquals(group.otherTracks, member.otherTracks)
            assertEquals(listOf("Member", "Group", "Group", "Group"), member.releases.map { it.credit })
            assertEquals(listOf(false, true, true, true), member.releases.map { it.isGroup })
            assertEquals(5L, repo.artistDiscography(2).first().releases.single().album.id)
            assertEquals(6821845774L, repo.artistDiscography(3).first().releases.single().album.id)
            assertEquals(snapshot.albums, dao.albumEntries())
            assertEquals(listOf("One, Two", "Intro", "Intro"), repo.album(5).first()!!.tracks)
            dao.insertFavorite(Favorite(targetId = 1, targetType = "artist", createdTime = 1))
            replaceAllDataWithSnapshot(database, snapshot.copy(albums = emptyList()))
            assertTrue(dao.allAlbumArtists().isEmpty() && dao.allAlbumGroups().isEmpty())
            assertEquals(FavoriteState.FAVORITE, repo.favoriteState(1, "artist").first())
            assertEquals(listOf("Extra", "ONE, TWO"), repo.artistDiscography(1).first().otherTracks)
        } finally {
            database.close()
        }
    }

    @Test
    fun fullLibraryImportsAndExportsWithoutDuplicatingMemberDiscographies() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        val file = File.createTempFile("library", ".json", context.cacheDir)
        try {
            val bundled = File(assets, "kpop_data.json").inputStream().use(DatabaseSeedLoader::loadSnapshot)
            replaceAllDataWithSnapshot(db, bundled)
            val dao = db.libraryDao()
            val repo = LibraryRepository(dao)
            val group = repo.groupDiscography(1).first()
            val member = repo.artistDiscography(2).first()
            assertTrue(group.releases.isNotEmpty())
            assertEquals(group.releases, member.releases.filter { it.isGroup })
            val mixed = repo.artistDiscography(10).first().releases
            assertEquals("Jennie", mixed.first().credit)
            assertTrue(mixed.any { it.isGroup && it.credit == "BLACKPINK" })
            // 经过实际文件导出和有大小限制的导入入口，保证完整资料仍可在手表上恢复。
            val manager = DatabaseTransferManager(context, db)
            val uri = Uri.fromFile(file)
            assertEquals(bundled.counts(), manager.export(uri))
            val restored = manager.readAndValidate(uri)
            assertEquals(bundled.counts(), restored.counts())
            bundled.albums.forEachIndexed { index, entry -> assertEquals(entry, restored.albums[index]) }
        } finally {
            file.delete()
            db.close()
        }
    }

    @Test
    fun migrateV5KeepsCustomLibraryAndFavorites() = migrateLegacyLibrary(albumPreview = false)

    @Test
    fun albumPreviewV6IncludesReleasesButPredatesTheLibrarySourceFlag() = migrateLegacyLibrary(albumPreview = true)

    private fun migrateLegacyLibrary(albumPreview: Boolean) = runBlocking {
        val name = "albums-migration.db"
        val schema = File("schemas/com.kpoplibrary.data.LibraryDatabase/5.json")
        val file = if (schema.exists()) schema else File("app", schema.path)
        val entities = JSONObject(file.readText()).getJSONObject("database").getJSONArray("entities")
        if (albumPreview) {
            // The early preview used v5 plus the three album tables, without library_source.
            val catalog = JSONObject(File(file.parentFile, "10.json").readText())
                .getJSONObject("database").getJSONArray("entities")
            repeat(catalog.length()) { index ->
                val table = catalog.getJSONObject(index)
                if (table.getString("tableName") in setOf("albums", "album_groups", "album_artists")) {
                    entities.put(table)
                }
            }
        }
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            repeat(entities.length()) { index ->
                val entity = entities.getJSONObject(index)
                val table = entity.getString("tableName")
                fun create(record: JSONObject) {
                    db.execSQL(record.getString("createSql").replace("\${TABLE_NAME}", table))
                }
                create(entity)
                val indices = entity.optJSONArray("indices")
                if (indices != null) repeat(indices.length()) { create(indices.getJSONObject(it)) }
            }
            db.execSQL("INSERT INTO database_info VALUES (1, 25, '2025-01-01')")
            db.execSQL("INSERT INTO companies VALUES (1, 'Label', '')")
            db.execSQL(
                "INSERT INTO groups (id,name,koreanName,type,companyId,debutDate,generation,generationIntl," +
                    "representativeWorks,description,careerStatus) VALUES(1,'Group','그룹','GIRL',1,'2022-03-10','','','A,B,C','','ACTIVE')"
            )
            db.execSQL("INSERT INTO favorites VALUES(1, 1, 'group', 1)")
            if (albumPreview) {
                db.execSQL("INSERT INTO albums VALUES(5, 'First', '2024-04-10', 'EP', '[\"One, Two\"]')")
                db.execSQL("INSERT INTO album_groups VALUES(1, 5)")
            }
            db.version = if (albumPreview) 6 else 5
        }
        val db = LibraryDatabase.open(context, name)
        val settings = context.getSharedPreferences("database_settings", Context.MODE_PRIVATE)
        try {
            settings.edit().putBoolean("custom_database", true).commit()
            DatabaseTransferManager(context, db).syncBundledSeedIfNeeded()
            val dao = db.libraryDao()
            assertEquals(25, dao.databaseInfoValue()!!.databaseVersion)
            assertEquals(listOf("A", "B", "C"), dao.allGroups().single().representativeWorks)
            assertTrue(dao.favorite(1, "group").first() != null)
            if (albumPreview) {
                val release = dao.groupAlbums(1).first().single()
                assertEquals("First", release.title)
                assertEquals(listOf("One, Two"), release.tracks)
            } else {
                assertTrue(dao.albumEntries().isEmpty())
            }
            replaceAllDataWithSnapshot(db, DatabaseJsonCodec.decode(seed))
            assertEquals(4, dao.albumEntries().size)
            assertTrue(dao.favorite(1, "group").first() != null)
        } finally {
            db.close()
            settings.edit().remove("custom_database").commit()
            context.deleteDatabase(name)
        }
    }
}

internal suspend fun replaceAllDataWithSnapshot(db: LibraryDatabase, snapshot: DatabaseSnapshot) {
    val manager = DatabaseTransferManager(ApplicationProvider.getApplicationContext(), db)
    assertEquals(DatabaseImportResult.Applied, manager.apply(manager.preview(snapshot), confirmRemoval = false))
}
