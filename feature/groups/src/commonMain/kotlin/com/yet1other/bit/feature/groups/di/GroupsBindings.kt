package com.yet1other.bit.feature.groups.di

import com.yet1other.bit.feature.groups.info.DefaultGroupInfoComponentFactory
import com.yet1other.bit.feature.groups.info.GroupInfoComponent
import com.yet1other.bit.feature.groups.info.member.DefaultMemberMenuComponentFactory
import com.yet1other.bit.feature.groups.info.member.MemberMenuComponent
import com.yet1other.bit.feature.groups.info.remove.DefaultRemoveMemberComponentFactory
import com.yet1other.bit.feature.groups.info.remove.RemoveMemberComponent
import com.yet1other.bit.feature.groups.info.rename.DefaultRenameGroupComponentFactory
import com.yet1other.bit.feature.groups.info.rename.RenameGroupComponent
import com.yet1other.bit.feature.groups.invite.DefaultInviteComponentFactory
import com.yet1other.bit.feature.groups.invite.InviteComponent
import com.yet1other.bit.feature.groups.leave.DefaultLeaveGroupComponentFactory
import com.yet1other.bit.feature.groups.leave.LeaveGroupComponent
import com.yet1other.bit.feature.groups.name.DefaultGroupNameComponentFactory
import com.yet1other.bit.feature.groups.name.GroupNameComponent
import com.yet1other.bit.feature.groups.people.DefaultGroupPeopleComponentFactory
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent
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
    internal abstract val DefaultGroupPeopleComponentFactory.bindGroupPeopleComponentFactory: GroupPeopleComponent.Factory

    @Binds
    internal abstract val DefaultGroupNameComponentFactory.bindGroupNameComponentFactory: GroupNameComponent.Factory

    @Binds
    internal abstract val DefaultLeaveGroupComponentFactory.bindLeaveGroupComponentFactory: LeaveGroupComponent.Factory

    @Binds
    internal abstract val DefaultGroupInfoComponentFactory.bindGroupInfoComponentFactory: GroupInfoComponent.Factory

    @Binds
    internal abstract val DefaultMemberMenuComponentFactory.bindMemberMenuComponentFactory: MemberMenuComponent.Factory

    @Binds
    internal abstract val DefaultRenameGroupComponentFactory.bindRenameGroupComponentFactory: RenameGroupComponent.Factory

    @Binds
    internal abstract val DefaultRemoveMemberComponentFactory.bindRemoveMemberComponentFactory: RemoveMemberComponent.Factory
}
