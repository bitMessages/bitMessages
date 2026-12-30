package com.yet1other.bit.messaging.live

import com.yet1other.bit.common.Log
import com.yet1other.bit.crypto.DefaultAvatar
import com.yet1other.bit.database.failure.databaseCall
import com.yet1other.bit.database.failure.readAgain
import com.yet1other.bit.database.identity.OwnProfile
import com.yet1other.bit.domain.identity.Nickname
import com.yet1other.bit.mesh.AnnounceTiming
import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkInfo
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.vault.IdentityKeys
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Sends our ANNOUNCE (ADR-033 §5): on every new or reopened Ready link at once, on every Ready link each
 * [AnnounceTiming.ANNOUNCE_INTERVAL_MS], and when the nickname or the avatar changes (both in one write: one announce).
 * Each of these carries a new sequence (§2): a receiver takes an equal one for a duplicate, so a peer that came back
 * would otherwise not see us join again. The avatar always goes along, the default of our key too (ADR-055 §4). Nothing
 * goes, and nothing is stored, while there is no Ready link or no identity yet.
 */
internal class AnnounceSchedule(
    private val keys: IdentityKeys,
    private val mesh: MeshRouter,
    private val ready: StateFlow<Map<LinkId, LinkInfo>>,
    private val own: Flow<OwnProfile?>,
    private val sequence: AnnounceSequence,
) {
    /** One announce at a time: the sequence order is the send order. */
    private val turn = Mutex()
    private var profile: OwnProfile? = null
    private val defaultAvatar = DefaultAvatar.seed(PeerId.of(keys.peerId).value)
    private var announcedOn = emptySet<LinkId>()

    /** Announces not sent because their sequence could not be stored, or there is none left. */
    @Volatile
    var failed = 0L
        private set

    fun start(scope: CoroutineScope) {
        scope.launch {
            own.readAgain("read the own profile").distinctUntilChanged().collect { new ->
                turn.withLock {
                    profile = new
                    announce { mesh.broadcast(it) }
                }
            }
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            // Conflated, but link ids never return: a link that replaced another between two samples is a new id.
            ready.collect { now ->
                turn.withLock {
                    val new = now.keys - announcedOn
                    announcedOn = now.keys
                    if (new.isNotEmpty()) {
                        announce { announce ->
                            mesh.setAnnounce(announce)
                            new.forEach(mesh::announceOn)
                        }
                    }
                }
            }
        }
        scope.launch {
            while (true) {
                delay(AnnounceTiming.ANNOUNCE_INTERVAL_MS)
                turn.withLock { announce { mesh.broadcast(it) } }
            }
        }
    }

    private suspend fun announce(send: (Announce) -> Unit) {
        val profile = profile ?: return
        if (ready.value.isEmpty()) return
        // Not normalize: a name of an older build that it refuses ("C#") would silence this phone.
        val name = Nickname.announced(profile.nickname)
        val seq = databaseCall("store the announce sequence") { sequence.next() }.getOrNull()
        if (seq == null) {
            // Not stored, so not sent: the next interval tries again.
            failed++
            Log.w(TAG, "no announce sequence")
            return
        }
        send(
            Announce(
                name,
                keys.noiseStatic.publicKey,
                keys.signing.publicKey,
                seq,
                profile.avatarSeed ?: defaultAvatar,
            ),
        )
    }

    private companion object {
        const val TAG = "Announce"
    }
}
