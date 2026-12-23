package com.dualcast.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dualcast.app.model.TravelLinkState
import com.dualcast.app.ui.theme.CinemaColors
import com.dualcast.app.util.QrCodeUtils

@Composable
fun TravelLinkHostCard(
    travelState: TravelLinkState,
    onStartOfflineLink: () -> Unit,
    onStopOfflineLink: () -> Unit,
    onOpenHotspotSettings: () -> Unit
) {
    val qrBitmap = remember(travelState.wifiQrPayload) {
        if (travelState.wifiQrPayload.isNotBlank()) {
            QrCodeUtils.generateQrBitmap(travelState.wifiQrPayload, 440)
        } else null
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(CinemaColors.Surface)
            .border(
                1.dp,
                if (travelState.isActive) CinemaColors.Green.copy(alpha = 0.5f)
                else CinemaColors.Amber.copy(alpha = 0.4f),
                RoundedCornerShape(18.dp)
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (travelState.isActive) CinemaColors.GreenSoft else CinemaColors.AmberSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.FlightTakeoff,
                    contentDescription = null,
                    tint = if (travelState.isActive) CinemaColors.Green else CinemaColors.Amber,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (travelState.isActive) "Offline Travel Wi-Fi Active" else "Travel Mode (No Router Needed)",
                    color = CinemaColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = travelState.statusText,
                    color = if (travelState.isActive) CinemaColors.Green else CinemaColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
        }

        if (travelState.isActive && qrBitmap != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CinemaColors.Background)
                    .border(1.dp, CinemaColors.Border, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(124.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White)
                        .padding(6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "Wi-Fi Direct QR Code",
                        modifier = Modifier.size(112.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "Scan with Phone Camera",
                        color = CinemaColors.Cyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Network: ${travelState.ssid}",
                        color = CinemaColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Password: ${travelState.passphrase}",
                        color = CinemaColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Host IP: ${travelState.groupOwnerIp}",
                        color = CinemaColors.TextSecondary,
                        fontSize = 11.sp
                    )
                    Text(
                        text = "Then open DualCast on both phones → Join Movie!",
                        color = CinemaColors.TextSecondary,
                        fontSize = 10.sp,
                        lineHeight = 14.sp
                    )
                }
            }
        }

        if (!travelState.errorMessage.isNullOrBlank()) {
            Text(
                text = travelState.errorMessage,
                color = CinemaColors.Amber,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (travelState.isActive) {
                Button(
                    onClick = onStopOfflineLink,
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CinemaColors.Red,
                        contentColor = Color(0xFF0A0D14)
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Stop Link", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = onStartOfflineLink,
                    enabled = !travelState.isCreating,
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CinemaColors.Amber,
                        contentColor = Color(0xFF0A0D14)
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    if (travelState.isCreating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFF0A0D14)
                        )
                    } else {
                        Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(17.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (travelState.isCreating) "Starting…" else "Start Offline Link",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            OutlinedButton(
                onClick = onOpenHotspotSettings,
                modifier = Modifier.height(42.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, CinemaColors.Border),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = CinemaColors.TextSecondary),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Rounded.WifiTethering, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Hotspot", fontSize = 12.sp)
            }
        }
    }
}
