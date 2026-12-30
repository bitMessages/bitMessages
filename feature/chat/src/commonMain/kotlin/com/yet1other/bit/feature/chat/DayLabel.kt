package com.yet1other.bit.feature.chat

import kotlinx.datetime.LocalDate

/** A day as the chat names it: the day separator in the list and the day part of message info times. */
sealed interface DayLabel {
    data object Today : DayLabel

    data object Yesterday : DayLabel

    /** Any older day; the UI names the month in the app language. */
    data class Date(val date: LocalDate) : DayLabel
}
