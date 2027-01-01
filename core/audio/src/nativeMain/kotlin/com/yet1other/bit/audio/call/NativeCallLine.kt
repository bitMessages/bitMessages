package com.yet1other.bit.audio.call

import com.yet1other.bit.audio.releaseAudioSession
import com.yet1other.bit.domain.audio.call.CallLine
import kotlin.concurrent.Volatile
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformWhile
import platform.AVFAudio.AVAudioEngineConfigurationChangeNotification
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionInterruptionNotification
import platform.AVFAudio.AVAudioSessionInterruptionTypeBegan
import platform.AVFAudio.AVAudioSessionInterruptionTypeKey
import platform.AVFAudio.AVAudioSessionMediaServicesWereResetNotification
import platform.AVFAudio.AVAudioSessionPortBuiltInReceiver
import platform.AVFAudio.AVAudioSessionPortBuiltInSpeaker
import platform.AVFAudio.AVAudioSessionPortDescription
import platform.AVFAudio.AVAudioSessionPortOverrideNone
import platform.AVFAudio.AVAudioSessionPortOverrideSpeaker
import platform.AVFAudio.AVAudioSessionRouteChangeNotification
import platform.AVFAudio.currentRoute
import platform.AVFAudio.stop
import platform.Foundation.NSLock
import platform.Foundation.NSNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.NSOperationQueue
import platform.darwin.NSObjectProtocol

/**
 * A running [engine] and the audio session under it. [silence]: the clock of a line that only listens; null: the
 * microphone is the clock. A phone call and another app that takes the sound (an interruption) end it; headphones that
 * come or go do not.
 */
@OptIn(ExperimentalForeignApi::class)
internal class NativeCallLine(
    private val engine: SpeechEngine,
    private val silence: Flow<ShortArray>?,
    private var speaker: Boolean,
) : CallLine {
    private val session = AVAudioSession.sharedInstance()

    /** Guards the engine and [closed]: the system's notes come on the main thread, [close] on any. */
    private val lock = NSLock()
    @Volatile private var closed = false
    @Volatile private var taken = false
    private val observers: List<NSObjectProtocol>

    override val microphone: Flow<ShortArray> =
        silence?.transformWhile { frame ->
            if (isOver) return@transformWhile false
            emit(frame)
            true
        }
            ?: flow {
                while (!isOver) {
                    val frame = engine.next()
                    if (frame == null) delay(PAUSE_MS) else emit(frame)
                }
            }

    private val isOver: Boolean
        get() = taken || closed

    init {
        observers =
            listOf(
                observe(AVAudioSessionInterruptionNotification) { note ->
                    if (note.number(AVAudioSessionInterruptionTypeKey) == AVAudioSessionInterruptionTypeBegan.toLong())
                        taken = true
                },
                observe(AVAudioSessionMediaServicesWereResetNotification) { taken = true },
                observe(AVAudioSessionRouteChangeNotification) { guarded { route() } },
                observe(AVAudioEngineConfigurationChangeNotification) { note ->
                    if (engine.owns(note?.`object`)) guarded { if (!engine.start()) taken = true }
                },
            )
        route()
    }

    override fun play(frame: ShortArray) = engine.play(frame)

    override fun setSpeaker(on: Boolean) {
        guarded {
            speaker = on
            route()
        }
    }

    /** Headphones stay in use: only between the two speakers of the phone is there a choice. */
    private fun route() {
        if (silence != null) return
        val builtIn =
            session.currentRoute.outputs.all {
                (it as AVAudioSessionPortDescription).portType in
                    listOf(AVAudioSessionPortBuiltInReceiver, AVAudioSessionPortBuiltInSpeaker)
            }
        val port = if (speaker && builtIn) AVAudioSessionPortOverrideSpeaker else AVAudioSessionPortOverrideNone
        session.overrideOutputAudioPort(port, error = null)
    }

    override fun close() {
        val first = guarded {
            closed = true
            engine.stop()
            true
        }
        if (first != true) return
        observers.forEach(NSNotificationCenter.defaultCenter::removeObserver)
        releaseAudioSession()
    }

    /** Null: the line is closed. */
    private fun <T> guarded(action: () -> T): T? {
        lock.lock()
        try {
            return if (closed) null else action()
        } finally {
            lock.unlock()
        }
    }

    private fun observe(name: String?, action: (NSNotification?) -> Unit): NSObjectProtocol =
        NSNotificationCenter.defaultCenter.addObserverForName(name, null, NSOperationQueue.mainQueue, action)

    private fun NSNotification?.number(key: String?): Long? =
        when (val value = this?.userInfo?.get(key)) {
            is NSNumber -> value.longLongValue
            is Number -> value.toLong()
            else -> null
        }

    private companion object {
        const val PAUSE_MS = 5L
    }
}
