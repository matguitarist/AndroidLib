package io.github.matguitarist.androidlib.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** A decoded image, upright, and the width of the picture it came from (before downsampling). */
class LoadedImage(val bitmap: ImageBitmap, val sourceWidth: Int)

/**
 * Zero-dependency image loader: downloads once into `cacheDir/images`, decodes downsampled
 * to the view width as hardware bitmaps, and keeps recent ones in a memory LRU cache.
 */
object ImageLoader {
    private const val MAX_BYTES = 12L * 1024 * 1024
    private const val DISK_LIMIT = 96L * 1024 * 1024
    private const val DISK_TRIM_TO = 64L * 1024 * 1024
    private const val TRIM_EVERY = 16L * 1024 * 1024

    /** The server said no, or sent something that isn't a picture. */
    private const val RETRY_REFUSED_AFTER_MS = 10 * 60 * 1000L

    /** The connection dropped, which a moment often fixes. */
    private const val RETRY_DROPPED_AFTER_MS = 20 * 1000L

    /** Past these, a very tall picture (an infographic, a comic) is shrunk more: Android closes an app that draws 100 MB. */
    private const val MAX_SIDE = 8192
    private const val MAX_PIXELS = 12_000_000L

    /** HTTP User-Agent sent when downloading remote images. Override at app startup if desired. */
    @Volatile
    var userAgent: String = "AndroidLib/0.1 (Android)"

    private val memory = object : LruCache<String, LoadedImage>(
        (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt().coerceAtLeast(1024),
    ) {
        override fun sizeOf(key: String, value: LoadedImage): Int =
            (value.bitmap.width * value.bitmap.height * 4 / 1024).coerceAtLeast(1)
    }

    /** URL -> when it may be tried again. */
    private val failed = ConcurrentHashMap<String, Long>()

    /** One download at a time per URL. URLs share a fixed set of locks, so a long feed doesn't collect them. */
    private val locks = Array(32) { Mutex() }

    /** Bytes downloaded since the disk cache was last trimmed. Starts full, so each run trims once. */
    private val sinceTrim = AtomicLong(TRIM_EVERY)
    private val io = Dispatchers.IO.limitedParallelism(4)

    /** Widths share a few sizes, and a picture is decoded for its whole size: any view of that size shows it sharp. */
    internal fun bucketWidth(widthPx: Int): Int = ((widthPx.coerceIn(64, 2048) + 255) / 256) * 256

    internal fun cacheKey(url: String, widthPx: Int): String = "${bucketWidth(widthPx)}|$url"

    internal fun computeSampleSize(sourceWidth: Int, targetWidth: Int): Int {
        var sample = 1
        while (sourceWidth / (sample * 2) >= targetWidth) sample *= 2
        return sample
    }

    internal fun computeSampleSize(sourceWidth: Int, sourceHeight: Int, targetWidth: Int): Int {
        var sample = computeSampleSize(sourceWidth, targetWidth)
        while (sourceHeight / sample > MAX_SIDE || (sourceWidth / sample).toLong() * (sourceHeight / sample) > MAX_PIXELS) sample *= 2
        return sample
    }

    private fun recentlyFailed(url: String): Boolean {
        val retryAt = failed[url] ?: return false
        if (System.currentTimeMillis() < retryAt) return true
        failed.remove(url)
        return false
    }

    private fun markFailed(url: String, retryAfterMs: Long) {
        val now = System.currentTimeMillis()
        if (failed.size > 500) failed.values.removeAll { it <= now }
        failed[url] = now + retryAfterMs
    }

    fun cached(url: String, widthPx: Int): LoadedImage? = memory.get(cacheKey(url, widthPx))

    suspend fun load(context: Context, url: String, widthPx: Int): LoadedImage? {
        val key = cacheKey(url, widthPx)
        memory.get(key)?.let { return it }
        if (recentlyFailed(url)) return null
        return withContext(io) {
            locks[Math.floorMod(url.hashCode(), locks.size)].withLock {
                memory.get(key)?.let { return@withLock it }
                val dir = File(context.cacheDir, "images").apply { mkdirs() }
                if (sinceTrim.get() >= TRIM_EVERY) {
                    sinceTrim.set(0)
                    trimDisk(dir)
                }
                val file = File(dir, sha1(url))
                if (file.exists()) {
                    file.setLastModified(System.currentTimeMillis())
                } else {
                    val outcome = download(url, file)
                    if (outcome != Outcome.Saved) {
                        markFailed(url, if (outcome == Outcome.Dropped) RETRY_DROPPED_AFTER_MS else RETRY_REFUSED_AFTER_MS)
                        return@withLock null
                    }
                    sinceTrim.addAndGet(file.length())
                }
                val image = decode(file, bucketWidth(widthPx))
                if (image == null) {
                    file.delete()
                    markFailed(url, RETRY_REFUSED_AFTER_MS)
                } else {
                    memory.put(key, image)
                }
                image
            }
        }
    }

    private enum class Outcome { Saved, Refused, Dropped }

    /** Stops between reads, without counting as a failure, when the view that asked is gone. */
    private fun CoroutineScope.download(url: String, target: File): Outcome {
        // A feed can hold any address; "file:" and "jar:" ones open something that isn't an HTTP connection.
        if (!url.startsWith("https://", ignoreCase = true) && !url.startsWith("http://", ignoreCase = true)) return Outcome.Refused
        var connection: HttpURLConnection? = null
        val tmp = File(target.parentFile, target.name + ".part")
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "image/avif,image/webp,image/png,image/jpeg,image/*")
            }
            val status = connection.responseCode
            if (status !in 200..299) return if (status >= 500 || status == 429) Outcome.Dropped else Outcome.Refused
            val type = connection.contentType.orEmpty().lowercase()
            if (type.isNotEmpty() && !type.startsWith("image/") && !type.startsWith("application/octet-stream")) {
                return Outcome.Refused
            }
            if (connection.contentLengthLong > MAX_BYTES) return Outcome.Refused
            connection.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_BYTES) return Outcome.Refused
                        output.write(buffer, 0, read)
                    }
                }
            }
            if (tmp.renameTo(target)) Outcome.Saved else Outcome.Dropped
        } catch (_: IOException) {
            Outcome.Dropped
        } catch (_: IllegalArgumentException) {
            Outcome.Refused
        } finally {
            connection?.disconnect()
            tmp.delete()
        }
    }

    /** Upright, as its EXIF says: a phone's photo is stored on its side. */
    internal fun decode(file: File, widthPx: Int): LoadedImage? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            var sourceWidth = 0
            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                sourceWidth = info.size.width
                decoder.setTargetSampleSize(computeSampleSize(info.size.width, info.size.height, widthPx))
                decoder.setOnPartialImageListener { true } // the part that came is better than nothing
            }
            LoadedImage(bitmap.asImageBitmap(), sourceWidth)
        } else {
            decodeBeforeP(file, widthPx)
        }
    } catch (_: IOException) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    private fun decodeBeforeP(file: File, widthPx: Int): LoadedImage? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val orientation = if (bounds.outMimeType == "image/jpeg") file.inputStream().use(ExifOrientation::read) else ExifOrientation.UPRIGHT
        val swaps = ExifOrientation.swapsSides(orientation)
        val width = if (swaps) bounds.outHeight else bounds.outWidth
        val height = if (swaps) bounds.outWidth else bounds.outHeight
        val options = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(width, height, widthPx)
            if (orientation == ExifOrientation.UPRIGHT) inPreferredConfig = Bitmap.Config.HARDWARE
        }
        val decoded = BitmapFactory.decodeFile(file.path, options) ?: return null
        return LoadedImage(ExifOrientation.upright(decoded, orientation).asImageBitmap(), width)
    }

    internal fun trimDisk(dir: File, limitBytes: Long = DISK_LIMIT, trimToBytes: Long = DISK_TRIM_TO) {
        val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        if (total <= limitBytes) return
        for (f in files) {
            if (total <= trimToBytes) break
            total -= f.length()
            f.delete()
        }
    }

    private fun sha1(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }
}

