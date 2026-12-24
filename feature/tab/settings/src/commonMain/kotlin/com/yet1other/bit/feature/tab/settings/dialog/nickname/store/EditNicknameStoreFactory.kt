package com.yet1other.bit.feature.tab.settings.dialog.nickname.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.identity.IdentityRepository
import com.yet1other.bit.domain.identity.Nickname
import com.yet1other.bit.domain.identity.NicknameCheck
import com.yet1other.bit.domain.storage.storing
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

@Inject
internal class EditNicknameStoreFactory(
    private val storeFactory: StoreFactory,
    private val identity: IdentityRepository,
) {
    fun create(nickname: String): EditNicknameStore =
        object : EditNicknameStore,
            Store<EditNicknameStore.Intent, EditNicknameStore.State, EditNicknameStore.Label> by storeFactory.create(
                name = "EditNicknameStore",
                initialState = EditNicknameStore.State(text = nickname),
                executorFactory = ::ExecutorImpl,
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl : CoroutineExecutor<
        EditNicknameStore.Intent, Nothing, EditNicknameStore.State, EditNicknameStore.Msg, EditNicknameStore.Label,
        >() {

        override fun executeIntent(intent: EditNicknameStore.Intent) {
            when (intent) {
                is EditNicknameStore.Intent.ChangeText ->
                    dispatch(EditNicknameStore.Msg.TextChanged(NicknameLimit.cut(intent.text)))
                EditNicknameStore.Intent.Save -> save()
            }
        }

        private fun save() {
            val text = state().text
            val check = Nickname.check(text)
            if (check !is NicknameCheck.Valid) {
                dispatch(EditNicknameStore.Msg.Invalid(check))
                return
            }
            scope.launch {
                storing(onNotStored = { dispatch(EditNicknameStore.Msg.NotSaved) }) {
                    if (identity.rename(text)) publish(EditNicknameStore.Label.Saved) else dispatch(EditNicknameStore.Msg.NotSaved)
                }
            }
        }
    }

    private object ReducerImpl : Reducer<EditNicknameStore.State, EditNicknameStore.Msg> {
        override fun EditNicknameStore.State.reduce(msg: EditNicknameStore.Msg): EditNicknameStore.State =
            when (msg) {
                is EditNicknameStore.Msg.TextChanged -> copy(text = msg.text, error = null, notSaved = false)
                is EditNicknameStore.Msg.Invalid -> copy(error = msg.reason, notSaved = false)
                EditNicknameStore.Msg.NotSaved -> copy(notSaved = true)
            }
    }
}
