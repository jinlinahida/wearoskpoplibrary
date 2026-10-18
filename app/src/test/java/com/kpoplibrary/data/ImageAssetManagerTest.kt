package com.kpoplibrary.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageAssetManagerTest {

    @Test
    fun testIndexFilesSingleAndMultipleImages() {
        val files = listOf(
            "1.webp",
            "5_2.webp",
            "5_1.webp",
            "5_3.webp",
            "12.png",
            "invalid.txt",
            ".DS_Store",
            "abc.webp"
        )

        val result = ImageAssetManager.indexFiles(files, "images/artists")

        // Artist 1: single image
        val artist1 = result[1L]
        assertEquals(1, artist1?.size)
        assertEquals("file:///android_asset/images/artists/1.webp", artist1?.get(0))

        // Artist 5: multiple images sorted in order (1, 2, 3)
        val artist5 = result[5L]
        assertEquals(3, artist5?.size)
        assertEquals("file:///android_asset/images/artists/5_1.webp", artist5?.get(0))
        assertEquals("file:///android_asset/images/artists/5_2.webp", artist5?.get(1))
        assertEquals("file:///android_asset/images/artists/5_3.webp", artist5?.get(2))

        // Artist 12: single png image
        val artist12 = result[12L]
        assertEquals(1, artist12?.size)
        assertEquals("file:///android_asset/images/artists/12.png", artist12?.get(0))

        // Invalid files filtered out
        assertEquals(3, result.size)
        assertTrue(result[999L].isNullOrEmpty())
    }

    @Test
    fun testIndexFilesEmptyList() {
        val result = ImageAssetManager.indexFiles(emptyList(), "images/groups")
        assertTrue(result.isEmpty())
    }
}
