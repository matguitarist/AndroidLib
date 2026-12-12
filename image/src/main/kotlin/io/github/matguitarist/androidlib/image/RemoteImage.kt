package io.github.matguitarist.androidlib.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** A decoded image and the width of the file it came from (before downsampling). */
class LoadedImage(val bitmap: ImageBitmap, val sourceWidth: Int)

/**
 * Zero-dependency image loader: downloads once into `cacheDir/images`, decodes downsampled
 * to the view width as hardware bitmaps, and keeps recent ones in a memory LRU cache.
 */
object ImageLoader {
    private const val MAX_BYTES = 12L * 1024 * 1024
    private const val DISK_LIMIT = 96L * 1024 * 1024
    private const val DISK_TRIM_TO = 64L * 1024 * 1024
    private const val RETRY_FAILED_AFTER_MS = 10 * 60 * 1000L

    /** HTTP User-Agent sent when downloading remote images. Override at app startup if desired. */
    @Volatile
    var userAgent: String = "AndroidLib/0.1 (Android)"

    private val memory = object : LruCache<String, LoadedImage>(
        (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt().coerceAtLeast(1024),
    ) {
        override fun sizeOf(key: String, value: LoadedImage): Int =
            (value.bitmap.width * value.bitmap.height * 4 / 1024).coerceAtLeast(1)
    }

    /** URL -> when it failed; retried after [RETRY_FAILED_AFTER_MS] so dropped connections heal. */
    private val failed = ConcurrentHashMap<String, Long>()
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val trimmed = AtomicBoolean(false)
    private val io = Dispatchers.IO.limitedParallelism(4)

    internal fun cacheKey(url: String, widthPx: Int): String {
        val bucket = ((widthPx.coerceIn(64, 2048) + 255) / 256) * 256
        return "$bucket|$url"
    }

    internal fun computeSampleSize(sourceWidth: Int, targetWidth: Int): Int {
        var sample = 1
        while (sourceWidth / (sample * 2) >= targetWidth) sample *= 2
        return sample
    }

    private fun recentlyFailed(url: String): Boolean {
        val at = failed[url] ?: return false
        if (System.currentTimeMillis() - at < RETRY_FAILED_AFTER_MS) return true
        failed.remove(url)
        return false
    }

    private fun markFailed(url: String) {
        failed[url] = System.currentTimeMillis()
    }

    fun cached(url: String, widthPx: Int): LoadedImage? = memory.get(cacheKey(url, widthPx))

    suspend fun load(context: Context, url: String, widthPx: Int): LoadedImage? {
        val key = cacheKey(url, widthPx)
        memory.get(key)?.let { return it }
        if (recentlyFailed(url)) return null
        return withContext(io) {
            locks.getOrPut(url) { Mutex() }.withLock {
                memory.get(key)?.let { return@withLock it }
                val dir = File(context.cacheDir, "images").apply { mkdirs() }
                if (trimmed.compareAndSet(false, true)) trimDisk(dir)
                val file = File(dir, sha1(url))
                if (file.exists()) {
                    file.setLastModified(System.currentTimeMillis())
                } else if (!download(url, file)) {
                    markFailed(url)
                    return@withLock null
                }
                val image = decode(file, widthPx)
                if (image == null) {
                    file.delete()
                    markFailed(url)
                } else {
                    memory.put(key, image)
                }
                image
            }
        }
    }

    private fun download(url: String, target: File): Boolean {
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
            if (connection.responseCode !in 200..299) return false
            val type = connection.contentType.orEmpty()
            if (type.isNotEmpty() && !type.startsWith("image/") && !type.startsWith("application/octet-stream")) {
                return false
            }
            if (connection.contentLengthLong > MAX_BYTES) return false
            connection.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_BYTES) return false
                        output.write(buffer, 0, read)
                    }
                }
            }
            tmp.renameTo(target)
        } catch (_: IOException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        } finally {
            connection?.disconnect()
            tmp.delete()
        }
    }

    private fun decode(file: File, widthPx: Int): LoadedImage? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, widthPx)
            inPreferredConfig = Bitmap.Config.HARDWARE
        }
        val bitmap = BitmapFactory.decodeFile(file.path, options) ?: return null
        return LoadedImage(bitmap.asImageBitmap(), bounds.outWidth)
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
        fun acceptable(image: LoadedImage?) = image != null && image.sourceWidth >= minSourceWidthPx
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
        LaunchedEffect(url, widthPx) {
            if (url == null || state != ImageState.Loading) return@LaunchedEffect
            val image = ImageLoader.load(context, url, widthPx)
            state = if (image != null && acceptable(image)) ImageState.Loaded(image) else ImageState.Failed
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
                var shown by remember { mutableStateOf(false) }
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
