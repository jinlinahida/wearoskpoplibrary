package com.kpoplibrary.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.paging.PagingSource
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {
    @Query(
        """
        SELECT id, name FROM artists
        WHERE name LIKE '%' || :query || '%'
           OR koreanName LIKE '%' || :query || '%'
           OR chineseName LIKE '%' || :query || '%'
           OR id IN (SELECT artistId FROM artist_aliases WHERE name LIKE '%' || :query || '%')
        LIMIT 30
        """
    )
    fun searchArtists(query: String): Flow<List<ArtistSearchItem>>
    @Query("SELECT id, name, type FROM groups WHERE name LIKE '%' || :query || '%' OR koreanName LIKE '%' || :query || '%' LIMIT 30")
    fun searchGroups(query: String): Flow<List<GroupSearchItem>>
    @Query("SELECT id, name FROM companies WHERE name LIKE '%' || :query || '%' LIMIT 30")
    fun searchCompanies(query: String): Flow<List<CompanySearchItem>>
    @Query("SELECT * FROM artists WHERE id = :id") fun artist(id: Long): Flow<Artist?>
    @Query("SELECT * FROM tags ORDER BY category, name") fun tags(): Flow<List<Tag>>
    @Query("SELECT * FROM tags WHERE id = :id") fun tag(id: Long): Flow<Tag?>
    @Query("SELECT * FROM tags WHERE name = :name LIMIT 1") suspend fun tagByName(name: String): Tag?
    @Query("SELECT COALESCE(MAX(id), 0) + 1 FROM tags") suspend fun nextTagId(): Long
    @Query("SELECT t.* FROM tags t INNER JOIN artist_tags at ON at.tagId = t.id WHERE at.artistId = :artistId ORDER BY t.category, t.name")
    fun artistTags(artistId: Long): Flow<List<Tag>>
    @Query("SELECT a.id, a.name FROM artists a INNER JOIN artist_tags at ON at.artistId = a.id WHERE at.tagId = :tagId ORDER BY a.name")
    fun artistsByTag(tagId: Long): Flow<List<ArtistLinkItem>>
    @Query("SELECT * FROM groups WHERE id = :id") fun group(id: Long): Flow<Group?>
    @Query("SELECT * FROM companies WHERE id = :id") fun company(id: Long): Flow<Company?>
    @Query("SELECT id, name FROM artists WHERE groupId = :groupId ORDER BY name") fun members(groupId: Long): Flow<List<ArtistLinkItem>>
    @Query("SELECT id, name FROM groups WHERE companyId = :companyId ORDER BY name") fun companyGroups(companyId: Long): Flow<List<GroupLinkItem>>
    @Query("SELECT * FROM database_info WHERE id = 1") fun databaseInfo(): Flow<DatabaseInfo?>
    @Query("SELECT * FROM database_info WHERE id = 1") suspend fun databaseInfoValue(): DatabaseInfo?
    @Query("SELECT * FROM companies ORDER BY id") suspend fun allCompanies(): List<Company>
    @Query("SELECT * FROM groups ORDER BY id") suspend fun allGroups(): List<Group>
    @Query("SELECT * FROM artists ORDER BY id") suspend fun allArtists(): List<Artist>
    @Query("SELECT * FROM tags ORDER BY id") suspend fun allTags(): List<Tag>
    @Query("SELECT * FROM artist_tags ORDER BY id") suspend fun allArtistTags(): List<ArtistTag>
    @Query("SELECT * FROM artist_aliases ORDER BY artistId, id") suspend fun allArtistAliases(): List<ArtistAlias>
    @Query("SELECT * FROM artist_aliases WHERE artistId = :artistId ORDER BY isPrimary DESC, CASE confidence WHEN 'HIGH' THEN 0 WHEN 'MEDIUM' THEN 1 ELSE 2 END, id")
    fun artistAliases(artistId: Long): Flow<List<ArtistAlias>>
    @Query("SELECT c.id, c.name, COUNT(g.id) AS groupCount FROM companies c LEFT JOIN groups g ON g.companyId = c.id GROUP BY c.id ORDER BY c.name")
    fun pagedCompanies(): PagingSource<Int, CompanyBrowseItem>
    @Query("SELECT c.id, c.name, COUNT(g.id) AS groupCount FROM companies c LEFT JOIN groups g ON g.companyId = c.id GROUP BY c.id ORDER BY c.name")
    fun companiesBrowse(): Flow<List<CompanyBrowseItem>>
    @Query("SELECT COALESCE(SUM(CASE WHEN type = 'BOY' THEN 1 ELSE 0 END), 0) AS boyGroupCount, COALESCE(SUM(CASE WHEN type = 'GIRL' THEN 1 ELSE 0 END), 0) AS girlGroupCount, (SELECT COUNT(*) FROM artists WHERE companyId = :companyId AND groupId IS NULL) AS soloCount FROM groups WHERE companyId = :companyId")
    fun companyCategoryCounts(companyId: Long): Flow<CompanyCategoryCounts>
    @Query("SELECT g.id, g.name, g.debutDate, COUNT(a.id) AS memberCount FROM groups g LEFT JOIN artists a ON a.groupId = g.id WHERE g.companyId = :companyId AND g.type = :type GROUP BY g.id ORDER BY g.debutDate DESC, g.name")
    fun pagedGroups(companyId: Long, type: String): PagingSource<Int, GroupBrowseItem>
    @Query("SELECT g.id, g.name, g.debutDate, COUNT(a.id) AS memberCount FROM groups g LEFT JOIN artists a ON a.groupId = g.id WHERE g.companyId = :companyId AND g.type = :type GROUP BY g.id ORDER BY g.debutDate DESC, g.name")
    fun categoryGroups(companyId: Long, type: String): Flow<List<GroupBrowseItem>>
    @Query("SELECT a.id, a.name, g.name AS groupName FROM artists a LEFT JOIN groups g ON a.groupId = g.id WHERE a.companyId = :companyId AND a.groupId IS NULL ORDER BY a.name")
    fun pagedSoloArtists(companyId: Long): PagingSource<Int, ArtistBrowseItem>
    @Query("SELECT a.id, a.name, g.name AS groupName FROM artists a LEFT JOIN groups g ON a.groupId = g.id WHERE a.companyId = :companyId AND a.groupId IS NULL ORDER BY a.name")
    fun soloArtists(companyId: Long): Flow<List<ArtistBrowseItem>>
    @Query("SELECT id, name, type FROM groups WHERE TRIM(generation) = :generation ORDER BY type, name")
    fun groupsByGeneration(generation: String): Flow<List<GroupSearchItem>>
    @Query("SELECT id, name, type FROM groups WHERE TRIM(generationIntl) = :generation ORDER BY type, name")
    fun groupsByGenerationIntl(generation: String): Flow<List<GroupSearchItem>>
    @Query("SELECT COUNT(*) FROM groups") suspend fun groupCount(): Int
    @Query("SELECT COUNT(*) FROM artists") suspend fun artistCount(): Int
    @Query("SELECT COUNT(*) FROM companies") suspend fun companyCount(): Int
    @Query("SELECT * FROM groups ORDER BY id LIMIT 1 OFFSET :offset") suspend fun groupAtOffset(offset: Int): Group?
    @Query("SELECT * FROM artists ORDER BY id LIMIT 1 OFFSET :offset") suspend fun artistAtOffset(offset: Int): Artist?
    @Query("SELECT * FROM companies ORDER BY id LIMIT 1 OFFSET :offset") suspend fun companyAtOffset(offset: Int): Company?
    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE targetId = :targetId AND targetType = :targetType)")
    fun isFavorite(targetId: Long, targetType: String): Flow<Boolean>
    @Query("SELECT targetId, targetType, COALESCE(a.name, g.name, c.name) AS targetName FROM favorites f LEFT JOIN artists a ON f.targetType = 'artist' AND f.targetId = a.id LEFT JOIN groups g ON f.targetType = 'group' AND f.targetId = g.id LEFT JOIN companies c ON f.targetType = 'company' AND f.targetId = c.id WHERE f.targetType = :targetType ORDER BY f.createdTime DESC")
    fun favorites(targetType: String): Flow<List<FavoriteListItem>>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertCompanies(items: List<Company>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertGroups(items: List<Group>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertArtists(items: List<Artist>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTags(items: List<Tag>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertArtistTags(items: List<ArtistTag>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertArtistAliases(items: List<ArtistAlias>)
    @Query("DELETE FROM artist_tags WHERE artistId IN (:artistIds)")
    suspend fun deleteArtistTagsForArtists(artistIds: List<Long>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertDatabaseInfo(item: DatabaseInfo)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertFavorite(item: Favorite)
    @Query("DELETE FROM favorites WHERE targetId = :targetId AND targetType = :targetType")
    suspend fun removeFavorite(targetId: Long, targetType: String)
    @Query("DELETE FROM artist_tags") suspend fun deleteAllArtistTags()
    @Query("DELETE FROM artist_aliases") suspend fun deleteAllArtistAliases()
    @Query("DELETE FROM artists") suspend fun deleteAllArtists()
    @Query("DELETE FROM groups") suspend fun deleteAllGroups()
    @Query("DELETE FROM companies") suspend fun deleteAllCompanies()
    @Query("DELETE FROM tags") suspend fun deleteAllTags()
    @Query("DELETE FROM database_info") suspend fun deleteDatabaseInfo()
    @Query(
        """
        DELETE FROM favorites
        WHERE (targetType = 'artist' AND targetId NOT IN (SELECT id FROM artists))
           OR (targetType = 'group' AND targetId NOT IN (SELECT id FROM groups))
           OR (targetType = 'company' AND targetId NOT IN (SELECT id FROM companies))
        """
    )
    suspend fun deleteInvalidFavorites()

    @Query(
        """
        SELECT a.id, a.name, a.koreanName, a.birthday, a.groupId, g.name AS groupName,
               EXISTS(SELECT 1 FROM favorites f WHERE f.targetType = 'artist' AND f.targetId = a.id) AS isFavorite
        FROM artists a
        LEFT JOIN groups g ON a.groupId = g.id
        WHERE length(a.birthday) = 10 AND SUBSTR(a.birthday, 6, 5) IN (:monthDays)
        ORDER BY isFavorite DESC, a.name ASC
        """
    )
    fun todayBirthdays(monthDays: List<String>): Flow<List<TodayBirthdayItem>>

    @Query(
        """
        SELECT g.id, g.name, g.koreanName, g.type, g.debutDate,
               EXISTS(SELECT 1 FROM favorites f WHERE f.targetType = 'group' AND f.targetId = g.id) AS isFavorite
        FROM groups g
        WHERE length(g.debutDate) = 10 AND SUBSTR(g.debutDate, 6, 5) IN (:monthDays)
        ORDER BY isFavorite DESC, g.debutDate ASC, g.name ASC
        """
    )
    fun todayDebuts(monthDays: List<String>): Flow<List<TodayDebutItem>>

    @Query(
        """
        SELECT DISTINCT CAST(SUBSTR(birthday, 9, 2) AS INTEGER)
        FROM artists
        WHERE length(birthday) = 10 AND SUBSTR(birthday, 6, 2) = :monthStr
        UNION
        SELECT DISTINCT CAST(SUBSTR(debutDate, 9, 2) AS INTEGER)
        FROM groups
        WHERE length(debutDate) = 10 AND SUBSTR(debutDate, 6, 2) = :monthStr
        """
    )
    fun eventDaysInMonth(monthStr: String): Flow<List<Int>>
}
