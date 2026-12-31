package com.kpoplibrary.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.TypeConverters

enum class GroupType { BOY, GIRL, MIXED }

@Entity(tableName = "companies")
data class Company(
    @androidx.room.PrimaryKey val id: Long,
    val name: String,
    val description: String
)

@Entity(
    tableName = "groups",
    indices = [
        androidx.room.Index("companyId"),
        androidx.room.Index(value = ["companyId", "type"])
    ]
)
data class Group(
    @androidx.room.PrimaryKey val id: Long,
    val name: String,
    val koreanName: String,
    val type: GroupType,
    val companyId: Long,
    val debutDate: String,
    /** 中国粉圈口径（六代）。 */
    val generation: String,
    /** 国际口径（五代）。 */
    val generationIntl: String = "",
    @field:TypeConverters(WorkTitleConverters::class)
    val representativeWorks: List<String>,
    val description: String,
    /** ACTIVE / HIATUS / DISBANDED */
    val careerStatus: String = "ACTIVE",
    val statusDate: String? = null,
    val statusNote: String? = null,
    /** 粉丝名槽位 1~4，按槽位顺序展示，空槽忽略。 */
    val fandomName1: String? = null,
    val fandomName2: String? = null,
    val fandomName3: String? = null,
    val fandomName4: String? = null
)

@Entity(
    tableName = "artists",
    indices = [
        androidx.room.Index("groupId"),
        androidx.room.Index("companyId")
    ]
)
data class Artist(
    @androidx.room.PrimaryKey val id: Long,
    val name: String,
    val koreanName: String,
    val birthday: String,
    val debutDate: String,
    val groupId: Long?,
    val companyId: Long,
    @field:TypeConverters(WorkTitleConverters::class)
    val representativeWorks: List<String>,
    val description: String,
    val chineseName: String?,
    val nationality: String?,
    val mbti: String?,
    val emoji: String?,
    val position: String?,
    val favoriteFood: String?,
    val favoriteColor: String?,
    val animalSymbol: String?,
    val funFacts: String?,
    /** CURRENT / FORMER */
    val memberStatus: String = "CURRENT",
    /** ALIVE / DECEASED */
    val lifeStatus: String = "ALIVE",
    val statusDate: String? = null,
    val statusNote: String? = null,
    val sourceUrl: String? = null,
    /** 粉丝名槽位 1~4，按槽位顺序展示，空槽忽略。 */
    val fandomName1: String? = null,
    val fandomName2: String? = null,
    val fandomName3: String? = null,
    val fandomName4: String? = null,
    /** 出生名 / 本名（原文拼写）。 */
    val birthName: String? = null,
    val zodiac: String? = null,
    val chineseZodiac: String? = null,
    val height: String? = null,
    val weight: String? = null,
    val bloodType: String? = null,
    val favoriteFruit: String? = null,
    val favoriteSnack: String? = null
)

/** 过滤空槽并按槽位顺序用「/」拼接，例如「S2U/哈啾」。 */
fun joinFandomNames(vararg names: String?): String =
    names.mapNotNull { it?.trim()?.takeIf(String::isNotBlank) }.joinToString("/")

val Group.fandomDisplayName: String
    get() = joinFandomNames(fandomName1, fandomName2, fandomName3, fandomName4)

val Artist.fandomDisplayName: String
    get() = joinFandomNames(fandomName1, fandomName2, fandomName3, fandomName4)

