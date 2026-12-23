package com.dualcast.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.dualcast.app.net.HostAudioServer
import com.dualcast.app.net.ListenerAudioClient
import com.dualcast.app.net.RoomDiscovery
import com.dualcast.app.net.TravelLinkManager
import com.dualcast.app.util.HeadphoneMonitor

class DualCastApp : Application() {

    lateinit var headphoneMonitor: HeadphoneMonitor
        private set
    lateinit var hostServer: HostAudioServer
        private set
    lateinit var listenerClient: ListenerAudioClient
        private set
    lateinit var roomDiscovery: RoomDiscovery
        private set
    lateinit var travelLink: TravelLinkManager
        private set

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        headphoneMonitor = HeadphoneMonitor(this)
        hostServer = HostAudioServer(this)
        listenerClient = ListenerAudioClient(this, headphoneMonitor)
        roomDiscovery = RoomDiscovery(this)
        travelLink = TravelLinkManager(this)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val hostChannel = NotificationChannel(
                CHANNEL_HOST,
                getString(R.string.notif_host_channel),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shown while DualCast is sharing movie audio to connected phones"
                setShowBadge(false)
            }
            val listenerChannel = NotificationChannel(
                CHANNEL_LISTENER,
                getString(R.string.notif_listener_channel),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shown while listening to movie audio on your headphones"
                setShowBadge(false)
            }
            nm.createNotificationChannel(hostChannel)
            nm.createNotificationChannel(listenerChannel)
        }
    }

    companion object {
        const val CHANNEL_HOST = "dualcast_host"
        const val CHANNEL_LISTENER = "dualcast_listener"
        const val NOTIF_ID_HOST = 1001
        const val NOTIF_ID_LISTENER = 1002
    }
}
