package com.yet1other.bit.audio.wav

import com.yet1other.bit.audio.DraftWrites
import com.yet1other.bit.domain.audio.AudioJoiner
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray

/** Record more on both phones: the parts are PCM in WAV ([Wav]), so joining them copies their samples. */
class WavJoiner(
    private val writes: DraftWrites = DraftWrites(),
    private val files: FileSystem = SystemFileSystem,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : AudioJoiner {

    override suspend fun join(parts: List<String>, target: String): Boolean =
        withContext(dispatcher) {
            val out = Path(target)
            if (files.exists(out)) return@withContext false
            val joined = runCatching {
                val bytes = parts.map { part -> files.source(Path(part)).buffered().use { it.readByteArray() } }
                Wav.join(bytes)?.takeIf { file -> writes.write { files.sink(out).buffered().use { it.write(file) } } }
            }
                .getOrNull()
            if (joined == null) files.delete(out, mustExist = false)
            joined != null
        }
}
