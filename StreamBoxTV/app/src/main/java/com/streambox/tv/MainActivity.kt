package com.streambox.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import com.streambox.tv.ui.MainViewModel
import com.streambox.tv.ui.player.VideoPlayerScreen
import com.streambox.tv.ui.theme.StreamBoxTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            StreamBoxTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    StreamBoxRoot(viewModel)
                }
            }
        }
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

    LaunchedEffect(Unit) {
        vm.checkForUpdates(silent = true)
    }

    // Botão Voltar previsível na TV: limpa busca -> volta para Ao Vivo
    BackHandler(enabled = playing == null && (searchQuery.isNotBlank() || section != AppSection.LIVE)) {
        if (searchQuery.isNotBlank()) {
            vm.updateSearch("")
        } else {
            vm.selectSection(AppSection.LIVE)
        }
    }

    if (playing != null) {
        VideoPlayerScreen(
            channel = playing!!,
            epgPrograms = epg,
            bufferMode = bufferMode,
            onBack = { vm.closePlayer() },
            onNextChannel = { vm.playAdjacentChannel(1) },
            onPrevChannel = { vm.playAdjacentChannel(-1) },
            onToggleFavorite = { vm.toggleFavorite(playing!!) }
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
            Text(
                text = "PM Canais",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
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
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                            else Color.Transparent
                        )
                        .border(
                            width = if (isSelected) 1.dp else 0.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { vm.selectSection(item) }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = item.label,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                    )
                }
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
                    configUrl = vm.getRemoteConfigUrl(),
                    isCheckingUpdate = isCheckingUpdate,
                    onToggleParental = { vm.setParentalEnabled(it) },
                    onSavePin = { vm.setParentalPin(it) },
                    onSelectBuffer = { vm.setBufferMode(it) },
                    onSaveConfigUrl = { vm.saveRemoteConfigUrl(it) },
                    onCheckUpdate = { vm.checkForUpdates(silent = false) }
                )
                else -> CatalogScreen(
                    title = section.label,
                    categories = categories,
                    selectedCategory = selectedCategory ?: "Todas",
                    searchQuery = searchQuery,
                    channels = channels,
                    onSelectCategory = { vm.selectCategory(it) },
                    onSearchChange = { vm.updateSearch(it) },
                    onClickChannel = { vm.openChannel(it) }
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

    if (selectedSeries != null) {
        val s = selectedSeries!!
        AlertDialog(
            onDismissRequest = { vm.closeSeriesEpisodes() },
            title = { Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                if (isLoadingEpisodes) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(vertical = 12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Text("Carregando episódios...")
                    }
                } else if (seriesEpisodes.isEmpty()) {
                    Text("Nenhum episódio disponível para esta série.")
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.height(320.dp).fillMaxWidth()
                    ) {
                        items(seriesEpisodes, key = { it.streamId }) { ep ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { vm.playEpisode(ep) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(ep.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.closeSeriesEpisodes() }) {
                    Text("Fechar")
                }
            }
        )
    }

    if (availableUpdate != null) {
        val upd = availableUpdate!!
        AlertDialog(
            onDismissRequest = { vm.dismissUpdateDialog() },
            title = { Text("Atualização disponível (v${upd.latestVersionName})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (upd.changelog.isNotBlank()) {
                        Text(upd.changelog)
                    } else {
                        Text("Uma nova versão do PM Canais está disponível no servidor.")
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

@Composable
fun CatalogScreen(
    title: String,
    categories: List<String>,
    selectedCategory: String,
    searchQuery: String,
    channels: List<ChannelEntity>,
    onSelectCategory: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onClickChannel: (ChannelEntity) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Buscar canal ou filme...") },
                singleLine = true,
                modifier = Modifier.width(280.dp)
            )
        }
        Spacer(Modifier.height(10.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(categories) { cat ->
                FilterChip(
                    selected = cat == selectedCategory,
                    onClick = { onSelectCategory(cat) },
                    label = { Text(cat, maxLines = 1) }
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        if (channels.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Nenhum item encontrado. Adicione uma lista M3U8 ou Xtream Codes em 'Perfis / Listas'.",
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
                    ChannelCard(ch, onClick = { onClickChannel(ch) })
                }
            }
        }
    }
}

@Composable
fun ChannelCard(channel: ChannelEntity, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.06f else 1f,
        label = "card_focus_scale"
    )
    val borderColor = if (isFocused) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.12f)
    val cardBg = if (isFocused) Color(0xFF232838) else MaterialTheme.colorScheme.surfaceVariant

    Column(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { isFocused = it.isFocused }
            .clip(RoundedCornerShape(16.dp))
            .background(cardBg)
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable { onClick() }
            .padding(12.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0B0D14)),
            contentAlignment = Alignment.Center
        ) {
            if (channel.logoUrl.isNotBlank()) {
                AsyncImage(
                    model = channel.logoUrl,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(6.dp)
                )
            } else {
                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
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
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(18.dp)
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
        Text(
            text = channel.category,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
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
    configUrl: String,
    isCheckingUpdate: Boolean,
    onToggleParental: (Boolean) -> Unit,
    onSavePin: (String) -> Unit,
    onSelectBuffer: (String) -> Unit,
    onSaveConfigUrl: (String) -> Unit,
    onCheckUpdate: () -> Unit
) {
    var newPin by remember { mutableStateOf("") }
    var urlInput by remember { mutableStateOf(configUrl) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth(0.75f)) {
        Text("Configurações", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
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
