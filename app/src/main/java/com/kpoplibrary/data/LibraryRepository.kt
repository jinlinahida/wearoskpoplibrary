package com.kpoplibrary.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.Period
import kotlin.random.Random

class LibraryRepository(private val dao: LibraryDao) {
    fun artist(id: Long): Flow<Artist?> = dao.artist(id)

    fun artistTags(artistId: Long): Flow<List<Tag>> = dao.artistTags(artistId)

    fun artistsByTag(tagId: Long): Flow<List<ArtistLinkItem>> = dao.artistsByTag(tagId)

    fun tags(): Flow<List<Tag>> = dao.tags()

    fun tag(id: Long): Flow<Tag?> = dao.tag(id)

    fun group(id: Long): Flow<Group?> = dao.group(id)

    fun company(id: Long): Flow<Company?> = dao.company(id)

    fun members(groupId: Long): Flow<List<ArtistLinkItem>> = dao.members(groupId)

    fun companyGroups(companyId: Long): Flow<List<GroupLinkItem>> = dao.companyGroups(companyId)

    fun databaseInfo(): Flow<DatabaseInfo?> = dao.databaseInfo()

    fun pagedCompanies(): Flow<List<CompanyBrowseItem>> = dao.companiesBrowse()

    fun companyCategoryCounts(companyId: Long): Flow<CompanyCategoryCounts> = dao.companyCategoryCounts(companyId)

    fun pagedGroups(companyId: Long, type: String): Flow<List<GroupBrowseItem>> = dao.categoryGroups(companyId, type)

    fun pagedSoloArtists(companyId: Long): Flow<List<ArtistBrowseItem>> = dao.soloArtists(companyId)

    fun artistAliases(artistId: Long): Flow<List<ArtistAlias>> = dao.artistAliases(artistId)

    fun groupsByGeneration(generation: String, international: Boolean): Flow<List<GroupSearchItem>> =
        if (international) dao.groupsByGenerationIntl(generation.trim())
        else dao.groupsByGeneration(generation.trim())

    fun search(query: String): SearchResults {
        val text = query.trim()
        return SearchResults(
            dao.searchArtists(text),
            dao.searchGroups(text),
            dao.searchCompanies(text)
        )
    }

    suspend fun randomTarget(): RandomTarget? {
        val groupCount = dao.groupCount()
        val artistCount = dao.artistCount()
        val companyCount = dao.companyCount()
        val type = chooseRandomTargetType(groupCount, artistCount, companyCount) ?: return null
        return when (type) {
            RandomTargetType.GROUP -> dao.groupAtOffset(Random.nextInt(groupCount))
                ?.let { RandomTarget.GroupTarget(it) }
            RandomTargetType.ARTIST -> dao.artistAtOffset(Random.nextInt(artistCount))
                ?.let { RandomTarget.ArtistTarget(it) }
            RandomTargetType.COMPANY -> dao.companyAtOffset(Random.nextInt(companyCount))
                ?.let { RandomTarget.CompanyTarget(it) }
        }
    }

    fun isFavorite(targetId: Long, targetType: String) = dao.isFavorite(targetId, targetType)
    fun favorites(targetType: String) = dao.favorites(targetType)
    suspend fun setFavorite(targetId: Long, targetType: String, favorite: Boolean) {
        if (favorite) dao.insertFavorite(Favorite(targetId = targetId, targetType = targetType, createdTime = System.currentTimeMillis()))
        else dao.removeFavorite(targetId, targetType)
    }

    fun todayBirthdays(date: LocalDate = LocalDate.now()): Flow<List<BirthdayUiModel>> {
        val monthDays = getMonthDaysForDate(date)
        return dao.todayBirthdays(monthDays).map { list ->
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
                    isLeapDaySpecial = item.birthday.endsWith("-02-29") && !date.isLeapYear
                )
            }
        }.flowOn(Dispatchers.Default)
    }

    fun todayDebuts(date: LocalDate = LocalDate.now()): Flow<List<DebutUiModel>> {
        val monthDays = getMonthDaysForDate(date)
        return dao.todayDebuts(monthDays).map { list ->
            list.map { item ->
                DebutUiModel(
                    id = item.id,
                    name = item.name,
                    koreanName = item.koreanName,
                    type = item.type,
                    debutDate = item.debutDate,
                    anniversaryYears = calculateDebutYears(item.debutDate, date),
                    isFavorite = item.isFavorite,
                    isLeapDaySpecial = item.debutDate.endsWith("-02-29") && !date.isLeapYear
                )
            }
        }.flowOn(Dispatchers.Default)
    }

    fun eventDaysInMonth(month: Int): Flow<Set<Int>> {
        val monthStr = String.format("%02d", month)
        return dao.eventDaysInMonth(monthStr).map { it.toSet() }.flowOn(Dispatchers.Default)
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

data class BirthdayUiModel(
    val id: Long,
    val name: String,
    val koreanName: String,
    val birthday: String,
    val groupId: Long?,
    val groupName: String?,
    val age: Int,
    val isFavorite: Boolean,
    val isLeapDaySpecial: Boolean = false
)

data class DebutUiModel(
    val id: Long,
    val name: String,
    val koreanName: String,
    val type: GroupType,
    val debutDate: String,
    val anniversaryYears: Int,
    val isFavorite: Boolean,
    val isLeapDaySpecial: Boolean = false
)

fun getMonthDaysForDate(date: LocalDate = LocalDate.now()): List<String> {
    val mmDd = String.format("%02d-%02d", date.monthValue, date.dayOfMonth)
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
