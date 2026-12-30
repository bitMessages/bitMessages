package com.yet1other.bit.database.driver

import co.touchlab.sqliter.sqlite3.SQLITE_IOERR
import co.touchlab.sqliter.sqlite3.SQLITE_OK
import co.touchlab.sqliter.sqlite3.SQLITE_OPEN_MAIN_DB
import co.touchlab.sqliter.sqlite3.sqlite3_file
import co.touchlab.sqliter.sqlite3.sqlite3_io_methods
import co.touchlab.sqliter.sqlite3.sqlite3_vfs_find
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.invoke
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.staticCFunction
import platform.posix.memcpy

/**
 * While [run] runs, storage gives an I/O error for page [page] (from 0) of each database file that is opened. Its log
 * can be read.
 */
@OptIn(ExperimentalForeignApi::class)
internal fun <T> withUnreadablePage(page: Int, run: () -> T): T {
    val system = checkNotNull(sqlite3_vfs_find(null)).pointed
    val open = system.xOpen
    realOpen = open
    refused = page * 4096L
    system.xOpen = staticCFunction { vfs, name, file, flags, given ->
        val result = realOpen!!(vfs, name, file, flags, given)
        if (result == SQLITE_OK && flags and SQLITE_OPEN_MAIN_DB != 0) {
            val real = file!!.pointed.pMethods!!
            // As long as the process: SQLite keeps the pointer.
            val mine = nativeHeap.alloc<sqlite3_io_methods>()
            memcpy(mine.ptr, real, sizeOf<sqlite3_io_methods>().toULong())
            realRead = real.pointed.xRead
            mine.xRead = staticCFunction(::readOrRefuse)
            file.pointed.pMethods = mine.ptr
        }
        result
    }
    try {
        return run()
    } finally {
        system.xOpen = open
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun readOrRefuse(file: CPointer<sqlite3_file>?, into: COpaquePointer?, bytes: Int, from: Long): Int =
    if (refused in from until from + bytes) SQLITE_IOERR or (1 shl 8) else realRead!!(file, into, bytes, from)

private var refused = -1L

@OptIn(ExperimentalForeignApi::class) private var realOpen = sqlite3_vfs_find(null)!!.pointed.xOpen

@OptIn(ExperimentalForeignApi::class) private var realRead: ReadPage? = null

@OptIn(ExperimentalForeignApi::class)
private typealias ReadPage =
    CPointer<kotlinx.cinterop.CFunction<(CPointer<sqlite3_file>?, COpaquePointer?, Int, Long) -> Int>>
