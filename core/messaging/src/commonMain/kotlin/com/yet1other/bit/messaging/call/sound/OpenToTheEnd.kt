package com.yet1other.bit.messaging.call.sound

import com.yet1other.bit.domain.audio.call.CallAudio
import com.yet1other.bit.domain.audio.call.CallLine
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * [CallAudio.open], also when the caller is cancelled meanwhile: a cancelled wait would lose the line that comes, and
 * nobody would give the microphone back. So the caller always gets the line, and closes it.
 */
internal suspend fun CallAudio.openToTheEnd(listen: Boolean, speaker: Boolean): CallLine? =
    withContext(NonCancellable) { open(listen, speaker) }
