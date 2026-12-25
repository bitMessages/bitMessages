package com.yet1other.bit.media.file

import java.nio.file.Files

class AndroidFileDiskTest : FileDiskTest() {
    override val disk = Files.createTempDirectory("files").toFile().let { AndroidFileDisk(it, it) }
}