@Entity(
    tableName = "artist_aliases",
    foreignKeys = [
        ForeignKey(
            entity = Artist::class,
            parentColumns = ["id"],
            childColumns = ["artistId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [androidx.room.Index("artistId")]
)
data class ArtistAlias(
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Long = 0,
    val artistId: Long,
    val name: String,
    /** OFFICIAL_HANJA / OFFICIAL_CN / STAGE_CN / FAN_TRANSLIT / NICKNAME / MISSPELLING / ROMANIZED / KOREAN / JAPANESE */
    val kind: String,
    val language: String = "zh",
    val isPrimary: Boolean = false,
    val verified: Boolean = true,
    /** HIGH / MEDIUM / LOW */
    val confidence: String = "MEDIUM",
    val source: String? = null
)

@Entity(
    tableName = "timeline_events",
    indices = [
        androidx.room.Index(value = ["ownerType", "ownerId"]),
        androidx.room.Index(value = ["ownerType", "ownerId", "sortKey"])
    ]
)
data class TimelineEvent(
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** ARTIST / GROUP */
    val ownerType: String,
    val ownerId: Long,
    /** 展示用日期文本，例如「2025.02.24」或「2025」。 */
    val dateText: String,
    /** 排序键：yyyyMMdd，仅年份为 yyyy0000。 */
    val sortKey: Int,
    val title: String,
    val description: String = "",
    val category: String = ""
)

@Entity(tableName = "tags")
data class Tag(
    @androidx.room.PrimaryKey val id: Long,
    val name: String,
    val emoji: String?,
    val category: String
)

@Entity(
    tableName = "artist_tags",
    foreignKeys = [
        ForeignKey(
            entity = Artist::class,
            parentColumns = ["id"],
            childColumns = ["artistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Tag::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        androidx.room.Index("artistId"),
        androidx.room.Index("tagId"),
        androidx.room.Index(value = ["artistId", "tagId"], unique = true)
    ]
)
data class ArtistTag(
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Long = 0,
    val artistId: Long,
    val tagId: Long
)

@Entity(tableName = "database_info")
data class DatabaseInfo(
    @androidx.room.PrimaryKey val id: Int = 1,
    val databaseVersion: Int,
    val lastUpdateDate: String
)

@Entity(
    tableName = "favorites",
    indices = [androidx.room.Index(value = ["targetId", "targetType"], unique = true)]
)
data class Favorite(
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Long = 0,
    val targetId: Long,
    val targetType: String,
    val createdTime: Long,
    @ColumnInfo(defaultValue = "0") val isBias: Boolean = false
)

data class FavoriteListItem(
    val targetId: Long,
    val targetType: String,
    val targetName: String,
    val isBias: Boolean
)

data class CompanyBrowseItem(
    val id: Long,
    val name: String,
    val groupCount: Int
)

data class CompanyCategoryCounts(
    val boyGroupCount: Int,
    val girlGroupCount: Int,
    val soloCount: Int
)

data class GroupBrowseItem(
    val id: Long,
    val name: String,
    val debutDate: String,
    val memberCount: Int
)

data class ArtistBrowseItem(
    val id: Long,
    val name: String,
    val groupName: String?
)

/** 资讯的本地身份校验只需要名字和成员关系。 */
data class GroupNames(val id: Long, val name: String, val koreanName: String, val type: GroupType)
data class ArtistNames(
    val id: Long, val name: String, val koreanName: String, val chineseName: String?, val groupId: Long?,
)
data class ArtistAliasName(val artistId: Long, val name: String)

data class ArtistSearchItem(val id: Long, val name: String)
data class GroupSearchItem(val id: Long, val name: String, val type: GroupType)
data class CompanySearchItem(val id: Long, val name: String)
data class ArtistLinkItem(val id: Long, val name: String)
data class GroupLinkItem(val id: Long, val name: String)

data class TodayBirthdayItem(
    val id: Long,
    val name: String,
    val koreanName: String,
    val birthday: String,
    val groupId: Long?,
    val groupName: String?,
    val isFavorite: Boolean,
    val isBias: Boolean
)

data class TodayDebutItem(
    val id: Long,
    val name: String,
    val koreanName: String,
    val type: GroupType,
    val debutDate: String,
    val isFavorite: Boolean,
    val isBias: Boolean
)

@Entity(tableName = "library_source")
data class LibrarySource(
    @androidx.room.PrimaryKey val id: Int = 1,
    val custom: Boolean
)
