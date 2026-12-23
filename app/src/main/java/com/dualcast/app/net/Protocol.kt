package com.dualcast.app.net

import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

object DualCastProtocol {
    const val TCP_PORT = 48720
    const val UDP_DISCOVERY_PORT = 48721
    const val BEACON_PREFIX = "DUALCAST_V1"
    const val PROTOCOL_VERSION = 1

    // Host -> Client binary packet types
    const val PKT_CONFIG: Byte = 0x01
    const val PKT_AUDIO: Byte = 0x02
    const val PKT_CONTROL: Byte = 0x03
    const val PKT_PING: Byte = 0x04
    const val PKT_TEST_TONE: Byte = 0x05

    // Client -> Host newline-delimited messages
    const val MSG_HELLO = "HELLO"
    const val MSG_STATUS = "STATUS"
    const val MSG_PONG = "PONG"
    const val MSG_BYE = "BYE"

    // Limits
    const val MAX_PACKET_SIZE = 128 * 1024
    const val MAX_DELAY_MS = 600
    const val BASE_BUFFER_MS = 45

    fun encodeConfig(sampleRate: Int, channelCount: Int, bytesPerSample: Int = 2): ByteArray {
        return ByteBuffer.allocate(12)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(sampleRate)
            .putInt(channelCount)
            .putInt(bytesPerSample)
            .array()
    }

    fun decodeConfig(payload: ByteArray): Triple<Int, Int, Int>? {
        if (payload.size < 12) return null
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        return Triple(buf.int, buf.int, buf.int)
    }

    fun writePacket(
        out: DataOutputStream,
        type: Byte,
        timestampMs: Long,
        payload: ByteArray,
        offset: Int = 0,
        length: Int = payload.size
    ) {
        out.writeByte(type.toInt())
        out.writeLong(timestampMs)
        out.writeInt(length)
        if (length > 0) {
            out.write(payload, offset, length)
        }
        out.flush()
    }

    data class Frame(
        val type: Byte,
        val timestampMs: Long,
        val payload: ByteArray
    )

    fun readPacket(input: DataInputStream): Frame {
        val type = input.readByte()
        val timestampMs = input.readLong()
        val length = input.readInt()
        if (length < 0 || length > MAX_PACKET_SIZE) {
            throw IllegalStateException("Invalid packet length: $length")
        }
        val payload = if (length > 0) ByteArray(length) else ByteArray(0)
        if (length > 0) {
            input.readFully(payload)
        }
        return Frame(type, timestampMs, payload)
    }

    /** Compute normalized RMS amplitude 0..1 from 16-bit little-endian PCM bytes */
    fun computeRmsLevel(pcm: ByteArray, length: Int): Float {
        if (length < 2) return 0f
        var sumSq = 0.0
        val samples = length / 2
        // Sample stride for low CPU overhead
        val step = if (samples > 512) 4 else 1
        var count = 0
        var i = 0
        while (i + 1 < length) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val sample = ((hi shl 8) or lo).toShort().toDouble() / 32768.0
            sumSq += sample * sample
            count++
            i += 2 * step
        }
        if (count == 0) return 0f
        val rms = kotlin.math.sqrt(sumSq / count)
        return (rms * 2.2).toFloat().coerceIn(0f, 1f)
    }

    /** Apply linear gain multiplier to 16-bit little-endian PCM in-place copy */
    fun applyGain(src: ByteArray, gain: Float): ByteArray {
        if (gain in 0.98f..1.02f) return src
        val out = ByteArray(src.size)
        var i = 0
        while (i + 1 < src.size) {
            val lo = src[i].toInt() and 0xFF
            val hi = src[i + 1].toInt()
            val s = ((hi shl 8) or lo).toShort().toInt()
            val scaled = (s * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[i] = (scaled and 0xFF).toByte()
            out[i + 1] = ((scaled shr 8) and 0xFF).toByte()
            i += 2
        }
        return out
    }

    /** Clean dual-chime stereo test tone (440 Hz -> 660 Hz) to verify headphones */
    fun generateTestTone(sampleRate: Int = 48_000, channelCount: Int = 2): ByteArray {
        val totalMs = 520
        val totalFrames = (sampleRate * totalMs) / 1000
        val buf = ByteBuffer.allocate(totalFrames * channelCount * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until totalFrames) {
            val t = i.toDouble() / sampleRate
            val freq = if (t < 0.25) 523.25 else 659.25 // C5 -> E5 friendly chime
            val localT = if (t < 0.25) t else t - 0.27
            val env = when {
                localT < 0.0 || localT > 0.22 -> 0.0
                localT < 0.015 -> localT / 0.015
                else -> kotlin.math.exp(-localT * 10.0)
            }
            val sampleVal = (kotlin.math.sin(2.0 * Math.PI * freq * t) * 0.35 * env * Short.MAX_VALUE)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
            for (ch in 0 until channelCount) {
                // Soft L/R pan for easy stereo verification
                val pan = if (ch == 0) {
                    if (t < 0.25) 1.0 else 0.55
                } else {
                    if (t < 0.25) 0.55 else 1.0
                }
                buf.putShort((sampleVal * pan).toInt().toShort())
            }
        }
        return buf.array()
    }
}
