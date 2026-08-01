package com.kpoplibrary.data

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryRepositoryTest {
    @Test
    fun randomTargetReturnsNullWhenDatabaseIsEmpty() {
        assertNull(chooseRandomTargetType(0, 0, 0, FixedRandom(0)))
    }

    @Test
    fun randomTargetPreservesWeightBoundaries() {
        assertEquals(RandomTargetType.GROUP, chooseRandomTargetType(1, 1, 1, FixedRandom(49)))
        assertEquals(RandomTargetType.ARTIST, chooseRandomTargetType(1, 1, 1, FixedRandom(50)))
        assertEquals(RandomTargetType.ARTIST, chooseRandomTargetType(1, 1, 1, FixedRandom(89)))
        assertEquals(RandomTargetType.COMPANY, chooseRandomTargetType(1, 1, 1, FixedRandom(90)))
    }

    @Test
    fun randomTargetSkipsTypesWithoutRows() {
        assertEquals(RandomTargetType.ARTIST, chooseRandomTargetType(0, 1, 1, FixedRandom(0)))
        assertEquals(RandomTargetType.COMPANY, chooseRandomTargetType(0, 0, 1, FixedRandom(0)))
    }

    private class FixedRandom(private val value: Int) : Random() {
        override fun nextBits(bitCount: Int): Int = value

        override fun nextInt(until: Int): Int {
            require(value in 0 until until)
            return value
        }
    }
}
