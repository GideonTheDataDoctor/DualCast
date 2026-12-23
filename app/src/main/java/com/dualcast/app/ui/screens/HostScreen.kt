package com.dualcast.app.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.ui.PlayerView
import com.dualcast.app.audio.ExoAudioTeeProcessor
import com.dualcast.app.model.ConnectedListener
import com.dualcast.app.model.HostMode
import com.dualcast.app.model.HostState
import com.dualcast.app.model.TravelLinkState
import com.dualcast.app.net.HostAudioServer
import com.dualcast.app.ui.components.AudioLevelMeter
import com.dualcast.app.ui.components.PulsingDot
import com.dualcast.app.ui.components.StatPill
import com.dualcast.app.ui.components.TravelLinkHostCard
import com.dualcast.app.ui.theme.CinemaColors
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
@Composable
fun HostScreen(
    hostState: HostState,
    travelState: TravelLinkState,
    hostServer: HostAudioServer,
    onBack: () -> Unit,
    onStartMovieHostService: () -> Unit,
    onStopAllHosting: () -> Unit,
    onRequestAppAudioShare: () -> Unit,
    onStartOfflineLink: () -> Unit,
    onStopOfflineLink: () -> Unit,
    onOpenHotspotSettings: () -> Unit
) {
    val context = LocalContext.current
    val isWide = LocalConfiguration.current.screenWidthDp >= 780
    var selectedMode by remember { mutableStateOf(hostState.mode) }
    var isFullscreen by remember { mutableStateOf(false) }
    var roomNameInput by remember(hostState.roomName) { mutableStateOf(hostState.roomName) }

    // Keep local mute ref accessible to audio processor thread
    val localMuteState = remember { mutableStateOf(hostState.muteLocalSpeaker) }
    LaunchedEffect(hostState.muteLocalSpeaker) {
        localMuteState.value = hostState.muteLocalSpeaker
    }

    // Build ExoPlayer wired with our custom ExoAudioTeeProcessor
    val exoPlayer = remember(context) {
        val teeProcessor = ExoAudioTeeProcessor(
            hostServer = hostServer,
            isLocalMuted = { localMuteState.value }
        )
        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                ctx: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(ctx)
                    .setAudioProcessors(arrayOf(teeProcessor))
                    .setEnableFloatOutput(false)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
            }
        }
        ExoPlayer.Builder(context, renderersFactory)
            .build()
            .apply {
                addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        hostServer.setPlaying(isPlaying)
                    }
                })
            }
    }

    // Restore previously loaded movie if returning to screen
    LaunchedEffect(Unit) {
        if (!hostState.isRunning && selectedMode == HostMode.MOVIE_PLAYER) {
            onStartMovieHostService()
        }
        val uriStr = hostState.movieUriString
        if (uriStr != null && exoPlayer.currentMediaItem == null) {
            exoPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(uriStr)))
            exoPlayer.prepare()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            exoPlayer.release()
        }
    }

    val moviePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            val title = queryFileName(context, uri)
            hostServer.setMovieInfo(title, uri.toString())
            hostServer.setMode(HostMode.MOVIE_PLAYER)
            selectedMode = HostMode.MOVIE_PLAYER
            if (!hostState.isRunning) onStartMovieHostService()
            exoPlayer.setMediaItem(MediaItem.fromUri(uri))
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        }
    }

    if (isFullscreen && selectedMode == HostMode.MOVIE_PLAYER) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = true
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    }
                },
                update = { view -> view.player = exoPlayer }
            )
            // Compact floating exit + listener badge
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PulsingDot(CinemaColors.Green, active = hostState.listeners.isNotEmpty(), sizeDp = 8)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "${hostState.listeners.size} phones",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.width(4.dp))
                IconButton(
                    onClick = { isFullscreen = false },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Rounded.FullscreenExit,
                        contentDescription = "Exit fullscreen",
                        tint = Color.White
                    )
                }
            }
        }
        return
    }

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
            IconButton(onClick = {
                exoPlayer.pause()
                onBack()
            }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = CinemaColors.TextPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulsingDot(
                        color = if (hostState.isRunning) CinemaColors.Green else CinemaColors.Amber,
                        active = hostState.isRunning,
                        sizeDp = 9
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (hostState.isRunning) "Hosting · ${hostState.roomName}" else "Host Movie",
                        color = CinemaColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = hostState.statusMessage,
                    color = CinemaColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (hostState.isRunning) {
                OutlinedButton(
                    onClick = {
                        exoPlayer.pause()
                        onStopAllHosting()
                    },
                    border = androidx.compose.foundation.BorderStroke(1.dp, CinemaColors.Red.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CinemaColors.Red)
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Stop", fontSize = 12.sp)
                }
            }
        }

        // Body: side-by-side on OnePlus Pad landscape, stacked on portrait
        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1.25f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ModeSelectorRow(selectedMode) { mode ->
                        selectedMode = mode
                        hostServer.setMode(mode)
                        if (mode == HostMode.APP_AUDIO) exoPlayer.pause()
                    }
                    if (selectedMode == HostMode.MOVIE_PLAYER) {
                        MoviePlayerPanel(
                            hostState = hostState,
                            exoPlayer = exoPlayer,
                            onPickMovie = { moviePicker.launch(arrayOf("video/*", "*/*")) },
                            onToggleFullscreen = { isFullscreen = true },
                            onToggleMuteLocal = { hostServer.setMuteLocalSpeaker(it) },
                            onMasterDelayChange = { hostServer.setMasterDelayMs(it) }
                        )
                    } else {
                        AppAudioSharePanel(
                            hostState = hostState,
                            onStartShare = {
                                exoPlayer.pause()
                                onRequestAppAudioShare()
                            },
                            onStopShare = onStopAllHosting,
                            onMasterDelayChange = { hostServer.setMasterDelayMs(it) }
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(0.9f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    TravelLinkHostCard(
                        travelState = travelState,
                        onStartOfflineLink = onStartOfflineLink,
                        onStopOfflineLink = onStopOfflineLink,
                        onOpenHotspotSettings = onOpenHotspotSettings
                    )
                    ListenersPanel(
                        hostState = hostState,
                        roomNameInput = roomNameInput,
                        onRoomNameChange = {
                            roomNameInput = it
                            hostServer.setRoomName(it)
                        },
                        onPingAll = { hostServer.sendTestToneAll() },
                        onVolumeChange = { id, v -> hostServer.setListenerVolume(id, v) },
                        onDelayChange = { id, d -> hostServer.setListenerExtraDelay(id, d) },
                        onMuteToggle = { id, m -> hostServer.setListenerMuted(id, m) },
                        onTestTone = { id -> hostServer.sendTestTone(id) },
                        onKick = { id -> hostServer.kickListener(id) }
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ModeSelectorRow(selectedMode) { mode ->
                    selectedMode = mode
                    hostServer.setMode(mode)
                    if (mode == HostMode.APP_AUDIO) exoPlayer.pause()
                }
                if (selectedMode == HostMode.MOVIE_PLAYER) {
                    MoviePlayerPanel(
                        hostState = hostState,
                        exoPlayer = exoPlayer,
                        onPickMovie = { moviePicker.launch(arrayOf("video/*", "*/*")) },
                        onToggleFullscreen = { isFullscreen = true },
                        onToggleMuteLocal = { hostServer.setMuteLocalSpeaker(it) },
                        onMasterDelayChange = { hostServer.setMasterDelayMs(it) }
                    )
                } else {
                    AppAudioSharePanel(
                        hostState = hostState,
                        onStartShare = {
                            exoPlayer.pause()
                            onRequestAppAudioShare()
                        },
                        onStopShare = onStopAllHosting,
                        onMasterDelayChange = { hostServer.setMasterDelayMs(it) }
                    )
                }
                TravelLinkHostCard(
                    travelState = travelState,
                    onStartOfflineLink = onStartOfflineLink,
                    onStopOfflineLink = onStopOfflineLink,
                    onOpenHotspotSettings = onOpenHotspotSettings
                )
                ListenersPanel(
                    hostState = hostState,
                    roomNameInput = roomNameInput,
                    onRoomNameChange = {
                        roomNameInput = it
                        hostServer.setRoomName(it)
                    },
                    onPingAll = { hostServer.sendTestToneAll() },
                    onVolumeChange = { id, v -> hostServer.setListenerVolume(id, v) },
                    onDelayChange = { id, d -> hostServer.setListenerExtraDelay(id, d) },
                    onMuteToggle = { id, m -> hostServer.setListenerMuted(id, m) },
                    onTestTone = { id -> hostServer.sendTestTone(id) },
                    onKick = { id -> hostServer.kickListener(id) }
                )
            }
        }
    }
}

@Composable
private fun ModeSelectorRow(selected: HostMode, onSelect: (HostMode) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CinemaColors.Surface)
            .border(1.dp, CinemaColors.Border, RoundedCornerShape(14.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        HostMode.entries.forEach { mode ->
            val active = mode == selected
            val icon = if (mode == HostMode.MOVIE_PLAYER) Icons.Rounded.Movie else Icons.Rounded.Cast
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) CinemaColors.Cyan else Color.Transparent)
                    .clickable { onSelect(mode) }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (active) Color(0xFF042029) else CinemaColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = mode.label,
                    color = if (active) Color(0xFF042029) else CinemaColors.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun MoviePlayerPanel(
    hostState: HostState,
    exoPlayer: ExoPlayer,
    onPickMovie: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onToggleMuteLocal: (Boolean) -> Unit,
    onMasterDelayChange: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(CinemaColors.Surface)
            .border(1.dp, CinemaColors.Border, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Video Area
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black)
                .border(1.dp, CinemaColors.Border, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (hostState.movieUriString != null) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = true
                            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        }
                    },
                    update = { view -> view.player = exoPlayer }
                )
                IconButton(
                    onClick = onToggleFullscreen,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .size(36.dp)
                ) {
                    Icon(
                        Icons.Rounded.Fullscreen,
                        contentDescription = "Fullscreen",
                        tint = Color.White
                    )
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .clickable(onClick = onPickMovie)
                        .padding(20.dp)
                ) {
                    Icon(
                        Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = CinemaColors.Cyan,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Pick a Movie File",
                        color = CinemaColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Supports MP4, MKV, MOV & WebM",
                        color = CinemaColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // File selector + audio level
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = hostState.movieTitle.ifBlank { "No movie selected yet" },
                    color = CinemaColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${hostState.sampleRate / 1000} kHz · ${if (hostState.channelCount == 1) "Mono" else "Stereo"} PCM",
                    color = CinemaColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = onPickMovie,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CinemaColors.Cyan,
                    contentColor = Color(0xFF042029)
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (hostState.movieUriString == null) "Choose" else "Change",
                    fontWeight = FontWeight.Bold
                )
            }
        }

        AudioLevelMeter(level = hostState.levelDb, accent = CinemaColors.Cyan)

        // Mute tablet speakers switch
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CinemaColors.Background)
                .border(1.dp, CinemaColors.Border, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (hostState.muteLocalSpeaker) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = null,
                tint = if (hostState.muteLocalSpeaker) CinemaColors.Cyan else CinemaColors.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Mute Tablet Speakers",
                    color = CinemaColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Silence the OnePlus Tab while headphones get full volume",
                    color = CinemaColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
            Switch(
                checked = hostState.muteLocalSpeaker,
                onCheckedChange = onToggleMuteLocal,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF042029),
                    checkedTrackColor = CinemaColors.Cyan
                )
            )
        }

        MasterDelayCard(hostState.masterDelayMs, onMasterDelayChange)
    }
}

