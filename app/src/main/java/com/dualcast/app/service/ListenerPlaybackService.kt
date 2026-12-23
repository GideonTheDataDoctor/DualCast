package com.dualcast.app.service

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.dualcast.app.DualCastApp
import com.dualcast.app.MainActivity

/**
 * Keeps headphone audio streaming reliably on the OnePlus phone & Samsung A51
 * even when the phone screen is locked or put in a pocket during the movie.
 */
class ListenerPlaybackService : Service() {

    private val listenerClient get() = (application as DualCastApp).listenerClient

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                listenerClient.disconnect()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_MUTE -> {
                listenerClient.toggleMute()
                postNotification(
                    listenerClient.state.value.hostRoomName.ifBlank { "Movie Host" },
                    listenerClient.state.value.muted
                )
            }
            ACTION_START -> {
                val hostIp = intent.getStringExtra(EXTRA_HOST_IP).orEmpty()
                val hostPort = intent.getIntExtra(EXTRA_HOST_PORT, 48720)
                val roomName = intent.getStringExtra(EXTRA_ROOM_NAME).orEmpty().ifBlank { hostIp }
                if (hostIp.isBlank()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                postNotification(roomName, listenerClient.state.value.muted)
                listenerClient.connect(hostIp, hostPort, roomName)
            }
        }
        return START_NOT_STICKY
    }

    private fun postNotification(roomName: String, muted: Boolean) {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPi = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val muteIntent = Intent(this, ListenerPlaybackService::class.java).apply {
            action = ACTION_TOGGLE_MUTE
        }
        val mutePi = PendingIntent.getService(
            this, 3, muteIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = Intent(this, ListenerPlaybackService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this, 4, stopIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notif = NotificationCompat.Builder(this, DualCastApp.CHANNEL_LISTENER)
            .setSmallIcon(android.R.drawable.stat_sys_headset)
            .setContentTitle("DualCast · $roomName")
            .setContentText(if (muted) "Muted · Tap to unmute" else "Streaming movie audio to headphones")
            .setOngoing(true)
            .setContentIntent(openPi)
            .addAction(
                if (muted) android.R.drawable.ic_lock_silent_mode_off else android.R.drawable.ic_lock_silent_mode,
                if (muted) "Unmute" else "Mute",
                mutePi
            )
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Leave", stopPi)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                DualCastApp.NOTIF_ID_LISTENER,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(DualCastApp.NOTIF_ID_LISTENER, notif)
        }
    }

    companion object {
        const val ACTION_START = "com.dualcast.app.action.START_LISTENER"
        const val ACTION_STOP = "com.dualcast.app.action.STOP_LISTENER"
        const val ACTION_TOGGLE_MUTE = "com.dualcast.app.action.TOGGLE_MUTE"
        const val EXTRA_HOST_IP = "host_ip"
        const val EXTRA_HOST_PORT = "host_port"
        const val EXTRA_ROOM_NAME = "room_name"

        fun start(context: Context, hostIp: String, hostPort: Int, roomName: String) {
            val intent = Intent(context, ListenerPlaybackService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_HOST_IP, hostIp)
                putExtra(EXTRA_HOST_PORT, hostPort)
                putExtra(EXTRA_ROOM_NAME, roomName)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ListenerPlaybackService::class.java).apply { action = ACTION_STOP })
        }
    }
}
