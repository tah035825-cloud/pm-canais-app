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
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
    onSavePosition: (ChannelEntity, Long) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    var showOverlay by remember { mutableStateOf(true) }
    var showSeekHud by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var currentPosMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    var pendingSeekMs by remember { mutableStateOf<Long?>(null) }
    var seekBump by remember { mutableStateOf(0) }
    var interactionBump by remember { mutableStateOf(0) }
    var retryCount by remember(channel.streamUrl) { mutableStateOf(0) }
    var usingBackupDns by remember(channel.streamUrl) { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var networkNotice by remember { mutableStateOf<String?>(null) }
    var typedDigits by remember { mutableStateOf("") }

    val rootFocus = remember { FocusRequester() }
    val primaryOverlayFocus = remember { FocusRequester() }
    val timelineFocus = remember { FocusRequester() }
    var timelineFocused by remember { mutableStateOf(false) }

    val resizeModes = remember {
        listOf(
            AspectRatioFrameLayout.RESIZE_MODE_FIT to "Ajustar",
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "Zoom",
            AspectRatioFrameLayout.RESIZE_MODE_FILL to "Preencher"
        )
    }
    var resizeModeIndex by remember { mutableStateOf(0) }

    val isVod = channel.contentType != "LIVE"
    val latestChannel by rememberUpdatedState(channel)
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

    fun progressiveSeekStep(repeatCount: Int, baseMs: Long = 15_000L): Long = when {
        repeatCount <= 2 -> baseMs
        repeatCount <= 6 -> 30_000L
        repeatCount <= 12 -> 60_000L
        else -> 120_000L
    }

    fun requestSeek(deltaMs: Long, fromOverlayButton: Boolean = false) {
        if (!isVod) return
        val basePos = pendingSeekMs ?: exoPlayer.currentPosition.coerceAtLeast(0L)
        val maxDur = if (durationMs > 0) durationMs else Long.MAX_VALUE
        val target = (basePos + deltaMs).coerceIn(0L, maxDur)
        pendingSeekMs = target
        currentPosMs = target
        seekBump++
        if (fromOverlayButton || showOverlay) {
            interactionBump++
        } else {
            showSeekHud = true
        }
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
                val dur = exoPlayer.duration
                if (latestIsVod && pos > 5000L) {
                    val toSave = if (dur > 60_000L && pos >= dur - 30_000L) 0L else pos
                    latestOnSavePosition(latestChannel, toSave)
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

    // Esconde mini barra de progresso flutuante após soltar ◄ / ►
    LaunchedEffect(showSeekHud, seekBump) {
        if (showSeekHud) {
            delay(2500)
            if (pendingSeekMs == null) showSeekHud = false
        }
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
        showSeekHud = false
        hasSeekedToSavedPos = false
        pendingResumeAfterRetryMs = null
        pendingSeekMs = null
        retryCount = 0
        interactionBump++
        exoPlayer.setMediaSource(PlayerFactory.buildMediaSource(channel.streamUrl))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    // Gerencia foco entre a raiz (quando barra está fechada) e os botões (quando barra está aberta)
    LaunchedEffect(showOverlay, channel.streamUrl) {
        delay(80)
        if (showOverlay) {
            runCatching { primaryOverlayFocus.requestFocus() }
        } else {
            runCatching { rootFocus.requestFocus() }
        }
    }

    // Esconde a barra de controles após 6s sem interação enquanto reproduz
    LaunchedEffect(showOverlay, interactionBump, seekBump, isPlaying) {
        if (showOverlay && isPlaying && pendingSeekMs == null) {
            delay(6000)
            showOverlay = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                val code = event.nativeKeyEvent.keyCode

                // Digitação direta do número do canal em Ao Vivo (funciona sempre)
                val digit = if (!isVod) digitFromKeyCode(code) else null
                if (digit != null) {
                    if (typedDigits.length < 4) typedDigits += digit
                    return@onPreviewKeyEvent true
                }

                // Teclas dedicadas do controle (funcionam mesmo com a barra aberta)
                when (code) {
                    KeyEvent.KEYCODE_CHANNEL_UP -> {
                        if (!isVod) { onPrevChannel(); return@onPreviewKeyEvent true }
                    }
                    KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                        if (!isVod) { onNextChannel(); return@onPreviewKeyEvent true }
                    }
                    KeyEvent.KEYCODE_LAST_CHANNEL, KeyEvent.KEYCODE_R -> {
                        if (!isVod && hasPreviousChannel) {
                            onReturnToPrevious()
                            return@onPreviewKeyEvent true
                        }
                    }
                    KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        if (isVod) {
                            requestSeek(-progressiveSeekStep(event.nativeKeyEvent.repeatCount, 10_000L), fromOverlayButton = false)
                            return@onPreviewKeyEvent true
                        }
                    }
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        if (isVod) {
                            requestSeek(progressiveSeekStep(event.nativeKeyEvent.repeatCount, 10_000L), fromOverlayButton = false)
                            return@onPreviewKeyEvent true
                        }
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        showOverlay = true
                        interactionBump++
                        return@onPreviewKeyEvent true
                    }
                    KeyEvent.KEYCODE_BACK -> {
                        latestOnBack()
                        return@onPreviewKeyEvent true
                    }
                }

                // QUANDO A BARRA DE BOTÕES ESTÁ ABERTA:
                // Deixa ◄, ►, ▲, ▼ e OK/Enter passarem LIVRES para navegar na linha do tempo e nos botões!
                if (showOverlay) {
                    interactionBump++
                    return@onPreviewKeyEvent false
                }

                // QUANDO A BARRA DE BOTÕES ESTÁ FECHADA:
                when (code) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (isVod) {
                            requestSeek(-progressiveSeekStep(event.nativeKeyEvent.repeatCount, 10_000L), fromOverlayButton = false)
                        } else {
                            showOverlay = true
                            interactionBump++
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (isVod) {
                            requestSeek(progressiveSeekStep(event.nativeKeyEvent.repeatCount, 10_000L), fromOverlayButton = false)
                        } else {
                            showOverlay = true
                            interactionBump++
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        if (!isVod) {
                            onPrevChannel()
                        } else {
                            showSeekHud = false
                            showOverlay = true
                            interactionBump++
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (!isVod) {
                            onNextChannel()
                        } else {
                            showSeekHud = false
                            showOverlay = true
                            interactionBump++
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        showSeekHud = false
                        showOverlay = true
                        interactionBump++
                        true
                    }
                    else -> false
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
                    .padding(horizontal = 48.dp, vertical = 32.dp)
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
                    .padding(top = 28.dp)
                    .background(Color(0xCC07111E), RoundedCornerShape(10.dp))
                    .border(1.dp, Color(0xFF009C3B), RoundedCornerShape(10.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(networkNotice.orEmpty(), color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
        }

        if (isBuffering && errorMessage == null) {
            CircularProgressIndicator(
                color = Color(0xFFFFDF00),
                modifier = Modifier.align(Alignment.Center)
            )
        }

        if (errorMessage != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color(0xEE0A0E17), RoundedCornerShape(14.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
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

        // Mini barra de progresso flutuante ao avançar/voltar com a barra fechada
        AnimatedVisibility(
            visible = showSeekHud && !showOverlay && isVod && durationMs > 0,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xCC0A0E17))
                        )
                    )
                    .padding(horizontal = 48.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "${formatTimeMs(currentPosMs)} / ${formatTimeMs(durationMs)}",
                    color = Color(0xFFFFDF00),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.White.copy(alpha = 0.25f))
                ) {
                    val progress = (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF009C3B))
                    )
                }
                Text(
                    text = "Segure ◄ / ► para avançar ou voltar • Aperte OK para abrir os botões",
                    color = Color(0xFFCBD5E1),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        // Barra completa de controles (zona segura de TV, título em linha própria e foco destacado)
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
                            colors = listOf(Color.Transparent, Color(0xE607111E), Color(0xF507111E))
                        )
                    )
                    .padding(horizontal = 48.dp, vertical = 26.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Linha 1: título + categoria + programa atual (sem cortar nas bordas!)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = channel.name,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subtitle = buildString {
                                append(channel.category)
                                val nowProg = epgPrograms.firstOrNull()
                                if (nowProg != null) {
                                    append("  •  Agora: ")
                                    append(nowProg.title)
                                }
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF00C853),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Linha 2: barra de cronologia (linha do tempo) focável e rápida pelo controle remoto
                    if (isVod && durationMs > 0) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (timelineFocused) {
                                Text(
                                    text = "◄ ► Segure para avançar/voltar rápido na barra  •  OK confirmar  •  ▼ botões",
                                    color = Color(0xFFFFDF00),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(timelineFocus)
                                    .onFocusChanged { timelineFocused = it.isFocused }
                                    .focusProperties { down = primaryOverlayFocus }
                                    .onPreviewKeyEvent { event ->
                                        if (event.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                                        when (event.nativeKeyEvent.keyCode) {
                                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                                requestSeek(-progressiveSeekStep(event.nativeKeyEvent.repeatCount, 15_000L), fromOverlayButton = true)
                                                true
                                            }
                                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                                requestSeek(progressiveSeekStep(event.nativeKeyEvent.repeatCount, 15_000L), fromOverlayButton = true)
                                                true
                                            }
                                            KeyEvent.KEYCODE_DPAD_DOWN -> {
                                                runCatching { primaryOverlayFocus.requestFocus() }
                                                interactionBump++
                                                true
                                            }
                                            KeyEvent.KEYCODE_DPAD_UP -> true
                                            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                                                val target = pendingSeekMs
                                                if (target != null) {
                                                    pendingSeekMs = null
                                                    isBuffering = true
                                                    runCatching { exoPlayer.seekTo(target) }
                                                }
                                                runCatching { primaryOverlayFocus.requestFocus() }
                                                interactionBump++
                                                true
                                            }
                                            else -> false
                                        }
                                    }
                                    .focusable()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (timelineFocused) Color(0xCC1A2E47) else Color.Transparent)
                                    .border(
                                        width = if (timelineFocused) 2.dp else 0.dp,
                                        color = if (timelineFocused) Color(0xFFFFDF00) else Color.Transparent,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .padding(horizontal = if (timelineFocused) 12.dp else 0.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = formatTimeMs(currentPosMs),
                                    color = if (timelineFocused) Color(0xFFFFDF00) else Color.White,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (timelineFocused) FontWeight.Bold else FontWeight.Normal
                                )
                                Slider(
                                    value = currentPosMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                                    onValueChange = { newPos ->
                                        val target = newPos.toLong()
                                        currentPosMs = target
                                        pendingSeekMs = target
                                        seekBump++
                                        interactionBump++
                                    },
                                    valueRange = 0f..durationMs.toFloat(),
                                    colors = SliderDefaults.colors(
                                        thumbColor = Color(0xFFFFDF00),
                                        activeTrackColor = if (timelineFocused) Color(0xFF00E676) else Color(0xFF009C3B),
                                        inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .focusProperties { canFocus = false }
                                )
                                Text(
                                    text = formatTimeMs(durationMs),
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }

                    // Linha 3: todos os botões navegáveis com ◄ / ►, clicáveis com OK, e ▲ sobe para a barra de cronologia
                    val upToTimeline = if (isVod && durationMs > 0) {
                        Modifier.focusProperties { up = timelineFocus }
                    } else {
                        Modifier
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlayerFocusIconButton(
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Voltar",
                                tint = Color.White,
                                modifier = upToTimeline,
                                onClick = onBack
                            )
                            if (isVod) {
                                PlayerFocusIconButton(
                                    icon = Icons.Default.FastRewind,
                                    contentDescription = "Voltar 10s",
                                    tint = Color.White,
                                    modifier = upToTimeline,
                                    onClick = { requestSeek(-10_000L, fromOverlayButton = true) }
                                )
                                PlayerFocusIconButton(
                                    icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "Play/Pause",
                                    tint = Color(0xFFFFDF00),
                                    modifier = Modifier.focusRequester(primaryOverlayFocus).then(upToTimeline),
                                    onClick = {
                                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                        interactionBump++
                                    }
                                )
                                PlayerFocusIconButton(
                                    icon = Icons.Default.FastForward,
                                    contentDescription = "Avançar 10s",
                                    tint = Color.White,
                                    modifier = upToTimeline,
                                    onClick = { requestSeek(10_000L, fromOverlayButton = true) }
                                )
                            } else if (hasPreviousChannel) {
                                PlayerFocusPillButton(
                                    text = "Anterior",
                                    textColor = Color(0xFFFFDF00),
                                    modifier = upToTimeline,
                                    onClick = onReturnToPrevious
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlayerFocusPillButton(
                                text = "Tela: ${resizeModes[resizeModeIndex].second}",
                                modifier = (if (!isVod) Modifier.focusRequester(primaryOverlayFocus) else Modifier).then(upToTimeline),
                                onClick = {
                                    resizeModeIndex = (resizeModeIndex + 1) % resizeModes.size
                                    interactionBump++
                                }
                            )
                            PlayerFocusPillButton(
                                text = "Áudio",
                                modifier = upToTimeline,
                                onClick = {
                                    val audioGroups = exoPlayer.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                                    if (audioGroups.size > 1) {
                                        val currentIdx = audioGroups.indexOfFirst { it.isSelected }
                                        val nextGroup = audioGroups[(currentIdx + 1) % audioGroups.size]
                                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                            .buildUpon()
                                            .setOverrideForType(TrackSelectionOverride(nextGroup.mediaTrackGroup, 0))
                                            .build()
                                    }
                                    interactionBump++
                                }
                            )
                            PlayerFocusPillButton(
                                text = "Legenda",
                                modifier = upToTimeline,
                                onClick = {
                                    val textDisabled = exoPlayer.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                        .buildUpon()
                                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !textDisabled)
                                        .build()
                                    interactionBump++
                                }
                            )
                            PlayerFocusIconButton(
                                icon = if (channel.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "Favorito",
                                tint = if (channel.isFavorite) Color(0xFFFF4D6D) else Color.White,
                                modifier = upToTimeline,
                                onClick = {
                                    onToggleFavorite()
                                    interactionBump++
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerFocusIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .size(44.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(CircleShape)
            .background(if (focused) Color(0xFF1A2E47) else Color.White.copy(alpha = 0.08f))
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = if (focused) Color(0xFFFFDF00) else Color.White.copy(alpha = 0.2f),
                shape = CircleShape
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (focused) Color(0xFFFFDF00) else tint,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun PlayerFocusPillButton(
    text: String,
    modifier: Modifier = Modifier,
    textColor: Color = Color.White,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(24.dp))
            .background(if (focused) Color(0xFF1A2E47) else Color.White.copy(alpha = 0.08f))
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = if (focused) Color(0xFFFFDF00) else Color.White.copy(alpha = 0.28f),
                shape = RoundedCornerShape(24.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (focused) Color(0xFFFFDF00) else textColor,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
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
