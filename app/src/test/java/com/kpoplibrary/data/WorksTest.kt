package com.kpoplibrary.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WorksTest {
    private fun decode(groupField: String, artistField: String = "") = DatabaseJsonCodec.decode(
        """
        {
          "databaseVersion": 1, "lastUpdateDate": "2026-12-24",
          "companies": [{"id": 1, "name": "Company"}],
          "groups": [{"id": 1, "name": "Group", "type": "GIRL", "companyId": 1, $groupField}],
          "artists": [{"id": 2, "name": "Artist", "groupId": 1, "companyId": 1$artistField}]
        }
        """.trimIndent()
    )

    @Test
    fun legacyTextSupportsOldSeedPunctuationAndCustomSeparators() {
        assertEquals(
            listOf("T.O.P (Twinkling of Paradise)", "Hey, Come On!", "Wild Eyes"),
            parseLegacyWorks("T.O.P (Twinkling of Paradise),Hey, Come On!,Wild Eyes"),
        )
        assertEquals(
            listOf("So, Dangerous", "Catch me!", "Attention"),
            parseLegacyWorks("So, Dangerous,Catch me!,Attention"),
        )
        assertEquals(
            listOf("The Chase", "Focus", "Style", "Lemon Tang", "Rude", "Iconic Heart"),
            parseLegacyWorks("  The Chase, Focus，Style、Lemon Tang;Rude；\r\nIconic Heart\nFocus "),
        )
        assertTrue(parseLegacyWorks("  ，、;；\n").isEmpty())
    }

    @Test
    fun arraysPreservePunctuationAndOrderAndTakePriorityOverLegacyExport() {
        val snapshot = decode(
            """"works": [" One, Two ", "하나、둘", "그대\n여", "  ", "One, Two"], "representativeWorks": "old"""",
            """, "works": ["Three; Four"]""",
        )
        assertEquals(listOf("One, Two", "하나、둘", "그대 여"), snapshot.groups.single().representativeWorks)
        assertEquals(listOf("Three; Four"), snapshot.artists.single().representativeWorks)
        assertNull(snapshot.artists.single().groupWorksId)
        assertEquals(snapshot, DatabaseJsonCodec.decode(DatabaseJsonCodec.encode(snapshot)))
    }

    @Test
    fun invalidTitleIsReportedAtTheCorrectPath() {
        val error = assertThrows(DatabaseImportException::class.java) {
            decode(""""works": []""", """, "works": ["Song", 2]""")
        }
        assertTrue(error.message.orEmpty().contains("Artist[0].works[1]"))
    }

    @Test
    fun onlyCurrentLivingMembersWithoutOwnTitlesUseTheirGroup() {
        val snapshot = decode(""""representativeWorks": "First,Second"""")
        val artist = snapshot.artists.single()
        assertEquals(1L, artist.groupWorksId)
        assertNull(artist.copy(memberStatus = "FORMER").groupWorksId)
        assertNull(artist.copy(lifeStatus = "DECEASED").groupWorksId)
        assertNull(artist.copy(groupId = null).groupWorksId)
        assertNull(artist.copy(representativeWorks = listOf("Solo")).groupWorksId)
        val export = DatabaseJsonCodec.encode(snapshot)
        val exportedArtist = JSONObject(export).getJSONArray("artists").getJSONObject(0)
        assertEquals("First,Second", exportedArtist.getString("representativeWorks"))
        assertEquals(0, exportedArtist.getJSONArray("works").length())
        assertEquals(snapshot, DatabaseJsonCodec.decode(export))
    }

    @Test
    fun roomReadsExistingTextAndRoundTripsNewArraysWithoutChangingTheSchema() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val snapshot = decode(""""works": ["One, Two", "Three"]""", """, "works": ["So, Dangerous"]""")
            replaceAllDataWithSnapshot(db, snapshot)
            val dao = db.libraryDao()
            assertEquals(snapshot.groups, dao.allGroups())
            assertEquals(snapshot.artists, dao.allArtists())
            db.openHelper.writableDatabase.execSQL(
                "UPDATE artists SET representativeWorks = ? WHERE id = 2",
                arrayOf("The Chase,Focus,Rude"),
            )
            assertEquals(listOf("The Chase", "Focus", "Rude"), dao.allArtists().single().representativeWorks)
        } finally {
            db.close()
        }
    }
}
