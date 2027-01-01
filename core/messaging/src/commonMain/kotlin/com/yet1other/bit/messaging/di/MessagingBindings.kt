package com.yet1other.bit.messaging.di

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.database.block.BlockDao
import com.yet1other.bit.database.chat.ChatDao
import com.yet1other.bit.database.event.PrivateEventDao
import com.yet1other.bit.database.file.FileDao
import com.yet1other.bit.database.group.GroupDao
import com.yet1other.bit.database.identity.IdentityDao
import com.yet1other.bit.database.message.MessageDao
import com.yet1other.bit.database.peer.PeerDao
import com.yet1other.bit.database.setting.SettingDao
import com.yet1other.bit.database.verify.VerifyDao
import com.yet1other.bit.domain.audio.call.CallAudio
import com.yet1other.bit.domain.call.CallsSwitch
import com.yet1other.bit.domain.device.AppPresence
import com.yet1other.bit.media.file.FileStore
import com.yet1other.bit.media.space.FreeSpace
import com.yet1other.bit.mesh.MeshRouterFactory
import com.yet1other.bit.messaging.Calls
import com.yet1other.bit.messaging.DeliveryProgress
import com.yet1other.bit.messaging.GroupCalls
import com.yet1other.bit.messaging.GroupMessaging
import com.yet1other.bit.messaging.LiveCalls
import com.yet1other.bit.messaging.LiveStream
import com.yet1other.bit.messaging.MeshRuntime
import com.yet1other.bit.messaging.Messaging
import com.yet1other.bit.messaging.OutboxControl
import com.yet1other.bit.messaging.PeerBlocks
import com.yet1other.bit.messaging.RelayCount
import com.yet1other.bit.messaging.Verification
import com.yet1other.bit.messaging.runtime.DefaultMessaging
import com.yet1other.bit.protocol.SessionLayerFactory
import com.yet1other.bit.transport.LinkManagerFactory
import com.yet1other.bit.vault.GroupKeyStore
import com.yet1other.bit.vault.KeyVault
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/** [SessionLayerFactory] comes from `:core:protocol` (Noise XX in every build since M2). */
@ContributesTo(AppScope::class)
@BindingContainer
abstract class MessagingBindings {
    @Binds internal abstract val DefaultMessaging.bindMessaging: Messaging

    @Binds internal abstract val DefaultMessaging.bindOutboxControl: OutboxControl

    @Binds internal abstract val DefaultMessaging.bindPeerBlocks: PeerBlocks

    @Binds internal abstract val DefaultMessaging.bindMeshRuntime: MeshRuntime

    @Binds internal abstract val DefaultMessaging.bindDeliveryProgress: DeliveryProgress

    @Binds internal abstract val DefaultMessaging.bindRelayCount: RelayCount

    companion object {
        @SingleIn(AppScope::class)
        @Provides
        fun provideDefaultMessaging(
            vault: KeyVault,
            identities: IdentityDao,
            chats: ChatDao,
            peers: PeerDao,
            messages: MessageDao,
            files: FileDao,
            blocks: BlockDao,
            verified: VerifyDao,
            events: PrivateEventDao,
            settings: SettingDao,
            groups: GroupDao,
            groupKeys: GroupKeyStore,
            linkManagers: LinkManagerFactory,
            routers: MeshRouterFactory,
            sessions: SessionLayerFactory,
            clock: MonotonicClock,
            wall: WallClock,
            random: RandomBytes,
            space: FreeSpace,
            fileStore: FileStore,
            callAudio: CallAudio,
            calls: CallsSwitch,
            presence: AppPresence,
        ): DefaultMessaging =
            DefaultMessaging(
                vault,
                identities,
                chats,
                peers,
                messages,
                files,
                blocks,
                verified,
                events,
                settings,
                groups,
                groupKeys,
                linkManagers,
                routers,
                sessions,
                clock,
                wall,
                random,
                hasRoom = space::isEnough,
                fileStore = fileStore,
                callAudio = callAudio.takeIf { calls.on },
                onScreen = presence.onScreen,
            )

        @Provides fun provideVerification(messaging: DefaultMessaging): Verification = messaging.verification

        @Provides fun provideGroupMessaging(messaging: DefaultMessaging): GroupMessaging = messaging.groups

        @Provides fun provideLiveStream(messaging: DefaultMessaging): LiveStream = messaging.live

        @Provides fun provideCalls(messaging: DefaultMessaging): Calls = messaging.calls

        @Provides fun provideGroupCalls(messaging: DefaultMessaging): GroupCalls = messaging.groupCalls

        @Provides fun provideLiveCalls(messaging: DefaultMessaging): LiveCalls = messaging.liveCalls
    }
}
