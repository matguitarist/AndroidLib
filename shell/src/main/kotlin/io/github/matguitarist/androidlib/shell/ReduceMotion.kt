package io.github.matguitarist.androidlib.shell

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalContext

/** Helpers for Android's "Remove animations" accessibility setting. */
object ReduceMotion {
    /** Android's "Remove animations" sets the global animator duration scale to 0. */
    fun isRemoved(scale: Float): Boolean = scale == 0f

    fun isRemoved(context: Context): Boolean =
        isRemoved(Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f))

    /**
     * Runs a gentle fallback animation (like a crossfade) at normal speed even when Remove animations
     * has set Android's animator scale to 0, which otherwise makes Compose animations snap immediately.
     */
    val Unscaled: MotionDurationScale = object : MotionDurationScale {
        override val scaleFactor: Float = 1f
    }
}

/** Whether Android's "Remove animations" is on, kept up to date while the composable is active. */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    val resolver = context.contentResolver
    var removed by remember { mutableStateOf(ReduceMotion.isRemoved(context)) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                removed = ReduceMotion.isRemoved(context)
            }
        }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer,
        )
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return removed
}
