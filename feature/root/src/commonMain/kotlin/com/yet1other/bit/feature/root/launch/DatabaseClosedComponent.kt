package com.yet1other.bit.feature.root.launch

import com.arkivanov.decompose.value.Value

/**
 * The launch could not open the database (ADR-006 §4 and §6), or the app was closed because it is damaged. Nothing of
 * the app exists under it: no graph, no identity, no radio. "Try again" runs the whole opening once more; when it goes
 * through, the [LaunchComponent] puts the app in the place of this screen.
 */
interface DatabaseClosedComponent {
    val model: Value<Model>

    /** One try at a time: a second tap while one runs changes nothing. */
    fun onTryAgainClicked()

    /**
     * Opens the emergency wipe with its hold. Ignored where nothing is lost ([Model.canErase]) and, but for a damaged
     * database, while a try runs ([Model.eraseEnabled]).
     */
    fun onEraseClicked()

    data class Model(
        val why: Why,
        /** The user's try runs. One that the app makes by itself is not shown. */
        val trying: Boolean = false,
    ) {
        /** Never while the phone only does not give the data now: it is fine. */
        val canErase: Boolean
            get() = !why.passes

        /**
         * Reading a large file twice takes half a minute, and nobody has to wait for it: C11 ends it. The other tries
         * are over in seconds.
         */
        val eraseEnabled: Boolean
            get() = canErase && (!trying || why == Why.Damaged)
    }

    /** [passes]: nothing is lost, and the app also asks by itself when it comes to the front. */
    enum class Why(val passes: Boolean = false) {
        /** The phone does not give the key or the file now, for example before the first unlock. */
        NotNow(passes = true),

        /**
         * The same with no database there, on a first start or after a wipe: no key could be stored. Nothing is said
         * about messages.
         */
        NotReady(passes = true),

        /**
         * The key does not open. That can be a Keystore in trouble, so a restart of the phone comes first, and nothing
         * is said to be lost.
         */
        DamagedKey,

        /** Nobody can read the database any more. */
        Unreadable,

        /**
         * Found while the app ran: some of what is stored cannot be read, and a write could make it worse. The rest is
         * there, so nothing is said to be lost before the user erases it. "Try again" reads everything first.
         */
        Damaged,

        /** The database is from a test version without encryption. */
        OlderVersion,
    }
}
