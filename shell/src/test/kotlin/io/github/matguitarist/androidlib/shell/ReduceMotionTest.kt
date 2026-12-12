package io.github.matguitarist.androidlib.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReduceMotionTest {
    @Test
    fun detectsZeroAnimatorScale() {
        assertTrue(ReduceMotion.isRemoved(0f))
        assertFalse(ReduceMotion.isRemoved(0.5f))
        assertFalse(ReduceMotion.isRemoved(1f))
        assertEquals(1f, ReduceMotion.Unscaled.scaleFactor)
    }
}
