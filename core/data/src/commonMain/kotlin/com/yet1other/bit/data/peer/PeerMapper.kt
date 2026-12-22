package com.yet1other.bit.data.peer

import com.yet1other.bit.crypto.DefaultAvatar
import com.yet1other.bit.data.text.DisplayText
import com.yet1other.bit.database.PeersByIds
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.domain.peer.AvatarSeed
import com.yet1other.bit.domain.peer.NicknameTail
import com.yet1other.bit.domain.peer.Peer
import com.yet1other.bit.domain.peer.PeerId
import kotlin.time.Instant
import com.yet1other.bit.transport.PeerId as TransportPeerId

// The two PeerIds hold the same 8 bytes; these are the only functions that convert them (ADR-055 §1).

internal fun TransportPeerId.toDomain(): PeerId = PeerId(value)

internal fun PeerId.toTransport(): TransportPeerId = TransportPeerId(value)

/** The peer [id] over its row; null when this phone stored nothing of them. */
internal fun PeersByIds?.toDomain(id: PeerId): Peer {
    val nickname = shownNickname(this?.nickname)
    return Peer(
        id = id,
        nickname = nickname,
        avatar = avatarOf(id, this?.avatar_seed, nickname),
        // Their storage comes with M5.
        verified = false,
        favorite = false,
        blocked = false,
        lastSeen = this?.last_seen?.let(Instant::fromEpochMilliseconds),
        known = this?.user_wrote == true,
    )
}

/** What this build can draw of the received [seed], else the default of the key. [nickname]: the one shown. */
internal fun avatarOf(id: PeerId, seed: Long?, nickname: String?): Avatar =
    seed?.takeIf { it in 0..0xFF_FFFF }?.let { AvatarSeed(it.toInt()).avatarOrNull(nickname) }
        ?: checkNotNull(AvatarSeed(DefaultAvatar.seed(id.value)).avatarOrNull(nickname)) { "the default avatar is always a shape" }

/** A received nickname safe to show, without a tail that looks like a code; null when nothing visible is left. */
internal fun shownNickname(received: String?): String? =
    received?.let(DisplayText::nickname)?.let(NicknameTail::cut)
        // Again: the tail may have been the only visible part.
        ?.let(DisplayText::nickname)
