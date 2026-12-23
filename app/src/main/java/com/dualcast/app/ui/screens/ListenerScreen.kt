package com.dualcast.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dualcast.app.model.ConnectionPhase
import com.dualcast.app.model.DiscoveredRoom
import com.dualcast.app.model.HeadphoneStatus
import com.dualcast.app.model.ListenerState
import com.dualcast.app.model.TravelLinkState
import com.dualcast.app.net.DualCastProtocol
import com.dualcast.app.ui.components.AudioLevelMeter
import com.dualcast.app.ui.components.HeadphoneBadge
import com.dualcast.app.ui.components.PulsingDot
import com.dualcast.app.ui.components.StatPill
import com.dualcast.app.ui.theme.CinemaColors
import kotlin.math.roundToInt

@Composable
fun ListenerScreen(
    listenerState: ListenerState,
    discoveredRooms: List<DiscoveredRoom>,
    travelState: TravelLinkState,
    headphoneStatus: HeadphoneStatus,
    isBatteryExempt: Boolean,
    onBack: () -> Unit,
    onConnect: (ip: String, port: Int, roomName: String) -> Unit,
    onDisconnect: () -> Unit,
    onScanOfflinePeers: () -> Unit,
    onConnectOfflinePeer: (address: String, name: String) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onDelayChange: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onTestHeadphones: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onRequestBatteryExemption: () -> Unit
) {
    var manualIp by remember { mutableStateOf("") }
    var showManual by remember { mutableStateOf(false) }

    val connected = listenerState.phase == ConnectionPhase.CONNECTED ||
        listenerState.phase == ConnectionPhase.CONNECTING ||
        listenerState.phase == ConnectionPhase.RECONNECTING

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaColors.Background)
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CinemaColors.Surface)
                .border(1.dp, CinemaColors.Border)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = CinemaColors.TextPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Headphone Receiver",
                    color = CinemaColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = when (listenerState.phase) {
                        ConnectionPhase.CONNECTED -> "Connected to ${listenerState.hostRoomName}"
                        ConnectionPhase.CONNECTING -> "Connecting to ${listenerState.hostIp}…"
                        ConnectionPhase.RECONNECTING -> "Reconnecting to ${listenerState.hostIp}…"
                        ConnectionPhase.ERROR -> listenerState.errorMessage ?: "Connection error"
                        ConnectionPhase.IDLE -> "Scanning for your OnePlus Tab…"
                    },
                    color = when (listenerState.phase) {
                        ConnectionPhase.CONNECTED -> CinemaColors.Green
                        ConnectionPhase.ERROR -> CinemaColors.Red
                        else -> CinemaColors.TextSecondary
                    },
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Headphone Status Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(CinemaColors.Surface)
                    .border(
                        1.dp,
                        if (headphoneStatus.isBluetooth) CinemaColors.Cyan.copy(alpha = 0.45f)
                        else CinemaColors.Amber.copy(alpha = 0.45f),
                        RoundedCornerShape(18.dp)
                    )
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Output Device",
                        color = CinemaColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    HeadphoneBadge(headphoneStatus)
                }
                if (!headphoneStatus.isConnected) {
                    Text(
                        text = "No headphones detected yet. Pair your Bluetooth headphones so audio plays privately.",
                        color = CinemaColors.Amber,
                        fontSize = 12.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onOpenBluetoothSettings,
                        modifier = Modifier.weight(1f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, CinemaColors.Cyan.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CinemaColors.Cyan)
                    ) {
                        Icon(Icons.Rounded.Bluetooth, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Bluetooth", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onTestHeadphones,
                        modifier = Modifier.weight(1f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, CinemaColors.Amber.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CinemaColors.Amber)
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Test Sound", fontSize = 12.sp)
                    }
                }
            }

            if (!connected) {
                // Offline Travel Mode Direct Connect Card (NO Wi-Fi router needed!)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(CinemaColors.Surface)
                        .border(1.dp, CinemaColors.Amber.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.FlightTakeoff,
                            contentDescription = null,
                            tint = CinemaColors.Amber,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Travelling Offline? (No Router)",
                                color = CinemaColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Scan the tablet's QR code with your phone camera, or tap below to find it directly.",
                                color = CinemaColors.TextSecondary,
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onConnect("192.168.49.1", DualCastProtocol.TCP_PORT, "Tablet (Direct)") },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CinemaColors.Amber,
                                contentColor = Color(0xFF0A0D14)
                            ),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Join After QR", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onScanOfflinePeers,
                            modifier = Modifier.weight(1f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, CinemaColors.Cyan.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CinemaColors.Cyan),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.WifiFind, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (travelState.isDiscoveringPeers) "Scanning…" else "Find Nearby",
                                fontSize = 12.sp
                            )
                        }
                    }

                    if (!travelState.errorMessage.isNullOrBlank()) {
                        Text(
                            text = travelState.errorMessage,
                            color = CinemaColors.Amber,
                            fontSize = 11.sp
                        )
                    }

                    if (travelState.nearbyPeers.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            travelState.nearbyPeers.forEach { peer ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(CinemaColors.Background)
                                        .border(1.dp, CinemaColors.Border, RoundedCornerShape(10.dp))
                                        .clickable { onConnectOfflinePeer(peer.deviceAddress, peer.deviceName) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Rounded.TabletAndroid,
                                        contentDescription = null,
                                        tint = CinemaColors.Cyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = peer.deviceName,
                                            color = CinemaColors.TextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = peer.status,
                                            color = CinemaColors.TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Text(
                                        text = "Link",
                                        color = CinemaColors.Cyan,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = "Tip: Open Wi-Fi Settings to switch onto the tablet's DIRECT-DC network if needed.",
                        color = CinemaColors.Cyan,
                        fontSize = 11.sp,
                        modifier = Modifier.clickable(onClick = onOpenWifiSettings)
                    )
                }

                // Auto-discovered Host Rooms
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(CinemaColors.Surface)
                        .border(1.dp, CinemaColors.Border, RoundedCornerShape(18.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PulsingDot(CinemaColors.Cyan, active = true, sizeDp = 9)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Nearby Movie Hosts",
                            color = CinemaColors.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (discoveredRooms.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(CinemaColors.Background)
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Radar,
                                contentDescription = null,
                                tint = CinemaColors.Cyan,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = "Looking for your OnePlus Tab…",
                                color = CinemaColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Make sure DualCast is open in \"Host Movie\" mode on the tablet and both devices are on the same Wi-Fi or Hotspot.",
                                color = CinemaColors.TextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                    } else {
                        discoveredRooms.forEach { room ->
                            RoomCard(room = room) {
                                onConnect(room.hostIp, room.tcpPort, room.roomName)
                            }
                        }
                    }

                    // Manual IP Fallback
                    Text(
                        text = if (showManual) "Hide manual IP entry" else "Tablet not showing up? Connect by IP",
                        color = CinemaColors.Cyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable { showManual = !showManual }
                            .padding(vertical = 4.dp)
                    )

                    if (showManual) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = manualIp,
                                onValueChange = { manualIp = it },
                                label = { Text("Host IP (e.g. 192.168.1.12)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = CinemaColors.Cyan,
                                    unfocusedBorderColor = CinemaColors.Border,
                                    focusedTextColor = CinemaColors.TextPrimary,
                                    unfocusedTextColor = CinemaColors.TextPrimary
                                )
                            )
                            Button(
                                onClick = {
                                    if (manualIp.isNotBlank()) {
                                        onConnect(manualIp.trim(), DualCastProtocol.TCP_PORT, manualIp.trim())
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CinemaColors.Cyan,
                                    contentColor = Color(0xFF042029)
                                )
                            ) {
                                Text("Join", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                // Active Listening Panel
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(CinemaColors.Surface)
                        .border(1.5.dp, CinemaColors.Green.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(
                                if (listenerState.phase == ConnectionPhase.CONNECTED)
                                    CinemaColors.GreenSoft else CinemaColors.AmberSoft
                            )
                            .border(
                                2.dp,
                                if (listenerState.phase == ConnectionPhase.CONNECTED)
                                    CinemaColors.Green else CinemaColors.Amber,
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Headphones,
                            contentDescription = null,
                            tint = if (listenerState.phase == ConnectionPhase.CONNECTED)
                                CinemaColors.Green else CinemaColors.Amber,
                            modifier = Modifier.size(38.dp)
                        )
                    }

                    Text(
                        text = listenerState.hostRoomName.ifBlank { listenerState.hostIp },
                        color = CinemaColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatPill("Buffer", "${listenerState.bufferMs} ms", CinemaColors.Cyan)
                        StatPill(
                            "Audio",
                            "${listenerState.sampleRate / 1000} kHz ${if (listenerState.channelCount == 1) "Mono" else "Stereo"}"
                        )
                    }

                    AudioLevelMeter(
                        level = if (listenerState.muted) 0f else listenerState.levelDb,
                        accent = CinemaColors.Green
                    )

                    // Local volume
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("My Volume", color = CinemaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = if (listenerState.muted) "Muted" else "${(listenerState.localVolume * 100).roundToInt()}%",
                                color = if (listenerState.muted) CinemaColors.Red else CinemaColors.Amber,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Slider(
                            value = listenerState.localVolume,
                            onValueChange = onVolumeChange,
                            valueRange = 0f..1.5f,
                            colors = SliderDefaults.colors(
                                thumbColor = CinemaColors.Amber,
                                activeTrackColor = CinemaColors.Amber,
                                inactiveTrackColor = CinemaColors.Border
                            )
                        )
                    }

                    // Independent headphone delay / lip-sync slider
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("My Lip-Sync Offset", color = CinemaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "+${listenerState.localDelayMs} ms",
                                color = CinemaColors.Cyan,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Increase if audio plays before the actors' lips move on your headphones.",
                            color = CinemaColors.TextSecondary,
                            fontSize = 11.sp
                        )
                        Slider(
                            value = listenerState.localDelayMs.toFloat(),
                            onValueChange = { onDelayChange(it.roundToInt()) },
                            valueRange = 0f..400f,
                            colors = SliderDefaults.colors(
                                thumbColor = CinemaColors.Cyan,
                                activeTrackColor = CinemaColors.Cyan,
                                inactiveTrackColor = CinemaColors.Border
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onToggleMute,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (listenerState.muted) CinemaColors.Cyan else CinemaColors.Border
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = if (listenerState.muted) CinemaColors.Cyan else CinemaColors.TextPrimary
                            )
                        ) {
                            Icon(
                                if (listenerState.muted) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (listenerState.muted) "Unmute" else "Mute", fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = onDisconnect,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CinemaColors.Red,
                                contentColor = Color(0xFF0A0D14)
                            )
                        ) {
                            Text("Leave Movie", fontWeight = FontWeight.Bold)
                        }
                    }

                    Text(
                        text = "You can lock your phone screen now — audio will keep playing on your headphones.",
                        color = CinemaColors.TextSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            // Battery Optimization Helper (crucial for Samsung A51 & OnePlus OxygenOS!)
            if (!isBatteryExempt) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CinemaColors.Surface)
                        .border(1.dp, CinemaColors.Border, RoundedCornerShape(14.dp))
                        .clickable(onClick = onRequestBatteryExemption)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.BatteryChargingFull,
                        contentDescription = null,
                        tint = CinemaColors.Amber,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Prevent Screen-Off Dropouts",
                            color = CinemaColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Tap to allow background audio on Samsung & OnePlus phones.",
                            color = CinemaColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Text(
                        text = "Allow",
                        color = CinemaColors.Cyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun RoomCard(room: DiscoveredRoom, onJoin: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CinemaColors.Background)
            .border(1.dp, CinemaColors.Cyan.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .clickable(onClick = onJoin)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(CinemaColors.CyanSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.TabletAndroid, contentDescription = null, tint = CinemaColors.Cyan)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = room.roomName,
                color = CinemaColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${room.hostIp} · ${room.listenerCount} listening",
                color = CinemaColors.TextSecondary,
                fontSize = 12.sp
            )
        }
        Button(
            onClick = onJoin,
            colors = ButtonDefaults.buttonColors(
                containerColor = CinemaColors.Cyan,
                contentColor = Color(0xFF042029)
            ),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text("Join", fontWeight = FontWeight.Bold)
        }
    }
}
