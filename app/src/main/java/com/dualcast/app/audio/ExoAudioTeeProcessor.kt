package com.dualcast.app.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.dualcast.app.net.HostAudioServer
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Custom Media3 AudioProcessor placed inside ExoPlayer's audio pipeline.
 *
 * - Captures exact decoded PCM frames right in lockstep with video playback.
 * - Downmixes multi-channel movie tracks (5.1 / 7.1) to stereo for Bluetooth headphones.
 * - When [muteLocalSpeaker] is true, sends silent PCM to the OnePlus Tab speakers while
 *   keeping the ExoPlayer audio clock running smoothly with zero video drift!
 */
@OptIn(UnstableApi::class)
class ExoAudioTeeProcessor(
    private val hostServer: HostAudioServer,
    private val isLocalMuted: () -> Boolean
) : BaseAudioProcessor() {

    private var inSampleRate = 48_000
    private var inChannels = 2
    private val accumulator = ByteArrayOutputStream(8192)
    private var chunkSizeBytes = 3840 // ~20 ms at 48kHz stereo 16-bit

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioFormat.NOT_SET
        }
        inSampleRate = inputAudioFormat.sampleRate
        inChannels = inputAudioFormat.channelCount
        val outChannels = if (inChannels >= 2) 2 else 1
        chunkSizeBytes = ((inSampleRate * 20) / 1000) * outChannels * 2
        accumulator.reset()
        hostServer.updateAudioFormat(inSampleRate, outChannels)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val startPos = inputBuffer.position()
        val raw = ByteArray(remaining)
        inputBuffer.get(raw)
        inputBuffer.position(startPos)

        // Convert / downmix to stereo (or keep mono) 16-bit LE for phones
        val stereoBytes = if (inChannels > 2) {
            downmixToStereo(raw, inChannels)
        } else {
            raw
        }

        accumulator.write(stereoBytes)
        if (accumulator.size() >= chunkSizeBytes) {
            val all = accumulator.toByteArray()
            accumulator.reset()
            var offset = 0
            while (offset + chunkSizeBytes <= all.size) {
                hostServer.pushPcmChunk(all.copyOfRange(offset, offset + chunkSizeBytes))
                offset += chunkSizeBytes
            }
            if (offset < all.size) {
                accumulator.write(all, offset, all.size - offset)
            }
        }

        // Write to tablet's AudioSink (silent if user muted tablet speakers!)
        val outputBuffer = replaceOutputBuffer(remaining)
        if (isLocalMuted()) {
            inputBuffer.position(startPos + remaining)
            outputBuffer.put(ByteArray(remaining))
        } else {
            outputBuffer.put(inputBuffer)
        }
        outputBuffer.flip()
    }

    override fun onReset() {
        accumulator.reset()
    }

    private fun downmixToStereo(src: ByteArray, channels: Int): ByteArray {
        val bytesPerInFrame = channels * 2
        val frameCount = src.size / bytesPerInFrame
        val inBuf = ByteBuffer.wrap(src).order(ByteOrder.LITTLE_ENDIAN)
        val outBuf = ByteBuffer.allocate(frameCount * 4).order(ByteOrder.LITTLE_ENDIAN)

        for (i in 0 until frameCount) {
            val base = i * bytesPerInFrame
            val fl = inBuf.getShort(base).toFloat()
            val fr = inBuf.getShort(base + 2).toFloat()
            val fc = if (channels >= 3) inBuf.getShort(base + 4).toFloat() else 0f
            val sl = if (channels >= 5) inBuf.getShort(base + 8).toFloat() else 0f
            val sr = if (channels >= 6) inBuf.getShort(base + 10).toFloat() else 0f

            // ITU-like stereo fold-down (clear movie dialogue via center boost)
            val left = (fl * 0.72f + fc * 0.55f + sl * 0.35f)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
            val right = (fr * 0.72f + fc * 0.55f + sr * 0.35f)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
            outBuf.putShort(left)
            outBuf.putShort(right)
        }
        return outBuf.array()
    }
}
