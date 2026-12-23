package com.yet1other.bit.domain.outbox

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

class SendAgainLimitTest {
    private val sentAt = Instant.fromEpochSeconds(1_798_000_000)

    @Test
    fun aMessageCanBeSentAgainFor30Days() {
        assertTrue(canSendAgain(sentAt, now = sentAt))
        assertTrue(canSendAgain(sentAt, now = sentAt + 30.days))
        assertFalse(canSendAgain(sentAt, now = sentAt + 30.days + 1.milliseconds))
    }

    @Test
    fun aClockSetBackDoesNotStopIt() = assertTrue(canSendAgain(sentAt, now = sentAt - 40.days))
}