@Composable
private fun AppAudioSharePanel(
    hostState: HostState,
    onStartShare: () -> Unit,
    onStopShare: () -> Unit,
    onMasterDelayChange: (Int) -> Unit
) {
    val active = hostState.isRunning && hostState.mode == HostMode.APP_AUDIO
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(CinemaColors.Surface)
            .border(1.dp, CinemaColors.Border, RoundedCornerShape(18.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (active) CinemaColors.GreenSoft else CinemaColors.CyanSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = if (active) CinemaColors.Green else CinemaColors.Cyan,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = if (active) "Sharing Live App Audio" else "Share Any App's Audio",
                    color = CinemaColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Works with YouTube, VLC, MX Player, Browser, Plex & Jellyfin",
                    color = CinemaColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
        }

        AudioLevelMeter(level = hostState.levelDb, accent = if (active) CinemaColors.Green else CinemaColors.Cyan)

        Button(
            onClick = { if (active) onStopShare() else onStartShare() },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (active) CinemaColors.Red else CinemaColors.Cyan,
                contentColor = Color(0xFF0A0D14)
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(
                if (active) Icons.Rounded.Stop else Icons.Rounded.Cast,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (active) "Stop App Audio Share" else "Start Sharing App Audio",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }

        // Honest DRM limitation callout
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CinemaColors.AmberSoft.copy(alpha = 0.7f))
                .border(1.dp, CinemaColors.Amber.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                Icons.Rounded.Info,
                contentDescription = null,
                tint = CinemaColors.Amber,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Note: DRM apps like Netflix, Prime Video & Disney+ block Android audio capture (they output silence). For downloaded movies, use the Movie Player tab for perfect audio & zero echo. Also lower tablet volume to 0 if needed — note some tablets scale captured volume too.",
                color = CinemaColors.TextPrimary.copy(alpha = 0.9f),
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
        }

        MasterDelayCard(hostState.masterDelayMs, onMasterDelayChange)
    }
}

