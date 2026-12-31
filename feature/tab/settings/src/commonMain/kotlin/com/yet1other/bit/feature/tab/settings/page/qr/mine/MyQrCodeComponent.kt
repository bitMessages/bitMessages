package com.yet1other.bit.feature.tab.settings.page.qr.mine

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.block.BlockPeerComponent
import com.yet1other.bit.feature.verify.main.ConfirmCodeComponent

/**
 * The My code half of the QR page: the QR code of now with your avatar, and the name (ADR-013). While it is open and
 * the app is in front somebody can scan the code: then [dialogSlot] asks for the check code, and the answer takes the
 * place of the code.
 */
interface MyQrCodeComponent {
    val model: Value<Model>

    /** "Sam scanned your code." */
    val dialogSlot: Value<ChildSlot<*, Dialog>>

    /** "Block Sam?" */
    val blockSlot: Value<ChildSlot<*, BlockPeerComponent>>

    /** "Block Sam" of an [Outcome.canBlock]. */
    fun onBlockClicked()

    /** After an [Outcome]: the code again. */
    fun onShowCodeClicked()

    data class Model(
        /** Null until it is read. */
        val identity: Identity?,
        /** Null until there is one, and while nobody can see it. Good for a minute, and once. */
        val qrText: String?,
        /** Null while the code shows. */
        val outcome: Outcome?,
    ) {
        override fun toString(): String = "Model(***)"
    }

    data class Identity(
        val name: PeerName,
        val avatar: Avatar,
    )

    /** What came of the question about [peer]. Anybody may have scanned, so the UI shows the code with the nickname. */
    data class Outcome(
        val kind: Kind,
        val peer: PeerId,
        val name: PeerName,
        /** The phone could not store the block. */
        val blockNotSaved: Boolean = false,
    ) {
        val canBlock: Boolean
            get() = kind == Kind.Different || kind == Kind.DifferentMarkStays

        enum class Kind {
            /** You verified each other. */
            Verified,

            /** The codes are different: maybe not their phone. */
            Different,

            /** The same, and an earlier mark is still there: the phone could not remove it. */
            DifferentMarkStays,

            /** You blocked them after that. */
            Blocked,

            /** It was over before the answer, or could not be stored. */
            TooLate,
        }
    }

    sealed interface Dialog {
        class ConfirmCode(val component: ConfirmCodeComponent) : Dialog
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext): MyQrCodeComponent
    }
}
