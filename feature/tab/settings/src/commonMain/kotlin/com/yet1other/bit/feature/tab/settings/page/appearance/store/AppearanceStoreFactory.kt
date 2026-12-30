package com.yet1other.bit.feature.tab.settings.page.appearance.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.settings.AppearanceRepository
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.feature.tab.settings.page.appearance.store.AppearanceStore.Intent
import com.yet1other.bit.feature.tab.settings.page.appearance.store.AppearanceStore.Msg
import com.yet1other.bit.feature.tab.settings.page.appearance.store.AppearanceStore.State
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

/**
 * Each choice writes its setting; the state follows the stored values, so the page never shows a choice that was not
 * saved. A palette picked while Wallpaper colours is on is ignored (its swatch is disabled).
 */
@Inject
internal class AppearanceStoreFactory(
    private val storeFactory: StoreFactory,
    private val settings: SettingsRepository,
    private val appearance: AppearanceRepository,
) {
    fun create(): AppearanceStore =
        object :
            AppearanceStore,
            Store<Intent, State, AppearanceStore.Label> by storeFactory.create(
                name = "AppearanceStore",
                initialState = State(),
                bootstrapper = SimpleBootstrapper(AppearanceStore.Action.Observe),
                executorFactory = ::ExecutorImpl,
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl :
        CoroutineExecutor<Intent, AppearanceStore.Action, State, Msg, AppearanceStore.Label>() {

        override fun executeAction(action: AppearanceStore.Action) {
            when (action) {
                AppearanceStore.Action.Observe -> {
                    scope.launch { settings.theme.collect { dispatch(Msg.ThemeLoaded(it)) } }
                    scope.launch { appearance.appearance.collect { dispatch(Msg.AppearanceLoaded(it)) } }
                }
            }
        }

        override fun executeIntent(intent: Intent) {
            when (intent) {
                is Intent.SelectTheme -> save { settings.setTheme(intent.mode) }
                is Intent.SetPureBlack -> save { appearance.setPureBlack(intent.on) }
                is Intent.SetWallpaperColors -> save { appearance.setWallpaperColors(intent.on) }
                is Intent.SelectPalette ->
                    if (!state().appearance.wallpaperColors) save { appearance.setPalette(intent.palette) }
                is Intent.SelectTextSize -> save { appearance.setMessageTextSize(intent.size) }
                is Intent.SelectBackground -> save { appearance.setChatBackground(intent.background) }
            }
        }

        /** The state follows the stored value, so a write that failed leaves the old one there. */
        private fun save(write: suspend () -> Unit) {
            scope.launch { storing(onNotStored = { publish(AppearanceStore.Label.NotSaved) }) { write() } }
        }
    }

    private object ReducerImpl : Reducer<State, Msg> {
        override fun State.reduce(msg: Msg): State =
            when (msg) {
                is Msg.ThemeLoaded -> copy(theme = msg.theme)
                is Msg.AppearanceLoaded -> copy(appearance = msg.appearance)
            }
    }
}
