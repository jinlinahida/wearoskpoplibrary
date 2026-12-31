package com.kpoplibrary.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Assert.assertThrows
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DatabaseSnapshotValidatorTest {
    @Test
    fun validSnapshotPasses() {
        DatabaseSnapshotValidator.validate(validSnapshot())
    }

    @Test
    fun artistWithDifferentCompanyFromGroupIsAllowed() {
        val snapshot = validSnapshot().let {
            it.copy(
                companies = it.companies + Company(id = 2, name = "Company 2", description = ""),
                artists = it.artists.map { a -> a.copy(companyId = 2) }
            )
        }
        DatabaseSnapshotValidator.validate(snapshot)
    }

    @Test
    fun realAssetSeedJsonDecodesAndValidatesSuccessfully() {
        val file = java.io.File("src/main/assets/kpop_data.json").let {
            if (it.exists()) it else java.io.File("app/src/main/assets/kpop_data.json")
        }
        val jsonText = file.readText()
        assertTrue("The seed must fit the import limit", jsonText.length <= DatabaseTransferManager.MAX_JSON_CHARS)
        val snapshot = DatabaseJsonCodec.decode(jsonText)
        DatabaseSnapshotValidator.validate(snapshot)

        assertTrue(snapshot.artistAliases.isNotEmpty())
        assertTrue(snapshot.artistAliases.all { it.id == 0L })

        val groups = snapshot.groups.associateBy(Group::id)
        assertTrue(snapshot.artists.all { artist ->
            artist.representativeWorks.isNotEmpty() ||
                !groups[artist.groupWorksId]?.representativeWorks.isNullOrEmpty()
        })
        assertTrue("Hey, Come On!" in groups.getValue(203).representativeWorks)
        assertTrue("So, Dangerous" in groups.getValue(221).representativeWorks)

        val groupAlbums = snapshot.albums.flatMap { entry -> entry.groupIds.map { it to entry.album } }
            .groupBy({ it.first }, { it.second })
        val personalAlbums = snapshot.albums.flatMap { entry -> entry.artistIds.map { it to entry.album } }
            .groupBy({ it.first }, { it.second })
        assertEquals(groups.keys, groupAlbums.keys)
        snapshot.artists.forEach { artist ->
            val catalog = discography(
                artist,
                groups[artist.groupId],
                personalAlbums[artist.id].orEmpty(),
                groupAlbums[artist.groupId].orEmpty(),
            )
            assertTrue("No releases on profile ${artist.id}", catalog.releases.isNotEmpty())
            assertEquals(catalog.releases.size, catalog.releases.distinctBy { it.album.id }.size)
        }
        val heartsAlbums = groupAlbums.getValue(1)
        assertEquals(
            listOf("FOCUS", "Apple Pie", "Pretty Please", "Flutter", "Blue Moon"),
            heartsAlbums.single { it.title == "FOCUS" }.tracks,
        )
        assertEquals(6, heartsAlbums.single { it.title == "Lemon Tang" }.tracks.size)

        val encoded = DatabaseJsonCodec.encode(snapshot)
        assertTrue("The bundled export must fit the import limit", encoded.length <= DatabaseTransferManager.MAX_JSON_CHARS)
        val roundTrip = DatabaseJsonCodec.decode(encoded)
        assertEquals(snapshot.albums, roundTrip.albums)
        assertEquals(snapshot.companies.size, roundTrip.companies.size)
        assertEquals(snapshot.groups, roundTrip.groups)
        assertEquals(snapshot.artists, roundTrip.artists)
        assertEquals(snapshot.artistAliases.size, roundTrip.artistAliases.size)
        assertEquals(snapshot.timelineEvents, roundTrip.timelineEvents)
        val nayeon = snapshot.artists.single { it.id == 13L }
        assertEquals("Im Na-yeon (임나연)", nayeon.birthName)
        assertEquals(nayeon.birthName, roundTrip.artists.single { it.id == 13L }.birthName)
        val hearts = snapshot.groups.single { it.id == 1L }
        assertEquals("S2U", hearts.fandomName1)
        assertEquals("哈啾", hearts.fandomName2)
        assertEquals("S2U/哈啾", hearts.fandomDisplayName)
        assertEquals(hearts.fandomName1, roundTrip.groups.single { it.id == 1L }.fandomName1)
        assertTrue(snapshot.groups.none { "粉丝名" in it.description })
    }

    @Test
    fun joinFandomNamesSkipsBlankSlotsAndKeepsOrder() {
        assertEquals("S2U/哈啾", joinFandomNames("S2U", null, "  ", "哈啾"))
        assertEquals("S2U", joinFandomNames("S2U", "", null, null))
        assertEquals("", joinFandomNames(null, " ", ""))
    }

    @Test
    fun loadSnapshotDecodesRealSeedAndMapsTagsInFastPath() {
        val file = java.io.File("src/main/assets/kpop_data.json").let {
            if (it.exists()) it else java.io.File("app/src/main/assets/kpop_data.json")
        }
        val snapshot = file.inputStream().use { DatabaseSeedLoader.loadSnapshot(it) }
        DatabaseSnapshotValidator.validate(snapshot)
        assertTrue(snapshot.tags.isNotEmpty())
        assertTrue(snapshot.artistTags.isNotEmpty())
        assertTrue(snapshot.artistAliases.isNotEmpty())
        assertTrue(snapshot.artistAliases.all { it.id == 0L })
    }

    @Test
    fun bigFourProfilesHaveGroupAndIndividualMilestones() {
        val file = java.io.File("src/main/assets/kpop_data.json").let {
            if (it.exists()) it else java.io.File("app/src/main/assets/kpop_data.json")
        }
        val snapshot = file.inputStream().use { DatabaseSeedLoader.loadSnapshot(it) }
        val companyIds = setOf(1L, 2L, 3L, 4L, 17L, 21L, 44L, 82L, 91L, 132L)
        val groups = snapshot.groups.filter { it.companyId in companyIds }
        val groupIds = groups.map { it.id }.toSet()
        val artists = snapshot.artists.filter { it.groupId in groupIds || it.companyId in companyIds }
        val eventsByOwner = snapshot.timelineEvents.groupBy { it.ownerType to it.ownerId }

        groups.forEach { group ->
            val timeline = eventsByOwner["GROUP" to group.id].orEmpty()
            assertTrue("Missing milestones for ${group.name}", timeline.size >= 3)
        }
        artists.forEach { artist ->
            val groupTitles = artist.groupId?.let { eventsByOwner["GROUP" to it] }
                .orEmpty().map { it.title }.toSet()
            assertTrue(
                "Missing individual milestones for ${artist.name} (${artist.id})",
                eventsByOwner["ARTIST" to artist.id].orEmpty().any { it.title !in groupTitles },
            )
        }
        assertTrue(eventsByOwner.getValue("GROUP" to 1L).any { it.title.contains("Chat Hearts2Hearts") })
        assertTrue(eventsByOwner.getValue("GROUP" to 4L).any { it.title.contains("Lollapalooza") })
        assertTrue(eventsByOwner.getValue("ARTIST" to 15L).any { it.title.contains("MOVE LIKE THAT") })
        assertTrue(eventsByOwner.getValue("ARTIST" to 90L).none { it.sortKey == 20231127 })
        assertTrue(eventsByOwner.getValue("ARTIST" to 1312L).none { it.title.contains("《Take Off》") })
    }

    @Test
    fun bundledTimelinesCoverEveryProfile() {
        val file = java.io.File("src/main/assets/kpop_data.json").let {
            if (it.exists()) it else java.io.File("app/src/main/assets/kpop_data.json")
        }
        val snapshot = file.inputStream().use { DatabaseSeedLoader.loadSnapshot(it) }
        val events = snapshot.timelineEvents
        val timelines = events.groupBy { it.ownerType to it.ownerId }
        assertEquals(
            snapshot.artists.map { "ARTIST" to it.id }.toSet() +
                snapshot.groups.map { "GROUP" to it.id },
            timelines.keys,
        )
        assertEquals(events.size, events.distinctBy {
            Triple(it.ownerType to it.ownerId, it.sortKey, it.title)
        }.size)
        assertTrue(timelines.values.all { it.size >= 2 })
        assertTrue(timelines.getValue("ARTIST" to 576L).any {
            it.category == "成员变动" && it.sortKey == 20221125
        })
        assertTrue(timelines.getValue("ARTIST" to 852L).any {
            it.category == "出道" && it.sortKey == 20240619
        })
        assertTrue(timelines.getValue("ARTIST" to 657L).none {
            it.category == "出道" && it.sortKey == 20200204
        })
    }

    @Test
    fun duplicateCompanyIdIsRejected() {
        val snapshot = validSnapshot().let {
            it.copy(companies = it.companies + it.companies.first().copy(name = "Duplicate"))
        }

        val error = assertThrows(DatabaseImportException::class.java) {
            DatabaseSnapshotValidator.validate(snapshot)
        }

        assertTrue(error.message.orEmpty().contains("Company id 重复"))
    }

    @Test
    fun missingGroupCompanyIsRejected() {
        val snapshot = validSnapshot().let {
            it.copy(groups = it.groups.map { group -> group.copy(companyId = 999) })
        }

        val error = assertThrows(DatabaseImportException::class.java) {
            DatabaseSnapshotValidator.validate(snapshot)
        }

        assertTrue(error.message.orEmpty().contains("不存在的 Company"))
    }

    @Test
    fun missingArtistGroupIsRejected() {
        val snapshot = validSnapshot().let {
            it.copy(artists = it.artists.map { artist -> artist.copy(groupId = 999) })
        }

        val error = assertThrows(DatabaseImportException::class.java) {
            DatabaseSnapshotValidator.validate(snapshot)
        }

        assertTrue(error.message.orEmpty().contains("不存在的 Group"))
    }

    @Test
    fun timelineEventWithMissingOwnerIsRejected() {
        val snapshot = validSnapshot().let {
            it.copy(
                timelineEvents = listOf(
                    TimelineEvent(
                        ownerType = "ARTIST",
                        ownerId = 999,
                        dateText = "2025.01.01",
                        sortKey = 20250101,
                        title = "Test"
                    )
                )
            )
        }

        val error = assertThrows(DatabaseImportException::class.java) {
            DatabaseSnapshotValidator.validate(snapshot)
        }

        assertTrue(error.message.orEmpty().contains("TimelineEvent 引用了不存在"))
    }

    @Test
    fun missingTagReferenceIsRejected() {
        val snapshot = validSnapshot().let {
            it.copy(artistTags = it.artistTags.map { relation -> relation.copy(tagId = 999) })
        }

        val error = assertThrows(DatabaseImportException::class.java) {
            DatabaseSnapshotValidator.validate(snapshot)
        }

        assertTrue(error.message.orEmpty().contains("不存在的 Tag"))
    }

    @Test
    fun duplicateArtistTagRelationIsRejected() {
        val snapshot = validSnapshot().let {
            it.copy(
                artistTags = it.artistTags + it.artistTags.first().copy(id = 2)
            )
        }

        val error = assertThrows(DatabaseImportException::class.java) {
            DatabaseSnapshotValidator.validate(snapshot)
        }

        assertTrue(error.message.orEmpty().contains("关系重复"))
    }

    private fun validSnapshot() = DatabaseSnapshot(
        databaseInfo = DatabaseInfo(databaseVersion = 1, lastUpdateDate = "2026-07-26"),
        companies = listOf(Company(id = 1, name = "Company", description = "Description")),
        groups = listOf(
            Group(
                id = 1,
                name = "Group",
                koreanName = "그룹",
                type = GroupType.GIRL,
                companyId = 1,
                debutDate = "2026-01-01",
                generation = "6",
                representativeWorks = listOf("Song"),
                description = "Description"
            )
        ),
        artists = listOf(
            Artist(
                id = 1,
                name = "Artist",
                koreanName = "아티스트",
                birthday = "2000-01-01",
                debutDate = "2026-01-01",
                groupId = 1,
                companyId = 1,
                representativeWorks = listOf("Song"),
                description = "Description",
                chineseName = null,
                nationality = null,
                mbti = null,
                emoji = null,
                position = null,
                favoriteFood = null,
                favoriteColor = null,
                animalSymbol = null,
                funFacts = null
            )
        ),
        artistAliases = emptyList(),
        tags = listOf(Tag(id = 1, name = "Tag", emoji = null, category = "general")),
        artistTags = listOf(ArtistTag(id = 1, artistId = 1, tagId = 1))
    )
}
