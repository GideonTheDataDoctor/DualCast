package com.dualcast.app.model

enum class AppScreen {
    HOME,
    HOST,
    LISTENER
}

enum class HostMode(val label: String) {
    MOVIE_PLAYER("Movie Player"),
    APP_AUDIO("Any App Audio")
}

data class AudioFormatConfig(
    val sampleRate: Int = 48_000,
    val channelCount: Int = 2,
    val bytesPerSample: Int = 2
) {
    val bytesPerFrame: Int get() = channelCount * bytesPerSample
    val bytesPerSecond: Int get() = sampleRate * bytesPerFrame
    val bitrateMbps: Float get() = (bytesPerSecond * 8f) / 1_000_000f
}

data class DiscoveredRoom(
    val key: String,
    val roomName: String,
    val hostIp: String,
    val tcpPort: Int,
    val mode: String,
    val isPlaying: Boolean,
    val listenerCount: Int,
    val lastSeenMs: Long
)

data class ConnectedListener(
    val id: String,
    val deviceName: String,
    val headphoneName: String,
    val ipAddress: String,
    val volume: Float = 1.0f,
    val extraDelayMs: Int = 0,
    val muted: Boolean = false,
    val rttMs: Int = -1,
    val bufferMs: Int = 0,
    val connectedAtMs: Long = System.currentTimeMillis()
)

data class HeadphoneStatus(
    val isConnected: Boolean = false,
    val isBluetooth: Boolean = false,
    val name: String = "Phone Speaker",
    val typeLabel: String = "Speaker"
)

data class HostState(
    val isRunning: Boolean = false,
    val roomName: String = "",
    val hostIp: String = "",
    val tcpPort: Int = 48720,
    val mode: HostMode = HostMode.MOVIE_PLAYER,
    val isPlaying: Boolean = false,
    val muteLocalSpeaker: Boolean = true,
    val masterDelayMs: Int = 0,
    val sampleRate: Int = 48_000,
    val channelCount: Int = 2,
    val listeners: List<ConnectedListener> = emptyList(),
    val statusMessage: String = "Ready to host",
    val levelDb: Float = 0f,
    val totalBitrateMbps: Float = 0f,
    val movieTitle: String = "",
    val movieUriString: String? = null
)

enum class ConnectionPhase {
    IDLE,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    ERROR
}

data class ListenerState(
    val phase: ConnectionPhase = ConnectionPhase.IDLE,
    val hostRoomName: String = "",
    val hostIp: String = "",
    val hostPort: Int = 48720,
    val localVolume: Float = 1.0f,
    val hostVolume: Float = 1.0f,
    val localDelayMs: Int = 0,
    val hostDelayMs: Int = 0,
    val muted: Boolean = false,
    val hostPlaying: Boolean = false,
    val sampleRate: Int = 48_000,
    val channelCount: Int = 2,
    val bufferMs: Int = 0,
    val rttMs: Int = -1,
    val levelDb: Float = 0f,
    val errorMessage: String? = null
)

data class NearbyP2pPeer(
    val deviceName: String,
    val deviceAddress: String,
    val status: String
)

data class TravelLinkState(
    val isActive: Boolean = false,
    val isCreating: Boolean = false,
    val isGroupOwner: Boolean = false,
    val isDiscoveringPeers: Boolean = false,
    val isConnectingPeer: Boolean = false,
    val ssid: String = "",
    val passphrase: String = "",
    val groupOwnerIp: String = "192.168.49.1",
    val connectedClientCount: Int = 0,
    val connectedClientNames: List<String> = emptyList(),
    val nearbyPeers: List<NearbyP2pPeer> = emptyList(),
    val wifiQrPayload: String = "",
    val statusText: String = "Offline Travel Link ready (no Wi-Fi router needed)",
    val errorMessage: String? = null
)
