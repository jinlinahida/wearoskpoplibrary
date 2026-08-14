package com.kpoplibrary.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.random.Random

class LibraryRepository(private val dao: LibraryDao) {
    @Volatile private var companiesMap = mapOf<Long, Company>()
    @Volatile private var groupsMap = mapOf<Long, Group>()
    @Volatile private var artistsMap = mapOf<Long, Artist>()
    @Volatile private var tagsMap = mapOf<Long, Tag>()
    @Volatile private var artistTagsList = listOf<ArtistTag>()

    private val scope = CoroutineScope(Dispatchers.IO)

    init {
        reloadCacheSync()
    }

    fun reloadCacheSync() {
        runBlocking(Dispatchers.IO) {
            try {
                companiesMap = dao.allCompanies().associateBy { it.id }
                groupsMap = dao.allGroups().associateBy { it.id }
                artistsMap = dao.allArtists().associateBy { it.id }
                tagsMap = dao.allTags().associateBy { it.id }
                artistTagsList = dao.allArtistTags()
            } catch (_: Exception) {
                // Fallback if DB not ready
            }
        }
    }

    fun reloadCacheAsync() {
        scope.launch {
            try {
                companiesMap = dao.allCompanies().associateBy { it.id }
                groupsMap = dao.allGroups().associateBy { it.id }
                artistsMap = dao.allArtists().associateBy { it.id }
                tagsMap = dao.allTags().associateBy { it.id }
                artistTagsList = dao.allArtistTags()
            } catch (_: Exception) {}
        }
    }

    private fun ensureCacheLoaded() {
        if (companiesMap.isEmpty() && artistsMap.isEmpty()) {
            reloadCacheSync()
        }
    }

    fun getArtist(id: Long): Artist? {
        ensureCacheLoaded()
        return artistsMap[id]
    }

    fun getGroup(id: Long): Group? {
        ensureCacheLoaded()
        return groupsMap[id]
    }

    fun getCompany(id: Long): Company? {
        ensureCacheLoaded()
        return companiesMap[id]
    }

    fun getTag(id: Long): Tag? {
        ensureCacheLoaded()
        return tagsMap[id]
    }

    fun artist(id: Long): Flow<Artist?> = dao.artist(id)

    fun getArtistTags(artistId: Long): List<Tag> {
        ensureCacheLoaded()
        val tagIds = artistTagsList.filter { it.artistId == artistId }.map { it.tagId }.toSet()
        return tagsMap.values.filter { tagIds.contains(it.id) }.sortedWith(compareBy({ it.category }, { it.name }))
    }

    fun artistTags(artistId: Long): Flow<List<Tag>> = flowOf(getArtistTags(artistId))

    fun getArtistsByTag(tagId: Long): List<ArtistLinkItem> {
        ensureCacheLoaded()
        val artistIds = artistTagsList.filter { it.tagId == tagId }.map { it.artistId }.toSet()
        return artistsMap.values.filter { artistIds.contains(it.id) }.map { ArtistLinkItem(it.id, it.name) }.sortedBy { it.name }
    }

    fun artistsByTag(tagId: Long): Flow<List<ArtistLinkItem>> = flowOf(getArtistsByTag(tagId))

    fun getTagsList(): List<Tag> {
        ensureCacheLoaded()
        return tagsMap.values.sortedWith(compareBy({ it.category }, { it.name }))
    }

    fun tags(): Flow<List<Tag>> = flowOf(getTagsList())

    fun tag(id: Long): Flow<Tag?> = flowOf(getTag(id))

    fun group(id: Long): Flow<Group?> = dao.group(id)

    fun company(id: Long): Flow<Company?> = dao.company(id)

    fun getMembers(groupId: Long): List<ArtistLinkItem> {
        ensureCacheLoaded()
        return artistsMap.values.filter { it.groupId == groupId }.map { ArtistLinkItem(it.id, it.name) }.sortedBy { it.name }
    }

    fun members(groupId: Long): Flow<List<ArtistLinkItem>> = flowOf(getMembers(groupId))

    fun getCompanyGroups(companyId: Long): List<GroupLinkItem> {
        ensureCacheLoaded()
        return groupsMap.values.filter { it.companyId == companyId }.map { GroupLinkItem(it.id, it.name) }.sortedBy { it.name }
    }

    fun companyGroups(companyId: Long): Flow<List<GroupLinkItem>> = flowOf(getCompanyGroups(companyId))

