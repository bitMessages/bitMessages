package com.yet1other.bit.audio

import com.yet1other.bit.domain.audio.AudioJoiner
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.AVFoundation.*
import platform.CoreMedia.*
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import kotlin.coroutines.resume

/**
 * AVMutableComposition and a pass-through export to Apple M4A: the parts' AAC samples, in order, in one track,
 * without re-encoding.
 */
@OptIn(ExperimentalForeignApi::class)
internal class NativeAudioJoiner : AudioJoiner {

    override suspend fun join(parts: List<String>, target: String): Boolean {
        val joined = runCatching { export(parts, target) }.getOrDefault(false)
        if (!joined) NSFileManager.defaultManager.removeItemAtPath(target, error = null)
        return joined
    }

    private suspend fun export(parts: List<String>, target: String): Boolean {
        if (parts.isEmpty()) return false
        val composition = AVMutableComposition()
        val track = composition.addMutableTrackWithMediaType(AVMediaTypeAudio, preferredTrackID = 0) ?: return false
        for (part in parts) {
            val asset = AVURLAsset(uRL = NSURL.fileURLWithPath(part), options = null)
            val source = asset.tracksWithMediaType(AVMediaTypeAudio).firstOrNull() as? AVAssetTrack ?: return false
            val range = CMTimeRangeMake(start = CMTimeMake(value = 0, timescale = 1), duration = asset.duration)
            if (!track.insertTimeRange(range, ofTrack = source, atTime = composition.duration, error = null)) return false
        }
        val session = AVAssetExportSession(asset = composition, presetName = AVAssetExportPresetPassthrough)
        session.outputURL = NSURL.fileURLWithPath(target)
        session.outputFileType = AVFileTypeAppleM4A
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { session.cancelExport() }
            session.exportAsynchronouslyWithCompletionHandler {
                continuation.resume(session.status == AVAssetExportSessionStatusCompleted)
            }
        }
    }
}
