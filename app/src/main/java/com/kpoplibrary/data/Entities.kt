package com.kpoplibrary.data

import androidx.room.Entity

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
    val generation: String,
    val representativeWorks: String,
    val description: String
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
    val description: String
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
