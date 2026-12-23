package com.dualcast.app.net

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import com.dualcast.app.model.ConnectedListener
import com.dualcast.app.model.HostMode
import com.dualcast.app.model.HostState
import com.dualcast.app.util.NetworkUtils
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
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Multi-client TCP audio server + UDP room beacon broadcaster.
 * Runs on the OnePlus Tab (host) and streams synced stereo PCM to the OnePlus phone,
 * Samsung A51, and any additional listener phones on the same Wi-Fi / Hotspot.
 */
class HostAudioServer(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val powerManager = context.applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager

    private val _state = MutableStateFlow(
        HostState(
            roomName = defaultRoomName(),
            hostIp = NetworkUtils.getLocalIpAddress()
        )
    )
    val state: StateFlow<HostState> = _state.asStateFlow()

    private val clients = ConcurrentHashMap<String, ClientSession>()
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var beaconJob: Job? = null
    private var pingJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    @Volatile
    private var currentSampleRate: Int = 48_000
    @Volatile
    private var currentChannels: Int = 2
    @Volatile
    private var lastLevelUpdateMs: Long = 0L

    private fun defaultRoomName(): String {
        val model = Build.MODEL.ifBlank { "Tablet" }
        return "$model Movie"
    }

    fun start(mode: HostMode, roomName: String = _state.value.roomName) {
        if (_state.value.isRunning) {
            setMode(mode)
            return
        }
        acquireLocks()
        val ip = NetworkUtils.getLocalIpAddress()
        val safeRoom = roomName.trim().ifBlank { defaultRoomName() }.take(32)
        _state.update {
            it.copy(
                isRunning = true,
                roomName = safeRoom,
                hostIp = ip,
                tcpPort = DualCastProtocol.TCP_PORT,
                mode = mode,
                statusMessage = "Waiting for phones on Wi-Fi ($ip)…"
            )
        }

        acceptJob = scope.launch {
            try {
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    bind(java.net.InetSocketAddress(DualCastProtocol.TCP_PORT))
                }
                serverSocket = ss
                while (isActive) {
                    val socket = ss.accept()
                    handleNewClient(socket)
                }
            } catch (_: Exception) {
                // Server stopped
            }
        }

        beaconJob = scope.launch {
            var udp: DatagramSocket? = null
            try {
                udp = DatagramSocket().apply { broadcast = true }
                while (isActive) {
                    val st = _state.value
                    val ipNow = NetworkUtils.getLocalIpAddress()
                    if (ipNow != st.hostIp && ipNow != "127.0.0.1") {
                        _state.update { it.copy(hostIp = ipNow) }
                    }
                    val beacon = buildString {
                        append(DualCastProtocol.BEACON_PREFIX).append("|")
                        append(st.roomName.replace("|", " ")).append("|")
                        append(ipNow).append("|")
                        append(st.tcpPort).append("|")
                        append(st.mode.name).append("|")
                        append(if (st.isPlaying) "1" else "0").append("|")
                        append(clients.size)
                    }
                    val bytes = beacon.toByteArray(Charsets.UTF_8)
                    for (addr in NetworkUtils.getBroadcastAddresses()) {
                        try {
                            udp.send(DatagramPacket(bytes, bytes.size, addr, DualCastProtocol.UDP_DISCOVERY_PORT))
                        } catch (_: Exception) {
                        }
                    }
                    delay(1200L)
                }
            } catch (_: Exception) {
            } finally {
                try {
                    udp?.close()
                } catch (_: Exception) {
                }
            }
        }

        pingJob = scope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                clients.values.forEach { session ->
                    session.enqueuePing(now)
                }
                delay(1500L)
            }
        }
    }

    fun stop() {
        acceptJob?.cancel()
        beaconJob?.cancel()
        pingJob?.cancel()
        acceptJob = null
        beaconJob = null
        pingJob = null

        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null

        clients.values.forEach { it.close() }
        clients.clear()
        releaseLocks()

        _state.update {
            it.copy(
                isRunning = false,
                isPlaying = false,
                listeners = emptyList(),
                levelDb = 0f,
                totalBitrateMbps = 0f,
                statusMessage = "Stopped"
            )
        }
    }

    fun setMode(mode: HostMode) {
        _state.update { it.copy(mode = mode) }
    }

    fun setRoomName(name: String) {
        val clean = name.trim().take(32)
        if (clean.isNotEmpty()) {
            _state.update { it.copy(roomName = clean) }
        }
    }

    fun setMovieInfo(title: String, uriString: String?) {
        _state.update { it.copy(movieTitle = title, movieUriString = uriString) }
    }

    fun setMuteLocalSpeaker(mute: Boolean) {
        _state.update { it.copy(muteLocalSpeaker = mute) }
    }

    fun setPlaying(playing: Boolean) {
        _state.update { it.copy(isPlaying = playing) }
        val json = JSONObject().put("cmd", "playing").put("value", playing).toString()
        clients.values.forEach { it.enqueueControl(json) }
    }

    fun setMasterDelayMs(delayMs: Int) {
        val clamped = delayMs.coerceIn(0, DualCastProtocol.MAX_DELAY_MS)
        _state.update { it.copy(masterDelayMs = clamped) }
        val json = JSONObject().put("cmd", "delay").put("ms", clamped).toString()
        clients.values.forEach { it.enqueueControl(json) }
    }

    fun updateAudioFormat(sampleRate: Int, channelCount: Int) {
        if (sampleRate == currentSampleRate && channelCount == currentChannels) return
        currentSampleRate = sampleRate
        currentChannels = channelCount
        _state.update {
            it.copy(
                sampleRate = sampleRate,
                channelCount = channelCount,
                totalBitrateMbps = computeTotalBitrate()
            )
        }
        val payload = DualCastProtocol.encodeConfig(sampleRate, channelCount, 2)
        clients.values.forEach { it.enqueueConfig(payload) }
    }

    fun pushPcmChunk(pcm: ByteArray, length: Int = pcm.size) {
        if (!_state.value.isRunning || length <= 0) return
        val now = System.currentTimeMillis()
        if (now - lastLevelUpdateMs >= 80L) {
            lastLevelUpdateMs = now
            val level = DualCastProtocol.computeRmsLevel(pcm, length)
            _state.update {
                it.copy(
                    levelDb = level,
                    totalBitrateMbps = computeTotalBitrate()
                )
            }
        }
        if (clients.isEmpty()) return
        val copy = if (length == pcm.size) pcm.copyOf() else pcm.copyOfRange(0, length)
        clients.values.forEach { session ->
            session.enqueueAudio(now, copy)
        }
    }

    fun setListenerVolume(id: String, volume: Float) {
        val clamped = volume.coerceIn(0f, 1.5f)
        clients[id]?.let { session ->
            session.updateMeta { it.copy(volume = clamped) }
            session.enqueueControl(JSONObject().put("cmd", "volume").put("value", clamped.toDouble()).toString())
        }
        emitListeners()
    }

    fun setListenerExtraDelay(id: String, delayMs: Int) {
        val clamped = delayMs.coerceIn(0, 400)
        clients[id]?.let { session ->
            session.updateMeta { it.copy(extraDelayMs = clamped) }
            session.enqueueControl(JSONObject().put("cmd", "extraDelay").put("ms", clamped).toString())
        }
        emitListeners()
    }

    fun setListenerMuted(id: String, muted: Boolean) {
        clients[id]?.let { session ->
            session.updateMeta { it.copy(muted = muted) }
            session.enqueueControl(JSONObject().put("cmd", "mute").put("value", muted).toString())
        }
        emitListeners()
    }

    fun sendTestTone(id: String) {
        clients[id]?.enqueueTestTone()
    }

    fun sendTestToneAll() {
        clients.values.forEach { it.enqueueTestTone() }
    }

    fun kickListener(id: String) {
        clients.remove(id)?.let { session ->
            session.enqueueControl(JSONObject().put("cmd", "kick").toString())
            scope.launch {
                delay(120)
                session.close()
            }
        }
        emitListeners()
    }

    private fun computeTotalBitrate(): Float {
        if (clients.isEmpty()) return 0f
        val perClient = (currentSampleRate * currentChannels * 2 * 8f) / 1_000_000f
        return perClient * clients.size
    }

    private fun handleNewClient(socket: Socket) {
        val id = UUID.randomUUID().toString()
        val ip = socket.inetAddress?.hostAddress ?: "Unknown"
        try {
            socket.tcpNoDelay = true
            socket.sendBufferSize = 64 * 1024
            socket.soTimeout = 0
        } catch (_: Exception) {
        }
        val session = ClientSession(id, ip, socket)
        clients[id] = session
        session.start()
        emitListeners()
    }

    private fun emitListeners() {
        val list = clients.values.map { it.meta }.sortedBy { it.connectedAtMs }
        _state.update {
            it.copy(
                listeners = list,
                totalBitrateMbps = computeTotalBitrate(),
                statusMessage = when {
                    !it.isRunning -> "Stopped"
                    list.isEmpty() -> "Waiting for phones on Wi-Fi (${it.hostIp})…"
                    list.size == 1 -> "Streaming to 1 phone"
                    else -> "Streaming to ${list.size} phones"
                }
            )
        }
    }

    private fun acquireLocks() {
        try {
            if (wakeLock == null) {
                wakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "DualCast::HostWakeLock"
                ).apply { setReferenceCounted(false) }
            }
            wakeLock?.acquire(6 * 60 * 60 * 1000L) // up to 6 hours for long movies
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
                wifiLock = wifiManager.createWifiLock(mode, "DualCast::HostWifiLock")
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

    private data class QueuedPacket(
        val type: Byte,
        val timestampMs: Long,
        val payload: ByteArray
    )

    private inner class ClientSession(
        val id: String,
        val ip: String,
        private val socket: Socket
    ) {
        @Volatile
        var meta = ConnectedListener(
            id = id,
            deviceName = "Phone ($ip)",
            headphoneName = "Connecting…",
            ipAddress = ip
        )
            private set

        private val alive = AtomicBoolean(true)
        // Bounded queue: ~28 chunks (~560 ms) keeps one slow phone from lagging the other!
        private val audioQueue = ArrayBlockingQueue<QueuedPacket>(28)
        private val controlQueue = ArrayBlockingQueue<QueuedPacket>(32)
        private var writeJob: Job? = null
        private var readJob: Job? = null

        fun updateMeta(transform: (ConnectedListener) -> ConnectedListener) {
            meta = transform(meta)
        }

        fun start() {
            // Send initial config, delay, and playback state immediately
            enqueueConfig(DualCastProtocol.encodeConfig(currentSampleRate, currentChannels, 2))
            enqueueControl(
                JSONObject().put("cmd", "delay").put("ms", _state.value.masterDelayMs).toString()
            )
            enqueueControl(
                JSONObject().put("cmd", "playing").put("value", _state.value.isPlaying).toString()
            )

            writeJob = scope.launch {
                try {
                    val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), 16 * 1024))
                    while (isActive && alive.get()) {
                        // Control packets always take priority over PCM audio frames
                        val ctrl = controlQueue.poll()
                        if (ctrl != null) {
                            DualCastProtocol.writePacket(out, ctrl.type, ctrl.timestampMs, ctrl.payload)
                            continue
                        }
                        val audio = audioQueue.poll(15, java.util.concurrent.TimeUnit.MILLISECONDS)
                        if (audio != null) {
                            DualCastProtocol.writePacket(out, audio.type, audio.timestampMs, audio.payload)
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    close()
                }
            }

            readJob = scope.launch {
                try {
                    val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                    while (isActive && alive.get()) {
                        val line = reader.readLine() ?: break
                        handleClientMessage(line)
                    }
                } catch (_: Exception) {
                } finally {
                    close()
                }
            }
        }

        private fun handleClientMessage(line: String) {
            val parts = line.split("|")
            if (parts.isEmpty()) return
            when (parts[0]) {
                DualCastProtocol.MSG_HELLO -> {
                    val dev = parts.getOrNull(1)?.take(32)?.ifBlank { "Phone" } ?: "Phone"
                    val hp = parts.getOrNull(2)?.take(40)?.ifBlank { "Speaker" } ?: "Speaker"
                    updateMeta { it.copy(deviceName = dev, headphoneName = hp) }
                    emitListeners()
                }
                DualCastProtocol.MSG_STATUS -> {
                    val hp = parts.getOrNull(1)?.take(40)?.ifBlank { meta.headphoneName } ?: meta.headphoneName
                    val buf = parts.getOrNull(2)?.toIntOrNull() ?: meta.bufferMs
                    updateMeta { it.copy(headphoneName = hp, bufferMs = buf) }
                    emitListeners()
                }
                DualCastProtocol.MSG_PONG -> {
                    val sentAt = parts.getOrNull(1)?.toLongOrNull() ?: return
                    val rtt = (System.currentTimeMillis() - sentAt).toInt().coerceIn(0, 9999)
                    updateMeta { it.copy(rttMs = rtt) }
                    emitListeners()
                }
                DualCastProtocol.MSG_BYE -> close()
            }
        }

        fun enqueueConfig(payload: ByteArray) {
            controlQueue.offer(QueuedPacket(DualCastProtocol.PKT_CONFIG, System.currentTimeMillis(), payload))
        }

        fun enqueueControl(json: String) {
            controlQueue.offer(
                QueuedPacket(
                    DualCastProtocol.PKT_CONTROL,
                    System.currentTimeMillis(),
                    json.toByteArray(Charsets.UTF_8)
                )
            )
        }

        fun enqueuePing(now: Long) {
            controlQueue.offer(QueuedPacket(DualCastProtocol.PKT_PING, now, ByteArray(0)))
        }

        fun enqueueTestTone() {
            controlQueue.offer(QueuedPacket(DualCastProtocol.PKT_TEST_TONE, System.currentTimeMillis(), ByteArray(0)))
        }

        fun enqueueAudio(timestampMs: Long, pcm: ByteArray) {
            val pkt = QueuedPacket(DualCastProtocol.PKT_AUDIO, timestampMs, pcm)
            if (!audioQueue.offer(pkt)) {
                // Drop oldest frame so this phone stays real-time synced instead of stalling!
                audioQueue.poll()
                audioQueue.offer(pkt)
            }
        }

        fun close() {
            if (!alive.compareAndSet(true, false)) return
            writeJob?.cancel()
            readJob?.cancel()
            try {
                socket.close()
            } catch (_: Exception) {
            }
            clients.remove(id)
            emitListeners()
        }
    }
}
