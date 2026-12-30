package com.yet1other.bit.feature.onboarding.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.identity.IdentityKeysView
import com.yet1other.bit.domain.identity.NicknameCheck
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.onboarding.OnboardingComponent.Step

internal interface OnboardingStore : Store<OnboardingStore.Intent, OnboardingStore.State, OnboardingStore.Label> {

    sealed interface Intent {
        data object Primary : Intent

        data object Secondary : Intent

        data object Back : Intent

        data class ChangeNickname(val text: String) : Intent

        /** Chosen in the picker. */
        data class ChooseAvatar(val avatar: Avatar) : Intent
    }

    data class State(
        val step: Step = Step.Welcome,
        val nickname: String = "",
        val nicknameError: NicknameCheck? = null,
        val keys: IdentityKeysView? = null,
        /** null: nothing chosen, so the avatar is the one made from the key. */
        val avatar: Avatar? = null,
        val busy: Boolean = false,
    )

    sealed interface Label {
        /** The keys or the nickname could not be stored; the step stays and can be tried again. */
        data object NotSaved : Label
    }

    sealed interface Action {
        data object ObservePermission : Action
    }

    sealed interface Msg {
        data class StepChanged(val step: Step) : Msg

        data class NicknameChanged(val text: String) : Msg

        data class NicknameError(val reason: NicknameCheck?) : Msg

        data class KeysReady(val keys: IdentityKeysView) : Msg

        data class AvatarChosen(val avatar: Avatar?) : Msg

        data class Busy(val on: Boolean) : Msg
    }
}
