package com.yet1other.bit.feature.tab.settings.di

import com.yet1other.bit.feature.tab.settings.list.DefaultSettingsComponentFactory
import com.yet1other.bit.feature.tab.settings.list.SettingsComponent
import com.yet1other.bit.feature.tab.settings.page.about.AboutComponent
import com.yet1other.bit.feature.tab.settings.page.about.DefaultAboutComponentFactory
import com.yet1other.bit.feature.tab.settings.page.appearance.AppearanceComponent
import com.yet1other.bit.feature.tab.settings.page.appearance.DefaultAppearanceComponentFactory
import com.yet1other.bit.feature.tab.settings.page.backgrounds.ChatBackgroundsComponent
import com.yet1other.bit.feature.tab.settings.page.backgrounds.DefaultChatBackgroundsComponentFactory
import com.yet1other.bit.feature.tab.settings.page.data.DataStorageComponent
import com.yet1other.bit.feature.tab.settings.page.data.DefaultDataStorageComponentFactory
import com.yet1other.bit.feature.tab.settings.page.data.storage.DefaultStorageComponentFactory
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent
import com.yet1other.bit.feature.tab.settings.page.licenses.DefaultLicensesComponentFactory
import com.yet1other.bit.feature.tab.settings.page.licenses.LicensesComponent
import com.yet1other.bit.feature.tab.settings.page.network.DefaultNetworkComponentFactory
import com.yet1other.bit.feature.tab.settings.page.network.NetworkComponent
import com.yet1other.bit.feature.tab.settings.page.notifications.DefaultNotificationsComponentFactory
import com.yet1other.bit.feature.tab.settings.page.notifications.NotificationsComponent
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.DefaultMutedChatsComponentFactory
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.MutedChatsComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.DefaultPrivacyComponentFactory
import com.yet1other.bit.feature.tab.settings.page.privacy.PrivacyComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.blocked.BlockedPeersComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.blocked.DefaultBlockedPeersComponentFactory
import com.yet1other.bit.feature.tab.settings.page.privacy.verified.DefaultVerifiedPeersComponentFactory
import com.yet1other.bit.feature.tab.settings.page.privacy.verified.VerifiedPeersComponent
import com.yet1other.bit.feature.tab.settings.page.profile.DefaultEditProfileComponentFactory
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent
import com.yet1other.bit.feature.tab.settings.page.qr.DefaultQrCodeComponentFactory
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent
import com.yet1other.bit.feature.tab.settings.page.qr.mine.DefaultMyQrCodeComponentFactory
import com.yet1other.bit.feature.tab.settings.page.qr.mine.MyQrCodeComponent
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

@ContributesTo(AppScope::class)
@BindingContainer
abstract class SettingsBindings {
    @Binds
    internal abstract val DefaultSettingsComponentFactory.bindSettingsComponentFactory: SettingsComponent.Factory

    @Binds
    internal abstract val DefaultAboutComponentFactory.bindAboutComponentFactory: AboutComponent.Factory

    @Binds
    internal abstract val DefaultLicensesComponentFactory.bindLicensesComponentFactory: LicensesComponent.Factory

    @Binds
    internal abstract val DefaultPrivacyComponentFactory.bindPrivacyComponentFactory: PrivacyComponent.Factory

    @Binds
    internal abstract val DefaultBlockedPeersComponentFactory.bindBlockedPeersComponentFactory: BlockedPeersComponent.Factory

    @Binds
    internal abstract val DefaultVerifiedPeersComponentFactory.bindVerifiedPeersComponentFactory: VerifiedPeersComponent.Factory

    @Binds
    internal abstract val DefaultNotificationsComponentFactory.bindNotificationsComponentFactory:
        NotificationsComponent.Factory

    @Binds
    internal abstract val DefaultMutedChatsComponentFactory.bindMutedChatsComponentFactory: MutedChatsComponent.Factory

    @Binds
    internal abstract val DefaultNetworkComponentFactory.bindNetworkComponentFactory: NetworkComponent.Factory

    @Binds
    internal abstract val DefaultDataStorageComponentFactory.bindDataStorageComponentFactory:
        DataStorageComponent.Factory

    @Binds
    internal abstract val DefaultStorageComponentFactory.bindStorageComponentFactory: StorageComponent.Factory

    @Binds
    internal abstract val DefaultAppearanceComponentFactory.bindAppearanceComponentFactory: AppearanceComponent.Factory

    @Binds
    internal abstract val DefaultChatBackgroundsComponentFactory.bindChatBackgroundsComponentFactory:
        ChatBackgroundsComponent.Factory

    @Binds
    internal abstract val DefaultEditProfileComponentFactory.bindEditProfileComponentFactory:
        EditProfileComponent.Factory

    @Binds
    internal abstract val DefaultMyQrCodeComponentFactory.bindMyQrCodeComponentFactory: MyQrCodeComponent.Factory

    @Binds
    internal abstract val DefaultQrCodeComponentFactory.bindQrCodeComponentFactory: QrCodeComponent.Factory
}
