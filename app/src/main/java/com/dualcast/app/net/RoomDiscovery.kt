package com.dualcast.app.net

import android.content.Context
import android.net.wifi.WifiManager
import com.dualcast.app.model.DiscoveredRoom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap

/**
 * Listens for DualCast host UDP beacons on the local Wi-Fi / Hotspot network.
 */
class RoomDiscovery(context: Context) {

    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var listenJob: Job? = null
    private var pruneJob: Job? = null
    private var socket: DatagramSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private val roomsMap = ConcurrentHashMap<String, DiscoveredRoom>()
    private val _rooms = MutableStateFlow<List<DiscoveredRoom>>(emptyList())
    val rooms: StateFlow<List<DiscoveredRoom>> = _rooms.asStateFlow()

    fun start() {
        if (listenJob?.isActive == true) return
        acquireMulticastLock()

        listenJob = scope.launch {
            try {
                val s = DatagramSocket(null).apply {
                    reuseAddress = true
                    soTimeout = 1500
                    bind(InetSocketAddress(DualCastProtocol.UDP_DISCOVERY_PORT))
                }
                socket = s
                val buffer = ByteArray(1024)
                while (isActive) {
                    try {
                        val packet = DatagramPacket(buffer, buffer.size)
                        s.receive(packet)
                        val msg = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
                        parseBeacon(msg, packet.address?.hostAddress ?: "")
                    } catch (_: java.net.SocketTimeoutException) {
                        // Normal loop timeout
                    }
                }
            } catch (_: Exception) {
                // Socket closed or port unavailable
            } finally {
                closeSocket()
            }
        }

        pruneJob = scope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                var changed = false
                val it = roomsMap.entries.iterator()
                while (it.hasNext()) {
                    val entry = it.next()
                    if (now - entry.value.lastSeenMs > 5500L) {
                        it.remove()
                        changed = true
                    }
                }
                if (changed) emitRooms()
                delay(1500L)
            }
        }
    }

    fun stop() {
        listenJob?.cancel()
        pruneJob?.cancel()
        listenJob = null
        pruneJob = null
        closeSocket()
        releaseMulticastLock()
        roomsMap.clear()
        _rooms.value = emptyList()
    }

    private fun parseBeacon(msg: String, fallbackIp: String) {
        val parts = msg.split("|")
        if (parts.size < 7 || parts[0] != DualCastProtocol.BEACON_PREFIX) return
        val roomName = parts[1].ifBlank { "DualCast Host" }
        val hostIp = parts[2].ifBlank { fallbackIp }
        val port = parts[3].toIntOrNull() ?: DualCastProtocol.TCP_PORT
        val mode = parts[4]
        val isPlaying = parts[5] == "1"
        val listeners = parts[6].toIntOrNull() ?: 0
        val key = "$hostIp:$port"
        roomsMap[key] = DiscoveredRoom(
            key = key,
            roomName = roomName,
            hostIp = hostIp,
            tcpPort = port,
            mode = mode,
            isPlaying = isPlaying,
            listenerCount = listeners,
            lastSeenMs = System.currentTimeMillis()
        )
        emitRooms()
    }

    private fun emitRooms() {
        _rooms.value = roomsMap.values.sortedBy { it.roomName.lowercase() }
    }

    private fun acquireMulticastLock() {
        try {
            if (multicastLock == null) {
                multicastLock = wifiManager.createMulticastLock("DualCastDiscoveryLock").apply {
                    setReferenceCounted(false)
                }
            }
            multicastLock?.acquire()
        } catch (_: Exception) {
        }
    }

    private fun releaseMulticastLock() {
        try {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        } catch (_: Exception) {
        }
    }

    private fun closeSocket() {
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        socket = null
    }
}