private sealed interface ImageState {
    data object Loading : ImageState
    data class Loaded(val image: LoadedImage) : ImageState
    data object Failed : ImageState
}

/**
 * Shows a web image filling [modifier]'s bounds. While loading it shows a quiet placeholder;
 * when the URL is missing, fails, or the picture is narrower than [minSourceWidthPx]
 * (logos, tracking pixels), it shows [fallback] instead.
 *
 * With [adaptiveHeight], the image takes its own aspect ratio at the given width (inline
 * article pictures), and takes no space at all when it can't be shown.
 */
@Composable
fun RemoteImage(
    url: String?,
    modifier: Modifier = Modifier,
    adaptiveHeight: Boolean = false,
    contentScale: ContentScale = if (adaptiveHeight) ContentScale.FillWidth else ContentScale.Crop,
    minSourceWidthPx: Int = 0,
    contentDescription: String? = null,
    placeholder: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    fallback: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    BoxWithConstraints(modifier) {
        val widthPx = if (constraints.hasBoundedWidth && constraints.maxWidth > 0) constraints.maxWidth else 1080
        val bucket = ImageLoader.bucketWidth(widthPx)
        fun acceptable(image: LoadedImage?) = image != null && image.sourceWidth >= minSourceWidthPx
        var loadedBucket by remember(url) { mutableIntStateOf(0) }
        // A picture that was ready from the start doesn't fade in again each time it scrolls back.
        val wasReady = remember(url) { url != null && ImageLoader.cached(url, widthPx) != null }
        var state by remember(url) {
            val cached = url?.let { ImageLoader.cached(it, widthPx) }
            mutableStateOf(
                when {
                    url == null -> ImageState.Failed
                    cached != null -> if (acceptable(cached)) ImageState.Loaded(cached) else ImageState.Failed
                    else -> ImageState.Loading
                },
            )
        }
        // Again when the view grows (the phone turned), with the smaller picture shown until the sharper one is in.
        LaunchedEffect(url, bucket) {
            if (url == null || bucket <= loadedBucket) return@LaunchedEffect
            val image = ImageLoader.load(context, url, widthPx)
            if (image != null && acceptable(image)) {
                state = ImageState.Loaded(image)
                loadedBucket = bucket
            } else if (state !is ImageState.Loaded) {
                state = ImageState.Failed
            }
        }
        when (val s = state) {
            ImageState.Loading -> Box(
                if (adaptiveHeight) {
                    Modifier.fillMaxWidth().height(180.dp).background(placeholder)
                } else {
                    Modifier.fillMaxSize().background(placeholder)
                },
            )
            ImageState.Failed -> fallback()
            is ImageState.Loaded -> {
                var shown by remember(url) { mutableStateOf(wasReady) }
                LaunchedEffect(Unit) { shown = true }
                val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(220), label = "imageFade")
                Image(
                    bitmap = s.image.bitmap,
                    contentDescription = contentDescription,
                    contentScale = contentScale,
                    modifier = (if (adaptiveHeight) Modifier.fillMaxWidth() else Modifier.fillMaxSize())
                        .background(placeholder)
                        .alpha(alpha),
                )
            }
        }
    }
}

private val Constraints.hasBoundedWidth: Boolean
    get() = maxWidth != Constraints.Infinity
