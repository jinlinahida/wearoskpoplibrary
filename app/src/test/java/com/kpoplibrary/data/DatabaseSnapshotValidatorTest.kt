package com.kpoplibrary.data

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Assert.assertThrows

class DatabaseSnapshotValidatorTest {
    @Test
    fun validSnapshotPasses() {
        DatabaseSnapshotValidator.validate(validSnapshot())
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
