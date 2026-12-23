package com.dualcast.app.net

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import com.dualcast.app.model.NearbyP2pPeer
import com.dualcast.app.model.TravelLinkState
import com.dualcast.app.util.QrCodeUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.security.SecureRandom

/**
 * Manages a zero-router, offline Wi-Fi Direct link between the OnePlus Tab (Group Owner)
 * and listener phones (OnePlus phone, Samsung A51) — works on flights, trains & cars,
 * even in Airplane Mode (with Wi-Fi toggled back ON).
 *
 * Exposes the Wi-Fi Direct group's SSID + passphrase as a scannable Wi-Fi QR code so
 * phones can join with their native camera OR 1-tap peer discovery.
 */
class TravelLinkManager(private val context: Context) {

    private val p2pManager: WifiP2pManager? =
        context.applicationContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager

    private var channel: WifiP2pManager.Channel? = null
    private var receiverRegistered = false
    private var peerConnectedCallback: ((hostIp: String, hostName: String) -> Unit)? = null

    private val _state = MutableStateFlow(TravelLinkState())
    val state: StateFlow<TravelLinkState> = _state.asStateFlow()

    private val p2pReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val enabled = intent.getIntExtra(
                        WifiP2pManager.EXTRA_WIFI_STATE,
                        WifiP2pManager.WIFI_P2P_STATE_DISABLED
                    ) == WifiP2pManager.WIFI_P2P_STATE_ENABLED
                    if (!enabled) {
                        _state.update {
                            it.copy(
                                isActive = false,
                                isCreating = false,
                                isDiscoveringPeers = false,
                                errorMessage = "Turn on Wi-Fi (works offline even in Airplane Mode)."
                            )
                        }
                    }
                }

                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    val ch = channel ?: return
                    try {
                        p2pManager?.requestPeers(ch) { peers ->
                            val list = peers.deviceList.map { d ->
                                NearbyP2pPeer(
                                    deviceName = d.deviceName.ifBlank { "Nearby Device" },
                                    deviceAddress = d.deviceAddress,
                                    status = p2pStatusLabel(d.status)
                                )
                            }.sortedBy { it.deviceName.lowercase() }
                            _state.update { it.copy(nearbyPeers = list) }
                        }
                    } catch (_: SecurityException) {
                    }
                }

                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    refreshGroupAndConnectionInfo()
                }
            }
        }
    }

    private fun ensureInitialized(): WifiP2pManager.Channel? {
        val mgr = p2pManager ?: run {
            _state.update { it.copy(errorMessage = "This device does not support Wi-Fi Direct.") }
            return null
        }
        if (channel == null) {
            channel = mgr.initialize(context.applicationContext, Looper.getMainLooper(), null)
        }
        registerReceiverIfNeeded()
        return channel
    }

    private fun registerReceiverIfNeeded() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.applicationContext.registerReceiver(
                    p2pReceiver,
                    filter,
                    Context.RECEIVER_NOT_EXPORTED
                )
            } else {
                context.applicationContext.registerReceiver(p2pReceiver, filter)
            }
            receiverRegistered = true
        } catch (_: Exception) {
        }
    }

    /**
     * HOST (OnePlus Tab): Creates an offline private Wi-Fi Direct network & QR code.
     */
    @SuppressLint("MissingPermission")
    fun startHostGroup(preferredLabel: String = "DualCast") {
        val ch = ensureInitialized() ?: return
        val mgr = p2pManager ?: return

        _state.update {
            it.copy(
                isCreating = true,
                errorMessage = null,
                statusText = "Starting offline Wi-Fi Direct link…"
            )
        }

        // Clean any stale group first, then create fresh group
        try {
            mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() = createFreshGroup(mgr, ch, preferredLabel)
                override fun onFailure(reason: Int) = createFreshGroup(mgr, ch, preferredLabel)
            })
        } catch (_: SecurityException) {
            _state.update {
                it.copy(
                    isCreating = false,
                    errorMessage = "Please allow Nearby Wi-Fi / Location permission to start Travel Mode."
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createFreshGroup(
        mgr: WifiP2pManager,
        ch: WifiP2pManager.Channel,
        preferredLabel: String
    ) {
        val listener = object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                refreshGroupAndConnectionInfo()
            }

            override fun onFailure(reason: Int) {
                // Retry with system-generated group name if custom WifiP2pConfig was rejected
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    try {
                        mgr.createGroup(ch, object : WifiP2pManager.ActionListener {
                            override fun onSuccess() {
                                refreshGroupAndConnectionInfo()
                            }

                            override fun onFailure(r2: Int) {
                                _state.update {
                                    it.copy(
                                        isActive = false,
                                        isCreating = false,
                                        errorMessage = "Could not start Wi-Fi Direct (${p2pReasonText(r2)}). Turn on Wi-Fi or use Personal Hotspot."
                                    )
                                }
                            }
                        })
                    } catch (_: Exception) {
                        _state.update {
                            it.copy(
                                isActive = false,
                                isCreating = false,
                                errorMessage = "Wi-Fi Direct unavailable (${p2pReasonText(reason)})."
                            )
                        }
                    }
                } else {
                    _state.update {
                        it.copy(
                            isActive = false,
                            isCreating = false,
                            errorMessage = "Could not start Wi-Fi Direct (${p2pReasonText(reason)})."
                        )
                    }
                }
            }
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val safeLabel = preferredLabel.filter { it.isLetterOrDigit() }.take(12).ifBlank { "Movie" }
                val networkName = "DIRECT-DC-$safeLabel"
                val passphrase = generateFriendlyPassphrase()
                val config = WifiP2pConfig.Builder()
                    .setNetworkName(networkName)
                    .setPassphrase(passphrase)
                    .setGroupOperatingBand(WifiP2pConfig.GROUP_OWNER_BAND_AUTO)
                    .build()
                mgr.createGroup(ch, config, listener)
            } else {
                mgr.createGroup(ch, listener)
            }
        } catch (_: Exception) {
            listener.onFailure(WifiP2pManager.ERROR)
        }
    }

    @SuppressLint("MissingPermission")
    fun stopTravelLink() {
        val ch = channel
        val mgr = p2pManager
        if (mgr != null && ch != null) {
            try {
                mgr.stopPeerDiscovery(ch, null)
            } catch (_: Exception) {
            }
            try {
                mgr.removeGroup(ch, null)
            } catch (_: Exception) {
            }
        }
        _state.value = TravelLinkState()
    }

    /**
     * LISTENER (OnePlus Phone / Samsung A51): Scans for nearby Wi-Fi Direct hosts.
     */
    @SuppressLint("MissingPermission")
    fun startPeerDiscovery(onConnectedToHost: ((hostIp: String, hostName: String) -> Unit)? = null) {
        if (onConnectedToHost != null) peerConnectedCallback = onConnectedToHost
        val ch = ensureInitialized() ?: return
        val mgr = p2pManager ?: return

        _state.update {
            it.copy(
                isDiscoveringPeers = true,
                errorMessage = null,
                statusText = "Scanning nearby devices offline…"
            )
        }
        try {
            mgr.discoverPeers(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    refreshGroupAndConnectionInfo()
                }

                override fun onFailure(reason: Int) {
                    _state.update {
                        it.copy(
                            isDiscoveringPeers = false,
                            errorMessage = "Direct scan failed (${p2pReasonText(reason)}). Turn on Wi-Fi or scan the tablet's QR code!"
                        )
                    }
                }
            })
        } catch (_: SecurityException) {
            _state.update {
                it.copy(
                    isDiscoveringPeers = false,
                    errorMessage = "Please allow Nearby Wi-Fi / Location permission to scan offline."
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun stopPeerDiscovery() {
        val ch = channel ?: return
        try {
            p2pManager?.stopPeerDiscovery(ch, null)
        } catch (_: Exception) {
        }
        _state.update { it.copy(isDiscoveringPeers = false) }
    }

    @SuppressLint("MissingPermission")
    fun connectToPeer(deviceAddress: String, deviceName: String) {
        val ch = ensureInitialized() ?: return
        val mgr = p2pManager ?: return

        _state.update {
            it.copy(
                isConnectingPeer = true,
                errorMessage = null,
                statusText = "Connecting to $deviceName…"
            )
        }

        val config = WifiP2pConfig().apply {
            this.deviceAddress = deviceAddress
            wps.setup = WpsInfo.PBC
            groupOwnerIntent = 0 // Prefer tablet to remain Group Owner
        }

        try {
            mgr.connect(ch, config, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    _state.update {
                        it.copy(statusText = "Accept connection on the tablet if prompted…")
                    }
                }

                override fun onFailure(reason: Int) {
                    _state.update {
                        it.copy(
                            isConnectingPeer = false,
                            errorMessage = "Could not connect (${p2pReasonText(reason)}). Try scanning the QR code on the tablet instead."
                        )
                    }
                }
            })
        } catch (_: SecurityException) {
            _state.update {
                it.copy(
                    isConnectingPeer = false,
                    errorMessage = "Permission required for Wi-Fi Direct."
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshGroupAndConnectionInfo() {
        val ch = channel ?: return
        val mgr = p2pManager ?: return

        try {
            mgr.requestConnectionInfo(ch) { info: WifiP2pInfo? ->
                val goIp = info?.groupOwnerAddress?.hostAddress ?: "192.168.49.1"
                if (info?.groupFormed == true && !info.isGroupOwner) {
                    _state.update {
                        it.copy(
                            isActive = true,
                            isCreating = false,
                            isConnectingPeer = false,
                            isGroupOwner = false,
                            groupOwnerIp = goIp,
                            statusText = "Linked offline to host ($goIp)"
                        )
                    }
                    peerConnectedCallback?.invoke(goIp, "Direct Host")
                }
            }
        } catch (_: SecurityException) {
        }

        try {
            mgr.requestGroupInfo(ch) { group: WifiP2pGroup? ->
                if (group != null) {
                    val ssid = group.networkName.orEmpty()
                    val pass = group.passphrase.orEmpty()
                    val clients = group.clientList.orEmpty().map {
                        it.deviceName.ifBlank { "Phone" }
                    }
                    val qr = if (ssid.isNotBlank() && pass.isNotBlank()) {
                        QrCodeUtils.buildWifiQrPayload(ssid, pass)
                    } else ""
                    val goIp = _state.value.groupOwnerIp.ifBlank { "192.168.49.1" }
                    _state.update {
                        it.copy(
                            isActive = true,
                            isCreating = false,
                            isGroupOwner = group.isGroupOwner,
                            ssid = ssid,
                            passphrase = pass,
                            groupOwnerIp = goIp,
                            connectedClientCount = clients.size,
                            connectedClientNames = clients,
                            wifiQrPayload = qr,
                            errorMessage = null,
                            statusText = if (group.isGroupOwner) {
                                "Offline Travel Wi-Fi live · Scan QR on both phones"
                            } else {
                                "Connected directly to ${group.owner?.deviceName ?: "Host"}"
                            }
                        )
                    }
                    if (!group.isGroupOwner) {
                        peerConnectedCallback?.invoke(goIp, group.owner?.deviceName ?: "Direct Host")
                    }
                }
            }
        } catch (_: SecurityException) {
        }
    }

    fun release() {
        if (receiverRegistered) {
            try {
                context.applicationContext.unregisterReceiver(p2pReceiver)
            } catch (_: Exception) {
            }
            receiverRegistered = false
        }
    }

    private fun generateFriendlyPassphrase(): String {
        val chars = "abcdefghijkmnpqrstuvwxyz23456789"
        val rnd = SecureRandom()
        return buildString {
            repeat(10) { append(chars[rnd.nextInt(chars.length)]) }
        }
    }

    private fun p2pStatusLabel(status: Int): String = when (status) {
        WifiP2pDevice.CONNECTED -> "Connected"
        WifiP2pDevice.INVITED -> "Connecting…"
        WifiP2pDevice.AVAILABLE -> "Ready"
        else -> "Unavailable"
    }

    private fun p2pReasonText(reason: Int): String = when (reason) {
        WifiP2pManager.BUSY -> "Wi-Fi busy, retry in a second"
        WifiP2pManager.P2P_UNSUPPORTED -> "not supported on this device"
        WifiP2pManager.ERROR -> "system error"
        else -> "code $reason"
    }
}
