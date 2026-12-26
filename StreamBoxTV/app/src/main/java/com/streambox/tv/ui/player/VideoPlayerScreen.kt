package com.streambox.tv.ui.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.streambox.tv.data.local.ChannelEntity
import com.streambox.tv.data.local.EpgProgramEntity
import com.streambox.tv.player.PlayerFactory
import kotlinx.coroutines.delay

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    channel: ChannelEntity,
    epgPrograms: List<EpgProgramEntity>,
    bufferMode: String,
    lowMemoryMode: Boolean = false,
    fallbackUrl: String? = null,
    hasPreviousChannel: Boolean = false,
    onBack: () -> Unit,
    onNextChannel: () -> Unit,
    onPrevChannel: () -> Unit,
    onReturnToPrevious: () -> Unit = {},
    onJumpToChannelNumber: (Int) -> Unit = {},
    onToggleFavorite: () -> Unit,
    onSavePosition: (Long, Long) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    var showOverlay by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var currentPosMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    var pendingSeekMs by remember { mutableStateOf<Long?>(null) }
    var seekBump by remember { mutableStateOf(0) }
    var retryCount by remember(channel.streamUrl) { mutableStateOf(0) }
    var usingBackupDns by remember(channel.streamUrl) { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var networkNotice by remember { mutableStateOf<String?>(null) }
    var typedDigits by remember { mutableStateOf("") }

    val resizeModes = remember {
        listOf(
            AspectRatioFrameLayout.RESIZE_MODE_FIT to "Ajustar",
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "Zoom",
            AspectRatioFrameLayout.RESIZE_MODE_FILL to "Preencher"
        )
    }
    var resizeModeIndex by remember { mutableStateOf(0) }

    val isVod = channel.contentType != "LIVE"
    val latestChannelId by rememberUpdatedState(channel.id)
    val latestStreamUrl by rememberUpdatedState(channel.streamUrl)
    val latestFallbackUrl by rememberUpdatedState(fallbackUrl)
    val latestSavedPos by rememberUpdatedState(channel.lastPositionMs)
    val latestIsVod by rememberUpdatedState(isVod)
    val latestOnSavePosition by rememberUpdatedState(onSavePosition)
    val latestOnBack by rememberUpdatedState(onBack)
    val latestOnJump by rememberUpdatedState(onJumpToChannelNumber)

    val exoPlayer = remember(bufferMode, lowMemoryMode) {
        PlayerFactory.create(context, bufferMode, lowMemoryMode)
    }

    var hasSeekedToSavedPos by remember(channel.streamUrl) { mutableStateOf(false) }
    var pendingResumeAfterRetryMs by remember(channel.streamUrl) { mutableStateOf<Long?>(null) }

    fun requestSeek(deltaMs: Long) {
        if (!isVod) return
        val basePos = pendingSeekMs ?: exoPlayer.currentPosition.coerceAtLeast(0L)
        val maxDur = if (durationMs > 0) durationMs else Long.MAX_VALUE
        val target = (basePos + deltaMs).coerceIn(0L, maxDur)
        pendingSeekMs = target
        currentPosMs = target
        seekBump++
        showOverlay = true
    }

    fun digitFromKeyCode(keyCode: Int): String? = when (keyCode) {
        KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> "0"
        KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> "1"
        KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> "2"
        KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_NUMPAD_3 -> "3"
        KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_NUMPAD_4 -> "4"
        KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_NUMPAD_5 -> "5"
        KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_NUMPAD_6 -> "6"
        KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_NUMPAD_7 -> "7"
        KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_NUMPAD_8 -> "8"
        KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_NUMPAD_9 -> "9"
        else -> null
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    retryCount = 0
                    errorMessage = null
                    networkNotice = null
                    if (exoPlayer.duration > 0) durationMs = exoPlayer.duration
                    val retryTarget = pendingResumeAfterRetryMs
                    if (retryTarget != null) {
                        pendingResumeAfterRetryMs = null
                        val dur = exoPlayer.duration
                        if (dur <= 0 || retryTarget < dur - 5_000L) {
                            exoPlayer.seekTo(retryTarget)
                        }
                    } else if (!hasSeekedToSavedPos && latestIsVod && latestSavedPos > 5000L) {
                        hasSeekedToSavedPos = true
                        val dur = exoPlayer.duration
                        if (dur <= 0 || latestSavedPos < dur - 10_000L) {
                            exoPlayer.seekTo(latestSavedPos)
                        }
                    }
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                val backup = latestFallbackUrl
                if (retryCount < 3) {
                    retryCount++
                    isBuffering = true
                    errorMessage = null
                    val resumeAt = currentPosMs.coerceAtLeast(0L)
                    pendingResumeAfterRetryMs = if (latestIsVod && resumeAt > 5000L) resumeAt else null

                    val targetUrl = if (retryCount >= 2 && !backup.isNullOrBlank()) {
                        usingBackupDns = true
                        networkNotice = "Usando servidor reserva..."
                        backup
                    } else {
                        latestStreamUrl
                    }

                    runCatching {
                        exoPlayer.setMediaSource(PlayerFactory.buildMediaSource(targetUrl))
                        exoPlayer.prepare()
                        exoPlayer.playWhenReady = true
                    }
                } else {
                    isBuffering = false
                    errorMessage = PlayerFactory.friendlyError(error)
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            runCatching {
                val pos = exoPlayer.currentPosition
                if (latestIsVod && pos > 5000L) {
                    latestOnSavePosition(latestChannelId, pos)
                }
            }
            runCatching {
                exoPlayer.removeListener(listener)
                exoPlayer.release()
            }
        }
    }

    // Reconexão silenciosa automática quando o Wi-Fi cai e volta
    DisposableEffect(context, exoPlayer) {
        val mainHandler = Handler(Looper.getMainLooper())
        val cm = runCatching { context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager }.getOrNull()
        var lostNetwork = false
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) {
                lostNetwork = true
                mainHandler.post {
                    networkNotice = "Conexão perdida. Aguardando retorno..."
                }
            }

            override fun onAvailable(network: Network) {
                if (lostNetwork) {
                    lostNetwork = false
                    mainHandler.post {
                        networkNotice = "Conexão restabelecida. Retomando..."
                        errorMessage = null
                        isBuffering = true
                        retryCount = 0
                        val targetUrl = if (usingBackupDns && !latestFallbackUrl.isNullOrBlank()) {
                            latestFallbackUrl ?: latestStreamUrl
                        } else {
                            latestStreamUrl
                        }
                        if (latestIsVod && currentPosMs > 5000L) {
                            pendingResumeAfterRetryMs = currentPosMs
                        }
                        runCatching {
                            exoPlayer.setMediaSource(PlayerFactory.buildMediaSource(targetUrl))
                            exoPlayer.prepare()
                            exoPlayer.playWhenReady = true
                        }
                    }
                }
            }
        }
        if (cm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { cm.registerDefaultNetworkCallback(callback) }
        }
        onDispose {
            if (cm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }

    // Debounce de seek: evita abrir dezenas de conexões simultâneas quando o usuário segura ◄ / ►
    LaunchedEffect(pendingSeekMs, seekBump) {
        val target = pendingSeekMs ?: return@LaunchedEffect
        delay(400)
        isBuffering = true
        runCatching { exoPlayer.seekTo(target) }
        pendingSeekMs = null
    }

    // Salto direto ao digitar número do canal (ex: 15) no controle remoto
    LaunchedEffect(typedDigits) {
        if (typedDigits.isNotEmpty() && !isVod) {
            delay(1500)
            val number = typedDigits.toIntOrNull()
            typedDigits = ""
            if (number != null && number > 0) {
                latestOnJump(number)
            }
        }
    }

    LaunchedEffect(exoPlayer, isVod) {
        while (true) {
            if (isVod && pendingSeekMs == null) {
                currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                if (exoPlayer.duration > 0) durationMs = exoPlayer.duration
            }
            delay(500)
        }
    }

    BackHandler(enabled = true) {
        latestOnBack()
    }

    LaunchedEffect(channel.streamUrl) {
        errorMessage = null
        networkNotice = null
        usingBackupDns = false
        isBuffering = true
        showOverlay = true
        hasSeekedToSavedPos = false
        pendingResumeAfterRetryMs = null
        pendingSeekMs = null
        retryCount = 0
        exoPlayer.setMediaSource(PlayerFactory.buildMediaSource(channel.streamUrl))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    LaunchedEffect(showOverlay, seekBump, isPlaying) {
        if (showOverlay && isPlaying && pendingSeekMs == null) {
            delay(5000)
            showOverlay = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                    val code = event.nativeKeyEvent.keyCode
                    val digit = if (!isVod) digitFromKeyCode(code) else null
                    if (digit != null) {
                        if (typedDigits.length < 4) typedDigits += digit
                        return@onPreviewKeyEvent true
                    }

                    when (code) {
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> {
                            if (!isVod) onPrevChannel()
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                            if (!isVod) onNextChannel()
                            true
                        }
                        KeyEvent.KEYCODE_LAST_CHANNEL, KeyEvent.KEYCODE_R -> {
                            if (!isVod && hasPreviousChannel) {
                                onReturnToPrevious()
                                true
                            } else false
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> {
                            if (isVod) {
                                requestSeek(-10_000L)
                                true
                            } else false
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                            if (isVod) {
                                requestSeek(10_000L)
                                true
                            } else false
                        }
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> {
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            showOverlay = true
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                            if (isVod && !showOverlay) {
                                showOverlay = true
                            } else if (isVod) {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            } else {
                                showOverlay = !showOverlay
                            }
                            true
                        }
                        KeyEvent.KEYCODE_BACK -> {
                            latestOnBack()
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                    resizeMode = resizeModes[resizeModeIndex].first
                    player = exoPlayer
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                view.resizeMode = resizeModes[resizeModeIndex].first
            },
            modifier = Modifier.fillMaxSize()
        )

        if (typedDigits.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(28.dp)
                    .background(Color(0xDD07111E), RoundedCornerShape(12.dp))
                    .border(2.dp, Color(0xFFFFDF00), RoundedCornerShape(12.dp))
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "Canal: $typedDigits",
                    color = Color(0xFFFFDF00),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (networkNotice != null && errorMessage == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp)
                    .background(Color(0xCC07111E), RoundedCornerShape(10.dp))
                    .border(1.dp, Color(0xFF009C3B), RoundedCornerShape(10.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(networkNotice.orEmpty(), color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
        }

        if (isBuffering && errorMessage == null) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        if (errorMessage != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color(0xCC0A0E17), RoundedCornerShape(12.dp))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(errorMessage.orEmpty(), color = Color.White, style = MaterialTheme.typography.titleMedium)
                Button(onClick = {
                    errorMessage = null
                    networkNotice = null
                    usingBackupDns = false
                    isBuffering = true
                    retryCount = 0
                    pendingResumeAfterRetryMs = if (isVod && currentPosMs > 5000L) currentPosMs else null
                    runCatching {
                        exoPlayer.setMediaSource(PlayerFactory.buildMediaSource(channel.streamUrl))
                        exoPlayer.prepare()
                        exoPlayer.playWhenReady = true
                    }
                }) {
                    Text("Tentar novamente")
                }
                Text(
                    "Ou aperte Voltar no controle para sair.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        AnimatedVisibility(
            visible = showOverlay,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xE60A0E17))
                        )
                    )
                    .padding(horizontal = 32.dp, vertical = 20.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isVod && durationMs > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(formatTimeMs(currentPosMs), color = Color.White, style = MaterialTheme.typography.bodySmall)
                            Slider(
                                value = currentPosMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                                onValueChange = { newPos ->
                                    val target = newPos.toLong()
                                    currentPosMs = target
                                    pendingSeekMs = target
                                    seekBump++
                                },
                                valueRange = 0f..durationMs.toFloat(),
                                colors = SliderDefaults.colors(
                                    thumbColor = Color(0xFFFFDF00),
                                    activeTrackColor = Color(0xFF009C3B),
                                    inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Text(formatTimeMs(durationMs), color = Color.White, style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            IconButton(onClick = onBack) {
                                Icon(Icons.Default.ArrowBack, contentDescription = "Voltar", tint = Color.White)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = channel.name,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = channel.category,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                val nowProg = epgPrograms.firstOrNull()
                                if (nowProg != null) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Agora: ${nowProg.title}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFCBD5E1)
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (isVod) {
                                IconButton(onClick = { requestSeek(-10_000L) }) {
                                    Icon(Icons.Default.FastRewind, contentDescription = "Voltar 10s", tint = Color.White)
                                }
                                IconButton(onClick = {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                }) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = "Play/Pause",
                                        tint = Color(0xFFFFDF00)
                                    )
                                }
                                IconButton(onClick = { requestSeek(10_000L) }) {
                                    Icon(Icons.Default.FastForward, contentDescription = "Avançar 10s", tint = Color.White)
                                }
                            } else if (hasPreviousChannel) {
                                OutlinedButton(onClick = onReturnToPrevious) {
                                    Text("Anterior", color = Color(0xFFFFDF00))
                                }
                            }
                            OutlinedButton(onClick = {
                                resizeModeIndex = (resizeModeIndex + 1) % resizeModes.size
                                seekBump++
                            }) {
                                Text("Tela: ${resizeModes[resizeModeIndex].second}", color = Color.White)
                            }
                            OutlinedButton(onClick = {
                                val audioGroups = exoPlayer.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                                if (audioGroups.size > 1) {
                                    val currentIdx = audioGroups.indexOfFirst { it.isSelected }
                                    val nextGroup = audioGroups[(currentIdx + 1) % audioGroups.size]
                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                        .buildUpon()
                                        .setOverrideForType(TrackSelectionOverride(nextGroup.mediaTrackGroup, 0))
                                        .build()
                                }
                            }) {
                                Text("Áudio", color = Color.White)
                            }
                            OutlinedButton(onClick = {
                                val textDisabled = exoPlayer.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !textDisabled)
                                    .build()
                            }) {
                                Text("Legenda", color = Color.White)
                            }
                            IconButton(onClick = onToggleFavorite) {
                                Icon(
                                    imageVector = if (channel.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = "Favorito",
                                    tint = if (channel.isFavorite) Color(0xFFFF4D6D) else Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0L)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, s)
    else String.format("%02d:%02d", m, s)
}