@Composable
private fun MasterDelayCard(delayMs: Int, onChange: (Int) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CinemaColors.Background)
            .border(1.dp, CinemaColors.Border, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Master Sync Delay (Both Phones)",
                color = CinemaColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "$delayMs ms",
                color = CinemaColors.Cyan,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = delayMs.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = 0f..500f,
            colors = SliderDefaults.colors(
                thumbColor = CinemaColors.Cyan,
                activeTrackColor = CinemaColors.Cyan,
                inactiveTrackColor = CinemaColors.Border
            )
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0, 100, 200, 300).forEach { preset ->
                val selected = kotlin.math.abs(delayMs - preset) < 10
                Text(
                    text = "${preset}ms",
                    color = if (selected) Color(0xFF042029) else CinemaColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) CinemaColors.Cyan else CinemaColors.SurfaceElevated)
                        .clickable { onChange(preset) }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun ListenersPanel(
    hostState: HostState,
    roomNameInput: String,
    onRoomNameChange: (String) -> Unit,
    onPingAll: () -> Unit,
    onVolumeChange: (String, Float) -> Unit,
    onDelayChange: (String, Int) -> Unit,
    onMuteToggle: (String, Boolean) -> Unit,
    onTestTone: (String) -> Unit,
    onKick: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(CinemaColors.Surface)
            .border(1.dp, CinemaColors.Border, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Connected Phones (${hostState.listeners.size})",
                color = CinemaColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            if (hostState.listeners.isNotEmpty()) {
                OutlinedButton(
                    onClick = onPingAll,
                    border = androidx.compose.foundation.BorderStroke(1.dp, CinemaColors.Cyan.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CinemaColors.Cyan)
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Test All", fontSize = 12.sp)
                }
            }
        }

        // Room Info & Wi-Fi IP
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatPill("IP", hostState.hostIp, CinemaColors.Cyan)
            StatPill("Port", hostState.tcpPort.toString())
            if (hostState.totalBitrateMbps > 0f) {
                StatPill("Stream", String.format("%.1f Mbps", hostState.totalBitrateMbps), CinemaColors.Green)
            }
        }

        OutlinedTextField(
            value = roomNameInput,
            onValueChange = onRoomNameChange,
            label = { Text("Room Name (shown on phones)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CinemaColors.Cyan,
                unfocusedBorderColor = CinemaColors.Border,
                focusedLabelColor = CinemaColors.Cyan,
                unfocusedLabelColor = CinemaColors.TextSecondary,
                focusedTextColor = CinemaColors.TextPrimary,
                unfocusedTextColor = CinemaColors.TextPrimary
            )
        )

        if (hostState.listeners.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CinemaColors.Background)
                    .border(1.dp, CinemaColors.Border, RoundedCornerShape(14.dp))
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Rounded.Wifi,
                    contentDescription = null,
                    tint = CinemaColors.Cyan,
                    modifier = Modifier.size(32.dp)
                )
                Text(
                    text = "Waiting for your phones…",
                    color = CinemaColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Open DualCast on your OnePlus phone and Samsung A51, tap \"Listen on Headphones\", and select this room.\n\nNo Wi-Fi router? Turn on Personal Hotspot on this OnePlus Tab and connect both phones to it!",
                    color = CinemaColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
        } else {
            hostState.listeners.forEach { listener ->
                ListenerCard(
                    listener = listener,
                    onVolumeChange = { onVolumeChange(listener.id, it) },
                    onDelayChange = { onDelayChange(listener.id, it) },
                    onMuteToggle = { onMuteToggle(listener.id, !listener.muted) },
                    onTestTone = { onTestTone(listener.id) },
                    onKick = { onKick(listener.id) }
                )
            }
        }
    }
}

