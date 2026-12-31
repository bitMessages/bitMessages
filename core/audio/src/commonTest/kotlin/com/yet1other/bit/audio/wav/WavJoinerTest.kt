package com.yet1other.bit.audio.wav

import com.yet1other.bit.audio.DraftWrites
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readByteArray

class WavJoinerTest {

    private val folder =
        Path(SystemTemporaryDirectory, "wav-joiner-" + Random.nextLong().toULong().toString(16)).also {
            SystemFileSystem.createDirectories(it)
        }
    private val joiner = WavJoiner(dispatcher = Dispatchers.Default)

    @AfterTest
    fun cleanUp() {
        SystemFileSystem.list(folder).forEach { SystemFileSystem.delete(it) }
        SystemFileSystem.delete(folder)
    }

    @Test
    fun twoRecordedPartsBecomeOneFileWithTheirSamplesInOrder() = runTest {
        val first = write("a.wav", Wav.of(shortArrayOf(1, 2, 3), 16_000))
        val second = write("b.wav", Wav.of(shortArrayOf(4, 5), 16_000))
        val target = path("joined.wav")

        assertTrue(joiner.join(listOf(first, second), target))

        val pcm = assertNotNull(Wav.read(read(target)))
        assertContentEquals(shortArrayOf(1, 2, 3, 4, 5), pcm.samples)
    }

    @Test
    fun afterTheWipesStopTheJoinerWritesNoFile() = runTest {
        val writes = DraftWrites()
        val first = write("a.wav", Wav.of(shortArrayOf(1), 16_000))
        val target = path("joined.wav")
        writes.shutDown()

        assertFalse(WavJoiner(writes, dispatcher = Dispatchers.Default).join(listOf(first), target))
        assertFalse(SystemFileSystem.exists(Path(target)))
    }

    @Test
    fun aPartThatIsNotWaveLeavesNoTarget() = runTest {
        val first = write("a.wav", Wav.of(shortArrayOf(1), 16_000))
        val broken = write("b.wav", byteArrayOf(1, 2, 3))
        val target = path("joined.wav")

        assertFalse(joiner.join(listOf(first, broken), target))
        assertFalse(SystemFileSystem.exists(Path(target)))
    }

    @Test
    fun aMissingPartLeavesNoTarget() = runTest {
        val target = path("joined.wav")

        assertFalse(joiner.join(listOf(path("gone.wav")), target))
        assertFalse(SystemFileSystem.exists(Path(target)))
    }

    @Test
    fun anExistingTargetIsNotOverwritten() = runTest {
        val part = write("a.wav", Wav.of(shortArrayOf(1), 16_000))
        val target = write("joined.wav", byteArrayOf(9))

        assertFalse(joiner.join(listOf(part), target))
        assertContentEquals(byteArrayOf(9), read(target))
    }

    private fun path(name: String) = Path(folder, name).toString()

    private fun write(name: String, bytes: ByteArray): String {
        val path = Path(folder, name)
        SystemFileSystem.sink(path).buffered().use { it.write(bytes) }
        return path.toString()
    }

    private fun read(path: String): ByteArray =
        SystemFileSystem.source(Path(path)).buffered().use { it.readByteArray() }
}
