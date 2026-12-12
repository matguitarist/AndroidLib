package io.github.matguitarist.androidlib.glass

import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

class WallpaperCropTest {
    @Test fun pansAcrossExtraWidthAndCentersVertically() {
        val left = wallpaperCrop(IntSize(2000, 1000), IntSize(500, 1000), x = 0f)
        val right = wallpaperCrop(IntSize(2000, 1000), IntSize(500, 1000), x = 1f)
        assertEquals(0, left.offset.x)
        assertEquals(-1500, right.offset.x)
        assertEquals(0, left.offset.y)
    }
}
