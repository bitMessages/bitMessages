package com.yet1other.bit.database.di

import app.cash.sqldelight.db.SqlDriver
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.block.BlockDao
import com.yet1other.bit.database.block.DefaultBlockDao
import com.yet1other.bit.database.chat.ChatDao
import com.yet1other.bit.database.chat.ChatDraftDao
import com.yet1other.bit.database.chat.DefaultChatDao
import com.yet1other.bit.database.chat.DefaultChatDraftDao
import com.yet1other.bit.database.event.DefaultPrivateEventDao
import com.yet1other.bit.database.event.PrivateEventDao
import com.yet1other.bit.database.file.DefaultFileDao
import com.yet1other.bit.database.file.FileDao
import com.yet1other.bit.database.group.DefaultGroupDao
import com.yet1other.bit.database.group.DefaultGroupHistoryDao
import com.yet1other.bit.database.group.GroupDao
import com.yet1other.bit.database.group.GroupHistoryDao
import com.yet1other.bit.database.identity.DefaultIdentityDao
import com.yet1other.bit.database.identity.IdentityDao
import com.yet1other.bit.database.live.DefaultLiveDao
import com.yet1other.bit.database.live.LiveDao
import com.yet1other.bit.database.message.DefaultHistoryDao
import com.yet1other.bit.database.message.DefaultMessageDao
import com.yet1other.bit.database.message.HistoryDao
import com.yet1other.bit.database.message.MessageDao
import com.yet1other.bit.database.peer.DefaultPeerDao
import com.yet1other.bit.database.peer.PeerDao
import com.yet1other.bit.database.saved.DefaultSavedDao
import com.yet1other.bit.database.saved.SavedDao
import com.yet1other.bit.database.setting.DefaultSettingDao
import com.yet1other.bit.database.setting.SettingDao
import com.yet1other.bit.database.storage.DefaultStorageDao
import com.yet1other.bit.database.storage.StorageDao
import com.yet1other.bit.database.verify.DefaultVerifyDao
import com.yet1other.bit.database.verify.VerifyDao

/** The DAOs over one database, for code that runs without the app graph (the simulated mesh in tests). */
class DatabaseDaos(
    val chats: com.yet1other.bit.database.chat.ChatDao,
    val messages: com.yet1other.bit.database.message.MessageDao,
    val identities: com.yet1other.bit.database.identity.IdentityDao,
    val settings: SettingDao,
    val live: LiveDao,
    val saved: SavedDao,
    val peers: PeerDao,
    val history: HistoryDao,
    val events: PrivateEventDao,
    val drafts: ChatDraftDao,
    val files: FileDao,
    val blocks: BlockDao,
    val verified: VerifyDao,
    val groups: GroupDao,
    val groupHistory: GroupHistoryDao,
) {
    companion object {
        fun create(database: AppDatabase, dispatchers: com.yet1other.bit.common.AppDispatchers) =
            DatabaseDaos(
                chats = DefaultChatDao(database, dispatchers),
                messages = DefaultMessageDao(database, dispatchers),
                identities = DefaultIdentityDao(database, dispatchers),
                settings = DefaultSettingDao(database, dispatchers),
                live = DefaultLiveDao(database, dispatchers),
                saved = DefaultSavedDao(database, dispatchers),
                peers = DefaultPeerDao(database, dispatchers),
                history = DefaultHistoryDao(database, dispatchers),
                events = DefaultPrivateEventDao(database, dispatchers),
                drafts = DefaultChatDraftDao(database, dispatchers),
                files = DefaultFileDao(database, dispatchers),
                blocks = DefaultBlockDao(database, dispatchers),
                verified = DefaultVerifyDao(database, dispatchers),
                groups = DefaultGroupDao(database, dispatchers),
                groupHistory = DefaultGroupHistoryDao(database, dispatchers),
            )

        /** Apart: it needs [driver], the one under [database], for what is no query. */
        fun storage(
            database: AppDatabase,
            driver: SqlDriver,
            dispatchers: com.yet1other.bit.common.AppDispatchers,
        ): StorageDao = DefaultStorageDao(database, driver, dispatchers)
    }
}
