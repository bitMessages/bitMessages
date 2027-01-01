package com.yet1other.bit.audio.call

import com.yet1other.bit.domain.audio.SpeechFormat
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.plus
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.AVFAudio.AVAudioBitRateStrategy_Constant
import platform.AVFAudio.AVAudioCompressedBuffer
import platform.AVFAudio.AVAudioConverter
import platform.AVFAudio.AVAudioFormat
import platform.AVFAudio.AVAudioPCMFormatInt16
import platform.AVFAudio.bitRate
import platform.AVFAudio.bitRateStrategy
import platform.AVFAudio.maximumOutputPacketSize
import platform.AVFAudio.sampleRate
import platform.CoreAudioTypes.AudioStreamBasicDescription
import platform.CoreAudioTypes.kAudioFormatOpus
import platform.posix.memcpy

/**
 * AVAudioConverter with `kAudioFormatOpus` (ADR-047 §2): checked on a Mac, where 16 kHz mono at 12 kbit/s constant
 * gives 30 B per 20 ms and its own decoder reads them; not yet on an iPhone.
 */
@OptIn(ExperimentalForeignApi::class)
internal object NativeOpus {
    private const val MIN_PACKET_BYTES = 1_500L

    /** The samples of [SpeechFormat]. */
    fun pcm(): AVAudioFormat? =
        AVAudioFormat(
            commonFormat = AVAudioPCMFormatInt16,
            sampleRate = SpeechFormat.SAMPLE_RATE.toDouble(),
            channels = 1u,
            interleaved = true,
        )

    /** Opus in frames of 20 ms. */
    fun frames(): AVAudioFormat? = memScoped {
        val description =
            alloc<AudioStreamBasicDescription>().apply {
                mSampleRate = SpeechFormat.SAMPLE_RATE.toDouble()
                mFormatID = kAudioFormatOpus
                mFormatFlags = 0u
                mBytesPerPacket = 0u
                mFramesPerPacket = SpeechFormat.FRAME_SAMPLES.toUInt()
                mBytesPerFrame = 0u
                mChannelsPerFrame = 1u
                mBitsPerChannel = 0u
                mReserved = 0u
            }
        AVAudioFormat(streamDescription = description.ptr)
    }

    fun encoder(pcm: AVAudioFormat, frames: AVAudioFormat, bitRate: Int): AVAudioConverter =
        AVAudioConverter(fromFormat = pcm, toFormat = frames).apply {
            this.bitRate = bitRate.toLong()
            bitRateStrategy = AVAudioBitRateStrategy_Constant
        }

    /** Room for [count] frames of [encoder]. */
    fun output(encoder: AVAudioConverter, frames: AVAudioFormat, count: UInt): AVAudioCompressedBuffer =
        AVAudioCompressedBuffer(
            format = frames,
            packetCapacity = count,
            maximumPacketSize = maxOf(encoder.maximumOutputPacketSize, MIN_PACKET_BYTES),
        )

    /** The frames in [buffer]; null: it cannot be read. */
    fun read(buffer: AVAudioCompressedBuffer): List<ByteArray>? {
        val frames = ArrayList<ByteArray>(buffer.packetCount.toInt())
        val descriptions = buffer.packetDescriptions
        val data = buffer.data?.reinterpret<ByteVar>()
        for (k in 0 until buffer.packetCount.toInt()) {
            val description = descriptions?.get(k) ?: return null
            val size = description.mDataByteSize.toInt()
            if (size > 0) frames += ((data ?: return null) + description.mStartOffset)!!.readBytes(size)
        }
        return frames
    }

    /** One Opus frame as a compressed buffer of one packet. */
    fun packet(frames: AVAudioFormat, frame: ByteArray): AVAudioCompressedBuffer {
        val buffer =
            AVAudioCompressedBuffer(format = frames, packetCapacity = 1u, maximumPacketSize = frame.size.toLong())
        frame.usePinned { memcpy(buffer.data, it.addressOf(0), frame.size.toULong()) }
        buffer.packetDescriptions?.get(0)?.apply {
            mStartOffset = 0
            mVariableFramesInPacket = 0u
            mDataByteSize = frame.size.toUInt()
        }
        buffer.packetCount = 1u
        buffer.byteLength = frame.size.toUInt()
        return buffer
    }
}
