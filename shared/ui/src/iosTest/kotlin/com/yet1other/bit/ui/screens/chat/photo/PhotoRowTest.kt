package com.yet1other.bit.ui.screens.chat.photo

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.feature.chat.main.ChatComponent.Arrival
import com.yet1other.bit.feature.chat.main.ChatComponent.Body
import com.yet1other.bit.feature.chat.main.ChatComponent.Item
import com.yet1other.bit.feature.chat.main.ChatComponent.Photo
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.ui.common.decodePhoto
import com.yet1other.bit.ui.screens.chat.component.MessageRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Surface

/** A row of photos, 264 dp wide from 16 dp; two of them side by side are 131 dp each. */
@OptIn(ExperimentalTestApi::class)
class PhotoRowTest {

    private val read = mutableListOf<String>()
    private val shown = mutableListOf<String>()
    private var clicks = 0
    private var longPresses = 0
    private val body = mutableStateOf(Body.Photos(emptyList(), ""))

    private fun red(width: Int = 640, height: Int = 480): ByteArray =
        Surface.makeRasterN32Premul(width, height).run {
            canvas.clear(0xFFFF0000.toInt())
            assertNotNull(makeImageSnapshot().encodeToData(EncodedImageFormat.JPEG, 90)).bytes
        }

    private fun photo(key: String, arrival: Arrival? = null) =
        Photo(MessageKey(key), 640, 480, "LEHV6nWB2yk8pyo0adR*.7kCMdnj", arrival)

    private fun ComposeUiTest.show(photos: Body.Photos) {
        body.value = photos
        val jpeg = red()
        val pictures = PhotoPictures { key ->
            read += key.value
            jpeg
        }
        setContent {
            AppTheme(darkTheme = false, reduceMotion = true) {
                CompositionLocalProvider(LocalDensity provides Density(1f), LocalPhotoPictures provides pictures) {
                    Box(Modifier.requiredSize(360.dp, 400.dp)) {
                        MessageRow(
                            message = Item.Message(MessageKey("m"), mine = false, body.value, "14:02", status = null),
                            peerName = "Sam",
                            canReply = true,
                            selecting = false,
                            onClick = { _, _ -> clicks++ },
                            onLongPress = { longPresses++ },
                            onReply = {},
                            onQuoteClick = {},
                            onReactionClick = {},
                            onMoreReactionsClick = {},
                            onSendAgainClick = {},
                            onPhotoClick = { shown += it.value },
                        )
                    }
                }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.colorAt(x: Int, y: Int): Color = onRoot().captureToImage().toPixelMap()[x, y]

    private fun Color.isRed() = red > 0.9f && green < 0.1f && blue < 0.1f

    @Test
    fun aCoveredPhotoIsNotReadUntilItsTapShowsIt() = runComposeUiTest {
        show(Body.Photos(listOf(photo("a"), photo("b")), "", covered = true))
        assertEquals(emptyList(), read)

        onRoot().performTouchInput { click(Offset(200f, 60f)) }
        assertEquals(listOf("b"), shown)
        onRoot().performTouchInput { longClick(Offset(200f, 60f)) }
        assertEquals(1 to 0, clicks to longPresses, "a long press opens the menu")

        body.value = body.value.copy(covered = false)
        // Decoded on a background thread, in real time: one second is too short on a busy machine.
        waitUntil(timeoutMillis = 10_000) { colorAt(40, 30).isRed() && colorAt(200, 30).isRed() }
        assertEquals(listOf("a", "b"), read.sorted())
    }

    @Test
    fun aPhotoOnItsWayOrBrokenShowsItsBlurredPictureAndIsNotRead() = runComposeUiTest {
        show(Body.Photos(listOf(photo("a", Arrival.Partly(1, 3)), photo("b", Arrival.NotReceived)), ""))

        assertEquals(emptyList(), read)
        assertTrue(!colorAt(40, 30).isRed())
        onNode(hasContentDescription("0 received", substring = true)).assertExists()

        body.value = Body.Photos(listOf(photo("a", Arrival.NoSpace)), "")
        waitForIdle()
        onNode(hasContentDescription("Not enough space", substring = true)).assertExists()
        assertEquals(emptyList(), read)
    }

    @Test
    fun aPhotoThatIsRemovedFromThePhoneSaysSoAndATapIsTheBubbles() = runComposeUiTest {
        show(Body.Photos(listOf(photo("a", Arrival.Removed)), ""))
        onNode(hasContentDescription("Removed from this phone", substring = true)).assertExists()
        onRoot().performTouchInput { click(Offset(100f, 60f)) }
        assertEquals(1 to emptyList<String>(), clicks to shown)

        body.value = Body.Photos(listOf(photo("a", Arrival.Removed), photo("b", Arrival.Partly(1, 3))), "")
        waitForIdle()
        onNode(hasContentDescription("1 removed from this phone", substring = true)).assertExists()
        assertEquals(emptyList(), read)
    }

    @Test
    fun aTapOpensAPhotoThatIsHereAndTheRestIsTheBubbles() = runComposeUiTest {
        show(Body.Photos(listOf(photo("a"), photo("b", Arrival.Partly(1, 3))), "Water point"))

        onRoot().performTouchInput { click(Offset(100f, 60f)) }
        assertEquals(0 to listOf("a"), clicks to shown)
        onRoot().performTouchInput { click(Offset(200f, 60f)) }
        assertEquals(1 to listOf("a"), clicks to shown, "one that is not here has only the menu")
        onRoot().performTouchInput { longClick(Offset(100f, 60f)) }
        assertEquals(2 to 0, clicks to longPresses, "a long press opens the menu")

        body.value = Body.Photos(listOf(photo("a")), "Water point")
        waitForIdle()
        onNode(hasContentDescription("Photo. Water point", substring = true)).assertExists()
    }

    @Test
    fun aJpegIsDecodedNearTheSizeOfItsTile() {
        val picture = assertNotNull(decodePhoto(red(1280, 960), 300, 300))

        assertEquals(400 to 300, picture.width to picture.height)
        assertTrue(picture.toPixelMap()[200, 150].isRed())
        assertNull(decodePhoto(byteArrayOf(1, 2, 3), 300, 300))
    }
}
