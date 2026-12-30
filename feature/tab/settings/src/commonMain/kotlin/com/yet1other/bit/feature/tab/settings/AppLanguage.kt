package com.yet1other.bit.feature.tab.settings

/** The system's page with the language of this app. */
interface AppLanguage {
    /** Android has it from version 13 on, an iPhone always. */
    val isChoosable: Boolean

    fun open()
}
