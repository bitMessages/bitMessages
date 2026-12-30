package com.yet1other.bit.feature.tab.settings.page

/**
 * A page about you, which the list and Privacy both open. On a wide window the two are there at once, but of each page
 * there is one: a code is good once (ADR-013), there is one camera, and of two drafts the last Save would win.
 */
enum class OwnPage {
    QrCode,
    EditProfile,
}
