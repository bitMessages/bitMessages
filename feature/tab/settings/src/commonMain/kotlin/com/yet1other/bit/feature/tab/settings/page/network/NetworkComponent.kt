package com.yet1other.bit.feature.tab.settings.page.network

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import kotlinx.coroutines.flow.Flow

/**
 * C10 Network (Settings7 board): who is around now, and Work in the background (ADR-054) where the user has that choice
 * ([BackgroundWork]).
 */
interface NetworkComponent {
    val model: Value<Model>

    /** A choice the phone could not store; [model] shows the stored one again. */
    val notSaved: Flow<Unit>

    /**
     * Only with [Now.NoBluetooth] and [Now.LocationOff]: asks for the permission, or opens the settings that end it.
     */
    fun onFixClicked()

    /** Only when [Model.background] is not null. */
    fun onBackgroundToggled()

    fun onBackClicked()

    data class Model(
        /** Null: not known, as while the mesh does not run. */
        val now: Now?,
        /**
         * Off: messages come and go only while the app is open, and this phone passes on none for others then. Null: no
         * row.
         */
        val background: Boolean?,
    )

    sealed interface Now {
        /**
         * [direct]: people with a direct link; null when only a radio that does not run could say that there are none.
         * [overOthers]: those reached only through other phones. The two can disagree for a moment after a phone
         * changes sides, so they stand beside each other and are never added.
         */
        data class People(val direct: Int?, val overOthers: Int) : Now

        /** The switch of the phone. The app cannot turn it on. */
        data object BluetoothOff : Now

        /** The app may not use Bluetooth. */
        data object NoBluetooth : Now

        /** Nobody can be reached: a phone nearby has another time. */
        data object ClockDiffers : Now

        /** Android 10 and 11 find nobody then. */
        data object LocationOff : Now
    }

    sealed interface Output {
        data object Back : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): NetworkComponent
    }
}
