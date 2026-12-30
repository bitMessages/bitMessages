package com.yet1other.bit.feature.tab.settings

/** The system's page with the language of this app. */
interface AppLanguage {
    /**
     * Android has the page from version 13 on, an iPhone shows it only with two languages or more. Read it anew: the
     * user can change that.
     */
    val isChoosable: Boolean

    fun open()
}
