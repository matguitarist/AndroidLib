package io.github.matguitarist.androidlib.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Shared zoom state for a full-screen background image and any [GlassPlatter] sampling it so they stay aligned.
 */
@Stable
class WallpaperZoom {
    val scale = Animatable(1f)

    suspend fun launch() = scale.animateTo(LAUNCHED, tween(LAUNCH_MS, easing = FastOutSlowInEasing))

    suspend fun away() = scale.snapTo(LAUNCHED)

    suspend fun settle() {
        if (scale.value != 1f) scale.animateTo(1f, spring(dampingRatio = 1f, stiffness = 200f))
    }

    companion object {
        const val LAUNCHED = 1.08f
        const val LAUNCH_MS = 155
    }
}

/** The zoom the background and glass draw with; 1 when nothing drives it. */
val LocalWallpaperZoom = staticCompositionLocalOf { WallpaperZoom() }
