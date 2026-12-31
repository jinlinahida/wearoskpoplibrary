package com.kpoplibrary.si

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kpoplibrary.data.ArtistAlias
import com.kpoplibrary.data.DatabaseSeedLoader
import com.kpoplibrary.data.LibraryDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SiNewsAudienceRoomTest {
    @Test
    fun namesAcrossLanguagesResolveLocallyOnlyWhenVerifiedAndInScope() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, LibraryDatabase::class.java).build()
        try {
            val library = DatabaseSeedLoader.loadSnapshot(app.assets)
            val dao = db.libraryDao()
            dao.insertCompanies(library.companies)
            dao.insertGroups(library.groups)
            dao.insertArtists(library.artists)
            dao.insertArtistAliases(library.artistAliases + ArtistAlias(
                artistId = 10, name = "未核实别名", kind = "NICKNAME", verified = false,
            ))
            val all = SiNewsAudience.load(dao, null)
            assertTrue(all.supported(listOf("Hearts2Hearts"), "하츠투하츠"))
            assertTrue(all.supported(listOf("金智妮"), "Jennie"))
            assertFalse(all.supported(listOf("未核实别名"), "Jennie"))
            val girls = SiNewsAudience.load(dao, "GIRL")
            assertTrue(girls.supported(listOf("BLACKPINK", "金智妮"), "블랙핑크 제니"))
            assertFalse(girls.accepts(listOf("BTS"), "방탄소년단"))
            assertFalse(girls.accepts(listOf("IVE"), "IVE × BTS"))
            val boys = SiNewsAudience.load(dao, "BOY")
            assertTrue(boys.supported(listOf("방탄소년단"), "BTS"))
            assertFalse(boys.accepts(listOf("Hearts2Hearts"), "하츠투하츠"))
        } finally {
            db.close()
        }
    }
}
