package com.streambox.tv

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import com.streambox.tv.ui.qr.QrCodeHelper
import com.streambox.tv.ui.qr.QrLoginServer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tv
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.streambox.tv.data.local.ChannelEntity
import com.streambox.tv.data.local.ProfileEntity
import com.streambox.tv.data.local.ProfileType
import com.streambox.tv.ui.AppSection
import com.streambox.tv.ui.DiagnosticResult
import com.streambox.tv.ui.MainViewModel
import com.streambox.tv.ui.SortMode
import com.streambox.tv.ui.player.VideoPlayerScreen
import com.streambox.tv.ui.theme.StreamBoxTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    viewModel.playingChannel.value != null -> viewModel.closePlayer()
                    viewModel.selectedSeries.value != null -> viewModel.closeSeriesEpisodes()
                    viewModel.searchQuery.value.isNotBlank() -> viewModel.updateSearch("")
                    viewModel.selectedSection.value != AppSection.LIVE -> viewModel.selectSection(AppSection.LIVE)
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            }
        })
        setContent {
            StreamBoxTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    StreamBoxRoot(viewModel)
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK) {
            if (event.action == android.view.KeyEvent.ACTION_UP && !event.isCanceled) {
                when {
                    viewModel.playingChannel.value != null -> viewModel.closePlayer()
                    viewModel.selectedSeries.value != null -> viewModel.closeSeriesEpisodes()
                    viewModel.searchQuery.value.isNotBlank() -> viewModel.updateSearch("")
                    viewModel.selectedSection.value != AppSection.LIVE -> viewModel.selectSection(AppSection.LIVE)
                    else -> return super.dispatchKeyEvent(event)
                }
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}

@Composable
fun StreamBoxRoot(vm: MainViewModel) {
    val playing by vm.playingChannel.collectAsState()
    val epg by vm.currentEpg.collectAsState()
    val bufferMode by vm.bufferMode.collectAsState()
    val section by vm.selectedSection.collectAsState()
    val categories by vm.categories.collectAsState()
    val selectedCategory by vm.selectedCategory.collectAsState()
    val channels by vm.channels.collectAsState()
    val profiles by vm.profiles.collectAsState()
    val activeProfile by vm.activeProfile.collectAsState()
    val isSyncing by vm.isSyncing.collectAsState()
    val statusMsg by vm.statusMessage.collectAsState()
    val searchQuery by vm.searchQuery.collectAsState()
    val parentalEnabled by vm.parentalEnabled.collectAsState()
    val pendingAdult by vm.pendingAdultChannel.collectAsState()
    val availableUpdate by vm.availableUpdate.collectAsState()
    val isCheckingUpdate by vm.isCheckingUpdate.collectAsState()
    val selectedSeries by vm.selectedSeries.collectAsState()
    val seriesEpisodes by vm.seriesEpisodes.collectAsState()
    val isLoadingEpisodes by vm.isLoadingEpisodes.collectAsState()
    val sortMode by vm.sortMode.collectAsState()
    val lowMemoryMode by vm.lowMemoryMode.collectAsState()
    val hasPreviousChannel by vm.hasPreviousChannel.collectAsState()
    val diagnosticResult by vm.diagnosticResult.collectAsState()
    val isRunningDiagnostics by vm.isRunningDiagnostics.collectAsState()
    val backupServerUrl by vm.backupServerUrl.collectAsState()

    LaunchedEffect(Unit) {
        vm.checkForUpdates(silent = true)
    }

    // Sincronização automática silenciosa a cada 6 horas
    LaunchedEffect(activeProfile?.id) {
        if (activeProfile != null) {
            while (true) {
                vm.checkAutoSyncIfNeeded()
                delay(15L * 60L * 1000L)
            }
        }
    }

    var initialRedirectDone by remember { mutableStateOf(false) }
    LaunchedEffect(profiles) {
        if (!initialRedirectDone) {
            if (profiles.isEmpty()) {
                vm.selectSection(AppSection.PROFILES)
            } else {
                if (section == AppSection.PROFILES) vm.selectSection(AppSection.LIVE)
                initialRedirectDone = true
            }
        }
    }

    // Botão Voltar previsível na TV: fecha player -> fecha série -> limpa busca -> volta para Ao Vivo
    BackHandler(enabled = playing != null) {
        vm.closePlayer()
    }

    BackHandler(enabled = playing == null && selectedSeries != null) {
        vm.closeSeriesEpisodes()
    }

    BackHandler(enabled = playing == null && selectedSeries == null && (searchQuery.isNotBlank() || section != AppSection.LIVE)) {
        if (searchQuery.isNotBlank()) {
            vm.updateSearch("")
        } else {
            vm.selectSection(AppSection.LIVE)
        }
    }

    val currentPlaying = playing
    if (currentPlaying != null) {
        VideoPlayerScreen(
            channel = currentPlaying,
            epgPrograms = epg,
            bufferMode = bufferMode,
            lowMemoryMode = lowMemoryMode,
            fallbackUrl = vm.getFallbackUrlFor(currentPlaying),
            hasPreviousChannel = hasPreviousChannel,
            onBack = { vm.closePlayer() },
            onNextChannel = { vm.playAdjacentChannel(1) },
            onPrevChannel = { vm.playAdjacentChannel(-1) },
            onReturnToPrevious = { vm.returnToPreviousChannel() },
            onJumpToChannelNumber = { vm.jumpToChannelNumber(it) },
            onToggleFavorite = { vm.toggleFavorite(currentPlaying) },
            onSavePosition = { ch, pos -> vm.savePlaybackPosition(ch, pos) }
        )
        return
    }

    val currentSeries = selectedSeries
    if (currentSeries != null) {
        SeriesDetailScreen(
            series = currentSeries,
            episodes = seriesEpisodes,
            isLoading = isLoadingEpisodes,
            onBack = { vm.closeSeriesEpisodes() },
            onPlayEpisode = { vm.playEpisode(it) }
        )
        return
    }

    Row(modifier = Modifier.fillMaxSize()) {
        // Menu lateral estilo Android TV
        Column(
            modifier = Modifier
                .width(210.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.surface)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .border(
                            width = 3.dp,
                            brush = Brush.sweepGradient(
                                colors = listOf(
                                    Color(0xFF009C3B),
                                    Color(0xFFFFDF00),
                                    Color(0xFF0077FF),
                                    Color(0xFF009C3B)
                                )
                            ),
                            shape = CircleShape
                        )
                        .background(Color(0xFF07111E))
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.pato_logo),
                        contentDescription = "Patoense TV",
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                    )
                }
                Text(
                    text = "PATOENSE TV",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.5.sp,
                    color = Color(0xFFF5F7FA)
                )
            }
            Text(
                text = activeProfile?.name ?: "Sem lista ativa",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(12.dp))

            AppSection.entries.forEach { item ->
                val isSelected = item == section
                val itemIcon = when (item) {
                    AppSection.LIVE -> Icons.Default.LiveTv
                    AppSection.MOVIES -> Icons.Default.Movie
                    AppSection.SERIES -> Icons.Default.Tv
                    AppSection.RECENT -> Icons.Default.History
                    AppSection.FAVORITES -> Icons.Default.Favorite
                    AppSection.PROFILES -> Icons.Default.Person
                    AppSection.SETTINGS -> Icons.Default.Settings
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isSelected) Color.White.copy(alpha = 0.08f)
                            else Color.Transparent
                        )
                        .border(
                            width = if (isSelected) 1.dp else 0.dp,
                            color = if (isSelected) Color.White.copy(alpha = 0.14f) else Color.Transparent,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { vm.selectSection(item) }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF009C3B))
                        )
                    } else {
                        Icon(
                            imageVector = itemIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = item.label,
                        color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            Spacer(Modifier.weight(1f))
            val clockText = remember { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()) }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Icon(
                    Icons.Default.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = clockText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Conteúdo principal
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(20.dp)
        ) {
            if (statusMsg != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(statusMsg.orEmpty(), color = MaterialTheme.colorScheme.onSurface)
                    TextButton(onClick = { vm.clearMessage() }) { Text("OK") }
                }
                Spacer(Modifier.height(10.dp))
            }

            when (section) {
                AppSection.PROFILES -> ProfilesScreen(
                    profiles = profiles,
                    isSyncing = isSyncing,
                    onActivate = { vm.activateProfile(it) },
                    onDelete = { vm.deleteProfile(it) },
                    onAdd = { name, type, url, user, pass, epgUrl ->
                        vm.addAndSyncProfile(name, type, url, user, pass, epgUrl)
                    }
                )
                AppSection.SETTINGS -> SettingsScreen(
                    parentalEnabled = parentalEnabled,
                    bufferMode = bufferMode,
                    lowMemoryMode = lowMemoryMode,
                    configUrl = vm.getRemoteConfigUrl(),
                    backupServerUrl = backupServerUrl,
                    isCheckingUpdate = isCheckingUpdate,
                    diagnosticResult = diagnosticResult,
                    isRunningDiagnostics = isRunningDiagnostics,
                    onToggleParental = { vm.setParentalEnabled(it) },
                    onSavePin = { vm.setParentalPin(it) },
                    onSelectBuffer = { vm.setBufferMode(it) },
                    onToggleLowMemory = { vm.setLowMemoryMode(it) },
                    onSaveConfigUrl = { vm.saveRemoteConfigUrl(it) },
                    onSaveBackupUrl = { vm.saveBackupServerUrl(it) },
                    onClearCache = { vm.clearCacheAndResetPlayer() },
                    onRunDiagnostics = { vm.runDiagnostics() },
                    onCheckUpdate = { vm.checkForUpdates(silent = false) }
                )
                else -> CatalogScreen(
                    title = section.label,
                    section = section,
                    categories = categories,
                    selectedCategory = selectedCategory ?: if (section == AppSection.FAVORITES) "Todos" else "Todas",
                    searchQuery = searchQuery,
                    sortMode = sortMode,
                    lowMemoryMode = lowMemoryMode,
                    channels = channels,
                    isSyncing = isSyncing,
                    onSelectCategory = { vm.selectCategory(it) },
                    onSelectSortMode = { vm.selectSortMode(it) },
                    onSearchChange = { vm.updateSearch(it) },
                    onVoiceUnavailable = { vm.showMessage("Busca por voz não disponível neste aparelho.") },
                    onClickChannel = { vm.openChannel(it) },
                    onRefreshList = { vm.refreshActiveProfile(silent = false) }
                )
            }
        }
    }

    if (pendingAdult != null) {
        ParentalPinDialog(
            onDismiss = { vm.cancelParentalDialog() },
            onConfirm = { pin -> vm.submitParentalPin(pin) }
        )
    }

    val upd = availableUpdate
    if (upd != null) {
        AlertDialog(
            onDismissRequest = { vm.dismissUpdateDialog() },
            title = { Text("Atualização disponível (v${upd.latestVersionName})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (upd.changelog.isNotBlank()) {
                        Text(upd.changelog)
                    } else {
                        Text("Uma nova versão do Patoense TV está disponível no servidor.")
                    }
                    if (upd.forceUpdate) {
                        Text(
                            "Esta atualização é obrigatória para continuar.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { vm.downloadUpdate() }) {
                    Text("Baixar Atualização")
                }
            },
            dismissButton = {
                if (!upd.forceUpdate) {
                    TextButton(onClick = { vm.dismissUpdateDialog() }) {
                        Text("Depois")
                    }
                }
            }
        )
    }
}

