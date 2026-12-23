package com.dualcast.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dualcast.app.model.AppScreen
import com.dualcast.app.service.ListenerPlaybackService
import com.dualcast.app.service.MovieHostService
import com.dualcast.app.service.ScreenAudioHostService
import com.dualcast.app.ui.screens.HomeScreen
import com.dualcast.app.ui.screens.HostScreen
import com.dualcast.app.ui.screens.ListenerScreen
import com.dualcast.app.ui.theme.CinemaColors
import com.dualcast.app.ui.theme.DualCastTheme
import com.dualcast.app.util.NetworkUtils

class MainActivity : ComponentActivity() {

    private val app get() = application as DualCastApp
    private var pendingProjectionAction = false
    private var pendingWifiDirectAction: (() -> Unit)? = null

    private val runtimePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        app.headphoneMonitor.refresh()
        if (pendingProjectionAction && (results[Manifest.permission.RECORD_AUDIO] == true || hasRecordAudio())) {
            pendingProjectionAction = false
            launchMediaProjectionConsent()
        }
        val wifiAction = pendingWifiDirectAction
        if (wifiAction != null && hasWifiDirectPermissions()) {
            pendingWifiDirectAction = null
            wifiAction()
        }
    }

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            ScreenAudioHostService.start(this, result.resultCode, result.data!!)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestHelpfulPermissions()

        setContent {
            DualCastTheme {
                var currentScreen by remember { mutableStateOf(AppScreen.HOME) }
                var localIp by remember { mutableStateOf(NetworkUtils.getLocalIpAddress()) }
                var isBatteryExempt by remember { mutableStateOf(isIgnoringBatteryOptimizations()) }

                val headphoneStatus by app.headphoneMonitor.status.collectAsState()
                val hostState by app.hostServer.state.collectAsState()
                val listenerState by app.listenerClient.state.collectAsState()
                val discoveredRooms by app.roomDiscovery.rooms.collectAsState()
                val travelState by app.travelLink.state.collectAsState()

                // Auto-refresh IP, Bluetooth headphone status & battery exemption when returning to app
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            localIp = NetworkUtils.getLocalIpAddress()
                            isBatteryExempt = isIgnoringBatteryOptimizations()
                            app.headphoneMonitor.refresh()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                // Keep screen awake while hosting a movie on the OnePlus Tab
                DisposableEffect(currentScreen) {
                    if (currentScreen == AppScreen.HOST) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    onDispose {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                // Auto-start room discovery only while on Listener screen
                LaunchedEffect(currentScreen) {
                    localIp = NetworkUtils.getLocalIpAddress()
                    isBatteryExempt = isIgnoringBatteryOptimizations()
                    app.headphoneMonitor.refresh()
                    if (currentScreen == AppScreen.LISTENER) {
                        app.roomDiscovery.start()
                    } else {
                        app.roomDiscovery.stop()
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(CinemaColors.Background)
                        .safeDrawingPadding()
                ) {
                    when (currentScreen) {
                        AppScreen.HOME -> {
                            HomeScreen(
                                localIp = localIp,
                                headphoneStatus = headphoneStatus,
                                onSelectHost = { currentScreen = AppScreen.HOST },
                                onSelectListener = { currentScreen = AppScreen.LISTENER }
                            )
                        }

                        AppScreen.HOST -> {
                            HostScreen(
                                hostState = hostState,
                                travelState = travelState,
                                hostServer = app.hostServer,
                                onBack = { currentScreen = AppScreen.HOME },
                                onStartMovieHostService = { MovieHostService.start(this@MainActivity) },
                                onStopAllHosting = {
                                    ScreenAudioHostService.stop(this@MainActivity)
                                    MovieHostService.stop(this@MainActivity)
                                    app.hostServer.stop()
                                    app.travelLink.stopTravelLink()
                                },
                                onRequestAppAudioShare = { requestAndStartAppAudioShare() },
                                onStartOfflineLink = {
                                    ensureWifiDirectPermissions {
                                        app.travelLink.startHostGroup(hostState.roomName)
                                        if (!hostState.isRunning) {
                                            MovieHostService.start(this@MainActivity)
                                        }
                                    }
                                },
                                onStopOfflineLink = { app.travelLink.stopTravelLink() },
                                onOpenHotspotSettings = { openHotspotSettings() }
                            )
                        }

                        AppScreen.LISTENER -> {
                            ListenerScreen(
                                listenerState = listenerState,
                                discoveredRooms = discoveredRooms,
                                travelState = travelState,
                                headphoneStatus = headphoneStatus,
                                isBatteryExempt = isBatteryExempt,
                                onBack = { currentScreen = AppScreen.HOME },
                                onConnect = { ip, port, room ->
                                    ListenerPlaybackService.start(this@MainActivity, ip, port, room)
                                },
                                onDisconnect = {
                                    ListenerPlaybackService.stop(this@MainActivity)
                                    app.listenerClient.disconnect()
                                },
                                onScanOfflinePeers = {
                                    ensureWifiDirectPermissions {
                                        app.travelLink.startPeerDiscovery { hostIp, hostName ->
                                            ListenerPlaybackService.start(
                                                this@MainActivity,
                                                hostIp,
                                                48720,
                                                hostName
                                            )
                                        }
                                    }
                                },
                                onConnectOfflinePeer = { addr, name ->
                                    ensureWifiDirectPermissions {
                                        app.travelLink.connectToPeer(addr, name)
                                    }
                                },
                                onVolumeChange = { app.listenerClient.setLocalVolume(it) },
                                onDelayChange = { app.listenerClient.setLocalDelayMs(it) },
                                onToggleMute = { app.listenerClient.toggleMute() },
                                onTestHeadphones = { app.listenerClient.playLocalTestTone() },
                                onOpenBluetoothSettings = { openBluetoothSettings() },
                                onOpenWifiSettings = { openWifiSettings() },
                                onRequestBatteryExemption = {
                                    requestIgnoreBatteryOptimizations()
                                    isBatteryExempt = isIgnoringBatteryOptimizations()
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        app.headphoneMonitor.refresh()
    }

    private fun hasRecordAudio(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun hasWifiDirectPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.NEARBY_WIFI_DEVICES) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    private fun ensureWifiDirectPermissions(onGranted: () -> Unit) {
        if (hasWifiDirectPermissions()) {
            onGranted()
            return
        }
        pendingWifiDirectAction = onGranted
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        }
        runtimePermissionLauncher.launch(perms)
    }

    private fun openWifiSettings() {
        try {
            startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun openHotspotSettings() {
        try {
            val intent = Intent().apply {
                setClassName(
                    "com.android.settings",
                    "com.android.settings.TetherSettings"
                )
            }
            startActivity(intent)
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
    }

    private fun requestHelpfulPermissions() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (perms.isNotEmpty()) {
            runtimePermissionLauncher.launch(perms.toTypedArray())
        }
    }

    private fun requestAndStartAppAudioShare() {
        if (!hasRecordAudio()) {
            pendingProjectionAction = true
            runtimePermissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            return
        }
        launchMediaProjectionConsent()
    }

    private fun launchMediaProjectionConsent() {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
    }

    private fun openBluetoothSettings() {
        try {
            startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    @SuppressLint("BatteryLife")
    private fun requestIgnoreBatteryOptimizations() {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
            }
        }
    }
}
