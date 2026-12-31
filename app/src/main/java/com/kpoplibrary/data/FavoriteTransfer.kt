package com.kpoplibrary.data

import java.time.LocalDate
import java.time.format.DateTimeParseException

internal data class LibraryIdentity(
    val type: String, val id: Long, val name: String, val fields: List<String>?
)

private fun identityFields(name: String, koreanName: String, date: String): List<String>? {
    if (name.isBlank() || koreanName.isBlank()) return null
    return try {
        LocalDate.parse(date)
        listOf(name.trim(), koreanName.trim(), date)
    } catch (_: DateTimeParseException) {
        null
    }
}

internal fun Artist.identity() =
    LibraryIdentity("artist", id, name, identityFields(name, koreanName, birthday))

internal fun Group.identity() =
    LibraryIdentity("group", id, name, identityFields(name, koreanName, debutDate))

internal fun DatabaseSnapshot.identities() =
    artists.map { it.identity() } + groups.map { it.identity() } +
        companies.map { LibraryIdentity("company", it.id, it.name, listOf(it.name.trim()).takeUnless { fields -> fields[0].isEmpty() }) }

internal class LibraryIdentityIndex(identities: List<LibraryIdentity>) {
    val byId = identities.associateBy { it.type to it.id }
    private val byFields = identities.filter { it.fields != null }.groupBy { it.type to it.fields }

    fun uniqueMatch(identity: LibraryIdentity): LibraryIdentity? =
        byFields[identity.type to identity.fields]?.singleOrNull()
}

enum class FavoriteTransferAction { KEEP, MOVE, REMOVE_ON_CONFIRMATION }

data class FavoriteTransferDecision(
    val favorite: Favorite,
    val oldName: String,
    val newId: Long?,
    val sameIdName: String?,
    val reason: String?
) {
    val action: FavoriteTransferAction
        get() = when (newId) {
            null -> FavoriteTransferAction.REMOVE_ON_CONFIRMATION
            favorite.targetId -> FavoriteTransferAction.KEEP
            else -> FavoriteTransferAction.MOVE
        }
}

internal fun compareFavorites(
    favorites: List<Favorite>, old: List<LibraryIdentity>, new: List<LibraryIdentity>,
    trustedBundledArtistCorrections: Map<Long, Long> = emptyMap(),
): List<FavoriteTransferDecision> {
    val source = LibraryIdentityIndex(old)
    val target = LibraryIdentityIndex(new)
    return favorites.map { favorite ->
        val key = favorite.targetType to favorite.targetId
        val previous = source.byId[key]
        val corrected = previous?.takeIf { it.type == "artist" }
            ?.let { trustedBundledArtistCorrections[it.id] }
            ?.let { target.byId["artist" to it] }
        val match = corrected ?: previous?.takeIf { source.uniqueMatch(it) == it }?.let(target::uniqueMatch)
        val reason = when {
            match != null -> null
            previous == null -> "原资料缺失"
            previous.fields == null -> "身份字段缺失或日期无效"
            source.uniqueMatch(previous) == null -> "原库存在重复身份"
            else -> "新库没有唯一匹配的身份"
        }
        FavoriteTransferDecision(favorite, previous?.name ?: "#${favorite.targetId}",
            match?.id, target.byId[key]?.name, reason)
    }
}
