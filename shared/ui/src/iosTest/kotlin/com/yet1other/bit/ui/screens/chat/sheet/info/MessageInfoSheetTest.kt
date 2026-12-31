package com.yet1other.bit.ui.screens.chat.sheet.info

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.runSkikoComposeUiTest
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.chat.sheet.info.MessageInfoComponent
import com.yet1other.bit.feature.chat.sheet.info.PreviewMessageInfoComponent
import com.yet1other.bit.resources.AppTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class MessageInfoSheetTest {

    /** A full group has 49 others: only those on screen are drawn, and the last one can be reached. */
    @Test
    fun aFullGroupIsDrawnAsItIsScrolled() =
        runSkikoComposeUiTest(size = Size(400f, 600f)) {
            val receipts =
                (1..49).map {
                    MessageInfoComponent.Receipt(
                        PeerId(it.toLong()),
                        PeerName("Sam$it.", "7C41"),
                        Avatar.Letter(color = 1),
                        verified = false,
                        delivered = it % 2 == 0,
                    )
                }
            setContent {
                AppTheme(darkTheme = false) {
                    MessageInfoBody(PreviewMessageInfoComponent.SAMPLE.copy(receipts = receipts))
                }
            }

            val people = hasContentDescription("Sam", substring = true)
            assertTrue(onAllNodes(people).fetchSemanticsNodes().size < 20)
            val last = hasContentDescription("Sam48.", substring = true)
            assertEquals(0, onAllNodes(last).fetchSemanticsNodes().size)
            onNode(hasScrollToNodeAction()).performScrollToNode(last)
            assertEquals(1, onAllNodes(last).fetchSemanticsNodes().size)
        }
}