@Composable
private fun ListenerCard(
    listener: ConnectedListener,
    onVolumeChange: (Float) -> Unit,
    onDelayChange: (Int) -> Unit,
    onMuteToggle: () -> Unit,
    onTestTone: () -> Unit,
    onKick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CinemaColors.Background)
            .border(1.dp, CinemaColors.Border, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.PhoneAndroid,
                contentDescription = null,
                tint = CinemaColors.Amber,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = listener.deviceName,
                    color = CinemaColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.BluetoothAudio,
                        contentDescription = null,
                        tint = CinemaColors.Cyan,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = listener.headphoneName,
                        color = CinemaColors.Cyan,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onTestTone, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Rounded.NotificationsActive,
                    contentDescription = "Test tone",
                    tint = CinemaColors.Cyan,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onMuteToggle, modifier = Modifier.size(32.dp)) {
                Icon(
                    if (listener.muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = "Mute",
                    tint = if (listener.muted) CinemaColors.Red else CinemaColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onKick, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Remove",
                    tint = CinemaColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatPill("Ping", if (listener.rttMs >= 0) "${listener.rttMs} ms" else "—", CinemaColors.Green)
            StatPill("Buffer", "${listener.bufferMs} ms")
        }

        // Volume slider
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Vol",
                color = CinemaColors.TextSecondary,
                fontSize = 11.sp,
                modifier = Modifier.width(38.dp)
            )
            Slider(
                value = listener.volume,
                onValueChange = onVolumeChange,
                valueRange = 0f..1.5f,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = CinemaColors.Amber,
                    activeTrackColor = CinemaColors.Amber,
                    inactiveTrackColor = CinemaColors.Border
                )
            )
            Text(
                text = "${(listener.volume * 100).roundToInt()}%",
                color = CinemaColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.width(42.dp)
            )
        }

        // Per-headphone sync offset slider
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Sync",
                color = CinemaColors.TextSecondary,
                fontSize = 11.sp,
                modifier = Modifier.width(38.dp)
            )
            Slider(
                value = listener.extraDelayMs.toFloat(),
                onValueChange = { onDelayChange(it.roundToInt()) },
                valueRange = 0f..400f,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = CinemaColors.Cyan,
                    activeTrackColor = CinemaColors.Cyan,
                    inactiveTrackColor = CinemaColors.Border
                )
            )
            Text(
                text = "+${listener.extraDelayMs}ms",
                color = CinemaColors.Cyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.width(48.dp)
            )
        }
    }
}

private fun queryFileName(context: Context, uri: Uri): String {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: "Selected Movie"
    } catch (_: Exception) {
        "Selected Movie"
    }
}