    fun databaseInfo(): Flow<DatabaseInfo?> = dao.databaseInfo()

    fun getCompaniesList(): List<CompanyBrowseItem> {
        ensureCacheLoaded()
        val groupCounts = groupsMap.values.groupBy { it.companyId }
        return companiesMap.values.map { company ->
            CompanyBrowseItem(company.id, company.name, groupCounts[company.id]?.size ?: 0)
        }.sortedBy { it.name }
    }

    fun pagedCompanies(): Flow<List<CompanyBrowseItem>> = flowOf(getCompaniesList())

    fun getCompanyCategoryCounts(companyId: Long): CompanyCategoryCounts {
        ensureCacheLoaded()
        val companyGroupsList = groupsMap.values.filter { it.companyId == companyId }
        val boyCount = companyGroupsList.count { it.type == GroupType.BOY }
        val girlCount = companyGroupsList.count { it.type == GroupType.GIRL }
        val soloCount = artistsMap.values.count { it.companyId == companyId && it.groupId == null }
        return CompanyCategoryCounts(boyCount, girlCount, soloCount)
    }

    fun companyCategoryCounts(companyId: Long): Flow<CompanyCategoryCounts> = flowOf(getCompanyCategoryCounts(companyId))

    fun getCategoryGroups(companyId: Long, type: String): List<GroupBrowseItem> {
        ensureCacheLoaded()
        val gType = runCatching { GroupType.valueOf(type) }.getOrNull()
        val artistsByGroup = artistsMap.values.groupBy { it.groupId }
        return groupsMap.values
            .filter { it.companyId == companyId && (gType == null || it.type == gType) }
            .map { g -> GroupBrowseItem(g.id, g.name, g.debutDate, artistsByGroup[g.id]?.size ?: 0) }
            .sortedWith(compareByDescending<GroupBrowseItem> { it.debutDate }.thenBy { it.name })
    }

    fun pagedGroups(companyId: Long, type: String): Flow<List<GroupBrowseItem>> = flowOf(getCategoryGroups(companyId, type))

    fun getSoloArtists(companyId: Long): List<ArtistBrowseItem> {
        ensureCacheLoaded()
        return artistsMap.values
            .filter { it.companyId == companyId && it.groupId == null }
            .map { ArtistBrowseItem(it.id, it.name, null) }
            .sortedBy { it.name }
    }

    fun pagedSoloArtists(companyId: Long): Flow<List<ArtistBrowseItem>> = flowOf(getSoloArtists(companyId))

    fun groupsByGeneration(generation: String): Flow<List<GroupSearchItem>> {
        ensureCacheLoaded()
        val gen = generation.trim()
        val list = groupsMap.values
            .filter { it.generation.trim() == gen }
            .map { GroupSearchItem(it.id, it.name, it.type) }
            .sortedWith(compareBy({ it.type }, { it.name }))
        return flowOf(list)
    }

    fun search(query: String): SearchResults {
        ensureCacheLoaded()
        val text = query.trim().lowercase()
        val matchedArtists = artistsMap.values
            .filter { it.name.lowercase().contains(text) || it.koreanName.lowercase().contains(text) }
            .take(30)
            .map { ArtistSearchItem(it.id, it.name) }

        val matchedGroups = groupsMap.values
            .filter { it.name.lowercase().contains(text) || it.koreanName.lowercase().contains(text) }
            .take(30)
            .map { GroupSearchItem(it.id, it.name, it.type) }

        val matchedCompanies = companiesMap.values
            .filter { it.name.lowercase().contains(text) }
            .take(30)
            .map { CompanySearchItem(it.id, it.name) }

        return SearchResults(
            flowOf(matchedArtists),
            flowOf(matchedGroups),
            flowOf(matchedCompanies)
        )
    }

    suspend fun randomTarget(): RandomTarget? {
        ensureCacheLoaded()
        val groups = groupsMap.values.toList()
        val artists = artistsMap.values.toList()
        val companies = companiesMap.values.toList()
        val type = chooseRandomTargetType(groups.size, artists.size, companies.size) ?: return null
        return when (type) {
            RandomTargetType.GROUP -> groups.randomOrNull()?.let { RandomTarget.GroupTarget(it) }
            RandomTargetType.ARTIST -> artists.randomOrNull()?.let { RandomTarget.ArtistTarget(it) }
            RandomTargetType.COMPANY -> companies.randomOrNull()?.let { RandomTarget.CompanyTarget(it) }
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
