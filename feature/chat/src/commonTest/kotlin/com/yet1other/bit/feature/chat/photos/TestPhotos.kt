package com.yet1other.bit.feature.chat.photos

import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.photo.PhotoEncoder
import com.yet1other.bit.domain.photo.PhotoResult
import com.yet1other.bit.feature.chat.photos.store.PhotosStoreFactory
import com.yet1other.bit.feature.chat.store.ChatOpener
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** Which copies are there, in memory. */
internal class TestPhotoCopies : PhotoCopies {
    val files = mutableSetOf<String>()
    private var last = 0

    override fun newPath(): String = "copy-${++last}"

    override fun delete(path: String) {
        files -= path
    }

    override fun clean() = files.clear()
}

/** A JPEG of one byte, the number of the picture. */
internal fun testPhoto(byte: Int): Photo = Photo(byteArrayOf(byte.toByte()), 1280, 960, "blur")

internal fun testPhotos(
    chats: ChatRepository,
    copies: PhotoCopies = TestPhotoCopies(),
    io: CoroutineDispatcher = Dispatchers.Unconfined,
    encode: suspend (path: String) -> PhotoResult = { PhotoResult.Done(testPhoto(1)) },
): PhotosComponent.Factory {
    val dispatchers = AppDispatchers(io = io)
    val encoder =
        object : PhotoEncoder {
            override suspend fun encode(path: String): PhotoResult = encode(path)
        }
    return DefaultPhotosComponentFactory(
        PhotosStoreFactory(
            DefaultStoreFactory(),
            encoder,
            copies,
            PhotosSender(chats, ChatOpener(chats, dispatchers), dispatchers),
            dispatchers,
        ),
    )
}
