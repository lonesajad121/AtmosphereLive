package com.atmospherelive.landscape

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LandscapeLibraryTest {

    @Test
    fun categoryRecognitionMatchesAllSevenFolders() {
        assertEquals(LandscapeCategory.DAY, LandscapeCategory.fromFolderName("Day"))
        assertEquals(LandscapeCategory.FOG, LandscapeCategory.fromFolderName("Fog"))
        assertEquals(LandscapeCategory.NIGHT, LandscapeCategory.fromFolderName("Night"))
        assertEquals(LandscapeCategory.RAIN, LandscapeCategory.fromFolderName("Rain"))
        assertEquals(LandscapeCategory.SNOW, LandscapeCategory.fromFolderName("Snow"))
        assertEquals(LandscapeCategory.SUNRISE, LandscapeCategory.fromFolderName("Sunrise"))
        assertEquals(LandscapeCategory.SUNSET, LandscapeCategory.fromFolderName("Sunset"))
        assertEquals(LandscapeCategory.SNOW, LandscapeCategory.fromFolderName("snow"))
        assertNull(LandscapeCategory.fromFolderName("Unknown"))
    }

    @Test
    fun supportedImageNameFiltersValidExtensions() {
        assertTrue(LandscapeLibraryManager.isSupportedImageName("mountain.jpg"))
        assertTrue(LandscapeLibraryManager.isSupportedImageName("lake.JPEG"))
        assertTrue(LandscapeLibraryManager.isSupportedImageName("snow.png"))
        assertTrue(LandscapeLibraryManager.isSupportedImageName("ridge.webp"))
        assertFalse(LandscapeLibraryManager.isSupportedImageName("notes.txt"))
        assertFalse(LandscapeLibraryManager.isSupportedImageName("noext"))
    }

    @Test
    fun computeInSampleSizeDownsamplesLargeImages() {
        assertEquals(1, LandscapeLibraryManager.computeInSampleSize(1080, 1920, 1440, 1440))
        assertEquals(2, LandscapeLibraryManager.computeInSampleSize(4000, 3000, 1440, 1440))
    }

    @Test
    fun diffLibraryItemsDetectsAddedRemovedAndUnchanged() {
        val itemA = LandscapeItem(id = "saf:a", name = "a.jpg", category = LandscapeCategory.DAY)
        val itemB = LandscapeItem(id = "saf:b", name = "b.jpg", category = LandscapeCategory.SNOW)
        val itemC = LandscapeItem(id = "saf:c", name = "c.webp", category = LandscapeCategory.NIGHT)

        val (added, removed, unchanged) = LandscapeLibraryManager.diffLibraryItems(
            previous = listOf(itemA, itemB),
            current = listOf(itemB, itemC)
        )
        assertEquals(listOf(itemC), added)
        assertEquals(listOf(itemA), removed)
        assertEquals(listOf(itemB), unchanged)
    }
}
