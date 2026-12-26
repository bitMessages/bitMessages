package com.yet1other.bit.feature.tab.settings.page.privacy.dialog.blocked.mapper

import com.yet1other.bit.feature.tab.settings.page.privacy.dialog.blocked.BlockedPeersComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.dialog.blocked.store.BlockedPeersStore
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

internal fun BlockedPeersStore.State.toModel(zone: TimeZone) = BlockedPeersComponent.Model(
    peers = rows?.map { row ->
        val peer = row.peer.peer
        BlockedPeersComponent.Item(
            peer = peer.id,
            name = peer.name,
            initial = peer.name.initial,
            avatar = peer.avatar,
            since = row.peer.since.takeIf { row.blocked }?.toLocalDateTime(zone)?.date,
        )
    },
)
