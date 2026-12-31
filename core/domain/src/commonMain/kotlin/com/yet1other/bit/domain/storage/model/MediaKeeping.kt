package com.yet1other.bit.domain.storage.model

import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

/**
 * How long photos, voice notes and files of private chats stay, counted from when they came or were sent. [Forever] is
 * the default.
 */
enum class MediaKeeping(val period: Duration?) {
    Forever(null),
    Month(30.days),
    Week(7.days),
    ThreeDays(3.days),
}
