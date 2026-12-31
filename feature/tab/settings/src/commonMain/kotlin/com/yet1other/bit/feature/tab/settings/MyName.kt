package com.yet1other.bit.feature.tab.settings

import com.yet1other.bit.domain.identity.MyIdentity
import com.yet1other.bit.domain.peer.model.PeerName

/** How you are named to others. The code is the first group of the fingerprint. */
internal val MyIdentity.name: PeerName
    get() = PeerName(nickname, keys.fingerprint.substringBefore(' '))
