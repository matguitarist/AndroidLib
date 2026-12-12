package io.github.matguitarist.androidlib.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TiltLightTest {
    @Test fun uprightPointsUpAndTurnTakesShortestPath() {
        val light = TiltLight()
        assertEquals(0f, light.x, 0.001f)
        assertEquals(-1f, light.y, 0.001f)
        val pi = Math.PI.toFloat()
        assertEquals(0.2f, TiltLight.turn(pi - 0.1f, -pi + 0.1f), 0.01f)
        assertTrue(TiltLight.lightAngle(0f, 9.8f) < 0f)
    }
}
