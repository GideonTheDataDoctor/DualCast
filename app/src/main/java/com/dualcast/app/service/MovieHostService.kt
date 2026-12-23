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
import com.dualcast.app.model.HostMode

/**
 * Keeps the DualCast Host TCP server alive with a persistent notification while
 * hosting a local movie from the built-in ExoPlayer.
 */
class MovieHostService : Service() {

    private val hostServer get() = (application as DualCastApp).hostServer

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                hostServer.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                hostServer.start(HostMode.MOVIE_PLAYER)
                val openIntent = Intent(this, MainActivity::class.java).apply {
                    this.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                val openPi = PendingIntent.getActivity(
                    this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val stopIntent = Intent(this, MovieHostService::class.java).apply {
                    action = ACTION_STOP
                }
                val stopPi = PendingIntent.getService(
                    this, 2, stopIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val st = hostServer.state.value
                val notif = NotificationCompat.Builder(this, DualCastApp.CHANNEL_HOST)
                    .setSmallIcon(android.R.drawable.stat_sys_headset)
                    .setContentTitle("DualCast · Hosting Movie")
                    .setContentText("Wi-Fi: ${st.hostIp} · ${st.listeners.size} phone(s) connected")
                    .setOngoing(true)
                    .setContentIntent(openPi)
                    .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPi)
                    .build()

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        DualCastApp.NOTIF_ID_HOST,
                        notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                } else {
                    startForeground(DualCastApp.NOTIF_ID_HOST, notif)
                }
            }
        }
        return START_NOT_STICKY
    }

    companion object {
        const val ACTION_START = "com.dualcast.app.action.START_MOVIE_HOST"
        const val ACTION_STOP = "com.dualcast.app.action.STOP_MOVIE_HOST"

        fun start(context: Context) {
            val intent = Intent(context, MovieHostService::class.java).apply { action = ACTION_START }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(Intent(context, MovieHostService::class.java).apply { action = ACTION_STOP })
        }
    }
}
