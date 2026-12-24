package io.github.matguitarist.androidlib.glass

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Frosted background copy sampled by [GlassPlatter]: blurred once at 1/2 to 1/4 resolution via a 3-pass box blur,
 * uploaded to a GPU HARDWARE bitmap, and kept in a bounded LRU cache.
 */
object GlassBlur {
    private const val MAX_CACHE = 12

    /** One blur at a time. Held for the whole of it, so never taken on the main thread by [cached]. */
    private val work = Any()

    /** Guards the fields below, only ever for a moment. */
    private val state = Any()
    private var source: ImageBitmap? = null
    private var half: Bitmap? = null
    private val blurred = LinkedHashMap<Float, Bitmap>(16, 0.75f, true)

    /** Readies [wallpaper] for blurring from [pixels], a CPU copy of it, off the main thread. */
    fun prepare(wallpaper: ImageBitmap, pixels: Bitmap) {
        synchronized(work) {
            val scaled = Bitmap.createScaledBitmap(pixels, (pixels.width / 2).coerceAtLeast(1), (pixels.height / 2).coerceAtLeast(1), true)
            // A 1 px picture comes back as itself, and its owner may recycle it.
            val next = if (scaled === pixels) pixels.copy(Bitmap.Config.ARGB_8888, false) else scaled
            val old = half
            synchronized(state) {
                source = wallpaper
                blurred.clear()
                half = next
            }
            old?.recycle()
        }
    }

    /** Returns an already-blurred copy if cached, without blocking the main thread. */
    fun cached(wallpaper: ImageBitmap, sigmaPx: Float): Bitmap? =
        synchronized(state) { if (source === wallpaper) blurred[sigmaPx] else null }

    /** How much smaller the copy is: a heavier blur hides more downscaling. */
    fun downscale(sigmaPx: Float): Int = (sigmaPx / 2f).roundToInt().coerceIn(2, 4)

    /** [wallpaper] blurred with a Gaussian of [sigmaPx] (screen px), at 1/[downscale] size. */
    fun of(wallpaper: ImageBitmap, sigmaPx: Float): Bitmap = synchronized(work) {
        cached(wallpaper, sigmaPx) ?: blur(wallpaper, sigmaPx)
    }

    private fun blur(wallpaper: ImageBitmap, sigmaPx: Float): Bitmap {
        if (synchronized(state) { source !== wallpaper }) {
            val android = wallpaper.asAndroidBitmap()
            val isHardware = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && android.config == Bitmap.Config.HARDWARE
            val readable = if (isHardware) android.copy(Bitmap.Config.ARGB_8888, false) else android
            prepare(wallpaper, readable)
            if (readable !== android) readable.recycle()
        }
        val src = half!!
        val scale = downscale(sigmaPx)
        val w = (src.width * 2 / scale).coerceAtLeast(1)
        val h = (src.height * 2 / scale).coerceAtLeast(1)
        val small = if (w == src.width && h == src.height) src else Bitmap.createScaledBitmap(src, w, h, true)
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== src) small.recycle()
        gaussian(pixels, w, h, sigmaPx / scale)
        val blurredCopy = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        val gpu = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            blurredCopy.copy(Bitmap.Config.HARDWARE, false)?.also { blurredCopy.recycle() } ?: blurredCopy
        } else {
            blurredCopy
        }
        synchronized(state) {
            if (blurred.size >= MAX_CACHE) {
                val oldest = blurred.entries.iterator()
                if (oldest.hasNext()) { oldest.next(); oldest.remove() }
            }
            blurred[sigmaPx] = gpu
        }
        return gpu
    }

    /** Three box blurs approximating a Gaussian of [sigma] px. Edges clamp to their nearest pixel. */
    fun gaussian(pixels: IntArray, w: Int, h: Int, sigma: Float) {
        if (sigma < 0.5f) return
        val radius = ((sqrt(4f * sigma * sigma + 1f) - 1f) / 2f).roundToInt().coerceAtLeast(1)
        val tmp = IntArray(pixels.size)
        repeat(3) {
            boxPass(pixels, tmp, w, h, radius, horizontal = true)
            boxPass(tmp, pixels, w, h, radius, horizontal = false)
        }
    }

    /** One running-sum box blur of [radius] along rows or columns, per channel, from [src] into [dst]. */
    fun boxPass(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val length = if (horizontal) w else h
        val span = 2 * radius + 1
        for (line in 0 until lines) {
            fun at(i: Int): Int {
                val c = i.coerceIn(0, length - 1)
                return src[if (horizontal) line * w + c else c * w + line]
            }
            var a = 0; var r = 0; var g = 0; var b = 0
            for (i in -radius..radius) {
                val p = at(i)
                a += p ushr 24; r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF
            }
            for (i in 0 until length) {
                dst[if (horizontal) line * w + i else i * w + line] =
                    ((a / span) shl 24) or ((r / span) shl 16) or ((g / span) shl 8) or (b / span)
                val out = at(i - radius)
                val inn = at(i + radius + 1)
                a += (inn ushr 24) - (out ushr 24)
                r += ((inn shr 16) and 0xFF) - ((out shr 16) and 0xFF)
                g += ((inn shr 8) and 0xFF) - ((out shr 8) and 0xFF)
                b += (inn and 0xFF) - (out and 0xFF)
            }
        }
    }
}
