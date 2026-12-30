package com.yet1other.bit.resources

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * People see the app as "bitMessages", in every language and also inside a sentence. "BitMessage" stays the name of the
 * project, of its classes and of the Xcode product, so it slips into a new string easily.
 */
class AppNameTest {

    @Test
    fun noStringCallsTheAppByTheNameOfTheProject() {
        val files =
            File("src/commonMain/composeResources")
                .walkTopDown()
                .filter { it.extension == "xml" && it.parentFile.name.startsWith("values") }
                .toList()
        assertTrue(files.isNotEmpty(), "no string files found")

        val wrong = files.flatMap { file ->
            file
                .readLines()
                .filter { "<string" in it || "<item" in it }
                .filter { line -> SPELLED.findAll(line.substringAfter('>')).any { it.value != "bitMessages" } }
                .map { "${file.parentFile.name}/${file.name}: ${it.trim()}" }
        }
        assertEquals(emptyList(), wrong)
    }

    private companion object {
        val SPELLED = Regex("bit ?messages?", RegexOption.IGNORE_CASE)
    }
}
