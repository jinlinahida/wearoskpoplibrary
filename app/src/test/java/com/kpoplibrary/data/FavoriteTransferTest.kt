package com.kpoplibrary.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FavoriteTransferTest {
    @Test
    fun sameIdWithChangedIdentityDoesNotKeepFavorite() {
        val decision = compareFavorites(
            listOf(Favorite(targetId = 1, targetType = "company", createdTime = 1)),
            listOf(LibraryIdentity("company", 1, "Old", listOf("Old"))),
            listOf(LibraryIdentity("company", 1, "New", listOf("New")))
        ).single()
        assertEquals(FavoriteTransferAction.REMOVE_ON_CONFIRMATION, decision.action)
        assertEquals("New", decision.sameIdName)
    }

    @Test
    fun duplicateOrMissingIdentityDoesNotProduceDestination() {
        val company = LibraryIdentity("company", 1, "Name", listOf("Name"))
        val artist = LibraryIdentity("artist", 2, "Same artist", null)
        val old = listOf(company, artist)
        val target = old + company.copy(id = 3)
        val decisions = compareFavorites(
            old.map { Favorite(targetId = it.id, targetType = it.type, createdTime = 1) },
            old,
            target
        )
        decisions.forEach {
            assertEquals(FavoriteTransferAction.REMOVE_ON_CONFIRMATION, it.action)
            assertNull(it.newId)
        }
    }
}