private val CARD_YEAR_REGEX = Regex("(20\\d{2}|19\\d{2})")
private val CARD_YEAR_WORD_REGEX = Regex("\\b(20\\d{2}|19\\d{2})\\b")

@Composable
fun CatalogScreen(
    title: String,
    section: AppSection = AppSection.LIVE,
    categories: List<String>,
    selectedCategory: String,
    searchQuery: String,
    sortMode: SortMode = SortMode.RECENT,
    lowMemoryMode: Boolean = false,
    channels: List<ChannelEntity>,
    isSyncing: Boolean = false,
    onSelectCategory: (String) -> Unit,
    onSelectSortMode: (SortMode) -> Unit = {},
    onSearchChange: (String) -> Unit,
    onVoiceUnavailable: () -> Unit = {},
    onClickChannel: (ChannelEntity) -> Unit,
    onRefreshList: () -> Unit = {}
) {
    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull().orEmpty()
            if (spoken.isNotBlank()) onSearchChange(spoken)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        val isSearching = searchQuery.isNotBlank()
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = when {
                    isSearching -> "BUSCA EM TUDO (${channels.size})"
                    section == AppSection.LIVE -> "AO VIVO • CANAIS"
                    else -> title.uppercase()
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onRefreshList, enabled = !isSyncing) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isSyncing) "Atualizando..." else "Atualizar Lista")
                }
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Buscar em tudo...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Fale o nome do canal, filme ou série")
                            }
                            runCatching { voiceLauncher.launch(intent) }
                                .onFailure { onVoiceUnavailable() }
                        }) {
                            Icon(Icons.Default.Mic, contentDescription = "Busca por voz", tint = Color(0xFFFFDF00))
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.width(260.dp)
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isSearching) {
                Text(
                    text = "Pesquisando em todas as categorias (Canais, Filmes e Séries)",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFFFDF00),
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    items(categories) { cat ->
                        val selected = cat == selectedCategory
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSelectCategory(cat) }
                                .padding(vertical = 4.dp, horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = cat,
                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1
                            )
                            if (selected) {
                                Spacer(Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .width(28.dp)
                                        .height(2.dp)
                                        .background(Color(0xFF009C3B), RoundedCornerShape(2.dp))
                                )
                            }
                        }
                    }
                }
            }
            if (section != AppSection.RECENT) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    SortMode.entries.forEach { mode ->
                        FilterChip(
                            selected = sortMode == mode,
                            onClick = { onSelectSortMode(mode) },
                            label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        if (channels.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (isSearching) {
                        "Nenhum canal, filme ou série encontrado para \"${searchQuery.trim()}\"."
                    } else {
                        "Nenhum item encontrado. Adicione uma lista M3U8 ou Xtream Codes em 'Perfis / Listas'."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 180.dp),
                contentPadding = PaddingValues(4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(channels, key = { it.id }) { ch ->
                    ChannelCard(
                        channel = ch,
                        lowMemoryMode = lowMemoryMode,
                        showTypeLabel = isSearching,
                        onClick = { onClickChannel(ch) }
                    )
                }
            }
        }
    }
}

