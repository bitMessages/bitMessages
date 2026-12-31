package com.yet1other.bit.feature.groups.person

import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerName

/** Those in reach first, then by name; people without a nickname after the others, by code. */
fun <T> personOrder(near: (T) -> Boolean, peer: (T) -> Peer): Comparator<T> =
    compareBy(
        { !near(it) },
        { peer(it).nickname == null },
        { peer(it).nickname?.lowercase() },
        { peer(it).id.code },
        { peer(it).id.value },
    )

/** By nickname or code, the code also as the screen shows it ("#3F2A"). [query] is trimmed. */
fun PeerName.matches(query: String): Boolean =
    query.isEmpty() ||
        nickname?.contains(query, ignoreCase = true) == true ||
        code.contains(if (query.length > 1) query.removePrefix("#") else query, ignoreCase = true)
