package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.chat.FileState
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.feature.chat.ChatComponent.Body
import com.yet1other.bit.feature.chat.ChatComponent.FileTap
import com.yet1other.bit.feature.chat.ChatComponent.Item
import com.yet1other.bit.feature.chat.ChatComponent.Transfer
import com.yet1other.bit.resources.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class FileRowTest {
    private var files = 0
    private var cancels = 0
    private var clicks = 0
    private var longPresses = 0
    private val body = mutableStateOf(file(FileState.Offered, FileTap.Download))
    private val mine = mutableStateOf(false)
    private val selecting = mutableStateOf(false)

    private fun string(resource: StringResource, vararg args: Any) = runBlocking { getString(resource, *args) }

    private fun file(state: FileState, tap: FileTap? = null, transfer: Transfer? = null) =
        Body.File("trail-map.pdf", 840_000, photo = false, transport = null, transfer, caption = "Water points", state, tap)

    private fun ComposeUiTest.show() {
        setContent {
            AppTheme(darkTheme = false, reduceMotion = true) {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    Box(Modifier.requiredSize(360.dp, 400.dp)) {
                        MessageRow(
                            message = Item.Message(MessageKey("m"), mine.value, body.value, "14:02", status = null),
                            peerName = "Sam",
                            canReply = true,
                            selecting = selecting.value,
                            onClick = { _, _ -> clicks++ },
                            onLongPress = { longPresses++ },
                            onReply = {},
                            onQuoteClick = {},
                            onReactionClick = {},
                            onMoreReactionsClick = {},
                            onSendAgainClick = {},
                            onFileClick = { files++ },
                            onFileCancelClick = { cancels++ },
                        )
                    }
                }
            }
        }
        waitForIdle()
    }

    @Test
    fun aTapOnTheNameTakesTheFileAndTheRestOpensTheMenu() = runComposeUiTest {
        show()
        onRoot().performTouchInput { click(Offset(60f, 30f)) }
        assertEquals(1 to 0, files to clicks)
        onRoot().performTouchInput { click(Offset(60f, 70f)) }
        assertEquals(1 to 1, files to clicks, "the caption")
        onRoot().performTouchInput { longClick(Offset(60f, 30f)) }
        assertEquals(2 to 0, clicks to longPresses, "a long press opens the menu")

        selecting.value = true
        waitForIdle()
        onRoot().performTouchInput { click(Offset(60f, 30f)) }
        assertEquals(1 to 3, files to clicks, "while selecting a tap selects")

        selecting.value = false
        body.value = file(FileState.Expired)
        waitForIdle()
        onRoot().performTouchInput { click(Offset(60f, 30f)) }
        onRoot().performTouchInput { longClick(Offset(60f, 30f)) }
        assertEquals(Triple(1, 4, 1), Triple(files, clicks, longPresses), "nothing to take: as any message")
    }

    @Test
    fun aScreenReaderHearsTheStateAndHasTheAction() = runComposeUiTest {
        show()
        val bubble = onNode(hasContentDescription(string(Res.string.file_tap_download), substring = true))
        val actions = bubble.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        actions.single { it.label == string(Res.string.file_download) }.action()
        assertEquals(1, files)
    }

    @Test
    fun aFileOnItsWayHasCancelAndSaysWhatItWaitsFor() = runComposeUiTest {
        val transfer = Transfer(0.4f, 320_000, 840_000, transport = null, waiting = true, cancellable = true)
        body.value = file(FileState.WaitingNearby, transfer = transfer)
        show()
        onNode(hasContentDescription(string(Res.string.file_continues_near, "Sam"), substring = true)).assertIsDisplayed()
        onNodeWithContentDescription(string(Res.string.file_cancel_label, "trail-map.pdf")).performClick()
        assertEquals(1, cancels)

        mine.value = true
        waitForIdle()
        onNode(hasContentDescription(string(Res.string.file_waits_phone, "Sam"), substring = true)).assertIsDisplayed()

        mine.value = false
        body.value = file(FileState.Transferring, transfer = transfer.copy(waiting = false))
        waitForIdle()
        onNode(hasContentDescription(" 40 ", substring = true)).assertIsDisplayed()

        body.value = file(FileState.Complete, FileTap.Open)
        waitForIdle()
        onNodeWithContentDescription(string(Res.string.file_cancel_label, "trail-map.pdf")).assertDoesNotExist()
    }
}
