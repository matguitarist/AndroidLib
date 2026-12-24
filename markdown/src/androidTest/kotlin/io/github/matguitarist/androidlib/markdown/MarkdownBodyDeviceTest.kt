package io.github.matguitarist.androidlib.markdown

import android.graphics.Bitmap
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import java.io.File

class MarkdownBodyDeviceTest {
    @get:Rule
    val compose = createComposeRule()

    /** Draws every kind of block, and leaves a picture of them in the test app's files. */
    @Test
    fun drawsEveryBlock() {
        val text = """
            ## What's **new**
            Bold **[1.0] Title**, ~~struck~~, `code`, and [a link](https://a.dev/x_(y)).

            1. First
            2. Second
               - inside
                 - deeper
            3. Third

            - [x] Done
            - [ ] To do

            | Name | Version | Size |
            |:-----|:-------:|-----:|
            | Orchard | 1.1.0 | 12 MB |
            | NetKit | 1.0 | 8 MB |

            | One | Two | Three | Four |
            |---|---|---|---|
            | a | b | c | d |

            > [!NOTE]
            > A quote

            - plain
            - list
        """.trimIndent()
        compose.setContent { MaterialTheme { Surface { MarkdownBody(text, Modifier.padding(16.dp)) } } }
        for (shown in listOf("What's new", "3.", "☑", "To do", "12 MB", "Three", "Note")) compose.onNodeWithText(shown).assertIsDisplayed()
        val picture = compose.onRoot().captureToImage().asAndroidBitmap()
        val folder = InstrumentationRegistry.getInstrumentation().targetContext.filesDir
        File(folder, "markdown.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
