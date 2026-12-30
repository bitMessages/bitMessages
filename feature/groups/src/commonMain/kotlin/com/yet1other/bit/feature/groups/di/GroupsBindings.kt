package com.yet1other.bit.feature.groups.di

import com.yet1other.bit.feature.groups.info.DefaultGroupInfoComponentFactory
import com.yet1other.bit.feature.groups.info.GroupInfoComponent
import com.yet1other.bit.feature.groups.info.edit.DefaultEditGroupComponentFactory
import com.yet1other.bit.feature.groups.info.edit.EditGroupComponent
import com.yet1other.bit.feature.groups.info.member.DefaultMemberSheetComponentFactory
import com.yet1other.bit.feature.groups.info.member.MemberSheetComponent
import com.yet1other.bit.feature.groups.info.remove.DefaultRemoveMemberComponentFactory
import com.yet1other.bit.feature.groups.info.remove.RemoveMemberComponent
import com.yet1other.bit.feature.groups.invitation.DefaultInvitationComponentFactory
import com.yet1other.bit.feature.groups.invitation.InvitationComponent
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
    internal abstract val DefaultGroupPeopleComponentFactory.bindGroupPeopleComponentFactory:
        GroupPeopleComponent.Factory

    @Binds
    internal abstract val DefaultGroupNameComponentFactory.bindGroupNameComponentFactory: GroupNameComponent.Factory

    @Binds
    internal abstract val DefaultLeaveGroupComponentFactory.bindLeaveGroupComponentFactory: LeaveGroupComponent.Factory

    @Binds
    internal abstract val DefaultGroupInfoComponentFactory.bindGroupInfoComponentFactory: GroupInfoComponent.Factory

    @Binds
    internal abstract val DefaultInvitationComponentFactory.bindInvitationComponentFactory: InvitationComponent.Factory

    @Binds
    internal abstract val DefaultMemberSheetComponentFactory.bindMemberSheetComponentFactory:
        MemberSheetComponent.Factory

    @Binds
    internal abstract val DefaultEditGroupComponentFactory.bindEditGroupComponentFactory: EditGroupComponent.Factory

    @Binds
    internal abstract val DefaultRemoveMemberComponentFactory.bindRemoveMemberComponentFactory:
        RemoveMemberComponent.Factory
}
