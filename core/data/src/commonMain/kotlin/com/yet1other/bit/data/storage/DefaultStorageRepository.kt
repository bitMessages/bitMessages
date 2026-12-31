package com.yet1other.bit.data.storage

import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.database.setting.SettingDao
import com.yet1other.bit.database.storage.StorageDao
import com.yet1other.bit.database.storage.model.ContentKind
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.storage.StorageRepository
import com.yet1other.bit.domain.storage.model.ChatAmount
import com.yet1other.bit.domain.storage.model.ClearedContent
import com.yet1other.bit.domain.storage.model.FileDownloads
import com.yet1other.bit.domain.storage.model.MediaKeeping
import com.yet1other.bit.domain.storage.model.StorageUsage
import com.yet1other.bit.domain.storage.model.StoredAmount
import com.yet1other.bit.domain.storage.model.StoredKind
import com.yet1other.bit.media.space.FreeSpace
import com.yet1other.bit.messaging.RelayCount
import com.yet1other.bit.messaging.file.FileDownloadsSetting
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One for the app: each screen has it injected, and they share [turn]. */
@SingleIn(AppScope::class)
@Inject
internal class DefaultStorageRepository(
    private val storage: StorageDao,
    private val contents: ContentRetention,
    private val settings: SettingDao,
    private val space: FreeSpace,
    private val wall: WallClock,
    relays: RelayCount,
) : StorageRepository {

    /** A clear, or a count: one from the middle of a clear would be shown until the next one. */
    private val turn = Mutex()

    override suspend fun usage(): StorageUsage {
        val amounts = turn.withLock { stored { storage.amounts() } }
        val here = amounts.contents.filter { it.bytes > 0 }.associateBy { it.kind }
        val kinds =
            StoredKind.entries
                .mapNotNull { kind -> here[kind.row]?.let { kind to StoredAmount(it.bytes, it.removable) } }
                .toMap()
        val largest =
            amounts.chats.take(StorageUsage.LARGEST_CHATS).map { chat ->
                fun count(kind: StoredKind) = chat.items[kind.row] ?: 0
                ChatAmount(
                    ChatId(chat.chatId),
                    chat.bytes,
                    photos = count(StoredKind.Photos),
                    voice = count(StoredKind.Voice),
                    files = count(StoredKind.Files),
                )
            }
        return StorageUsage(kinds, amounts.other, space.left(), largest)
    }

    /** Not cancelled with the page: the person said so, and half of it would be hard to explain. */
    override suspend fun clear(kinds: Set<StoredKind>): ClearedContent =
        withContext(NonCancellable) {
            turn.withLock { contents.clear(kinds.map { it.row }) }
        }

    override val keeping: Flow<MediaKeeping> =
        settings.value(ContentRetention.KEY).map(ContentRetention::keepingOf).shown(READ)

    /**
     * The sweep reads the choice itself, so this is also right for a longer period: nothing goes then that would have
     * stayed.
     */
    override suspend fun setKeeping(keeping: MediaKeeping) =
        withContext(NonCancellable) {
            stored { settings.put(ContentRetention.KEY, ContentRetention.valueOf(keeping)) }
            contents.sweep(wall.nowEpochMs())
            contents.giveBack()
        }

    override val fileDownloads: Flow<FileDownloads> =
        settings.value(FileDownloadsSetting.KEY).map(FileDownloadsSetting::of).shown(READ)

    override suspend fun setFileDownloads(downloads: FileDownloads) = stored {
        settings.put(FileDownloadsSetting.KEY, FileDownloadsSetting.valueOf(downloads))
    }

    override val passedOn: Flow<Long> = relays.passedOn

    private val StoredKind.row: String
        get() =
            when (this) {
                StoredKind.Photos -> ContentKind.PHOTO
                StoredKind.Voice -> ContentKind.VOICE
                StoredKind.Files -> ContentKind.FILE
                StoredKind.Saved -> ContentKind.SAVED
            }

    private companion object {
        const val READ = "read the settings"
    }
}
