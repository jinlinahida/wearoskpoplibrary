package com.kpoplibrary.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.Period
import java.util.Locale
import kotlin.random.Random

class LibraryRepository(private val dao: LibraryDao) {
    fun visibleGroupIds(type: String?) = dao.visibleGroupIds(type)
    fun visibleArtistIds(type: String?) = dao.visibleArtistIds(type)
    fun artist(id: Long): Flow<Artist?> = dao.artist(id)

    fun artistTags(artistId: Long): Flow<List<Tag>> = dao.artistTags(artistId)

    fun artistsByTag(tagId: Long, kind: String? = null): Flow<List<ArtistLinkItem>> = dao.artistsByTag(tagId, kind)

    fun tags(): Flow<List<Tag>> = dao.tags()

    fun tag(id: Long): Flow<Tag?> = dao.tag(id)

    fun group(id: Long): Flow<Group?> = dao.group(id)

    fun album(id: Long): Flow<Album?> = dao.album(id)

    fun groupDiscography(id: Long): Flow<Discography> =
        combine(dao.group(id), dao.groupAlbums(id)) { group, albums ->
            discography(null, group, emptyList(), albums)
        }.flowOn(Dispatchers.Default)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun artistDiscography(id: Long): Flow<Discography> = dao.artist(id).flatMapLatest { artist ->
        val groupId = artist?.groupId
        combine(
            dao.artistAlbums(id),
            groupId?.let(dao::group) ?: flowOf(null),
            groupId?.let(dao::groupAlbums) ?: flowOf(emptyList()),
        ) { albums, group, groupAlbums ->
            discography(artist, group, albums, groupAlbums)
        }
    }.flowOn(Dispatchers.Default)

    fun company(id: Long): Flow<Company?> = dao.company(id)

    fun members(groupId: Long): Flow<List<ArtistLinkItem>> = dao.members(groupId)

    fun companyGroups(companyId: Long, kind: String? = null): Flow<List<GroupLinkItem>> = dao.companyGroups(companyId, kind)

    fun databaseInfo(): Flow<DatabaseInfo?> = dao.databaseInfo()

    fun pagedCompanies(kind: String? = null): Flow<List<CompanyBrowseItem>> = dao.companiesBrowse(kind)

    fun companyCategoryCounts(companyId: Long, kind: String? = null): Flow<CompanyCategoryCounts> = dao.companyCategoryCounts(companyId, kind)

    fun pagedGroups(companyId: Long, type: String, kind: String? = null): Flow<List<GroupBrowseItem>> = dao.categoryGroups(companyId, type, kind)

    fun pagedSoloArtists(companyId: Long, kind: String? = null): Flow<List<ArtistBrowseItem>> = dao.soloArtists(companyId, kind)

    fun artistAliases(artistId: Long): Flow<List<ArtistAlias>> = dao.artistAliases(artistId)

    fun timelineEvents(ownerType: String, ownerId: Long): Flow<List<TimelineEvent>> =
        dao.timelineEvents(ownerType, ownerId)

    fun groupsByGeneration(generation: String, international: Boolean, kind: String? = null): Flow<List<GroupSearchItem>> =
        if (international) dao.groupsByGenerationIntl(generation.trim(), kind)
        else dao.groupsByGeneration(generation.trim(), kind)

    fun search(query: String, groupType: String? = null): SearchResults {
        val text = query.trim().replace("!", "!!").replace("%", "!%").replace("_", "!_")
        return SearchResults(
            dao.searchArtists(text, groupType),
            dao.searchGroups(text, groupType),
            dao.searchCompanies(text)
        )
    }

    suspend fun randomTarget(kind: String? = null): RandomTarget? {
        val groupCount = dao.groupCount(kind)
        val artistCount = dao.artistCount(kind)
        val companyCount = dao.companyCount(kind)
        val type = chooseRandomTargetType(groupCount, artistCount, companyCount) ?: return null
        return when (type) {
            RandomTargetType.GROUP -> dao.groupAtOffset(Random.nextInt(groupCount), kind)
                ?.let { RandomTarget.GroupTarget(it) }
            RandomTargetType.ARTIST -> dao.artistAtOffset(Random.nextInt(artistCount), kind)
                ?.let { RandomTarget.ArtistTarget(it) }
            RandomTargetType.COMPANY -> dao.companyAtOffset(Random.nextInt(companyCount), kind)
                ?.let { RandomTarget.CompanyTarget(it) }
        }
    }

