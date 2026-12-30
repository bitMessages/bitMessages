package com.yet1other.bit.feature.tab.settings.page.qr.mine

import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.block.BlockPeerComponent
import com.yet1other.bit.feature.tab.settings.page.qr.mine.MyQrCodeComponent.Dialog
import com.yet1other.bit.feature.tab.settings.page.qr.mine.MyQrCodeComponent.Outcome

/** For Compose previews and UI tests: the code, or [outcome]. */
class PreviewMyQrCodeComponent(outcome: Outcome? = null) : MyQrCodeComponent {
    private val state =
        MutableValue(
            MyQrCodeComponent.Model(
                identity =
                    MyQrCodeComponent.Identity(
                        name = PeerName("Alex", "3F2A"),
                        avatar = Avatar.Shape(index = 19, color = 15),
                    ),
                // As long as a real one: 222 characters.
                qrText = "BM1:" + "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ \$%*+-./:".repeat(5).take(218),
                outcome = outcome,
            ),
        )
    override val model: Value<MyQrCodeComponent.Model> = state

    override val dialogSlot: Value<ChildSlot<*, Dialog>> = MutableValue(ChildSlot<Any, Dialog>())

    override val blockSlot: Value<ChildSlot<*, BlockPeerComponent>> = MutableValue(ChildSlot<Any, BlockPeerComponent>())

    override fun onBlockClicked() = Unit

    override fun onShowCodeClicked() {
        state.value = state.value.copy(outcome = null)
    }
}
