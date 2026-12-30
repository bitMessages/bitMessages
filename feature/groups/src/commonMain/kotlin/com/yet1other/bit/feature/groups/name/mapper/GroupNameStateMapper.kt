package com.yet1other.bit.feature.groups.name.mapper

import com.yet1other.bit.feature.groups.name.GroupNameComponent
import com.yet1other.bit.feature.groups.name.store.GroupNameStore

internal fun GroupNameStore.State.toModel() =
    GroupNameComponent.Model(
        name = name,
        avatar = avatar,
        hint = hint,
        people = people.orEmpty().map { GroupNameComponent.Person(it.name, it.avatar) },
        canCreate = !working,
    )
