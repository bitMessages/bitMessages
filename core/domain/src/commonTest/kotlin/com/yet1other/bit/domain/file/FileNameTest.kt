package com.yet1other.bit.domain.file

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileNameTest {
    @Test
    fun aPathAndControlCharactersGo() {
        assertEquals("map.pdf", FileName.clean("../../secret/map.pdf"))
        assertEquals("map.pdf", FileName.clean("C:\\x\\ma\u0000p\n.pdf "))
        assertEquals("photogpj.exe", FileName.clean("photo\u202Egpj.exe"))
    }

    @Test
    fun nothingLeftIsNoName() =
        listOf("", " ", ".", "..", "a/", "\u202E").forEach { assertNull(FileName.clean(it), it) }

    @Test
    fun aLongNameKeepsItsEndingAndWholeCharacters() {
        val name = FileName.clean("\uD83D\uDE00".repeat(100) + ".pdf")!!
        assertTrue(name.endsWith("\uD83D\uDE00.pdf"))
        assertEquals(248 + 4, name.encodeToByteArray().size)
        assertEquals(255, FileName.clean("a".repeat(300))?.length)
    }

    @Test
    fun aCleanNameStaysAsItIs() =
        listOf(
                "a".repeat(254) + " " + "b".repeat(20),
                "a".repeat(250) + " " + "b".repeat(20) + ".pdf",
                "\u0436".repeat(127) + " \u0436\u0436",
                ".".repeat(300) + "a",
                " a . pdf ",
            )
            .forEach { raw ->
                val once = FileName.clean(raw)
                assertEquals(once, once?.let(FileName::clean), raw)
            }

    @Test
    fun whatInstallsOrRunsIsNotOpened() {
        assertFalse(FileName.canBeOpened("Game.APK"))
        assertFalse(FileName.canBeOpened("a.pdf.exe"))
        assertFalse(FileName.canBeOpened("game.apk. ."))
        assertFalse(FileName.canBeOpened("game. apk"))
        assertFalse(FileName.canBeOpened("page.webarchive"))
        assertFalse(FileName.canBeOpened("root.crt"))
        assertTrue(FileName.canBeOpened("map.pdf"))
        assertTrue(FileName.canBeOpened("README"))
    }
}
