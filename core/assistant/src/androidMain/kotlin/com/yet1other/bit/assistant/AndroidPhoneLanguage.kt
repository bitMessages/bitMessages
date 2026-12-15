package com.yet1other.bit.assistant

import java.util.Locale

internal class AndroidPhoneLanguage : PhoneLanguage {
    override fun englishName(): String = Locale.getDefault().getDisplayLanguage(Locale.ENGLISH).ifBlank { "English" }

    override fun ownName(): String {
        val locale = Locale.getDefault()
        return locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }.ifBlank { "English" }
    }
}
