package com.yet1other.bit.feature.profile.main

import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.block.BlockPeerComponent
import com.yet1other.bit.feature.block.PreviewBlockPeerComponent
import com.yet1other.bit.feature.profile.dialog.unverify.PreviewUnverifyComponent
import com.yet1other.bit.feature.profile.dialog.unverify.UnverifyComponent
import com.yet1other.bit.feature.profile.main.ProfileComponent.BlockRow
import com.yet1other.bit.feature.profile.main.ProfileComponent.Dialog
import com.yet1other.bit.feature.profile.main.ProfileComponent.Menu
import com.yet1other.bit.feature.profile.main.ProfileComponent.Output
import com.yet1other.bit.feature.profile.main.ProfileComponent.Page
import com.yet1other.bit.feature.profile.main.ProfileComponent.Reach
import com.yet1other.bit.feature.profile.main.ProfileComponent.SeenTime
import com.yet1other.bit.feature.profile.main.ProfileComponent.Tile
import com.yet1other.bit.feature.profile.main.ProfileComponent.Verification
import com.yet1other.bit.feature.profile.menu.more.PreviewProfileMenuComponent
import com.yet1other.bit.feature.profile.menu.more.ProfileMenuComponent
import com.yet1other.bit.feature.profile.page.verify.PreviewVerifyComponent
import com.yet1other.bit.feature.profile.page.verify.VerifyComponent
import com.yet1other.bit.feature.profile.previewSlot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * For Compose previews and UI tests. [overlay] opens the menu or the block dialog, and [verify] opens the verification
 * page at that step. Mute, Block and Unblock, and Remove verification work in place; Verify opens the page.
 */
class PreviewProfileComponent(
    state: State = State.NotVerified,
    overlay: Overlay? = null,
    verify: VerifyComponent.Step? = null,
    private val onOutput: (Output) -> Unit = {},
) : ProfileComponent {
    /** For tests: a `BackDispatcher`, which can play a gesture. */
    override val backHandler: BackDispatcher = BackDispatcher()

    /** [Unread]: before the chat is read. */
    enum class State {
        NotVerified,
        Verified,
        OutOfRange,
        Muted,
        Blocked,
        Unread,
    }

    enum class Overlay {
        /** Opens only while verified. */
        Menu,
        BlockConfirm,
    }

    private val read: Boolean = state != State.Unread
    private val near: Boolean = state != State.OutOfRange && read
    private var verified: Boolean = state == State.Verified || state == State.Muted
    private var muted: Boolean = state == State.Muted
    private var blocked: Boolean = state == State.Blocked

    private val current = MutableValue(modelOf())
    override val model: Value<ProfileComponent.Model> = current

    override val notSaved: Flow<Unit> = emptyFlow()

    private val menus = MutableValue<ChildSlot<Any, Menu>>(ChildSlot())
    override val menuSlot: Value<ChildSlot<*, Menu>> = menus

    private val dialogs = MutableValue<ChildSlot<Any, Dialog>>(ChildSlot())
    override val dialogSlot: Value<ChildSlot<*, Dialog>> = dialogs

    private val pages = MutableValue<ChildSlot<Any, Page>>(ChildSlot())
    override val pageSlot: Value<ChildSlot<*, Page>> = pages

    init {
        when (overlay) {
            Overlay.Menu -> onMoreClicked()
            Overlay.BlockConfirm -> openBlock()
            null -> Unit
        }
        if (verify != null) openVerify(verify)
    }

    override fun onBackClicked() = onOutput(Output.Back)

    override fun onTileClicked(tile: Tile) {
        when (tile) {
            Tile.Message -> onOutput(Output.OpenChat(CHAT))
            Tile.Mute,
            Tile.Unmute -> {
                muted = tile == Tile.Mute
                render()
            }
            Tile.Search -> onOutput(Output.OpenSearch(CHAT))
        }
    }

    override fun onVerifyClicked() = openVerify(VerifyComponent.Step.Scan(VerifyComponent.Camera.Asking))

    override fun closeVerify() {
        pages.value = ChildSlot()
    }

    override fun onBlockClicked() {
        if (blocked) {
            blocked = false
            render()
        } else {
            openBlock()
        }
    }

    override fun onMoreClicked() {
        if (!current.value.hasMenu) return
        val menu = PreviewProfileMenuComponent { output ->
            menus.value = ChildSlot()
            if (output is ProfileMenuComponent.Output.ItemClicked) openUnverify()
        }
        menus.value = previewSlot(Menu.More(menu))
    }

    private fun openBlock() {
        val dialog =
            PreviewBlockPeerComponent(PeerName("Sam", CODE)) { output ->
                dialogs.value = ChildSlot()
                if (output == BlockPeerComponent.Output.Blocked) {
                    blocked = true
                    render()
                }
            }
        dialogs.value = previewSlot(Dialog.Block(dialog))
    }

    private fun openUnverify() {
        val dialog = PreviewUnverifyComponent { output ->
            dialogs.value = ChildSlot()
            if (output == UnverifyComponent.Output.Removed) {
                verified = false
                render()
            }
        }
        dialogs.value = previewSlot(Dialog.Unverify(dialog))
    }

    private fun openVerify(step: VerifyComponent.Step) {
        val page =
            PreviewVerifyComponent(step) { output ->
                pages.value = ChildSlot()
                when (output) {
                    VerifyComponent.Output.Closed -> Unit
                    VerifyComponent.Output.OpenChat -> onOutput(Output.OpenChat(CHAT))
                    is VerifyComponent.Output.Block -> openBlock()
                }
            }
        pages.value = previewSlot(Page.Verify(page))
    }

    private fun render() {
        current.value = modelOf()
    }

    private fun modelOf(): ProfileComponent.Model {
        val verification =
            when {
                blocked || !read -> null
                verified -> Verification.Verified
                else -> Verification.NotVerified
            }
        return ProfileComponent.Model(
            read = read,
            peer =
                ProfileComponent.Peer(
                    PeerName("Sam K.".takeIf { read }, CODE),
                    initial = "S",
                    colorIndex = 5,
                    avatar = Avatar.Emoji(index = 5, color = 13),
                ),
            reach =
                when {
                    blocked -> Reach.Blocked
                    near -> Reach.Nearby
                    else -> Reach.OutOfRange(SeenTime.Today("13:05").takeIf { read })
                },
            tiles = if (read) listOf(Tile.Message, if (muted) Tile.Unmute else Tile.Mute, Tile.Search) else emptyList(),
            verification = verification,
            block = if (blocked) BlockRow.Unblock else BlockRow.Block.takeIf { read },
            hasMenu = verification == Verification.Verified,
        )
    }
}

private val CHAT = ChatId(1)
private const val CODE = "7C41"
