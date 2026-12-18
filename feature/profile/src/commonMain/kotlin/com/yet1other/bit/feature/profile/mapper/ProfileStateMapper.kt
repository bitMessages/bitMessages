package com.yet1other.bit.feature.profile.mapper

import com.yet1other.bit.domain.chat.PeerInitial
import com.yet1other.bit.feature.profile.ProfileComponent
import com.yet1other.bit.feature.profile.ProfileComponent.ActionButton
import com.yet1other.bit.feature.profile.ProfileComponent.ProfileAction
import com.yet1other.bit.feature.profile.ProfileComponent.Reach
import com.yet1other.bit.feature.profile.ProfileComponent.Trust
import com.yet1other.bit.feature.profile.store.ProfileStore

/**
 * M2 knows the peer code, its announced nickname and whether the peer is nearby. Nobody can be a favorite, verified or
 * blocked yet, so the trust level is Unknown, and Message is the only action (enabled once the chat has loaded).
 */
internal fun ProfileStore.State.toModel(): ProfileComponent.Model {
    val code = header?.peerCode.orEmpty()
    return ProfileComponent.Model(
        peer = ProfileComponent.Peer(
            nickname = header?.nickname,
            code = code,
            initial = PeerInitial.of(header?.name ?: code),
            colorIndex = identityColorOf(code),
            verified = false,
            status = null,
            blocked = false,
        ),
        reach = if (header?.nearby == true) Reach.Nearby else Reach.OutOfRange(lastSeen = null),
        fingerprint = null,
        trust = Trust.Unknown,
        actions = listOf(ActionButton(ProfileAction.Message, enabled = header != null, on = false)),
        fastTransfer = null,
        block = null,
        hasMenu = false,
    )
}

/**
 * The identity colour: the first fingerprint byte mod 8 (13-ui-coverage, C1). The peer code starts with that byte in
 * hex. Null when the code is not hex.
 */
internal fun identityColorOf(code: String): Int? = code.take(2).takeIf { it.length == 2 }?.toIntOrNull(16)?.rem(8)
