package com.yet1other.bit.feature.tab.settings.page.profile.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.identity.IdentityRepository
import com.yet1other.bit.domain.identity.IdentityState
import com.yet1other.bit.domain.identity.Nickname
import com.yet1other.bit.domain.identity.NicknameCheck
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent.NotSaved
import com.yet1other.bit.feature.tab.settings.page.profile.store.EditProfileStore.Action
import com.yet1other.bit.feature.tab.settings.page.profile.store.EditProfileStore.Intent
import com.yet1other.bit.feature.tab.settings.page.profile.store.EditProfileStore.Label
import com.yet1other.bit.feature.tab.settings.page.profile.store.EditProfileStore.Msg
import com.yet1other.bit.feature.tab.settings.page.profile.store.EditProfileStore.State
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

@Inject
internal class EditProfileStoreFactory(
    private val storeFactory: StoreFactory,
    private val identity: IdentityRepository,
) {
    fun create(draft: EditProfileStore.Draft?): EditProfileStore =
        object :
            EditProfileStore,
            Store<Intent, State, Label> by storeFactory.create(
                name = "EditProfileStore",
                // Read at once: the page must not open with an empty field that fills later.
                initialState =
                    State((identity.state.value as? IdentityState.Ready)?.identity, draft?.name, draft?.avatar),
                bootstrapper = SimpleBootstrapper(Action.Observe),
                executorFactory = ::ExecutorImpl,
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl : CoroutineExecutor<Intent, Action, State, Msg, Label>() {

        override fun executeAction(action: Action) {
            when (action) {
                Action.Observe ->
                    scope.launch {
                        identity.state.collect { dispatch(Msg.IdentityLoaded((it as? IdentityState.Ready)?.identity)) }
                    }
            }
        }

        override fun executeIntent(intent: Intent) {
            if (state().saving) return
            when (intent) {
                is Intent.ChangeName -> dispatch(Msg.NameChanged(NicknameLimit.cut(intent.text)))
                is Intent.ChangeAvatar -> dispatch(Msg.AvatarChanged(intent.avatar))
                Intent.Save -> save()
            }
        }

        /** Two writes: when the second one fails, Save tries that one alone again. */
        private fun save() {
            val now = state()
            val avatar = now.shownAvatar ?: return
            if (!now.changed || Nickname.check(now.shownName) !is NicknameCheck.Valid) return
            dispatch(Msg.Saving)
            scope.launch {
                when {
                    now.nameChanged && !stores { identity.rename(now.shownName) } ->
                        dispatch(Msg.NotStored(NotSaved.Name))
                    now.avatarChanged && !stores { identity.setAvatar(avatar) } ->
                        dispatch(Msg.NotStored(NotSaved.Avatar))
                    else -> publish(Label.Saved)
                }
            }
        }

        private suspend fun stores(write: suspend () -> Boolean): Boolean {
            var stored = false
            storing(onNotStored = {}) { stored = write() }
            return stored
        }
    }

    private object ReducerImpl : Reducer<State, Msg> {
        override fun State.reduce(msg: Msg): State =
            when (msg) {
                is Msg.IdentityLoaded -> copy(identity = msg.identity)
                is Msg.NameChanged -> copy(name = msg.name, notSaved = null)
                is Msg.AvatarChanged -> copy(avatar = msg.avatar, notSaved = null)
                Msg.Saving -> copy(saving = true, notSaved = null)
                is Msg.NotStored -> copy(saving = false, notSaved = msg.what)
            }
    }
}
