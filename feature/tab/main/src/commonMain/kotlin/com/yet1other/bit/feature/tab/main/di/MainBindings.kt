package com.yet1other.bit.feature.tab.main.di

import com.yet1other.bit.feature.tab.main.panel.chats.ChatsPanelComponent
import com.yet1other.bit.feature.tab.main.panel.chats.DefaultChatsPanelComponentFactory
import com.yet1other.bit.feature.tab.main.panel.people.DefaultPeoplePanelComponentFactory
import com.yet1other.bit.feature.tab.main.panel.people.PeoplePanelComponent
import com.yet1other.bit.feature.tab.main.panel.settings.DefaultSettingsPanelComponentFactory
import com.yet1other.bit.feature.tab.main.panel.settings.SettingsPanelComponent
import com.yet1other.bit.feature.tab.main.search.DefaultSearchComponentFactory
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import com.yet1other.bit.feature.tab.main.tab.DefaultTabComponentFactory
import com.yet1other.bit.feature.tab.main.tab.TabComponent
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

@ContributesTo(AppScope::class)
@BindingContainer
abstract class MainBindings {
    @Binds
    internal abstract val DefaultTabComponentFactory.bindTabComponentFactory: TabComponent.Factory

    @Binds
    internal abstract val DefaultChatsPanelComponentFactory.bindChatsPanelComponentFactory:
        ChatsPanelComponent.Factory

    @Binds
    internal abstract val DefaultPeoplePanelComponentFactory.bindPeoplePanelComponentFactory:
        PeoplePanelComponent.Factory

    @Binds
    internal abstract val DefaultSettingsPanelComponentFactory.bindSettingsPanelComponentFactory:
        SettingsPanelComponent.Factory

    @Binds
    internal abstract val DefaultSearchComponentFactory.bindSearchComponentFactory: SearchComponent.Factory
}
