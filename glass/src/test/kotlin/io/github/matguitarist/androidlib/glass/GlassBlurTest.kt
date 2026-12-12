package io.github.matguitarist.androidlib.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassBlurTest {
    @Test fun flatImageStaysFlatAndSharpEdgeSoftens() {
        val flat = IntArray(64) { 0xFF336699.toInt() }
        GlassBlur.gaussian(flat, 8, 8, 2f)
        assertTrue(flat.all { it == 0xFF336699.toInt() })

        val edge = IntArray(64) { i -> if (i % 8 < 4) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        GlassBlur.gaussian(edge, 8, 8, 2f)
        val mid = edge[3] and 0xFF
        assertTrue("expected softened middle pixel, got $mid", mid in 40..215)
        assertEquals(2, GlassBlur.downscale(4f))
        assertEquals(4, GlassBlur.downscale(12f))
    }
}
