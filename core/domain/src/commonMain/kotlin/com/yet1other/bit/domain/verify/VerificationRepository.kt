package com.yet1other.bit.domain.verify

import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.verify.model.MyCode
import com.yet1other.bit.domain.verify.model.SafetyNumber
import com.yet1other.bit.domain.verify.model.ScanStep
import com.yet1other.bit.domain.verify.model.VerifiedPeer
import com.yet1other.bit.domain.verify.model.VerifyRequest
import kotlinx.coroutines.flow.Flow

/**
 * Checking in person that a key belongs to who you think (ADR-013). Two ways: one phone scans the QR code of the other,
 * and both people compare a short check code; or both compare the safety number. Nothing here is ever logged.
 */
interface VerificationRepository {
    /**
     * What this phone shows to be scanned, a new one every 30 s while somebody collects. Only a code that was shown can
     * be answered, so [request] is silent for a phone that shows none.
     */
    val myCode: Flow<MyCode>

    /**
     * [text] was scanned. [expected]: the person the user is verifying, null when any code is welcome. Collect it as
     * long as the user waits: leaving ends the wait and the late answer of the other phone changes nothing. Ends after
     * a [ScanStep.Over].
     */
    fun scan(text: String, expected: PeerId?): Flow<ScanStep>

    /**
     * The question to show now: somebody near scanned the code this phone shows. Null when there is none, also as soon
     * as one is over (a minute, an [answer], a block, no connection any more); then the next one follows. The screen
     * must show the name and the fingerprint with the code.
     */
    val request: Flow<VerifyRequest?>

    /**
     * [match]: the user saw the same code on the other phone. False when it could not be stored or is over; then
     * nothing changed.
     */
    suspend fun answer(request: VerifyRequest, match: Boolean): Boolean

    /** The same on both phones. Null while this phone does not have their keys. Needs no connection. */
    fun safetyNumber(peer: PeerId): Flow<SafetyNumber?>

    /** The user compared the safety number: verified on this phone only. False when it could not be stored. */
    suspend fun confirmSafetyNumber(peer: PeerId): Boolean

    /** Takes it back, on this phone only. False when it could not be stored. */
    suspend fun unverify(peer: PeerId): Boolean

    /** Settings, "Verified peers", the newest first. */
    val verified: Flow<List<VerifiedPeer>>
}
