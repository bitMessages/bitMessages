package com.yet1other.bit.feature.root.launch

import com.arkivanov.decompose.value.Value

/**
 * The launch could not open the database (ADR-006 §4 and §6). Nothing of the app exists under it: no graph, no identity, no radio. "Try again"
 * runs the whole opening once more; when it goes through, the [LaunchComponent] puts the app in the place of this screen.
 */
interface DatabaseClosedComponent {
    val model: Value<Model>

    /** One try at a time: a second tap while one runs changes nothing. */
    fun onTryAgainClicked()

    /** Opens the emergency wipe with its hold. Ignored where nothing is lost ([Model.canErase]) and while a try runs. */
    fun onEraseClicked()

    data class Model(
        val why: Why,
        /** The user's try runs. One that the app makes by itself is not shown. */
        val trying: Boolean = false,
    ) {
        /** Never while the phone only does not give the data now: it is fine. */
        val canErase: Boolean get() = why != Why.NotNow
    }

    enum class Why {
        /** The phone does not give the key or the file now, for example before the first unlock. The app also asks by itself when it comes to the front. */
        NotNow,

        /** Nobody can read the database any more. */
        Unreadable,

        /** The database is from a test version without encryption. */
        OlderVersion,
    }
}
