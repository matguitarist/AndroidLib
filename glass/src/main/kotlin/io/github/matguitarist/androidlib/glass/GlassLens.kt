package io.github.matguitarist.androidlib.glass

import android.content.Context
import android.graphics.RuntimeShader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Liquid Glass AGSL refraction + specular rim shader, paired with a gravity-driven [TiltLight].
 */
private const val LENS_SKSL = """
uniform shader wallpaper;
uniform float2 origin;
uniform float2 size;
uniform float2 cropOrigin;
uniform float imageScale;
uniform float radius;
uniform float band;
uniform float depth;
uniform float rimWidth;
uniform float rimStrength;
uniform float2 light;

float sdRoundRect(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

half3 sampleAt(float2 screen) {
    half3 c = wallpaper.eval((screen - cropOrigin) * imageScale).rgb;
    half luma = dot(c, half3(0.213, 0.715, 0.072));
    return clamp(mix(half3(luma), c, 1.4), 0.0, 1.0);
}

half4 main(float2 coord) {
    float2 half_ = size * 0.5;
    float2 p = coord - half_;
    float r = min(radius, min(half_.x, half_.y));
    float d = min(sdRoundRect(p, half_, r), 0.0);
    float2 n = float2(
        sdRoundRect(p + float2(1.0, 0.0), half_, r) - sdRoundRect(p - float2(1.0, 0.0), half_, r),
        sdRoundRect(p + float2(0.0, 1.0), half_, r) - sdRoundRect(p - float2(0.0, 1.0), half_, r));
    float len = length(n);
    n = len > 0.0001 ? n / len : float2(0.0);
    float t = clamp(1.0 + d / band, 0.0, 1.0);
    float bend = 1.0 - sqrt(max(1.0 - t * t, 0.0));
    float2 at = origin + coord + n * depth * bend;
    float2 spread = n * depth * bend * 0.08;
    half3 c = half3(sampleAt(at + spread).r, sampleAt(at).g, sampleAt(at - spread).b);
    float edge = smoothstep(-rimWidth, 0.0, d);
    float facing = dot(n, light);
    float lit = max(facing, 0.0) + 0.45 * max(-facing, 0.0);
    float spec = edge * rimStrength * (0.25 + 0.75 * lit * lit);
    c = mix(c, half3(1.0), clamp(spec, 0.0, 1.0));
    return half4(c, 1.0);
}
"""

/** One shader per platter: each holds its own uniforms (Android 13+ / API 33+). */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
fun lensShader(): RuntimeShader = RuntimeShader(LENS_SKSL)

/** The corner radius the lens follows, in px: the shape's own when it implements [HasCornerRadius], else from its outline. */
fun lensCorner(shape: Shape, size: Size, density: Density): Float {
    if (shape is HasCornerRadius) return shape.cornerPx(size, density)
    return when (val o = shape.createOutline(size, LayoutDirection.Ltr, density)) {
        is Outline.Rounded -> o.roundRect.topLeftCornerRadius.x
        is Outline.Rectangle -> 0f
        is Outline.Generic -> min(size.width, size.height) * 0.25f
    }
}

/**
 * Light direction as a unit vector in screen coordinates (y down), swinging as the phone tilts.
 * Read only while drawing so a tilt redraws the glass without recomposing.
 */
@Stable
class TiltLight {
    var x by mutableFloatStateOf(0f)
        private set
    var y by mutableFloatStateOf(-1f)
        private set
    private var angle = atan2(-1f, 0f)
    private var shown = angle

    /** Feeds a gravity reading (m/s², device axes). Small jitter is dropped so a still phone draws nothing. */
    fun feed(gx: Float, gy: Float) {
        angle += turn(angle, lightAngle(gx, gy)) * SMOOTHING
        if (abs(turn(shown, angle)) > STEP) {
            shown = angle
            x = cos(angle)
            y = sin(angle)
        }
    }

    companion object {
        private const val SMOOTHING = 0.2f
        private const val STEP = 0.026f
        private const val PI = Math.PI.toFloat()
        private const val TWO_PI = 2 * PI

        /** Shortest signed turn from [from] to [to], in radians. */
        fun turn(from: Float, to: Float): Float {
            var d = (to - from) % TWO_PI
            if (d > PI) d -= TWO_PI
            if (d < -PI) d += TWO_PI
            return d
        }

        fun lightAngle(gx: Float, gy: Float): Float = atan2(-gy / SensorManager.GRAVITY_EARTH - 0.35f, gx / SensorManager.GRAVITY_EARTH)
    }
}

/** The glass strength slider's value, 0 Clear to 1 Tinted. */
val LocalGlassStrength = staticCompositionLocalOf { GlassStrength.DEFAULT }

/** The light the glass draws with; a fixed one above when no sensor feeds it. */
val LocalTiltLight = staticCompositionLocalOf { TiltLight() }

/** A [TiltLight] fed by the gravity sensor while the screen is resumed. */
@Composable
fun rememberTiltLight(): TiltLight {
    val light = remember { TiltLight() }
    val context = LocalContext.current
    LifecycleResumeEffect(light) {
        val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val gravity = sensors.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) = light.feed(event.values[0], event.values[1])
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        gravity?.let { sensors.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        onPauseOrDispose { sensors.unregisterListener(listener) }
    }
    return light
}
