package com.kpoplibrary.data

import androidx.paging.Pager
import androidx.paging.PagingConfig
import kotlinx.coroutines.flow.Flow

class LibraryRepository(private val dao: LibraryDao) {
    fun search(query: String) = SearchResults(dao.searchArtists(query), dao.searchGroups(query), dao.searchCompanies(query))
    fun artist(id: Long) = dao.artist(id)
    fun group(id: Long) = dao.group(id)
    fun company(id: Long) = dao.company(id)
    fun members(groupId: Long) = dao.members(groupId)
    fun companyGroups(companyId: Long) = dao.companyGroups(companyId)
    fun databaseInfo() = dao.databaseInfo()
    suspend fun databaseInfoCount() = dao.databaseInfoCount()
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
    fun isFavorite(targetId: Long, targetType: String) = dao.isFavorite(targetId, targetType)
    fun favorites(targetType: String) = dao.favorites(targetType)
    suspend fun setFavorite(targetId: Long, targetType: String, favorite: Boolean) {
        if (favorite) dao.insertFavorite(Favorite(targetId = targetId, targetType = targetType, createdTime = System.currentTimeMillis()))
        else dao.removeFavorite(targetId, targetType)
    }
}

data class SearchResults(
    val artists: Flow<List<ArtistSearchItem>>,
    val groups: Flow<List<GroupSearchItem>>,
    val companies: Flow<List<CompanySearchItem>>
)
