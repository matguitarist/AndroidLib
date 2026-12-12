package io.github.matguitarist.androidlib.glass

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.roundToInt

/**
 * Clips to [shape] by caching an Alpha8 mask texture once per size, avoiding per-frame CPU path rasterization
 * for generic/continuous-corner shapes.
 */
fun Modifier.maskClip(shape: Shape): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val w = size.width.roundToInt()
        val h = size.height.roundToInt()
        if (w <= 0 || h <= 0) return@drawWithCache onDrawWithContent {}
        val mask = ImageBitmap(w, h, ImageBitmapConfig.Alpha8)
        val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        Canvas(mask).drawPath(path, Paint().apply { isAntiAlias = true })
        onDrawWithContent {
            drawContent()
            drawImage(mask, blendMode = BlendMode.DstIn)
        }
    }
