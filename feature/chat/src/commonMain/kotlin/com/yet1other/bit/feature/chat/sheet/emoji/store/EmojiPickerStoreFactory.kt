package com.yet1other.bit.feature.chat.sheet.emoji.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import dev.zacsweers.metro.Inject

/**
 * The search text and the selected tab; the emoji themselves are fixed
 * ([com.yet1other.bit.feature.chat.sheet.emoji.EmojiCatalog]).
 */
@Inject
internal class EmojiPickerStoreFactory(private val storeFactory: StoreFactory) {

    fun create(): EmojiPickerStore =
        object :
            EmojiPickerStore,
            Store<EmojiPickerStore.Intent, EmojiPickerStore.State, Nothing> by storeFactory.create(
                name = "EmojiPickerStore",
                initialState = EmojiPickerStore.State(),
                executorFactory = ::ExecutorImpl,
                reducer = ReducerImpl,
            ) {}

    private class ExecutorImpl :
        CoroutineExecutor<
            EmojiPickerStore.Intent,
            Nothing,
            EmojiPickerStore.State,
            EmojiPickerStore.Intent,
            Nothing,
        >() {
        override fun executeIntent(intent: EmojiPickerStore.Intent) = dispatch(intent)
    }

    private object ReducerImpl : Reducer<EmojiPickerStore.State, EmojiPickerStore.Intent> {
        override fun EmojiPickerStore.State.reduce(msg: EmojiPickerStore.Intent): EmojiPickerStore.State =
            when (msg) {
                is EmojiPickerStore.Intent.ChangeQuery -> copy(query = msg.query)
                is EmojiPickerStore.Intent.SelectCategory -> copy(category = msg.category)
            }
    }
}
