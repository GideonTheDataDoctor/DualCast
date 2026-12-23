package com.dualcast.app.util

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import com.dualcast.app.model.HeadphoneStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Monitors connected Bluetooth / wired / USB headphones on OnePlus & Samsung devices.
 */
class HeadphoneMonitor(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val _status = MutableStateFlow(readCurrentStatus())
    val status: StateFlow<HeadphoneStatus> = _status.asStateFlow()

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            refresh()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            refresh()
        }
    }

    init {
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
    }

    fun refresh() {
        _status.value = readCurrentStatus()
    }

    fun isBatteryOptimizationIgnored(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    private fun readCurrentStatus(): HeadphoneStatus {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        // Priority 1: Bluetooth A2DP or LE Audio headset/speaker
        val btDevice = outputs.firstOrNull { info ->
            when (info.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> true
                else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (
                    info.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        info.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                        info.type == AudioDeviceInfo.TYPE_BLE_BROADCAST
                    )
            }
        }
        if (btDevice != null) {
            val label = safeName(btDevice, "Bluetooth Headphones")
            val typeStr = if (btDevice.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) {
                "Bluetooth"
            } else {
                "LE Audio"
            }
            return HeadphoneStatus(
                isConnected = true,
                isBluetooth = true,
                name = label,
                typeLabel = typeStr
            )
        }

        // Priority 2: Wired or USB headphones
        val wired = outputs.firstOrNull { info ->
            info.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                info.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                info.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                info.type == AudioDeviceInfo.TYPE_USB_DEVICE
        }
        if (wired != null) {
            return HeadphoneStatus(
                isConnected = true,
                isBluetooth = false,
                name = safeName(wired, "Wired Headphones"),
                typeLabel = "Wired"
            )
        }

        return HeadphoneStatus(
            isConnected = false,
            isBluetooth = false,
            name = "Phone Speaker",
            typeLabel = "Speaker"
        )
    }

    private fun safeName(info: AudioDeviceInfo, fallback: String): String {
        val raw = info.productName?.toString()?.trim().orEmpty()
        val model = Build.MODEL.trim()
        return if (raw.isNotEmpty() && !raw.equals(model, ignoreCase = true)) raw else fallback
    }
}
