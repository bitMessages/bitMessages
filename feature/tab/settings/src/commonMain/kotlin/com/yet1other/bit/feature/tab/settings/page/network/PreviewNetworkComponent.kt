package com.yet1other.bit.feature.tab.settings.page.network

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.tab.settings.page.network.NetworkComponent.Model
import com.yet1other.bit.feature.tab.settings.page.network.NetworkComponent.Now
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** For Compose previews and UI tests. [background]: null draws the iPhone. The switch flips. */
class PreviewNetworkComponent(now: Now? = Now.People(direct = 2, overOthers = 2), background: Boolean? = true) :
    NetworkComponent {
    private val state = MutableValue(Model(now, background))
    override val model: Value<Model> = state
    override val notSaved: Flow<Unit> = emptyFlow()

    override fun onFixClicked() {
        state.value = state.value.copy(now = Now.People(direct = 0, overOthers = 0))
    }

    override fun onBackgroundToggled() {
        state.value = state.value.copy(background = state.value.background?.not())
    }

    override fun onBackClicked() = Unit
}
