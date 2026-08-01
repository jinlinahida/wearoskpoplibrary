package com.kpoplibrary.data

import androidx.paging.Pager
import androidx.paging.PagingConfig
import kotlinx.coroutines.flow.Flow
import kotlin.random.Random

class LibraryRepository(private val dao: LibraryDao) {
    fun search(query: String) = SearchResults(dao.searchArtists(query), dao.searchGroups(query), dao.searchCompanies(query))
    fun artist(id: Long) = dao.artist(id)
    fun tags() = dao.tags()
    fun tag(id: Long) = dao.tag(id)
    fun artistTags(artistId: Long) = dao.artistTags(artistId)
    fun artistsByTag(tagId: Long) = dao.artistsByTag(tagId)
    fun group(id: Long) = dao.group(id)
    fun company(id: Long) = dao.company(id)
    fun members(groupId: Long) = dao.members(groupId)
    fun companyGroups(companyId: Long) = dao.companyGroups(companyId)
    fun databaseInfo() = dao.databaseInfo()
    fun pagedCompanies() = Pager(PagingConfig(pageSize = 12, initialLoadSize = 12, prefetchDistance = 2, maxSize = 36, enablePlaceholders = false)) {
        dao.pagedCompanies()
    }.flow
    fun companyCategoryCounts(companyId: Long) = dao.companyCategoryCounts(companyId)
    fun pagedGroups(companyId: Long, type: String) = Pager(PagingConfig(pageSize = 10, initialLoadSize = 10, prefetchDistance = 2, maxSize = 30, enablePlaceholders = false)) {
        dao.pagedGroups(companyId, type)
    }.flow
    fun pagedSoloArtists(companyId: Long) = Pager(PagingConfig(pageSize = 12, initialLoadSize = 12, prefetchDistance = 2, maxSize = 36, enablePlaceholders = false)) {
        dao.pagedSoloArtists(companyId)
    }.flow
    fun groupsByGeneration(generation: String) = dao.groupsByGeneration(generation)
    suspend fun randomTarget(): RandomTarget? {
        val groupCount = dao.groupCount()
        val artistCount = dao.artistCount()
        val companyCount = dao.companyCount()
        return when (chooseRandomTargetType(groupCount, artistCount, companyCount)) {
            RandomTargetType.GROUP -> dao.groupAtOffset(Random.nextInt(groupCount))?.let { RandomTarget.GroupTarget(it) }
            RandomTargetType.ARTIST -> dao.artistAtOffset(Random.nextInt(artistCount))?.let { RandomTarget.ArtistTarget(it) }
            RandomTargetType.COMPANY -> dao.companyAtOffset(Random.nextInt(companyCount))?.let { RandomTarget.CompanyTarget(it) }
            else -> null
        }
    }
    fun isFavorite(targetId: Long, targetType: String) = dao.isFavorite(targetId, targetType)
    fun favorites(targetType: String) = dao.favorites(targetType)
    suspend fun setFavorite(targetId: Long, targetType: String, favorite: Boolean) {
        if (favorite) dao.insertFavorite(Favorite(targetId = targetId, targetType = targetType, createdTime = System.currentTimeMillis()))
        else dao.removeFavorite(targetId, targetType)
    }
}

internal enum class RandomTargetType { GROUP, ARTIST, COMPANY }

internal fun chooseRandomTargetType(
    groupCount: Int,
    artistCount: Int,
    companyCount: Int,
    random: Random = Random.Default
): RandomTargetType? {
    val groupWeight = if (groupCount > 0) 50 else 0
    val artistWeight = if (artistCount > 0) 40 else 0
    val companyWeight = if (companyCount > 0) 10 else 0
    val totalWeight = groupWeight + artistWeight + companyWeight
    if (totalWeight == 0) return null

    val roll = random.nextInt(totalWeight)
    return when {
        roll < groupWeight -> RandomTargetType.GROUP
        roll < groupWeight + artistWeight -> RandomTargetType.ARTIST
        else -> RandomTargetType.COMPANY
    }
}

data class SearchResults(
    val artists: Flow<List<ArtistSearchItem>>,
    val groups: Flow<List<GroupSearchItem>>,
    val companies: Flow<List<CompanySearchItem>>
)
