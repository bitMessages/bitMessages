package com.yet1other.bit.assistant

import platform.Foundation.NSLocale
import platform.Foundation.currentLocale
import platform.Foundation.languageCode
import platform.Foundation.localizedStringForLanguageCode

internal class NativePhoneLanguage : PhoneLanguage {
    private fun code(): String = NSLocale.currentLocale.languageCode

    override fun englishName(): String =
        NSLocale(localeIdentifier = "en").localizedStringForLanguageCode(code()) ?: "English"

    override fun ownName(): String =
        NSLocale.currentLocale.localizedStringForLanguageCode(code())?.replaceFirstChar { it.uppercase() } ?: "English"
}
