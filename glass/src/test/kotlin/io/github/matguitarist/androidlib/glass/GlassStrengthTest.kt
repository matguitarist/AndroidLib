package io.github.matguitarist.androidlib.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassStrengthTest {
    @Test fun defaultIsUnchangedAndEndsScalePredictably() {
        assertEquals(1f, GlassStrength.blurScale(GlassStrength.DEFAULT), 0.001f)
        assertEquals(1f, GlassStrength.tintScale(GlassStrength.DEFAULT), 0.001f)
        assertTrue(GlassStrength.blurScale(0f) < 1f)
        assertTrue(GlassStrength.blurScale(1f) > 1f)
        assertEquals(0.25f, GlassStrength.step(0.24f), 0.001f)
    }
}
