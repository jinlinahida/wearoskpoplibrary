package com.kpoplibrary.data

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
        val snapshot = DatabaseJsonCodec.decode(jsonText)
        DatabaseSnapshotValidator.validate(snapshot)

        assertTrue(snapshot.artistAliases.isNotEmpty())
        assertTrue(snapshot.artistAliases.all { it.id == 0L })

        val encoded = DatabaseJsonCodec.encode(snapshot)
        val roundTrip = DatabaseJsonCodec.decode(encoded)
        org.junit.Assert.assertEquals(snapshot.companies.size, roundTrip.companies.size)
        org.junit.Assert.assertEquals(snapshot.groups.size, roundTrip.groups.size)
        org.junit.Assert.assertEquals(snapshot.artists.size, roundTrip.artists.size)
        org.junit.Assert.assertEquals(snapshot.artistAliases.size, roundTrip.artistAliases.size)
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
                representativeWorks = "Song",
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
                representativeWorks = "Song",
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
