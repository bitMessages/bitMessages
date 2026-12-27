package com.yet1other.bit.feature.groups.di

import com.yet1other.bit.feature.groups.invite.DefaultInviteComponentFactory
import com.yet1other.bit.feature.groups.invite.InviteComponent
import com.yet1other.bit.feature.groups.leave.DefaultLeaveGroupComponentFactory
import com.yet1other.bit.feature.groups.leave.LeaveGroupComponent
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

@ContributesTo(AppScope::class)
@BindingContainer
abstract class GroupsBindings {
    @Binds
    internal abstract val DefaultInviteComponentFactory.bindInviteComponentFactory: InviteComponent.Factory

    @Binds
    internal abstract val DefaultLeaveGroupComponentFactory.bindLeaveGroupComponentFactory: LeaveGroupComponent.Factory
}
