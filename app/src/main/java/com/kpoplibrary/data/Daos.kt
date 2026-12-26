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
        WHERE (name LIKE '%' || :escapedQuery || '%' ESCAPE '!'
           OR koreanName LIKE '%' || :escapedQuery || '%' ESCAPE '!'
           OR chineseName LIKE '%' || :escapedQuery || '%' ESCAPE '!'
           OR fandomName1 LIKE '%' || :escapedQuery || '%' ESCAPE '!'
           OR fandomName2 LIKE '%' || :escapedQuery || '%' ESCAPE '!'
           OR fandomName3 LIKE '%' || :escapedQuery || '%' ESCAPE '!'
           OR fandomName4 LIKE '%' || :escapedQuery || '%' ESCAPE '!'
           OR id IN (SELECT artistId FROM artist_aliases WHERE name LIKE '%' || :escapedQuery || '%' ESCAPE '!'))
          AND (:groupType IS NULL OR groupId IN (SELECT id FROM groups WHERE type = :groupType))
        LIMIT 30
        """
    )
    fun searchArtists(escapedQuery: String, groupType: String? = null): Flow<List<ArtistSearchItem>>
    @Query(
        """
        SELECT id, name, type FROM groups
        WHERE (name LIKE '%' || :escapedQuery || '%' ESCAPE '!'
           OR koreanName LIKE '%' || :escapedQuery || '%' ESCAPE '!'
           OR fandomName1 LIKE '%' || :escapedQuery || '%' ESCAPE '!'
           OR fandomName2 LIKE '%' || :escapedQuery || '%' ESCAPE '!'
           OR fandomName3 LIKE '%' || :escapedQuery || '%' ESCAPE '!'
           OR fandomName4 LIKE '%' || :escapedQuery || '%' ESCAPE '!')
          AND (:groupType IS NULL OR type = :groupType)
        LIMIT 30
        """
    )
    fun searchGroups(escapedQuery: String, groupType: String? = null): Flow<List<GroupSearchItem>>
    @Query("SELECT id, name FROM companies WHERE name LIKE '%' || :escapedQuery || '%' ESCAPE '!' LIMIT 30")
    fun searchCompanies(escapedQuery: String): Flow<List<CompanySearchItem>>
    @Query("SELECT * FROM artists WHERE id = :id") fun artist(id: Long): Flow<Artist?>
    @Query("SELECT * FROM tags ORDER BY category, name") fun tags(): Flow<List<Tag>>
    @Query("SELECT * FROM tags WHERE id = :id") fun tag(id: Long): Flow<Tag?>
    @Query("SELECT t.* FROM tags t INNER JOIN artist_tags at ON at.tagId = t.id WHERE at.artistId = :artistId ORDER BY t.category, t.name")
    fun artistTags(artistId: Long): Flow<List<Tag>>
    @Query("SELECT a.id, a.name FROM artists a INNER JOIN artist_tags at ON at.artistId = a.id WHERE at.tagId = :tagId AND (:kind IS NULL OR a.groupId IN (SELECT id FROM groups WHERE type = :kind)) ORDER BY a.name")
    fun artistsByTag(tagId: Long, kind: String? = null): Flow<List<ArtistLinkItem>>
    @Query("SELECT * FROM groups WHERE id = :id") fun group(id: Long): Flow<Group?>
    @Query("SELECT * FROM albums WHERE id = :id") fun album(id: Long): Flow<Album?>
    @Query(
        """
        SELECT a.* FROM albums a JOIN album_groups g ON g.albumId = a.id
        WHERE g.groupId = :groupId
        ORDER BY a.type = 'SINGLE', a.title LIKE '%remix%', a.releaseDate DESC, a.id DESC
        """
    )
    fun groupAlbums(groupId: Long): Flow<List<Album>>
    @Query(
        """
        SELECT a.* FROM albums a JOIN album_artists ar ON ar.albumId = a.id
        WHERE ar.artistId = :artistId
        ORDER BY a.type = 'SINGLE', a.title LIKE '%remix%', a.releaseDate DESC, a.id DESC
        """
    )
    fun artistAlbums(artistId: Long): Flow<List<Album>>
    @Query("SELECT * FROM companies WHERE id = :id") fun company(id: Long): Flow<Company?>
    @Query("SELECT id, name FROM artists WHERE groupId = :groupId ORDER BY name") fun members(groupId: Long): Flow<List<ArtistLinkItem>>
    @Query("SELECT id, name FROM groups WHERE companyId = :companyId AND (:kind IS NULL OR type = :kind) ORDER BY name") fun companyGroups(companyId: Long, kind: String? = null): Flow<List<GroupLinkItem>>
    @Query("SELECT * FROM database_info WHERE id = 1") fun databaseInfo(): Flow<DatabaseInfo?>
    @Query("SELECT * FROM database_info WHERE id = 1") suspend fun databaseInfoValue(): DatabaseInfo?
    @Query("SELECT id, name, koreanName, type FROM groups")
    suspend fun groupNames(): List<GroupNames>
    @Query("SELECT id, name, koreanName, chineseName, groupId FROM artists")
    suspend fun artistNames(): List<ArtistNames>
    @Query("SELECT artistId, name FROM artist_aliases WHERE verified = 1")
    suspend fun verifiedAliasNames(): List<ArtistAliasName>

    @Query("SELECT * FROM companies ORDER BY id") suspend fun allCompanies(): List<Company>
    @Query("SELECT * FROM groups ORDER BY id") suspend fun allGroups(): List<Group>
    @Query("SELECT * FROM artists ORDER BY id") suspend fun allArtists(): List<Artist>
    @Query("SELECT * FROM albums ORDER BY id") suspend fun allAlbums(): List<Album>
    @Query("SELECT * FROM album_groups ORDER BY groupId, albumId") suspend fun allAlbumGroups(): List<AlbumGroup>
    @Query("SELECT * FROM album_artists ORDER BY artistId, albumId") suspend fun allAlbumArtists(): List<AlbumArtist>
    @Query("SELECT * FROM tags ORDER BY id") suspend fun allTags(): List<Tag>
    @Query("SELECT * FROM artist_tags ORDER BY id") suspend fun allArtistTags(): List<ArtistTag>
    @Query("SELECT * FROM artist_aliases ORDER BY artistId, id") suspend fun allArtistAliases(): List<ArtistAlias>
    @Query("SELECT * FROM artist_aliases WHERE artistId = :artistId ORDER BY isPrimary DESC, CASE confidence WHEN 'HIGH' THEN 0 WHEN 'MEDIUM' THEN 1 ELSE 2 END, id")
    fun artistAliases(artistId: Long): Flow<List<ArtistAlias>>
    @Query("SELECT * FROM timeline_events ORDER BY ownerType, ownerId, sortKey, id")
    suspend fun allTimelineEvents(): List<TimelineEvent>
    @Query("SELECT * FROM timeline_events WHERE ownerType = :ownerType AND ownerId = :ownerId ORDER BY sortKey ASC, id ASC")
    fun timelineEvents(ownerType: String, ownerId: Long): Flow<List<TimelineEvent>>
    @Query("SELECT c.id, c.name, COUNT(g.id) AS groupCount FROM companies c LEFT JOIN groups g ON g.companyId = c.id GROUP BY c.id ORDER BY c.name")
    fun pagedCompanies(): PagingSource<Int, CompanyBrowseItem>
    @Query("SELECT c.id, c.name, COUNT(g.id) AS groupCount FROM companies c LEFT JOIN groups g ON g.companyId = c.id AND (:kind IS NULL OR g.type = :kind) GROUP BY c.id ORDER BY c.name")
    fun companiesBrowse(kind: String? = null): Flow<List<CompanyBrowseItem>>
    @Query("SELECT COALESCE(SUM(CASE WHEN type = 'BOY' THEN 1 ELSE 0 END), 0) AS boyGroupCount, COALESCE(SUM(CASE WHEN type = 'GIRL' THEN 1 ELSE 0 END), 0) AS girlGroupCount, (SELECT COUNT(*) FROM artists WHERE companyId = :companyId AND groupId IS NULL AND :kind IS NULL) AS soloCount FROM groups WHERE companyId = :companyId AND (:kind IS NULL OR type = :kind)")
    fun companyCategoryCounts(companyId: Long, kind: String? = null): Flow<CompanyCategoryCounts>
    @Query("SELECT g.id, g.name, g.debutDate, COUNT(a.id) AS memberCount FROM groups g LEFT JOIN artists a ON a.groupId = g.id WHERE g.companyId = :companyId AND g.type = :type GROUP BY g.id ORDER BY g.debutDate DESC, g.name")
    fun pagedGroups(companyId: Long, type: String): PagingSource<Int, GroupBrowseItem>
    @Query("SELECT g.id, g.name, g.debutDate, COUNT(a.id) AS memberCount FROM groups g LEFT JOIN artists a ON a.groupId = g.id WHERE g.companyId = :companyId AND g.type = :type AND (:kind IS NULL OR g.type = :kind) GROUP BY g.id ORDER BY g.debutDate DESC, g.name")
    fun categoryGroups(companyId: Long, type: String, kind: String? = null): Flow<List<GroupBrowseItem>>
    @Query("SELECT a.id, a.name, g.name AS groupName FROM artists a LEFT JOIN groups g ON a.groupId = g.id WHERE a.companyId = :companyId AND a.groupId IS NULL ORDER BY a.name")
    fun pagedSoloArtists(companyId: Long): PagingSource<Int, ArtistBrowseItem>
    @Query("SELECT a.id, a.name, g.name AS groupName FROM artists a LEFT JOIN groups g ON a.groupId = g.id WHERE a.companyId = :companyId AND a.groupId IS NULL AND :kind IS NULL ORDER BY a.name")
    fun soloArtists(companyId: Long, kind: String? = null): Flow<List<ArtistBrowseItem>>
    @Query("SELECT id, name, type FROM groups WHERE TRIM(generation) = :generation AND (:kind IS NULL OR type = :kind) ORDER BY type, name")
    fun groupsByGeneration(generation: String, kind: String? = null): Flow<List<GroupSearchItem>>
    @Query("SELECT id, name, type FROM groups WHERE TRIM(generationIntl) = :generation AND (:kind IS NULL OR type = :kind) ORDER BY type, name")
    fun groupsByGenerationIntl(generation: String, kind: String? = null): Flow<List<GroupSearchItem>>
    @Query("SELECT COUNT(*) FROM groups WHERE (:kind IS NULL OR type = :kind)") suspend fun groupCount(kind: String? = null): Int
    @Query("SELECT COUNT(*) FROM artists WHERE (:kind IS NULL OR groupId IN (SELECT id FROM groups WHERE type = :kind))") suspend fun artistCount(kind: String? = null): Int
    @Query("SELECT COUNT(*) FROM companies WHERE (:kind IS NULL OR id IN (SELECT companyId FROM groups WHERE type = :kind) OR id IN (SELECT companyId FROM artists WHERE groupId IN (SELECT id FROM groups WHERE type = :kind)))") suspend fun companyCount(kind: String? = null): Int
    @Query("SELECT * FROM groups WHERE (:kind IS NULL OR type = :kind) ORDER BY id LIMIT 1 OFFSET :offset") suspend fun groupAtOffset(offset: Int, kind: String? = null): Group?
    @Query("SELECT * FROM artists WHERE (:kind IS NULL OR groupId IN (SELECT id FROM groups WHERE type = :kind)) ORDER BY id LIMIT 1 OFFSET :offset") suspend fun artistAtOffset(offset: Int, kind: String? = null): Artist?
    @Query("SELECT * FROM companies WHERE (:kind IS NULL OR id IN (SELECT companyId FROM groups WHERE type = :kind) OR id IN (SELECT companyId FROM artists WHERE groupId IN (SELECT id FROM groups WHERE type = :kind))) ORDER BY id LIMIT 1 OFFSET :offset") suspend fun companyAtOffset(offset: Int, kind: String? = null): Company?
    @Query("SELECT * FROM favorites WHERE targetId = :targetId AND targetType = :targetType")
    fun favorite(targetId: Long, targetType: String): Flow<Favorite?>

    @Query(
        """
        SELECT f.targetId, f.targetType, COALESCE(a.name, g.name, c.name) AS targetName, f.isBias
        FROM favorites f
        LEFT JOIN artists a ON f.targetType = 'artist' AND f.targetId = a.id
        LEFT JOIN groups g ON f.targetType = 'group' AND f.targetId = g.id
        LEFT JOIN companies c ON f.targetType = 'company' AND f.targetId = c.id
        WHERE (:targetType IS NULL OR f.targetType = :targetType)
          AND (a.id IS NOT NULL OR g.id IS NOT NULL OR c.id IS NOT NULL)
          AND (:kind IS NULL OR c.id IS NOT NULL OR g.type = :kind
               OR a.groupId IN (SELECT id FROM groups WHERE type = :kind))
        ORDER BY f.createdTime DESC, f.id DESC
        """
    )
    fun favorites(targetType: String?, kind: String? = null): Flow<List<FavoriteListItem>>

    @Query(
        """
        SELECT f.isBias, g.name AS groupName,
               g.fandomName1, g.fandomName2, g.fandomName3, g.fandomName4,
               a.name AS artistName, a.chineseName
        FROM favorites f
        LEFT JOIN groups g ON f.targetType = 'group' AND f.targetId = g.id
        LEFT JOIN artists a ON f.targetType = 'artist' AND f.targetId = a.id
        WHERE (g.id IS NOT NULL OR a.id IS NOT NULL)
          AND (:kind IS NULL OR g.type = :kind OR a.groupId IN (SELECT id FROM groups WHERE type = :kind))
        ORDER BY f.isBias DESC, f.id
        """
    )
    suspend fun greetingFavorites(kind: String?): List<GreetingFavorite>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertCompanies(items: List<Company>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertGroups(items: List<Group>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertArtists(items: List<Artist>)
    @Insert suspend fun insertAlbums(items: List<Album>)
    @Insert suspend fun insertAlbumGroups(items: List<AlbumGroup>)
    @Insert suspend fun insertAlbumArtists(items: List<AlbumArtist>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTags(items: List<Tag>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertArtistTags(items: List<ArtistTag>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertArtistAliases(items: List<ArtistAlias>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTimelineEvents(items: List<TimelineEvent>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertDatabaseInfo(item: DatabaseInfo)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertFavorite(item: Favorite)
    @Query("""
        UPDATE favorites SET isBias = :isBias
        WHERE targetId = :targetId AND targetType = :targetType AND targetType IN ('artist', 'group')
    """)
    suspend fun setBias(targetId: Long, targetType: String, isBias: Boolean)

    // A tap on a regular favorite must never remove a newly promoted bias.
    @Query("DELETE FROM favorites WHERE targetId = :targetId AND targetType = :targetType AND isBias = :confirmedBias")
    suspend fun removeFavorite(targetId: Long, targetType: String, confirmedBias: Boolean)
    @Query("DELETE FROM artist_tags") suspend fun deleteAllArtistTags()
    @Query("DELETE FROM albums") suspend fun deleteAllAlbums()
    @Query("DELETE FROM artist_aliases") suspend fun deleteAllArtistAliases()
    @Query("DELETE FROM timeline_events") suspend fun deleteAllTimelineEvents()
    @Query("DELETE FROM artists") suspend fun deleteAllArtists()
    @Query("DELETE FROM groups") suspend fun deleteAllGroups()
    @Query("DELETE FROM companies") suspend fun deleteAllCompanies()
    @Query("DELETE FROM tags") suspend fun deleteAllTags()
    @Query("DELETE FROM database_info") suspend fun deleteDatabaseInfo()
    @Query("SELECT * FROM favorites ORDER BY id") suspend fun allFavorites(): List<Favorite>
    @Query("DELETE FROM favorites") suspend fun deleteAllFavorites()
    @Insert suspend fun restoreFavorites(items: List<Favorite>)
    @Query("SELECT * FROM library_source WHERE id = 1") suspend fun librarySource(): LibrarySource?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveLibrarySource(source: LibrarySource)


    @Query(
        """
        SELECT a.id, a.name, a.koreanName, a.birthday, a.groupId, g.name AS groupName,
               f.id IS NOT NULL AS isFavorite, COALESCE(f.isBias, 0) AS isBias
        FROM artists a
        LEFT JOIN groups g ON a.groupId = g.id
        LEFT JOIN favorites f ON f.targetType = 'artist' AND f.targetId = a.id
        WHERE length(a.birthday) = 10 AND SUBSTR(a.birthday, 6, 5) IN (:monthDays)
          AND (:kind IS NULL OR g.type = :kind)
        ORDER BY isBias DESC, isFavorite DESC, a.name ASC
        """
    )
    fun todayBirthdays(monthDays: List<String>, kind: String? = null): Flow<List<TodayBirthdayItem>>

    @Query(
        """
        SELECT g.id, g.name, g.koreanName, g.type, g.debutDate,
               f.id IS NOT NULL AS isFavorite, COALESCE(f.isBias, 0) AS isBias
        FROM groups g
        LEFT JOIN favorites f ON f.targetType = 'group' AND f.targetId = g.id
        WHERE length(g.debutDate) = 10 AND SUBSTR(g.debutDate, 6, 5) IN (:monthDays)
          AND (:kind IS NULL OR g.type = :kind)
        ORDER BY isBias DESC, isFavorite DESC, g.debutDate ASC, g.name ASC
        """
    )
    fun todayDebuts(monthDays: List<String>, kind: String? = null): Flow<List<TodayDebutItem>>

    @Query(
        """
        SELECT DISTINCT CAST(SUBSTR(birthday, 9, 2) AS INTEGER)
        FROM artists
        WHERE length(birthday) = 10 AND SUBSTR(birthday, 6, 2) = :monthStr
          AND (:kind IS NULL OR groupId IN (SELECT id FROM groups WHERE type = :kind))
        UNION
        SELECT DISTINCT CAST(SUBSTR(debutDate, 9, 2) AS INTEGER)
        FROM groups
        WHERE length(debutDate) = 10 AND SUBSTR(debutDate, 6, 2) = :monthStr
          AND (:kind IS NULL OR type = :kind)
        """
    )
    fun eventDaysInMonth(monthStr: String, kind: String? = null): Flow<List<Int>>

    @Query("SELECT id FROM groups WHERE :kind IS NULL OR type = :kind")
    fun visibleGroupIds(kind: String?): Flow<List<Long>>

    @Query("SELECT id FROM artists WHERE :kind IS NULL OR groupId IN (SELECT id FROM groups WHERE type = :kind)")
    fun visibleArtistIds(kind: String?): Flow<List<Long>>

}
