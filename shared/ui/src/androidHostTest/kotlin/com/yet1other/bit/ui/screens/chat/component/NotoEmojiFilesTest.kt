package com.yet1other.bit.ui.screens.chat.component

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class NotoEmojiFilesTest {
    @Test
    fun theNameListIsTheFolder() {
        val folder = File("../../core/resources/src/commonMain/composeResources/files/emoji/noto")
        val files =
            folder.listFiles().orEmpty().filter { it.extension == "json" }.map { it.nameWithoutExtension }.toSet()
        assertEquals(files, NotoEmoji.NAMES)
    }
}