@Composable
fun ChannelCard(
    channel: ChannelEntity,
    lowMemoryMode: Boolean = false,
    showTypeLabel: Boolean = false,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val focusBrush = if (isFocused) {
        Brush.linearGradient(
            colors = listOf(Color(0xFF009C3B), Color(0xFFFFDF00), Color(0xFF0077FF))
        )
    } else {
        Brush.linearGradient(
            colors = listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.12f))
        )
    }
    val cardBg = if (isFocused) Color(0xFF1A2E47) else MaterialTheme.colorScheme.surfaceVariant

    val isPoster = channel.contentType == "MOVIE" || channel.contentType == "SERIES"
    val yearBadge = remember(channel.year, channel.name) {
        CARD_YEAR_REGEX.find(channel.year)?.value
            ?: CARD_YEAR_WORD_REGEX.find(channel.name)?.value
    }

    Column(
        modifier = Modifier
            .onFocusChanged { isFocused = it.isFocused }
            .clip(RoundedCornerShape(16.dp))
            .background(cardBg)
            .border(
                width = if (isFocused) 2.5.dp else 1.dp,
                brush = focusBrush,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable { onClick() }
            .padding(10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isPoster) 210.dp else 92.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0B0D14)),
            contentAlignment = Alignment.Center
        ) {
            if (lowMemoryMode) {
                Icon(
                    imageVector = if (channel.contentType == "MOVIE") Icons.Default.Movie else Icons.Default.Tv,
                    contentDescription = channel.name,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(36.dp)
                )
            } else if (channel.logoUrl.isNotBlank()) {
                val context = androidx.compose.ui.platform.LocalContext.current
                val imgReq = remember(channel.logoUrl, isPoster) {
                    coil.request.ImageRequest.Builder(context)
                        .data(channel.logoUrl)
                        .size(if (isPoster) 260 else 220, if (isPoster) 360 else 140)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = imgReq,
                    contentDescription = channel.name,
                    contentScale = if (isPoster) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().let { if (isPoster) it else it.padding(6.dp) }
                )
            } else {
                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            if (isPoster && yearBadge != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xCC07111E))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(yearBadge, color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
            if (channel.isFavorite) {
                Icon(
                    Icons.Default.Favorite,
                    contentDescription = "Favorito",
                    tint = Color(0xFFFF4D6D),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp)
                )
            }
            if (channel.isAdult) {
                Icon(
                    Icons.Default.Lock,
                    contentDescription = "Adulto",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).size(18.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = channel.name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isPoster && channel.rating.isNotBlank()) {
                Text(
                    text = "★ ${channel.rating}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFFDF00),
                    fontWeight = FontWeight.Bold
                )
            }
            val categoryLabel = if (showTypeLabel) {
                val typePrefix = when (channel.contentType) {
                    "LIVE" -> "Ao Vivo"
                    "MOVIE" -> "Filme"
                    "SERIES" -> "Série"
                    else -> ""
                }
                if (typePrefix.isNotEmpty()) "$typePrefix • ${channel.category}" else channel.category
            } else {
                channel.category
            }
            Text(
                text = categoryLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ProfilesScreen(
    profiles: List<ProfileEntity>,
    isSyncing: Boolean,
    onActivate: (ProfileEntity) -> Unit,
    onDelete: (ProfileEntity) -> Unit,
    onAdd: (String, ProfileType, String, String, String, String) -> Unit
) {
    var mode by remember { mutableStateOf(ProfileType.XTREAM_CODES) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var epg by remember { mutableStateOf("") }

    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Adicionar Nova Lista", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = mode == ProfileType.XTREAM_CODES,
                    onClick = { mode = ProfileType.XTREAM_CODES },
                    label = { Text("Xtream Codes") }
                )
                FilterChip(
                    selected = mode == ProfileType.M3U_URL,
                    onClick = { mode = ProfileType.M3U_URL },
                    label = { Text("Lista M3U8 (URL)") }
                )
            }
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nome do Perfil") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text(if (mode == ProfileType.XTREAM_CODES) "URL do Servidor (ex: http://servidor:8080)" else "URL da Lista M3U8") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            if (mode == ProfileType.XTREAM_CODES) {
                OutlinedTextField(value = user, onValueChange = { user = it }, label = { Text("Usuário") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text("Senha") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
            OutlinedTextField(value = epg, onValueChange = { epg = it }, label = { Text("URL EPG XMLTV (opcional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = {
                    if (url.isNotBlank()) onAdd(name, mode, url, user, pass, epg)
                },
                enabled = !isSyncing
            ) {
                if (isSyncing) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Sincronizando...")
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Salvar e Carregar Lista")
                }
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val qrServer = remember {
                QrLoginServer { payload ->
                    onAdd(
                        payload.name,
                        if (payload.isM3u) ProfileType.M3U_URL else ProfileType.XTREAM_CODES,
                        payload.url,
                        payload.username,
                        payload.password,
                        ""
                    )
                }
            }
            DisposableEffect(Unit) {
                qrServer.start()
                onDispose { qrServer.stop() }
            }
            val qrUrl = remember { qrServer.getLoginUrl() }
            val qrBitmap = remember(qrUrl) { qrUrl?.let { QrCodeHelper.generate(it, 260) } }

            if (qrUrl != null && qrBitmap != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "QR Code de Login",
                        modifier = Modifier
                            .size(110.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White)
                            .padding(6.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Login Rápido pelo Celular", fontWeight = FontWeight.Bold)
                        Text(
                            "Aponte a câmera do celular para o QR Code (no mesmo Wi-Fi) e envie seu usuário e senha direto para a TV.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            qrUrl,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Text("Perfis Salvos", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(profiles, key = { it.id }) { p ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.name, fontWeight = FontWeight.Bold)
                            Text(
                                "${if (p.type == ProfileType.XTREAM_CODES.name) "Xtream Codes" else "M3U8"} • ${p.serverUrl}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (!p.isActive) {
                                OutlinedButton(onClick = { onActivate(p) }) { Text("Usar") }
                            } else {
                                Text("Ativo", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 8.dp))
                            }
                            TextButton(onClick = { onDelete(p) }) { Text("Excluir", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    parentalEnabled: Boolean,
    bufferMode: String,
    lowMemoryMode: Boolean = false,
    configUrl: String,
    backupServerUrl: String = "",
    isCheckingUpdate: Boolean,
    diagnosticResult: DiagnosticResult? = null,
    isRunningDiagnostics: Boolean = false,
    onToggleParental: (Boolean) -> Unit,
    onSavePin: (String) -> Unit,
    onSelectBuffer: (String) -> Unit,
    onToggleLowMemory: (Boolean) -> Unit = {},
    onSaveConfigUrl: (String) -> Unit,
    onSaveBackupUrl: (String) -> Unit = {},
    onClearCache: () -> Unit = {},
    onRunDiagnostics: () -> Unit = {},
    onCheckUpdate: () -> Unit
) {
    var newPin by remember { mutableStateOf("") }
    var urlInput by remember(configUrl) { mutableStateOf(configUrl) }
    var backupUrlInput by remember(backupServerUrl) { mutableStateOf(backupServerUrl) }

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth(0.82f)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp)
    ) {
        Text("Configurações", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Controle Parental (+18)", fontWeight = FontWeight.Bold)
                Text("Exige PIN de 4 dígitos para abrir conteúdo adulto (padrão: 0000)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = parentalEnabled, onCheckedChange = onToggleParental)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newPin,
                onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) newPin = it },
                label = { Text("Novo PIN (4 dígitos)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true
            )
            Button(onClick = { onSavePin(newPin); newPin = "" }, enabled = newPin.length == 4) {
                Text("Salvar PIN")
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Perfil de Buffer do Player", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "LOW_LATENCY" to "Zapping Rápido",
                    "NORMAL" to "Equilibrado",
                    "STABLE" to "Anti-Travamento"
                ).forEach { (key, label) ->
                    FilterChip(selected = bufferMode == key, onClick = { onSelectBuffer(key) }, label = { Text(label) })
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Economia de Memória (TVs fracas)", fontWeight = FontWeight.Bold)
                Text("Desativa capas e reduz o buffer do player para rodar mais leve em TV Box e TVs antigas.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = lowMemoryMode, onCheckedChange = onToggleLowMemory)
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Servidor Reserva (DNS Secundário)", fontWeight = FontWeight.Bold)
            Text(
                "Opcional: usado automaticamente se o servidor principal cair ou falhar na conexão.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = backupUrlInput,
                onValueChange = { backupUrlInput = it },
                label = { Text("Ex: http://dns-reserva.com") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(onClick = { onSaveBackupUrl(backupUrlInput) }) {
                Text("Salvar DNS reserva")
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Manutenção", fontWeight = FontWeight.Bold)
            Text(
                "Sincronização automática ativa: sua lista atualiza sozinha a cada 6 horas.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onClearCache) {
                    Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Limpar cache / Reiniciar player")
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Diagnóstico de Conexão", fontWeight = FontWeight.Bold)
                    Text("Mostra versão, rede (Wi-Fi/cabo), ping do servidor e velocidade.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(onClick = onRunDiagnostics, enabled = !isRunningDiagnostics) {
                    if (isRunningDiagnostics) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Testando...")
                    } else {
                        Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Testar Conexão")
                    }
                }
            }
            if (diagnosticResult != null) {
                val pingLabel = diagnosticResult.pingMs?.let { "${it} ms" } ?: "—"
                val speedLabel = diagnosticResult.downloadMbps?.let { String.format(Locale.US, "%.2f Mbps", it) } ?: "—"
                Text("Versão: ${diagnosticResult.appVersion}", style = MaterialTheme.typography.bodySmall)
                Text("Rede: ${diagnosticResult.networkType}", style = MaterialTheme.typography.bodySmall)
                Text("Servidor: ${diagnosticResult.serverUrl}", style = MaterialTheme.typography.bodySmall)
                Text("Ping: $pingLabel  •  Velocidade: $speedLabel", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = Color(0xFFFFDF00))
                Text("Status: ${diagnosticResult.statusText}", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Atualização Remota do Servidor", fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                label = { Text("URL do config.json no seu servidor") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { onSaveConfigUrl(urlInput) }) {
                    Text("Salvar URL")
                }
                Button(onClick = onCheckUpdate, enabled = !isCheckingUpdate) {
                    if (isCheckingUpdate) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Verificando...")
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Verificar Atualização")
                    }
                }
            }
        }
    }
}

@Composable
fun ParentalPinDialog(onDismiss: () -> Unit, onConfirm: (String) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Conteúdo Bloqueado") },
        text = {
            Column {
                Text("Digite o PIN de 4 dígitos para liberar este canal.")
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = {
                        if (it.length <= 4 && it.all(Char::isDigit)) {
                            pin = it
                            wrong = false
                        }
                    },
                    isError = wrong,
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
                if (wrong) {
                    Text("PIN incorreto.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (!onConfirm(pin)) wrong = true
            }) { Text("Desbloquear") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
fun SeriesDetailScreen(
    series: ChannelEntity,
    episodes: List<ChannelEntity>,
    isLoading: Boolean,
    onBack: () -> Unit,
    onPlayEpisode: (ChannelEntity) -> Unit
) {
    BackHandler { onBack() }

    val seasons = remember(episodes) {
        episodes.map { ep ->
            val match = Regex("^T(\\d+)E").find(ep.name)
            match?.groupValues?.get(1) ?: "1"
        }.distinct()
    }
    var selectedSeason by remember(seasons) { mutableStateOf(seasons.firstOrNull() ?: "1") }
    val filteredEpisodes = remember(episodes, selectedSeason) {
        episodes.filter { it.name.startsWith("T${selectedSeason}E") }
            .ifEmpty { episodes }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0D1E33), Color(0xFF07111E))
                )
            )
            .padding(28.dp)
    ) {
        // Hero estilo Netflix: capa + título + sinopse + botão Assistir
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(150.dp)
                    .height(210.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF152740))
                    .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (series.logoUrl.isNotBlank()) {
                    AsyncImage(
                        model = series.logoUrl,
                        contentDescription = series.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Default.Tv, contentDescription = null, tint = Color.White, modifier = Modifier.size(48.dp))
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = series.name,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(series.category, color = Color(0xFF009C3B), fontWeight = FontWeight.SemiBold)
                    if (series.year.isNotBlank()) Text("• ${series.year}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (series.rating.isNotBlank()) Text("• ★ ${series.rating}", color = Color(0xFFFFDF00))
                }
                if (series.plot.isNotBlank()) {
                    Text(
                        text = series.plot,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFCBD5E1),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val firstEp = filteredEpisodes.firstOrNull()
                    if (firstEp != null) {
                        Button(onClick = { onPlayEpisode(firstEp) }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Assistir T${selectedSeason}E01")
                        }
                    }
                    OutlinedButton(onClick = onBack) {
                        Text("Voltar")
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        // Seletor de Temporadas
        if (seasons.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(seasons) { s ->
                    val active = s == selectedSeason
                    FilterChip(
                        selected = active,
                        onClick = { selectedSeason = s },
                        label = { Text("Temporada $s") }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        // Lista de Episódios estilo Netflix
        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(color = Color(0xFF009C3B))
                    Text("Carregando episódios...")
                }
            }
        } else if (filteredEpisodes.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Nenhum episódio disponível para esta série.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            val firstEpFocus = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(series.streamId, selectedSeason) {
                runCatching { firstEpFocus.requestFocus() }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(filteredEpisodes.size, key = { filteredEpisodes[it].streamId }) { index ->
                    val ep = filteredEpisodes[index]
                    var focused by remember { mutableStateOf(false) }
                    val scale by animateFloatAsState(if (focused) 1.02f else 1f, label = "ep_scale")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (index == 0) Modifier.focusRequester(firstEpFocus) else Modifier)
                            .graphicsLayer { scaleX = scale; scaleY = scale }
                            .onFocusChanged { focused = it.isFocused }
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (focused) Color(0xFF1A2E47) else Color(0xFF111D2E))
                            .border(
                                width = if (focused) 2.dp else 1.dp,
                                color = if (focused) Color(0xFF009C3B) else Color.White.copy(alpha = 0.08f),
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { onPlayEpisode(ep) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(110.dp)
                                .height(64.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF07111E)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = if (focused) Color(0xFFFFDF00) else Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ep.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val savedSec = ep.lastPositionMs / 1000L
                            val epSubtitle = if (savedSec > 5L) {
                                val h = savedSec / 3600L
                                val m = (savedSec % 3600L) / 60L
                                val s = savedSec % 60L
                                val formatted = if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
                                    else String.format(Locale.US, "%02d:%02d", m, s)
                                "Continuar de $formatted • Toque OK para reproduzir"
                            } else {
                                "Toque OK no controle para reproduzir"
                            }
                            Text(
                                text = epSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (savedSec > 5L) Color(0xFFFFDF00) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
