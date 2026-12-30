package com.yet1other.bit.mesh

import com.yet1other.bit.media.file.FileStore
import com.yet1other.bit.media.file.FileWriter
import com.yet1other.bit.media.file.KeptFile
import com.yet1other.bit.media.file.StoredFile
import kotlinx.coroutines.flow.Flow

/** This phone keeps no files: these tests send none. */
internal object NoFiles : FileStore {
    override suspend fun keep(path: String, maxBytes: Long): KeptFile? = null

    override fun reserve(size: Long): StoredFile = error("no files here")

    override suspend fun write(file: StoredFile): FileWriter? = null

    override suspend fun read(file: StoredFile, at: Long, size: Int): ByteArray? = null

    override suspend fun sha256(file: StoredFile): ByteArray? = null

    override suspend fun copy(file: StoredFile, name: String): String? = null

    override suspend fun delete(names: Collection<String>) = names.toSet()

    override suspend fun keepOnly(names: Set<String>) = Unit

    override suspend fun follow(visible: Flow<Boolean>) = Unit

    override suspend fun wipe() = Unit
}
