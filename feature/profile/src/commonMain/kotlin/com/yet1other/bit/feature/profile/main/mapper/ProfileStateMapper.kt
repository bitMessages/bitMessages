package com.yet1other.bit.feature.profile.main.mapper

import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.profile.main.ProfileComponent
import com.yet1other.bit.feature.profile.main.ProfileComponent.BlockRow
import com.yet1other.bit.feature.profile.main.ProfileComponent.Reach
import com.yet1other.bit.feature.profile.main.ProfileComponent.SeenTime
import com.yet1other.bit.feature.profile.main.ProfileComponent.Tile
import com.yet1other.bit.feature.profile.main.ProfileComponent.Verification
import com.yet1other.bit.feature.profile.main.store.ProfileStore
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime

/**
 * What the kind of the chat allows is on a tile. Verify and Block need a peer whose identity is known. One who is
 * blocked does not count as nearby, cannot be verified and shows no badge; the block keeps a verification (ADR-013).
 */
internal fun ProfileStore.State.toModel(zone: TimeZone, now: Instant): ProfileComponent.Model {
    val peer = header?.peer
    val name = peer?.name ?: PeerName(nickname = null, code = (header?.kind as? ChatKind.Private)?.peerCode.orEmpty())
    val verification =
        peer?.takeUnless { it.blocked }?.let { if (it.verified) Verification.Verified else Verification.NotVerified }
    return ProfileComponent.Model(
        read = header != null,
        peer =
            ProfileComponent.Peer(
                name = name,
                initial = name.initial,
                colorIndex = identityColorOf(name.code),
                avatar = peer?.avatar,
            ),
        reach =
            when {
                peer?.blocked == true -> Reach.Blocked
                header?.nearby == true -> Reach.Nearby
                else -> Reach.OutOfRange(peer?.lastSeen?.toSeenTime(zone, now))
            },
        tiles = header?.tiles().orEmpty(),
        verification = verification,
        block = peer?.let { if (it.blocked) BlockRow.Unblock else BlockRow.Block },
        hasMenu = verification == Verification.Verified,
    )
}

private fun ChatHeader.tiles(): List<Tile> {
    val can = kind.capabilities
    return listOfNotNull(
        Tile.Message,
        (if (muted) Tile.Unmute else Tile.Mute).takeIf { can.canMute },
        Tile.Search.takeIf { can.canSearch },
    )
}

private fun Instant.toSeenTime(zone: TimeZone, now: Instant): SeenTime {
    val at = toLocalDateTime(zone)
    val days = at.date.daysUntil(now.toLocalDateTime(zone).date)
    return when {
        days <= 0 -> SeenTime.Today("${at.hour.toString().padStart(2, '0')}:${at.minute.toString().padStart(2, '0')}")
        days < 7 -> SeenTime.ThisWeek(at.date.dayOfWeek)
        else -> SeenTime.Earlier(at.date)
    }
}

/**
 * The identity colour: the first fingerprint byte mod 8 (13-ui-coverage, C1). The peer code starts with that byte in
 * hex. Null when the code is not hex.
 */
internal fun identityColorOf(code: String): Int? = code.take(2).takeIf { it.length == 2 }?.toIntOrNull(16)?.rem(8)
