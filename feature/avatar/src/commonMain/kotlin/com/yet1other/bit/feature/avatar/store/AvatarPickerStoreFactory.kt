package com.yet1other.bit.feature.avatar.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.avatar.AvatarPickerComponent.Kind
import com.yet1other.bit.feature.avatar.AvatarPickerComponent.Start
import com.yet1other.bit.feature.avatar.AvatarShuffler
import com.yet1other.bit.feature.avatar.kind
import dev.zacsweers.metro.Inject

@Inject
internal class AvatarPickerStoreFactory(
    private val storeFactory: StoreFactory,
    private val shuffler: AvatarShuffler,
) {
    fun create(start: Start): AvatarPickerStore =
        object :
            AvatarPickerStore,
            Store<AvatarPickerStore.Intent, AvatarPickerStore.State, Nothing> by storeFactory.create(
                name = "AvatarPickerStore",
                initialState = start.toState(),
                executorFactory = ::ExecutorImpl,
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl :
        CoroutineExecutor<
            AvatarPickerStore.Intent,
            Nothing,
            AvatarPickerStore.State,
            AvatarPickerStore.Msg,
            Nothing,
        >() {

        override fun executeIntent(intent: AvatarPickerStore.Intent) {
            when (intent) {
                is AvatarPickerStore.Intent.ChooseKind -> dispatch(AvatarPickerStore.Msg.KindChosen(intent.kind))
                is AvatarPickerStore.Intent.ChooseColor -> dispatch(AvatarPickerStore.Msg.ColorChosen(intent.color))
                is AvatarPickerStore.Intent.ChoosePicture -> dispatch(AvatarPickerStore.Msg.PictureChosen(intent.index))
                AvatarPickerStore.Intent.Shuffle ->
                    dispatch(AvatarPickerStore.Msg.AvatarChosen(shuffler.shuffled(state().avatar)))
                AvatarPickerStore.Intent.UseDefault -> dispatch(AvatarPickerStore.Msg.AvatarChosen(state().default))
            }
        }
    }

    private object ReducerImpl : Reducer<AvatarPickerStore.State, AvatarPickerStore.Msg> {
        override fun AvatarPickerStore.State.reduce(msg: AvatarPickerStore.Msg): AvatarPickerStore.State =
            when (msg) {
                is AvatarPickerStore.Msg.KindChosen -> copy(kind = msg.kind)
                is AvatarPickerStore.Msg.ColorChosen -> copy(color = msg.color)
                is AvatarPickerStore.Msg.PictureChosen ->
                    when (kind) {
                        Kind.Shape -> copy(shape = msg.index)
                        Kind.Emoji -> copy(emoji = msg.index)
                        Kind.Letter -> this
                    }
                is AvatarPickerStore.Msg.AvatarChosen -> with(msg.avatar)
            }
    }
}

/** The canvas opens the emoji of someone who has none on the fox. */
private const val FIRST_EMOJI = 5

private fun Start.toState() =
    AvatarPickerStore.State(
            nickname = nickname,
            default = default,
            kind = avatar.kind,
            shape = (default as? Avatar.Shape)?.index ?: 0,
            emoji = FIRST_EMOJI,
            color = avatar.color,
            owner = owner,
        )
        .with(avatar)

private fun AvatarPickerStore.State.with(avatar: Avatar) =
    copy(
        kind = avatar.kind,
        shape = if (avatar is Avatar.Shape) avatar.index else shape,
        emoji = if (avatar is Avatar.Emoji) avatar.index else emoji,
        color = avatar.color,
    )
