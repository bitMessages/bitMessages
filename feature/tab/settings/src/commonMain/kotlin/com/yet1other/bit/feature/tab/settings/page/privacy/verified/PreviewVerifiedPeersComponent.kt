package com.yet1other.bit.feature.tab.settings.page.privacy.verified

import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackHandler
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.tab.settings.page.qr.PreviewQrCodeComponent
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.take
import kotlinx.datetime.LocalDate

/** For Compose previews and UI tests: [count] people, Sam and Mariam first; 0: "No verified peers yet." */
class PreviewVerifiedPeersComponent(
    count: Int = 2,
    private val onOutput: (VerifiedPeersComponent.Output) -> Unit = {},
) : VerifiedPeersComponent {
    override val model: Value<VerifiedPeersComponent.Model> =
        MutableValue(
            VerifiedPeersComponent.Model(
                List(count) { index ->
                    val name = listOf("Sam K.", "Mariam", "Konstantin Alexandrovich", "Nino")[index % 4]
                    VerifiedPeersComponent.Item(
                        peer = PeerId(index.toLong()),
                        name = PeerName(name, (0x7C41 + index).toString(16).uppercase()),
                        initial = name.take(1),
                        avatar = Avatar.Shape(index = index % 8, color = index % 8),
                        since = LocalDate(2026, 11, 12),
                    )
                },
            ),
        )

    override val notSaved: Flow<Unit> = emptyFlow()

    private val pages = MutableValue(ChildSlot<Any, QrCodeComponent>())
    override val pageSlot: Value<ChildSlot<*, QrCodeComponent>> = pages
    override val backHandler: BackHandler = BackDispatcher()

    override fun onVerifySomebodyClicked() {
        pages.value =
            ChildSlot(
                Child.Created(configuration = "scan", instance = PreviewQrCodeComponent { pages.value = ChildSlot() }),
            )
    }

    override fun closeQrCode() {
        pages.value = ChildSlot()
    }

    override fun onPeerClicked(peer: PeerId) = onOutput(VerifiedPeersComponent.Output.OpenProfile(ChatId(peer.value)))

    override fun onBackClicked() = onOutput(VerifiedPeersComponent.Output.Back)
}
