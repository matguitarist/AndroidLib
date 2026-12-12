package io.github.matguitarist.androidlib.glass

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A Liquid Glass platter: draws the frosted part of [wallpaper] underneath with edge refraction and a tilt-lit
 * specular rim. Falls back to a tinted platter when [wallpaper] is null or [frosted] is false.
 */
@Composable
fun GlassPlatter(
    wallpaper: ImageBitmap?,
    wallpaperX: () -> Float,
    frosted: Boolean,
    dark: Boolean,
    shape: Shape,
    blur: Dp,
    modifier: Modifier = Modifier,
    clip: Boolean = true,
) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    val glass = frosted && wallpaper != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val light = LocalTiltLight.current
    val density = LocalDensity.current
    val strength = LocalGlassStrength.current
    val zoom = LocalWallpaperZoom.current
    val tint = GlassStrength.tintScale(strength)
    Box(
        modifier
            .onGloballyPositioned {
                origin = it.positionInRoot()
                rootSize = it.findRootCoordinates().size
            }
            .then(if (!clip) Modifier else if (shape is CornerBasedShape) Modifier.clip(shape) else Modifier.maskClip(shape)),
    ) {
        if (glass && rootSize != IntSize.Zero) {
            val sigma = with(density) { blur.toPx() } * GlassStrength.blurScale(strength) * 0.57735f + 0.5f
            val frostedCopy by produceState(GlassBlur.cached(wallpaper, sigma), wallpaper, sigma) {
                value = GlassBlur.cached(wallpaper, sigma) ?: withContext(Dispatchers.Default) { GlassBlur.of(wallpaper, sigma) }
            }
            val copy = frostedCopy
            if (copy != null) {
                val lens = remember(copy) {
                    lensShader().apply {
                        setInputShader("wallpaper", BitmapShader(copy, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
                    }
                }
                val brush = remember(lens) { ShaderBrush(lens) }
                val rimWidth = with(density) { 1.6.dp.toPx() }
                Canvas(Modifier.matchParentSize()) {
                    val short = minOf(size.width, size.height)
                    val corner = lensCorner(shape, size, this)
                    val band = minOf(short * 0.32f, maxOf(corner, short * 0.18f) * 1.2f)
                    val crop = wallpaperCrop(IntSize(wallpaper.width, wallpaper.height), rootSize, wallpaperX(), zoom.scale.value)
                    lens.setFloatUniform("origin", origin.x, origin.y)
                    lens.setFloatUniform("size", size.width, size.height)
                    lens.setFloatUniform("cropOrigin", crop.offset.x.toFloat(), crop.offset.y.toFloat())
                    lens.setFloatUniform("imageScale", copy.width.toFloat() / crop.size.width)
                    lens.setFloatUniform("radius", corner)
                    lens.setFloatUniform("band", band)
                    lens.setFloatUniform("depth", band * 0.55f)
                    lens.setFloatUniform("rimWidth", rimWidth)
                    lens.setFloatUniform("rimStrength", if (dark) 0.42f else 0.6f)
                    lens.setFloatUniform("light", light.x, light.y)
                    drawRect(brush)
                }
                Box(Modifier.matchParentSize().background((if (dark) DarkTint else LightTint).scaled(tint)))
            } else {
                Box(Modifier.matchParentSize().background((if (dark) DarkFallback else LightFallback).scaled(tint)))
                Box(Modifier.matchParentSize().border(1.dp, if (dark) DarkRim else LightRim, shape))
            }
        } else {
            Box(Modifier.matchParentSize().background((if (dark) DarkFallback else LightFallback).scaled(tint)))
            Box(Modifier.matchParentSize().border(1.dp, if (dark) DarkRim else LightRim, shape))
        }
    }
}

/** Where a cover-scaled background lands on screen, panned horizontally by [x] (0 left, 1 right). */
class Crop(val offset: IntOffset, val size: IntSize)

fun wallpaperCrop(image: IntSize, container: IntSize, x: Float = 0.5f, zoom: Float = 1f): Crop {
    val scale = maxOf(container.width.toFloat() / image.width, container.height.toFloat() / image.height) * zoom
    val w = (image.width * scale).toInt()
    val h = (image.height * scale).toInt()
    return Crop(IntOffset(((container.width - w) * x).toInt(), (container.height - h) / 2), IntSize(w, h))
}

/** Draws [wallpaper] full-screen with the exact same crop/zoom that [GlassPlatter] refracts. */
@Composable
fun WallpaperCopy(wallpaper: ImageBitmap, wallpaperX: () -> Float, modifier: Modifier = Modifier) {
    val zoom = LocalWallpaperZoom.current
    Canvas(modifier) {
        val crop = wallpaperCrop(IntSize(wallpaper.width, wallpaper.height), IntSize(size.width.toInt(), size.height.toInt()), wallpaperX(), zoom.scale.value)
        drawImage(wallpaper, dstOffset = crop.offset, dstSize = crop.size, filterQuality = FilterQuality.Low)
    }
}

/** Curated dark Liquid Glass backdrop palettes with vivid glow pools for edge refraction. */
enum class GlassBackdropPreset(
    val id: String,
    val base: Int,
    val accentA: Int,
    val accentB: Int,
    val accentC: Int,
    val accentD: Int,
    val swatchArgb: Long,
) {
    Ocean("ocean", 0xFF06101E.toInt(), 0xFF0E6BA8.toInt(), 0xFF00A8C6.toInt(), 0xFF3A2D8F.toInt(), 0xFF144E75.toInt(), 0xFF1898D5),
    Aurora("aurora", 0xFF051412.toInt(), 0xFF0B8A6A.toInt(), 0xFF1CC5A0.toInt(), 0xFF5D2F9E.toInt(), 0xFF0E5A6A.toInt(), 0xFF1CC5A0),
    Sunset("sunset", 0xFF160812.toInt(), 0xFFC83E4D.toInt(), 0xFFE8833A.toInt(), 0xFF7B287D.toInt(), 0xFF9E2A5E.toInt(), 0xFFE86A4A),
    Berry("berry", 0xFF12071A.toInt(), 0xFF9D2C8E.toInt(), 0xFFD9468F.toInt(), 0xFF3E34A8.toInt(), 0xFF6B21A8.toInt(), 0xFFD9468F),
    Ember("ember", 0xFF150906.toInt(), 0xFFB82E1F.toInt(), 0xFFDE7A1E.toInt(), 0xFF7A1C32.toInt(), 0xFFAD5212.toInt(), 0xFFDE7A1E),
    Midnight("midnight", 0xFF05070B.toInt(), 0xFF1B3554.toInt(), 0xFF2A2648.toInt(), 0xFF12333D.toInt(), 0xFF16253B.toInt(), 0xFF3B5A7A),
    ;

    companion object {
        fun fromId(id: String?): GlassBackdropPreset = entries.firstOrNull { it.id == id } ?: Ocean
    }
}

/**
 * Generates a vibrant, dark ambient mesh [ImageBitmap] for apps that don't read the system wallpaper,
 * giving [GlassPlatter] rich color pools to refract along its edges.
 */
fun ambientGlassBackdrop(
    preset: GlassBackdropPreset = GlassBackdropPreset.Ocean,
    width: Int = 512,
    height: Int = 512,
): ImageBitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    c.drawColor(preset.base)
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
    fun glow(cx: Float, cy: Float, r: Float, color: Int) {
        paint.shader = RadialGradient(cx * width, cy * height, r * maxOf(width, height), color, 0x00000000, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
    glow(0.16f, 0.20f, 0.68f, preset.accentA)
    glow(0.84f, 0.26f, 0.56f, preset.accentB)
    glow(0.76f, 0.84f, 0.64f, preset.accentC)
    glow(0.24f, 0.80f, 0.54f, preset.accentD)
    return bmp.asImageBitmap()
}

private fun Color.scaled(scale: Float): Color = copy(alpha = (alpha * scale).coerceAtMost(0.7f))

private val LightTint = Color.White.copy(alpha = 0.16f)
private val DarkTint = Color.Black.copy(alpha = 0.32f)
private val LightFallback = Color.White.copy(alpha = 0.28f)
private val DarkFallback = Color(0xFF1C1C1E).copy(alpha = 0.62f)
private val LightRim = Brush.linearGradient(
    listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.4f)),
)
private val DarkRim = Brush.linearGradient(
    listOf(Color.White.copy(alpha = 0.32f), Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.22f)),
)
