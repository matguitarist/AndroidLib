package io.github.matguitarist.androidlib.log

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import java.io.File

class LogViewerDeviceTest {
    @get:Rule
    val compose = createComposeRule()

    private val store = LogStore(capacity = 200)

    private fun show(): StateRestorationTester {
        repeat(200) { store.i("App", "entry $it") }
        return StateRestorationTester(compose).also {
            it.setContent { MaterialTheme { LogViewerScreen("Test", "1.0", 1, onBack = {}, store = store) } }
        }
    }

    /** The buffer is full from the start, so the number of entries never changes. */
    @Test
    fun followsNewEntriesAtTheEndAndStaysPutWhenScrolledUp() {
        show()
        compose.onNodeWithText("App: entry 199").assertIsDisplayed()
        store.w("Net", "arrived at the end")
        compose.onNodeWithText("Net: arrived at the end").assertIsDisplayed()

        val list = compose.onNode(hasScrollToIndexAction())
        list.performTouchInput { swipeDown() }
        compose.waitForIdle()
        store.e("Net", "arrived while reading")
        compose.waitForIdle()
        compose.onNodeWithText("Net: arrived while reading").assertDoesNotExist()

        val picture = compose.onRoot().captureToImage().asAndroidBitmap()
        val folder = InstrumentationRegistry.getInstrumentation().targetContext.filesDir
        File(folder, "log.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun turningThePhoneKeepsTheFilter() {
        val restoration = show()
        store.w("Net", "a warning")
        compose.onNodeWithText("Net (1)").performClick()
        compose.onNodeWithText("App: entry 199").assertDoesNotExist()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Net: a warning").assertIsDisplayed()
        compose.onNodeWithText("App: entry 199").assertDoesNotExist()
    }
}
