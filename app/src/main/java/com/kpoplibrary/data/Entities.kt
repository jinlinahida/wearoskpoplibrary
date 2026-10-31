package com.kpoplibrary.data

import androidx.room.Entity
import androidx.room.ForeignKey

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
    val representativeWorks: String,
    val description: String,
    /** ACTIVE / HIATUS / DISBANDED */
    val careerStatus: String = "ACTIVE",
    val statusDate: String? = null,
    val statusNote: String? = null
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
    val representativeWorks: String,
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
    val sourceUrl: String? = null
)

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
    val createdTime: Long
)

data class FavoriteListItem(
    val targetId: Long,
    val targetType: String,
    val targetName: String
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
    val isFavorite: Boolean
)

data class TodayDebutItem(
    val id: Long,
    val name: String,
    val koreanName: String,
    val type: GroupType,
    val debutDate: String,
    val isFavorite: Boolean
)
