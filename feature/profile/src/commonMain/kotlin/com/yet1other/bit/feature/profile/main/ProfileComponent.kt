package com.yet1other.bit.feature.profile.main

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.block.BlockPeerComponent
import com.yet1other.bit.feature.profile.dialog.unverify.UnverifyComponent
import com.yet1other.bit.feature.profile.menu.more.ProfileMenuComponent
import com.yet1other.bit.feature.profile.page.verify.VerifyComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

/**
 * C7 peer profile, with the bones of the group page: the hero (avatar, name, verified badge, reach), the tiles Message,
 * Mute and Search, whether they are verified, how the chat is encrypted, and Block. Shown in the chats panel's extra
 * pane, on People and on Privacy.
 *
 * Verifying is a page of its own ([Page.Verify], ADR-013), Block asks first ([Dialog.Block], ADR-060), and the menu of
 * a verified peer takes the verification back ([Dialog.Unverify]).
 */
interface ProfileComponent : BackHandlerOwner {
    val model: Value<Model>

    /** A mute, a block, an unblock or a removed verification the phone could not store. */
    val notSaved: Flow<Unit>

    /** More options in the top bar: only when [Model.hasMenu]. */
    val menuSlot: Value<ChildSlot<*, Menu>>

    val dialogSlot: Value<ChildSlot<*, Dialog>>

    /** The verification flow, full screen over the profile. */
    val pageSlot: Value<ChildSlot<*, Page>>

    fun onBackClicked()

    /** Only those in [Model.tiles]. */
    fun onTileClicked(tile: Tile)

    /** Only while [Verification.NotVerified]. */
    fun onVerifyClicked()

    /** Your code opens in the other pane: the page Verify, which shows it too, goes here. */
    fun closeVerify()

    /** The Block / Unblock row ([Model.block]): Block asks first, Unblock is at once. */
    fun onBlockClicked()

    fun onMoreClicked()

    data class Model(
        /** The chat is read. Before that nothing below is known, and the page is empty. */
        val read: Boolean,
        val peer: Peer,
        val reach: Reach,
        /** In design order; what the chat cannot do is not there. */
        val tiles: List<Tile>,
        /** Null: nobody who could be verified, as they are blocked or nothing but their code is known. */
        val verification: Verification?,
        /** Null: no row. */
        val block: BlockRow?,
        val hasMenu: Boolean,
    )

    data class Peer(
        val name: PeerName,
        val initial: String,
        /** Identity colour (first fingerprint byte mod 8); null: neutral. */
        val colorIndex: Int?,
        /** Null when it is not known: [initial] on [colorIndex]. */
        val avatar: Avatar?,
    )

    sealed interface Reach {
        data object Nearby : Reach

        /** [lastSeen] null: not known since when. */
        data class OutOfRange(val lastSeen: SeenTime?) : Reach

        /** Whether they are near does not matter any more. */
        data object Blocked : Reach
    }

    /** The clock today, the weekday this week, else the date. */
    sealed interface SeenTime {
        data class Today(val clock: String) : SeenTime

        data class ThisWeek(val day: DayOfWeek) : SeenTime

        data class Earlier(val date: LocalDate) : SeenTime
    }

    enum class Tile {
        Message,
        Mute,
        Unmute,
        Search,
    }

    enum class Verification {
        NotVerified,
        Verified,
    }

    /** "Block Sam" / "Unblock Sam". */
    enum class BlockRow {
        Block,
        Unblock,
    }

    sealed interface Menu {
        class More(val component: ProfileMenuComponent) : Menu
    }

    sealed interface Dialog {
        /** "Block Sam?" */
        class Block(val component: BlockPeerComponent) : Dialog

        /** "Remove verification?" */
        class Unverify(val component: UnverifyComponent) : Dialog
    }

    sealed interface Page {
        class Verify(val component: VerifyComponent) : Page
    }

    sealed interface Output {
        data object Back : Output

        /** Message: that chat (the panel closes the profile). */
        data class OpenChat(val chat: ChatId) : Output

        /** The page Verify opens here, so your code must not stay in the other pane. */
        data object OpeningVerify : Output

        /** That chat with its search open. */
        data class OpenSearch(val chat: ChatId) : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            chat: ChatId,
            onOutput: (Output) -> Unit,
        ): ProfileComponent
    }
}
