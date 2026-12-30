package com.yet1other.bit.feature.pairing

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId

/**
 * C13 fast transfer pairing (design: Pairing, Pairing-states), a bottom sheet over the screen that asked for it. **On
 * hold: the design needs a technical test** (Android-iPhone pairing is not confirmed; the frames are low polish on
 * purpose). The UI says "Fast transfer", never "Wi-Fi Aware".
 *
 * Entries: "Pair for fast transfer" on a large-file request from a verified peer (C12) and on a Favorite or Verified
 * profile (C7). Steps: ask ("Pair for fast transfer?", Cancel / Pair); then on iPhone the iOS system pairing sheet
 * shows or asks for the PIN (the app cannot restyle it and waits), on Android the app draws the PIN: it shows it
 * ("Enter this PIN on Sam's phone", "482 913", spelled 3 + 3) or asks for it ("Enter the PIN from Sam's phone", Pair
 * off until 6 digits); then waiting ("Pairing with Sam", Cancel), success ("Fast transfer is on", Done) or failure
 * ("Pairing did not finish", Cancel / Try again).
 *
 * No Default yet: fast transfer comes with **M10**, behind a flag, after the developer's iOS Wi-Fi Aware test (ADR-015;
 * docs/architecture/12-milestones.md). The Default needs, in `core:domain`: the peer's name and its
 * `wifiAwareNeedsPairing` capability (PEER_STATE, inside Noise), `LocalLinkTransport.availability` (`NeedsPairing`),
 * and a pairing API on the platform bearer: start, which PIN role this phone has (system sheet, show, enter), submit
 * the PIN, progress and result; the paired state shown on the profile and in Settings > Network ("Unpair fast
 * transfer").
 */
interface PairingComponent {
    val model: Value<Model>

    /** Pair: on [Step.Ask] starts pairing; on [Step.EnterPin] submits the PIN (only with [Step.EnterPin.canPair]). */
    fun onPairClicked()

    /** The PIN field on [Step.EnterPin]: digits only, at most 6. */
    fun onPinChanged(pin: String)

    /** Cancel on any step that has it, drag down or back: stops pairing and closes the sheet. */
    fun onCancelClicked()

    /** Done on [Step.Success]. */
    fun onDoneClicked()

    /** Try again on [Step.Failure]. */
    fun onTryAgainClicked()

    data class Model(
        /** The peer's short name, as in "Sam's phone". */
        val peerName: String,
        val step: Step,
    )

    sealed interface Step {
        /** "Pair for fast transfer?": "Photos and files over 1 MB to Sam need fast transfer. …", Cancel / Pair. */
        data object Ask : Step

        /** iPhone: the iOS system pairing sheet shows or asks for the PIN; the app waits under it. */
        data object SystemSheet : Step

        /** Android shows the PIN for the other phone: "Enter this PIN on Sam's phone", [pin] (6 digits), Cancel. */
        data class ShowPin(val pin: String) : Step

        /** Android asks for the other phone's PIN: [pin] typed so far (0-6 digits); [canPair] at 6 digits. */
        data class EnterPin(val pin: String, val canPair: Boolean) : Step

        /** "Pairing with Sam": loading indicator, Cancel. */
        data object Waiting : Step

        /** "Fast transfer is on": Done. */
        data object Success : Step

        /** "Pairing did not finish": Cancel / Try again. */
        data object Failure : Step
    }

    sealed interface Output {
        /** Cancelled (no pairing). */
        data object Dismissed : Output

        /** Success, then Done. */
        data object Paired : Output
    }

    fun interface Factory {
        /** [chat]: the private chat of the peer to pair with. */
        operator fun invoke(
            componentContext: ComponentContext,
            chat: ChatId,
            onOutput: (Output) -> Unit,
        ): PairingComponent
    }
}
