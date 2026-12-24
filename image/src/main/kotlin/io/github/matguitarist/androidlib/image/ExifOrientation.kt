@file:SuppressLint("ExifInterface") // Android's own reads orientation well from API 24; the androidx one is one more dependency

package io.github.matguitarist.androidlib.image

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.IOException
import java.io.InputStream

/** Turning pictures upright by hand, for Android 8, whose BitmapFactory doesn't. ImageDecoder does it from Android 9. */
internal object ExifOrientation {
    const val UPRIGHT = ExifInterface.ORIENTATION_NORMAL

    fun read(stream: InputStream): Int = try {
        ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, UPRIGHT).takeIf { it in 1..8 } ?: UPRIGHT
    } catch (_: IOException) {
        UPRIGHT
    }

    /** Whether the picture lies on its side, so its stored width is its height. */
    fun swapsSides(orientation: Int): Boolean = orientation in ExifInterface.ORIENTATION_TRANSPOSE..ExifInterface.ORIENTATION_ROTATE_270

    /** Recycles [bitmap] when a new one takes its place. */
    fun upright(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(270f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return bitmap
        }
        val turned = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (turned !== bitmap) bitmap.recycle()
        return turned
    }
}
