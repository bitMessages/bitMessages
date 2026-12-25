package com.yet1other.bit.feature.chat.photos

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalForeignApi::class)
class NativePhotoCopiesTest {
    private val files = NSFileManager.defaultManager
    private val folder = NSTemporaryDirectory() + NSUUID().UUIDString

    @AfterTest
    fun tearDown() {
        files.removeItemAtPath(folder, error = null)
    }

    private fun write(path: String) = assertTrue(files.createFileAtPath(path, contents = null, attributes = null))

    private fun inFolder(): Int = files.contentsOfDirectoryAtPath(folder, error = null)?.size ?: 0

    @Test
    fun whatACrashLeftGoes() {
        write(NativePhotoCopies(folder).newPath())
        assertEquals(1, inFolder())

        NativePhotoCopies(folder).clean()
        assertEquals(0, inFolder())
    }

    @Test
    fun everyCopyHasItsOwnPathAlsoAfterTheSystemEmptiedTheCache() {
        val copies = NativePhotoCopies(folder)
        val first = copies.newPath().also(::write)
        assertNotEquals(first, copies.newPath())
        copies.delete(first)
        assertEquals(0, inFolder())

        files.removeItemAtPath(folder, error = null)
        write(copies.newPath())
    }
}
