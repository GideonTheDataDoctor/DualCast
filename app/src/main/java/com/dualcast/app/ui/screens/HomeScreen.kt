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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dualcast.app.model.HeadphoneStatus
import com.dualcast.app.ui.components.HeadphoneBadge
import com.dualcast.app.ui.theme.CinemaColors

@Composable
fun HomeScreen(
    localIp: String,
    headphoneStatus: HeadphoneStatus,
    onSelectHost: () -> Unit,
    onSelectListener: () -> Unit
) {
    val isWide = LocalConfiguration.current.screenWidthDp >= 640

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0E1729), CinemaColors.Background, CinemaColors.Background)
                )
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(12.dp))

        // App Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(listOf(CinemaColors.Cyan, Color(0xFF0284C7)))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Headphones,
                    contentDescription = null,
                    tint = Color(0xFF042029),
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = "DualCast",
                    color = CinemaColors.TextPrimary,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp
                )
                Text(
                    text = "Watch together · Hear on every headphone",
                    color = CinemaColors.TextSecondary,
                    fontSize = 13.sp
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        // Live device status chips
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(CinemaColors.Surface)
                    .border(1.dp, CinemaColors.Border, RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.Wifi,
                    contentDescription = null,
                    tint = CinemaColors.Green,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = localIp,
                    color = CinemaColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            HeadphoneBadge(headphoneStatus)
        }

        Spacer(Modifier.height(28.dp))

        // Role cards (side-by-side on OnePlus Pad landscape!)
        if (isWide) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                RoleCard(
                    modifier = Modifier.weight(1f),
                    title = "Host Movie",
                    subtitle = "OnePlus Tab · Offline",
                    description = "Play a movie with NO router or internet. DualCast creates a private offline link & QR code for both phones.",
                    icon = Icons.Rounded.TabletAndroid,
                    accent = CinemaColors.Cyan,
                    softBg = CinemaColors.CyanSoft,
                    ctaLabel = "Start Hosting",
                    onClick = onSelectHost
                )
                RoleCard(
                    modifier = Modifier.weight(1f),
                    title = "Listen on Headphones",
                    subtitle = "OnePlus / Samsung Phone",
                    description = "Scan the tablet's QR code or tap it nearby — works on flights, trains & cars, even in Airplane Mode!",
                    icon = Icons.Rounded.Headphones,
                    accent = CinemaColors.Amber,
                    softBg = CinemaColors.AmberSoft,
                    ctaLabel = "Join Movie",
                    onClick = onSelectListener
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                RoleCard(
                    modifier = Modifier.fillMaxWidth(),
                    title = "Host Movie",
                    subtitle = "OnePlus Tab · Offline",
                    description = "Play a movie with NO router or internet. DualCast creates a private offline link & QR code for both phones.",
                    icon = Icons.Rounded.TabletAndroid,
                    accent = CinemaColors.Cyan,
                    softBg = CinemaColors.CyanSoft,
                    ctaLabel = "Start Hosting",
                    onClick = onSelectHost
                )
                RoleCard(
                    modifier = Modifier.fillMaxWidth(),
                    title = "Listen on Headphones",
                    subtitle = "OnePlus / Samsung Phone",
                    description = "Scan the tablet's QR code or tap it nearby — works on flights, trains & cars, even in Airplane Mode!",
                    icon = Icons.Rounded.Headphones,
                    accent = CinemaColors.Amber,
                    softBg = CinemaColors.AmberSoft,
                    ctaLabel = "Join Movie",
                    onClick = onSelectListener
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        // Compact 3-step offline travel guide
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(CinemaColors.Surface)
                .border(1.dp, CinemaColors.Border, RoundedCornerShape(18.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Travel Mode · No Wi-Fi Router Needed",
                color = CinemaColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            StepRow("1", "On flights/trains, keep Airplane Mode ON and simply switch Wi-Fi ON (no router or mobile data needed).")
            StepRow("2", "Tap Host Movie → Start Offline Link on your OnePlus Tab to show a private QR code.")
            StepRow("3", "Scan the QR code with both phones (pair Bluetooth headphones first), then tap Listen on Headphones!")
        }
    }
}

@Composable
private fun RoleCard(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String,
    description: String,
    icon: ImageVector,
    accent: Color,
    softBg: Color,
    ctaLabel: String,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(CinemaColors.Surface)
            .border(1.5.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(20.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(softBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(28.dp))
            }
            Text(
                text = subtitle.uppercase(),
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(softBg)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }

        Spacer(Modifier.height(14.dp))

        Text(
            text = title,
            color = CinemaColors.TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = description,
            color = CinemaColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 19.sp
        )

        Spacer(Modifier.height(16.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(accent)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Text(
                text = ctaLabel,
                color = Color(0xFF0A0D14),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = Color(0xFF0A0D14),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun StepRow(number: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(CinemaColors.SurfaceElevated)
                .border(1.dp, CinemaColors.Cyan.copy(alpha = 0.4f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                color = CinemaColors.Cyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            color = CinemaColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 18.sp
        )
    }
}
