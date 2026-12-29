package com.yet1other.bit.feature.tab.chats.di

import com.yet1other.bit.feature.tab.chats.ChatsComponent
import com.yet1other.bit.feature.tab.chats.ChatsComponentFactory
import com.yet1other.bit.feature.tab.chats.page.archive.ArchiveComponent
import com.yet1other.bit.feature.tab.chats.page.archive.DefaultArchiveComponentFactory
import com.yet1other.bit.feature.tab.chats.sheet.network.DefaultNetworkSheetComponentFactory
import com.yet1other.bit.feature.tab.chats.sheet.network.NetworkSheetComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.DefaultNewChatComponentFactory
import com.yet1other.bit.feature.tab.chats.sheet.newchat.NewChatComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.DefaultNewMessageComponentFactory
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.NewMessageComponent
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

@ContributesTo(AppScope::class)
@BindingContainer
abstract class ChatsBindings {
    @Binds
    internal abstract val ChatsComponentFactory.bindChatsComponentFactory: ChatsComponent.Factory

    @Binds
    internal abstract val DefaultArchiveComponentFactory.bindArchiveComponentFactory: ArchiveComponent.Factory

    @Binds
    internal abstract val DefaultNetworkSheetComponentFactory.bindNetworkSheetComponentFactory:
        NetworkSheetComponent.Factory

    @Binds
    internal abstract val DefaultNewChatComponentFactory.bindNewChatComponentFactory: NewChatComponent.Factory

    @Binds
    internal abstract val DefaultNewMessageComponentFactory.bindNewMessageComponentFactory: NewMessageComponent.Factory
}