    fun favoriteState(targetId: Long, targetType: String) = dao.favorite(targetId, targetType).map {
        when {
            it == null -> FavoriteState.NONE
            it.isBias -> FavoriteState.BIAS
            else -> FavoriteState.FAVORITE
        }
    }

    fun favorites(targetType: String? = null, kind: String? = null) = dao.favorites(targetType, kind)

    internal suspend fun greetingNames(kind: String?) = dao.greetingFavorites(kind).greetingNames()

    suspend fun setFavorite(targetId: Long, targetType: String, favorite: Boolean, confirmedBias: Boolean = false) {
        if (favorite) dao.insertFavorite(Favorite(targetId = targetId, targetType = targetType, createdTime = System.currentTimeMillis()))
        else dao.removeFavorite(targetId, targetType, confirmedBias)
    }

    suspend fun setBias(targetId: Long, targetType: String, isBias: Boolean) =
        dao.setBias(targetId, targetType, isBias)

    fun todayBirthdays(date: LocalDate = LocalDate.now(), kind: String? = null): Flow<List<BirthdayUiModel>> {
        val monthDays = getMonthDaysForDate(date)
        return dao.todayBirthdays(monthDays, kind).map { list ->
            list.map { item ->
                BirthdayUiModel(
                    id = item.id,
                    name = item.name,
                    koreanName = item.koreanName,
                    birthday = item.birthday,
                    groupId = item.groupId,
                    groupName = item.groupName,
                    age = calculateAge(item.birthday, date),
                    isFavorite = item.isFavorite,
                    isBias = item.isBias,
                    isLeapDaySpecial = item.birthday.endsWith("-02-29") && !date.isLeapYear
                )
            }
        }.flowOn(Dispatchers.Default)
    }

    fun todayDebuts(date: LocalDate = LocalDate.now(), kind: String? = null): Flow<List<DebutUiModel>> {
        val monthDays = getMonthDaysForDate(date)
        return dao.todayDebuts(monthDays, kind).map { list ->
            list.map { item ->
                DebutUiModel(
                    id = item.id,
                    name = item.name,
                    koreanName = item.koreanName,
                    type = item.type,
                    debutDate = item.debutDate,
                    anniversaryYears = calculateDebutYears(item.debutDate, date),
                    isFavorite = item.isFavorite,
                    isBias = item.isBias,
                    isLeapDaySpecial = item.debutDate.endsWith("-02-29") && !date.isLeapYear
                )
            }
        }.flowOn(Dispatchers.Default)
    }

    fun eventDaysInMonth(month: Int, kind: String? = null): Flow<Set<Int>> {
        val monthStr = String.format(Locale.ROOT, "%02d", month)
        return dao.eventDaysInMonth(monthStr, kind).map { it.toSet() }.flowOn(Dispatchers.Default)
    }
}

enum class FavoriteState { NONE, FAVORITE, BIAS }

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

data class BirthdayUiModel(
    val id: Long,
    val name: String,
    val koreanName: String,
    val birthday: String,
    val groupId: Long?,
    val groupName: String?,
    val age: Int,
    val isFavorite: Boolean,
    val isLeapDaySpecial: Boolean = false,
    val isBias: Boolean = false
)

data class DebutUiModel(
    val id: Long,
    val name: String,
    val koreanName: String,
    val type: GroupType,
    val debutDate: String,
    val anniversaryYears: Int,
    val isFavorite: Boolean,
    val isLeapDaySpecial: Boolean = false,
    val isBias: Boolean = false
)

fun getMonthDaysForDate(date: LocalDate = LocalDate.now()): List<String> {
    val mmDd = String.format(Locale.ROOT, "%02d-%02d", date.monthValue, date.dayOfMonth)
    return if (!date.isLeapYear && date.monthValue == 2 && date.dayOfMonth == 28) {
        listOf("02-28", "02-29")
    } else {
        listOf(mmDd)
    }
}

fun calculateAge(birthday: String, today: LocalDate = LocalDate.now()): Int {
    return try {
        val birthDate = LocalDate.parse(birthday)
        Period.between(birthDate, today).years.coerceAtLeast(0)
    } catch (_: Exception) {
        0
    }
}

fun calculateDebutYears(debutDate: String, today: LocalDate = LocalDate.now()): Int {
    return try {
        val parsed = LocalDate.parse(debutDate)
        (today.year - parsed.year).coerceAtLeast(0)
    } catch (_: Exception) {
        0
    }
}
