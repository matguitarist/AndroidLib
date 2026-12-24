package io.github.matguitarist.androidlib.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer

enum class PictureFormat(val fileExtension: String, val mimeType: String) {
    /** Read by everything. Transparency becomes white. */
    Jpeg("jpg", "image/jpeg"),
    WebP("webp", "image/webp"),
    Png("png", "image/png"),
}

/** How a picture is kept: its format, its longest side at most (null for its own size), and its quality (not for PNG). */
data class PictureStyle(val format: PictureFormat, val longSide: Int?, val quality: Int = 82) {
    fun withLongSide(longSide: Int?): PictureStyle = copy(longSide = longSide)

    companion object {
        /** Photos, screenshots, shared images. */
        val Photo = PictureStyle(PictureFormat.Jpeg, longSide = 1600)

        /** A cover or box art, with its transparency. */
        val Cover = PictureStyle(PictureFormat.WebP, longSide = 1200, quality = 80)
    }
}

class Picture(val data: ByteArray, val width: Int, val height: Int, val format: PictureFormat)

/**
 * Photos and images as an app keeps them: upright, small, in sRGB, and without the place and time a camera adds.
 * The counterpart of PictureKit's `Pictures`. Reads what the phone reads: JPEG, PNG, WebP, HEIC, AVIF, GIF (one frame).
 */
object Pictures {
    /** Bigger than any camera's: a file that claims more is broken, or meant to fill the memory. */
    private const val MAX_PIXELS = 400_000_000L

    /** The picture at [uri], from the photo picker, the camera, or a share. Null when it can't be read. */
    suspend fun convert(context: Context, uri: Uri, style: PictureStyle = PictureStyle.Photo): Picture? = withContext(Dispatchers.IO) {
        val resolver = context.applicationContext.contentResolver
        attempt {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                decode(ImageDecoder.createSource(resolver, uri), style.longSide)
            } else {
                resolver.openInputStream(uri)?.use { decodeBeforeP(it.readBytes(), style.longSide) }
            }?.let { encode(it, style, recycles = true) }
        }
    }

    /** [bytes] as a picture in [style]. Null when they aren't one. */
    suspend fun convert(bytes: ByteArray, style: PictureStyle = PictureStyle.Photo): Picture? = withContext(Dispatchers.Default) {
        attempt {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                decode(ImageDecoder.createSource(ByteBuffer.wrap(bytes)), style.longSide)
            } else {
                decodeBeforeP(bytes, style.longSide)
            }?.let { encode(it, style, recycles = true) }
        }
    }

    /** A picture already decoded. Off the main thread for anything bigger than an icon. */
    fun convert(bitmap: Bitmap, style: PictureStyle = PictureStyle.Photo): Picture {
        val readable = if (bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
        val scaled = scaled(readable, style.longSide)
        if (scaled !== readable && readable !== bitmap) readable.recycle()
        return encode(scaled, style, recycles = scaled !== bitmap)
    }

    /** The size a picture is kept at: the same shape, its long side at most [longSide], never enlarged. */
    fun fit(width: Int, height: Int, longSide: Int?): Pair<Int, Int> {
        val long = maxOf(width, height)
        if (longSide == null || long <= longSide) return width to height
        val scale = longSide.toDouble() / long
        return Math.round(width * scale).toInt().coerceAtLeast(1) to Math.round(height * scale).toInt().coerceAtLeast(1)
    }

    private inline fun attempt(body: () -> Picture?): Picture? = try {
        body()
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) { // the permission to read a shared picture ends with the share
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decode(source: ImageDecoder.Source, longSide: Int?): Bitmap =
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val width = info.size.width
            val height = info.size.height
            if (width.toLong() * height > MAX_PIXELS) throw IOException("Too large: $width x $height")
            val (w, h) = fit(width, height, longSide)
            decoder.setTargetSize(w, h)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        }

    private fun decodeBeforeP(bytes: ByteArray, longSide: Int?): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outWidth.toLong() * bounds.outHeight > MAX_PIXELS) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = longSide?.let { ImageLoader.computeSampleSize(maxOf(bounds.outWidth, bounds.outHeight), it) } ?: 1
            inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        val orientation = if (bounds.outMimeType == "image/jpeg") ExifOrientation.read(bytes.inputStream()) else ExifOrientation.UPRIGHT
        val upright = ExifOrientation.upright(decoded, orientation)
        return scaled(upright, longSide).also { if (it !== upright) upright.recycle() }
    }

    private fun scaled(bitmap: Bitmap, longSide: Int?): Bitmap {
        val (w, h) = fit(bitmap.width, bitmap.height, longSide)
        return if (w == bitmap.width && h == bitmap.height) bitmap else Bitmap.createScaledBitmap(bitmap, w, h, true)
    }

    private fun encode(bitmap: Bitmap, style: PictureStyle, recycles: Boolean): Picture {
        val opaque = if (style.format == PictureFormat.Jpeg && bitmap.hasAlpha()) onWhite(bitmap) else bitmap
        val out = ByteArrayOutputStream()
        opaque.compress(compressFormat(style.format), style.quality, out)
        val picture = Picture(out.toByteArray(), bitmap.width, bitmap.height, style.format)
        if (opaque !== bitmap) opaque.recycle()
        if (recycles) bitmap.recycle()
        return picture
    }

    /** JPEG has no transparency, and Android would write it as black. */
    private fun onWhite(bitmap: Bitmap): Bitmap =
        Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888).also { white ->
            white.eraseColor(Color.WHITE)
            Canvas(white).drawBitmap(bitmap, 0f, 0f, null)
        }

    private fun compressFormat(format: PictureFormat): Bitmap.CompressFormat = when (format) {
        PictureFormat.Jpeg -> Bitmap.CompressFormat.JPEG
        PictureFormat.Png -> Bitmap.CompressFormat.PNG
        PictureFormat.WebP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
    }
}
