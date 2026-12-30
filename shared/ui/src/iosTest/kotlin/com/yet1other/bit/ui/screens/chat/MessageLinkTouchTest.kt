package com.yet1other.bit.ui.screens.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.feature.chat.main.ChatComponent.Body
import com.yet1other.bit.feature.chat.main.ChatComponent.Item
import com.yet1other.bit.feature.chat.menu.link.LinkMenuComponent
import com.yet1other.bit.feature.chat.menu.link.PreviewLinkMenuComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chat_action_link_menu
import com.yet1other.bit.resources.chat_action_open_link
import com.yet1other.bit.resources.chat_link_open
import com.yet1other.bit.ui.screens.chat.component.MessageLink
import com.yet1other.bit.ui.screens.chat.component.MessageRow
import com.yet1other.bit.ui.screens.chat.menu.link.LinkMenu
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

/**
 * B12: a touch on a link is the link's, a touch beside it the bubble's. The text is one line: "example.com and more
 * words".
 */
@OptIn(ExperimentalTestApi::class)
class MessageLinkTouchTest {

    private val opened = mutableListOf<String>()
    private val menus = mutableListOf<MessageLink>()
    private var clicks = 0
    private var longPresses = 0
    private val selecting = mutableStateOf(false)
    private val menuOpen = mutableStateOf(false)

    private fun ComposeUiTest.show() {
        val uriHandler =
            object : UriHandler {
                override fun openUri(uri: String) {
                    opened += uri
                }
            }
        setContent {
            AppTheme(darkTheme = false, reduceMotion = true) {
                CompositionLocalProvider(LocalDensity provides Density(1f), LocalUriHandler provides uriHandler) {
                    Box(Modifier.requiredSize(360.dp, 300.dp)) {
                        MessageRow(
                            message =
                                Item.Message(
                                    MessageKey("m"),
                                    mine = false,
                                    Body.Text("example.com and more words"),
                                    "14:02",
                                    status = null,
                                ),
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
                            onLinkLongPress = {
                                menus += it
                                menuOpen.value = true
                            },
                            linkMenu =
                                if (menuOpen.value) {
                                    {
                                        LinkMenu(
                                            PreviewLinkMenuComponent(
                                                LinkMenuComponent.Model("example.com", "https://example.com"),
                                            ) {
                                                menuOpen.value = false
                                            },
                                        )
                                    }
                                } else {
                                    null
                                },
                        )
                    }
                }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.bubble() = onNode(hasContentDescription("example.com and more words", substring = true))

    @Test
    fun aTapOnTheLinkOpensItAndNotTheMenu() = runComposeUiTest {
        show()
        bubble().performTouchInput { click(ON_LINK) }
        waitForIdle()
        assertEquals(listOf("https://example.com"), opened)
        assertEquals(0 to 0, clicks to longPresses)
    }

    @Test
    fun aTapBesideTheLinkIsTheBubbles() = runComposeUiTest {
        show()
        bubble().performTouchInput { click(besideLink()) }
        waitForIdle()
        assertEquals(1, clicks)
        bubble().performTouchInput { longClick(besideLink()) }
        waitForIdle()
        assertEquals(1, longPresses)
        assertEquals(emptyList(), opened)
        assertEquals(emptyList(), menus)
    }

    @Test
    fun aLongPressOnTheLinkOpensItsMenuAndOpenOpensIt() = runComposeUiTest {
        show()
        bubble().performTouchInput { longClick(ON_LINK) }
        waitForIdle()
        assertEquals(listOf("example.com"), menus.map { it.text })
        assertEquals(emptyList(), opened, "the lift opens nothing")
        assertEquals(0 to 0, clicks to longPresses)

        onNodeWithText(runBlocking { getString(Res.string.chat_link_open) }).performClick()
        waitForIdle()
        assertEquals(listOf("https://example.com"), opened)
        assertEquals(false, menuOpen.value)
    }

    @Test
    fun whileSelectingTheLinkIsPlainText() = runComposeUiTest {
        selecting.value = true
        show()
        bubble().performTouchInput { click(ON_LINK) }
        waitForIdle()
        assertEquals(1, clicks)
        assertEquals(emptyList(), opened)
    }

    @Test
    fun screenReadersCanOpenTheLinkAndItsMenu() = runComposeUiTest {
        show()
        val actions = bubble().fetchSemanticsNode().config[SemanticsActions.CustomActions]
        fun run(label: String) = runOnIdle { actions.single { it.label == label }.action() }
        run(runBlocking { getString(Res.string.chat_action_open_link, "example.com") })
        run(runBlocking { getString(Res.string.chat_action_link_menu, "example.com") })
        assertEquals(1 to 1, opened.size to menus.size)
    }

    private fun androidx.compose.ui.test.TouchInjectionScope.besideLink() = Offset(width - 20f, ON_LINK.y)

    private companion object {
        /** In the first word: the bubble's padding is 12 by 8 dp. */
        val ON_LINK = Offset(40f, 18f)
    }
}
