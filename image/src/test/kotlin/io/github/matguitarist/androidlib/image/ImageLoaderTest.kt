package io.github.matguitarist.androidlib.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ImageLoaderTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun bucketsCacheKeyWidthsTo256PxSteps() {
        assertEquals("256|https://a/1.png", ImageLoader.cacheKey("https://a/1.png", 100))
        assertEquals("256|https://a/1.png", ImageLoader.cacheKey("https://a/1.png", 256))
        assertEquals("512|https://a/1.png", ImageLoader.cacheKey("https://a/1.png", 300))
        assertEquals("2048|https://a/1.png", ImageLoader.cacheKey("https://a/1.png", 4000))
    }

    @Test
    fun computesPowerOfTwoSampleSizes() {
        assertEquals(1, ImageLoader.computeSampleSize(800, 800))
        assertEquals(2, ImageLoader.computeSampleSize(1600, 800))
        assertEquals(4, ImageLoader.computeSampleSize(3200, 800))
    }

    @Test
    fun shrinksVeryTallPicturesPastTheirWidth() {
        assertEquals(1, ImageLoader.computeSampleSize(1080, 2000, 1024))
        assertEquals(4, ImageLoader.computeSampleSize(1080, 30_000, 1024))
        assertEquals(4, ImageLoader.computeSampleSize(8000, 8000, 2048).also { sample -> assertTrue(8000L / sample * (8000 / sample) <= 12_000_000) })
    }

    @Test
    fun fitsTheLongSideWithoutEnlarging() {
        assertEquals(1600 to 1200, Pictures.fit(4000, 3000, 1600))
        assertEquals(1200 to 1600, Pictures.fit(3000, 4000, 1600))
        assertEquals(800 to 600, Pictures.fit(800, 600, 1600))
        assertEquals(1600 to 1, Pictures.fit(100_000, 3, 1600))
        assertEquals(4000 to 3000, Pictures.fit(4000, 3000, null))
    }

    @Test
    fun trimsOldestFilesWhenOverLimit() {
        val dir = tmp.newFolder("images")
        val old = File(dir, "old").apply { writeBytes(ByteArray(100)); setLastModified(1000L) }
        val mid = File(dir, "mid").apply { writeBytes(ByteArray(100)); setLastModified(2000L) }
        val fresh = File(dir, "fresh").apply { writeBytes(ByteArray(100)); setLastModified(3000L) }

        ImageLoader.trimDisk(dir, limitBytes = 250L, trimToBytes = 150L)

        assertFalse(old.exists())
        assertFalse(mid.exists())
        assertTrue(fresh.exists())
    }
}
