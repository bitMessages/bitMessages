package com.yet1other.bit.feature.tab.settings.page.qr.mine.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.identity.MyIdentity
import com.yet1other.bit.domain.verify.model.MyCode
import com.yet1other.bit.feature.tab.settings.page.qr.mine.MyQrCodeComponent.Outcome

internal interface MyQrCodeStore : Store<MyQrCodeStore.Intent, MyQrCodeStore.State, Nothing> {

    sealed interface Intent {
        data object ShowCode : Intent

        /** The user answered the question of somebody who scanned the code, or blocked them then. */
        data class OutcomeChanged(val outcome: Outcome) : Intent

        /** Whether the page is on the screen; not so behind another tab. */
        data class Started(val started: Boolean) : Intent
    }

    /** [code]: only while somebody can see it. */
    data class State(val identity: MyIdentity? = null, val code: MyCode? = null, val outcome: Outcome? = null)

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class IdentityChanged(val identity: MyIdentity?) : Msg

        data class CodeChanged(val code: MyCode?) : Msg

        /** Null: back to the code. */
        data class OutcomeChanged(val outcome: Outcome?) : Msg
    }
}
