package com.yet1other.bit.assistant

/** The phone's language: its English name for the prompts, its own name for the UI. */
interface PhoneLanguage {
    fun englishName(): String

    fun ownName(): String
}
