package com.dualcast.app.net

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import com.dualcast.app.model.ConnectionPhase
import com.dualcast.app.model.ListenerState
import com.dualcast.app.util.HeadphoneMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedWriter
import java.io.DataInputStream
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Connects a listener phone (OnePlus phone, Samsung A51, etc.) to the OnePlus Tab host,
 * receives uncompressed low-latency stereo PCM audio, applies per-phone volume & Bluetooth
 * lip-sync delay compensation, and outputs cleanly through connected Bluetooth headphones.
 */
class ListenerAudioClient(
    private val context: Context,
    private val headphoneMonitor: HeadphoneMonitor
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val connectivityManager = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val powerManager = context.applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager

    private val _state = MutableStateFlow(ListenerState())
    val state: StateFlow<ListenerState> = _state.asStateFlow()

    private val wantConnected = AtomicBoolean(false)
    private var connectionJob: Job? = null
    private var playbackJob: Job? = null
    private var statusJob: Job? = null

    private var socket: Socket? = null
    private var writer: BufferedWriter? = null
    private var audioTrack: AudioTrack? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    @Volatile
    private var sampleRate: Int = 48_000
    @Volatile
    private var channelCount: Int = 2
    @Volatile
    private var lastLevelUpdateMs: Long = 0L

    private data class AudioChunk(
        val arrivalElapsedMs: Long,
        val pcm: ByteArray
    )

    private val jitterQueue = LinkedBlockingQueue<AudioChunk>(256)
    private val queuedBytes = AtomicLong(0L)
    private val writeLock = Any()

    fun connect(hostIp: String, hostPort: Int = DualCastProtocol.TCP_PORT, roomName: String = hostIp) {
        val cleanIp = hostIp.trim()
        if (cleanIp.isEmpty()) return

        disconnect()
        wantConnected.set(true)
        acquireLocks()

        _state.update {
            it.copy(
                phase = ConnectionPhase.CONNECTING,
                hostIp = cleanIp,
                hostPort = hostPort,
                hostRoomName = roomName,
                errorMessage = null
            )
        }

        playbackJob = scope.launch {
            runPlaybackLoop()
        }

        connectionJob = scope.launch {
            var attempt = 0
            while (isActive && wantConnected.get()) {
                try {
                    _state.update {
                        it.copy(
                            phase = if (attempt == 0) ConnectionPhase.CONNECTING else ConnectionPhase.RECONNECTING,
                            errorMessage = null
                        )
                    }
                    // Create socket bound to Wi-Fi / Wi-Fi Direct network so 4G/5G never hijacks offline 192.168.49.1
                    val wifiNet = findOfflineFriendlyWifiNetwork()
                    val s = (wifiNet?.socketFactory?.createSocket() ?: Socket()).apply {
                        tcpNoDelay = true
                        receiveBufferSize = 64 * 1024
                        connect(InetSocketAddress(cleanIp, hostPort), 4000)
                        soTimeout = 7000
                    }
                    socket = s
                    writer = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
                    attempt = 0

                    sendHello()
                    _state.update { it.copy(phase = ConnectionPhase.CONNECTED, errorMessage = null) }

                    val input = DataInputStream(BufferedInputStream(s.getInputStream(), 16 * 1024))
                    while (isActive && wantConnected.get()) {
                        val frame = DualCastProtocol.readPacket(input)
                        handleFrame(frame)
                    }
                } catch (e: Exception) {
                    if (!wantConnected.get()) break
                    attempt++
                    _state.update {
                        it.copy(
                            phase = ConnectionPhase.RECONNECTING,
                            errorMessage = "Reconnecting… (${e.message ?: "Wi-Fi interrupted"})"
                        )
                    }
                    closeSocket()
                    delay((1000L * attempt.coerceAtMost(3)))
                }
            }
        }

        statusJob = scope.launch {
            while (isActive && wantConnected.get()) {
                headphoneMonitor.refresh()
                val hp = headphoneMonitor.status.value
                val bufMs = currentBufferMs()
                _state.update { it.copy(bufferMs = bufMs) }
                if (_state.value.phase == ConnectionPhase.CONNECTED) {
                    sendLine("${DualCastProtocol.MSG_STATUS}|${hp.name.replace("|", " ")}|$bufMs")
                }
                delay(1500L)
            }
        }
    }

    fun disconnect() {
        wantConnected.set(false)
        sendLine(DualCastProtocol.MSG_BYE)
        connectionJob?.cancel()
        playbackJob?.cancel()
        statusJob?.cancel()
        connectionJob = null
        playbackJob = null
        statusJob = null

        closeSocket()
        jitterQueue.clear()
        queuedBytes.set(0L)
        releaseAudioTrack()
        releaseLocks()

        _state.update {
            it.copy(
                phase = ConnectionPhase.IDLE,
                bufferMs = 0,
                rttMs = -1,
                levelDb = 0f,
                errorMessage = null
            )
        }
    }

    fun setLocalVolume(volume: Float) {
        _state.update { it.copy(localVolume = volume.coerceIn(0f, 1.5f)) }
    }

    fun setLocalDelayMs(delayMs: Int) {
        _state.update { it.copy(localDelayMs = delayMs.coerceIn(0, 400)) }
    }

    fun toggleMute() {
        _state.update { it.copy(muted = !it.muted) }
    }

    fun setMuted(muted: Boolean) {
        _state.update { it.copy(muted = muted) }
    }

    fun playLocalTestTone() {
        val tone = DualCastProtocol.generateTestTone(sampleRate, channelCount)
        enqueuePcm(tone)
    }

    private fun handleFrame(frame: DualCastProtocol.Frame) {
        when (frame.type) {
            DualCastProtocol.PKT_CONFIG -> {
                val cfg = DualCastProtocol.decodeConfig(frame.payload) ?: return
                val (sr, ch, _) = cfg
                if (sr > 0 && ch > 0 && (sr != sampleRate || ch != channelCount)) {
                    sampleRate = sr
                    channelCount = ch
                    jitterQueue.clear()
                    queuedBytes.set(0L)
                    releaseAudioTrack()
                    _state.update { it.copy(sampleRate = sr, channelCount = ch) }
                }
            }
            DualCastProtocol.PKT_AUDIO -> {
                enqueuePcm(frame.payload)
                val now = System.currentTimeMillis()
                if (now - lastLevelUpdateMs >= 80L) {
                    lastLevelUpdateMs = now
                    val lvl = DualCastProtocol.computeRmsLevel(frame.payload, frame.payload.size)
                    _state.update { it.copy(levelDb = lvl) }
                }
            }
            DualCastProtocol.PKT_CONTROL -> {
                try {
                    val obj = JSONObject(String(frame.payload, Charsets.UTF_8))
                    when (obj.optString("cmd")) {
                        "volume" -> _state.update { it.copy(hostVolume = obj.optDouble("value", 1.0).toFloat()) }
                        "delay" -> _state.update { it.copy(hostDelayMs = obj.optInt("ms", 0)) }
                        "extraDelay" -> _state.update { it.copy(localDelayMs = obj.optInt("ms", 0)) }
                        "mute" -> _state.update { it.copy(muted = obj.optBoolean("value", false)) }
                        "playing" -> _state.update { it.copy(hostPlaying = obj.optBoolean("value", false)) }
                        "kick" -> {
                            disconnect()
                            _state.update { it.copy(errorMessage = "Disconnected by host") }
                        }
                    }
                } catch (_: Exception) {
                }
            }
            DualCastProtocol.PKT_PING -> {
                sendLine("${DualCastProtocol.MSG_PONG}|${frame.timestampMs}")
            }
            DualCastProtocol.PKT_TEST_TONE -> {
                playLocalTestTone()
            }
        }
    }

    private fun enqueuePcm(pcm: ByteArray) {
        val chunk = AudioChunk(android.os.SystemClock.elapsedRealtime(), pcm)
        if (!jitterQueue.offer(chunk)) {
            val dropped = jitterQueue.poll()
            if (dropped != null) queuedBytes.addAndGet(-dropped.pcm.size.toLong())
            jitterQueue.offer(chunk)
        }
        queuedBytes.addAndGet(pcm.size.toLong())
    }

    private fun currentBufferMs(): Int {
        val bytesPerSec = (sampleRate * channelCount * 2).coerceAtLeast(1)
        return ((queuedBytes.get() * 1000L) / bytesPerSec).toInt().coerceAtLeast(0)
    }

    private suspend fun runPlaybackLoop() {
        while (wantConnected.get()) {
            val chunk = jitterQueue.poll(50, TimeUnit.MILLISECONDS) ?: continue
            queuedBytes.addAndGet(-chunk.pcm.size.toLong())

            val st = _state.value
            val targetDelayMs = (DualCastProtocol.BASE_BUFFER_MS + st.hostDelayMs + st.localDelayMs)
                .coerceIn(25, 950)

            // Wait until this chunk hits the desired lip-sync delay relative to arrival
            val ageMs = android.os.SystemClock.elapsedRealtime() - chunk.arrivalElapsedMs
            if (ageMs < targetDelayMs) {
                val waitMs = targetDelayMs - ageMs
                if (waitMs in 1..600) {
                    delay(waitMs)
                }
            }

            // If Wi-Fi stalled and buffer ballooned past target + 140 ms, drop oldest chunks to re-sync!
            val bufMs = currentBufferMs()
            if (bufMs > targetDelayMs + 140) {
                continue
            }

            val track = ensureAudioTrack() ?: continue
            val effectiveGain = if (st.muted) 0f else (st.localVolume * st.hostVolume).coerceIn(0f, 1.8f)
            val data = if (effectiveGain == 0f) {
                ByteArray(chunk.pcm.size)
            } else {
                DualCastProtocol.applyGain(chunk.pcm, effectiveGain)
            }
            try {
                track.write(data, 0, data.size)
            } catch (_: Exception) {
                releaseAudioTrack()
            }
        }
    }

    private fun ensureAudioTrack(): AudioTrack? {
        audioTrack?.let {
            if (it.state == AudioTrack.STATE_INITIALIZED) {
                if (it.playState != AudioTrack.PLAYSTATE_PLAYING) it.play()
                return it
            }
        }
        return try {
            val channelMask = if (channelCount == 1) {
                AudioFormat.CHANNEL_OUT_MONO
            } else {
                AudioFormat.CHANNEL_OUT_STEREO
            }
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                channelMask,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufSize = (minBuf * 2).coerceAtLeast(sampleRate * channelCount * 2 / 10)
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(channelMask)
                        .build()
                )
                .setBufferSizeInBytes(bufSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
            track.play()
            audioTrack = track
            track
        } catch (_: Exception) {
            null
        }
    }

    private fun releaseAudioTrack() {
        try {
            audioTrack?.stop()
            audioTrack?.release()
        } catch (_: Exception) {
        }
        audioTrack = null
    }

    /**
     * Finds the active Wi-Fi or Wi-Fi Direct network (even without internet access)
     * so offline movie audio works seamlessly on flights, trains, and road trips.
     */
    @Suppress("DEPRECATION")
    private fun findOfflineFriendlyWifiNetwork(): Network? {
        return try {
            connectivityManager.allNetworks.firstOrNull { net ->
                val caps = connectivityManager.getNetworkCapabilities(net) ?: return@firstOrNull false
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun sendHello() {
        val deviceName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
            .trim()
            .replace("|", " ")
            .take(32)
        val hp = headphoneMonitor.status.value.name.replace("|", " ")
        sendLine("${DualCastProtocol.MSG_HELLO}|$deviceName|$hp")
    }

    private fun sendLine(line: String) {
        scope.launch {
            synchronized(writeLock) {
                try {
                    writer?.write(line)
                    writer?.newLine()
                    writer?.flush()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun closeSocket() {
        synchronized(writeLock) {
            try {
                writer?.close()
            } catch (_: Exception) {
            }
            writer = null
        }
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        socket = null
    }

    private fun acquireLocks() {
        try {
            if (wakeLock == null) {
                wakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "DualCast::ListenerWakeLock"
                ).apply { setReferenceCounted(false) }
            }
            wakeLock?.acquire(6 * 60 * 60 * 1000L)
        } catch (_: Exception) {
        }
        try {
            if (wifiLock == null) {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wifiManager.createWifiLock(mode, "DualCast::ListenerWifiLock")
                    .apply { setReferenceCounted(false) }
            }
            wifiLock?.acquire()
        } catch (_: Exception) {
        }
    }

    private fun releaseLocks() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        try {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        } catch (_: Exception) {
        }
    }
}
