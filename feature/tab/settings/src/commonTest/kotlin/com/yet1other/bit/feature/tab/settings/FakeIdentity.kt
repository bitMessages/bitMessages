package com.yet1other.bit.feature.tab.settings

import com.yet1other.bit.domain.identity.IdentityKeysView
import com.yet1other.bit.domain.identity.IdentityRepository
import com.yet1other.bit.domain.identity.IdentityState
import com.yet1other.bit.domain.identity.MyIdentity
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.storage.NotStoredException
import kotlinx.coroutines.flow.MutableStateFlow

internal class FakeIdentity(me: MyIdentity) : IdentityRepository {
    constructor(
        nickname: String,
    ) : this(
        MyIdentity(
            nickname,
            IdentityKeysView("3F2A 9C1E 77B0 D45A 0E8C 21F7 B9A3 6D0C", 4, Avatar.Shape(3, 9)),
            Avatar.Letter(2),
        ),
    )

    override val state = MutableStateFlow<IdentityState>(IdentityState.Ready(me))
    val me: MyIdentity
        get() = (state.value as IdentityState.Ready).identity

    /** The avatars that were stored. */
    val stored = mutableListOf<Avatar>()

    /** No room left on the phone. */
    var full = false

    /** The key vault refuses. */
    var refuses = false

    override suspend fun prepare(): IdentityKeysView? = null

    override suspend fun finish(nickname: String, avatar: Avatar?) = true

    override suspend fun rename(nickname: String): Boolean = write { it.copy(nickname = nickname) }

    override suspend fun setAvatar(avatar: Avatar): Boolean = write {
        it.copy(avatar = avatar)
    }
        .also { if (it) stored += avatar }

    private fun write(change: (MyIdentity) -> MyIdentity): Boolean {
        if (full) throw NotStoredException(IllegalStateException())
        if (!refuses) state.value = IdentityState.Ready(change(me))
        return !refuses
    }
}
