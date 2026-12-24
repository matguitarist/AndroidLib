package io.github.matguitarist.androidlib.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PicturesDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** 400 x 200, its left half red and its right half blue, stored with [orientation]. */
    private fun photo(orientation: Int): File {
        val bitmap = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.BLUE)
        canvas.drawRect(0f, 0f, 200f, 200f, Paint().apply { color = Color.RED })
        val file = File(context.cacheDir, "photo-$orientation.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        ExifInterface(file.path).apply { setAttribute(ExifInterface.TAG_ORIENTATION, "$orientation"); saveAttributes() }
        return file
    }

    private fun isRed(color: Int) = Color.red(color) > 200 && Color.blue(color) < 60

    @Test
    fun aPhotoOnItsSideComesOutUpright() = runBlocking {
        val file = photo(ExifInterface.ORIENTATION_ROTATE_90)
        val loaded = ImageLoader.decode(file, 256)!!
        assertEquals(200, loaded.sourceWidth)
        assertTrue(loaded.bitmap.height > loaded.bitmap.width)
        val shown = loaded.bitmap.asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        assertTrue("red goes on top", isRed(shown.getPixel(shown.width / 2, shown.height / 4)))

        val picture = Pictures.convert(file.readBytes(), PictureStyle.Photo.withLongSide(100))!!
        assertEquals(50 to 100, picture.width to picture.height)
        val kept = BitmapFactory.decodeByteArray(picture.data, 0, picture.data.size)
        assertEquals(50 to 100, kept.width to kept.height)
        assertTrue(isRed(kept.getPixel(25, 25)))
        assertEquals(ExifOrientation.UPRIGHT, ExifOrientation.read(picture.data.inputStream()))
    }

    /** Android 8's way gives the same picture as Android's own, for all eight orientations. */
    @Test
    fun turningByHandMatchesImageDecoder() {
        for (orientation in 1..8) {
            val file = photo(orientation)
            val expected = ImageLoader.decode(file, 2048)!!.bitmap.asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
            val turned = ExifOrientation.upright(BitmapFactory.decodeFile(file.path), orientation)
            assertEquals("$orientation", expected.width to expected.height, turned.width to turned.height)
            for ((x, y) in listOf(10 to 10, expected.width - 10 to 10, 10 to expected.height - 10)) {
                assertEquals("$orientation at $x,$y", isRed(expected.getPixel(x, y)), isRed(turned.getPixel(x, y)))
            }
        }
    }

    @Test
    fun transparencyTurnsWhiteInJpegAndStaysInWebP() = runBlocking {
        val clear = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
        val jpeg = Pictures.convert(clear).data
        assertEquals(Color.WHITE, BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size).getPixel(5, 5))
        val webp = Pictures.convert(clear, PictureStyle.Cover).data
        assertEquals(0, Color.alpha(BitmapFactory.decodeByteArray(webp, 0, webp.size).getPixel(5, 5)))
    }

    @Test
    fun whatIsNotAPictureIsNull() = runBlocking {
        assertNull(Pictures.convert("not a picture".toByteArray()))
        assertNull(ImageLoader.decode(File(context.cacheDir, "text").apply { writeText("no") }, 256))
        // Neither crashes the app, as "file:" did.
        assertNull(ImageLoader.load(context, "file:///system/etc/hosts", 256))
        assertNull(ImageLoader.load(context, "data:image/png;base64,AAAA", 256))
    }

    @Test
    fun aVeryTallPictureIsSmallEnoughToDraw() {
        val tall = Bitmap.createBitmap(200, 20_000, Bitmap.Config.RGB_565)
        val file = File(context.cacheDir, "tall.png").apply { outputStream().use { tall.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val loaded = ImageLoader.decode(file, 1024)
        assertNotNull(loaded)
        assertTrue(loaded!!.bitmap.height <= 8192)
        assertEquals(200, loaded.sourceWidth)
    }
}
