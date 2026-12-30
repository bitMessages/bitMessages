package com.yet1other.bit.audio

import com.yet1other.bit.audio.wav.Wav
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.domain.audio.AudioJoiner
import com.yet1other.bit.domain.audio.AudioShutdown
import com.yet1other.bit.domain.audio.VoiceNoteFiles
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.createGraph
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory

/**
 * The app's own bindings on Apple, where the process goes on after a wipe: the stop that the wipe gets from a graph
 * ends the writes of the decoder and the joiner of that graph, and not those of the graph made after the wipe.
 */
class NativeAudioGraphTest {

    private val folder =
        Path(SystemTemporaryDirectory, "native-audio-graph-test").also { SystemFileSystem.createDirectories(it) }

    @AfterTest
    fun cleanUp() {
        SystemFileSystem.list(folder).forEach { SystemFileSystem.delete(it) }
        SystemFileSystem.delete(folder)
    }

    @Test
    fun afterTheWipesStopNothingOfItsGraphWritesAFile() = runTest {
        val graph = createGraph<AudioGraph>()
        val draft = Path(folder, "draft.wav")
        SystemFileSystem.sink(draft).buffered().use { it.write(Wav.of(ShortArray(16_000) { 1_000 }, 16_000)) }
        val note = assertNotNull(graph.files.encode(draft.toString()))
        suspend fun AudioGraph.decodes(name: String) =
            files.decode(note.content, Path(folder, name).toString(), durationMs = 1_000)
        assertTrue(graph.decodes("before.wav"))

        graph.shutdown.shutDown()

        assertFalse(graph.decodes("after.wav"))
        assertFalse(graph.joiner.join(listOf(draft.toString()), Path(folder, "joined.wav").toString()))
        assertEquals(setOf("draft.wav", "before.wav"), SystemFileSystem.list(folder).map { it.name }.toSet())
        assertTrue(createGraph<AudioGraph>().decodes("next.wav"), "the app after the wipe plays its notes")
    }
}

@DependencyGraph(AppScope::class)
internal interface AudioGraph {
    val files: VoiceNoteFiles
    val joiner: AudioJoiner
    val shutdown: AudioShutdown

    @Provides fun random(): RandomBytes = RandomBytes { ByteArray(it) }
}
