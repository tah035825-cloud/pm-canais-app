package com.streambox.tv.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.Coil
import com.streambox.tv.StreamBoxApp
import com.streambox.tv.data.local.ChannelEntity
import com.streambox.tv.data.local.ContentType
import com.streambox.tv.data.local.EpgProgramEntity
import com.streambox.tv.data.local.ParentalPreferences
import com.streambox.tv.data.local.ProfileEntity
import com.streambox.tv.data.local.ProfileType
import com.streambox.tv.data.remote.NetworkClient
import com.streambox.tv.data.remote.RemoteAppConfig
import com.streambox.tv.data.remote.RemoteConfigManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

enum class AppSection(val label: String) {
    LIVE("Ao Vivo"),
    MOVIES("Filmes"),
    SERIES("Séries"),
    RECENT("Vistos por último"),
    FAVORITES("Favoritos"),
    PROFILES("Perfis / Listas"),
    SETTINGS("Configurações")
}

enum class SortMode(val label: String) {
    RECENT("Mais recentes"),
    NAME_ASC("A–Z"),
    RATING("Melhor nota")
}

data class DiagnosticResult(
    val appVersion: String,
    val networkType: String,
    val serverUrl: String,
    val pingMs: Long?,
    val downloadMbps: Double?,
    val statusText: String
)

private data class ChannelQueryKey(
    val profile: ProfileEntity?,
    val section: AppSection,
    val category: String?,
    val query: String,
    val sortMode: SortMode
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StreamBoxApp
    private val repo = app.repository
    val parentalPrefs = app.parentalPrefs

    val profiles: StateFlow<List<ProfileEntity>> = repo.profilesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _selectedSection = MutableStateFlow(AppSection.LIVE)
    val selectedSection: StateFlow<AppSection> = _selectedSection.asStateFlow()

    private val _selectedCategory = MutableStateFlow<String?>(null)
    val selectedCategory: StateFlow<String?> = _selectedCategory.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sortMode = MutableStateFlow(
        runCatching { SortMode.valueOf(parentalPrefs.getSortMode()) }.getOrDefault(SortMode.RECENT)
    )
    val sortMode: StateFlow<SortMode> = _sortMode.asStateFlow()

    private val _playingChannel = MutableStateFlow<ChannelEntity?>(null)
    val playingChannel: StateFlow<ChannelEntity?> = _playingChannel.asStateFlow()

    private var previousChannel: ChannelEntity? = null
    private val _hasPreviousChannel = MutableStateFlow(false)
    val hasPreviousChannel: StateFlow<Boolean> = _hasPreviousChannel.asStateFlow()

    private val _currentEpg = MutableStateFlow<List<EpgProgramEntity>>(emptyList())
    val currentEpg: StateFlow<List<EpgProgramEntity>> = _currentEpg.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _parentalEnabled = MutableStateFlow(parentalPrefs.isEnabled())
    val parentalEnabled: StateFlow<Boolean> = _parentalEnabled.asStateFlow()

    private val _bufferMode = MutableStateFlow(parentalPrefs.getBufferMode())
    val bufferMode: StateFlow<String> = _bufferMode.asStateFlow()

    private val _lowMemoryMode = MutableStateFlow(parentalPrefs.isLowMemoryMode())
    val lowMemoryMode: StateFlow<Boolean> = _lowMemoryMode.asStateFlow()

    private val _pendingAdultChannel = MutableStateFlow<ChannelEntity?>(null)
    val pendingAdultChannel: StateFlow<ChannelEntity?> = _pendingAdultChannel.asStateFlow()

    private val _diagnosticResult = MutableStateFlow<DiagnosticResult?>(null)
    val diagnosticResult: StateFlow<DiagnosticResult?> = _diagnosticResult.asStateFlow()

    private val _isRunningDiagnostics = MutableStateFlow(false)
    val isRunningDiagnostics: StateFlow<Boolean> = _isRunningDiagnostics.asStateFlow()

    private val _backupServerUrl = MutableStateFlow(RemoteConfigManager.getBackupServerUrl(app))
    val backupServerUrl: StateFlow<String> = _backupServerUrl.asStateFlow()

    val activeProfile: StateFlow<ProfileEntity?> = profiles
        .combine(MutableStateFlow(Unit)) { list, _ ->
            list.firstOrNull { it.isActive } ?: list.firstOrNull()
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val channels: StateFlow<List<ChannelEntity>> = combine(
        activeProfile,
        _selectedSection,
        _selectedCategory,
        _searchQuery,
        _sortMode
    ) { profile, section, category, query, sort ->
        ChannelQueryKey(profile, section, category, query, sort)
    }.flatMapLatest { key ->
        val profile = key.profile ?: return@flatMapLatest flowOf(emptyList())
        val trimmedQuery = key.query.trim()
        val isSearching = trimmedQuery.isNotEmpty()
        val cat = key.category
        val hasCat = !cat.isNullOrBlank() && cat != "Todas" && cat != "Todos"
        val flow = if (isSearching) {
            repo.observeSearch(profile.id, trimmedQuery)
        } else {
            when (key.section) {
                AppSection.LIVE -> if (hasCat && cat != null) repo.observeByCategory(profile.id, ContentType.LIVE, cat) else repo.observeChannels(profile.id, ContentType.LIVE)
                AppSection.MOVIES -> if (hasCat && cat != null) repo.observeByCategory(profile.id, ContentType.MOVIE, cat) else repo.observeChannels(profile.id, ContentType.MOVIE)
                AppSection.SERIES -> if (hasCat && cat != null) repo.observeByCategory(profile.id, ContentType.SERIES, cat) else repo.observeChannels(profile.id, ContentType.SERIES)
                AppSection.RECENT -> repo.observeRecent(profile.id)
                AppSection.FAVORITES -> repo.observeFavorites(profile.id)
                else -> flowOf(emptyList())
            }
        }
        flow.combine(flowOf(key)) { list, k ->
            val q = k.query.trim()
            if (q.isNotEmpty()) {
                when (k.sortMode) {
                    SortMode.NAME_ASC -> list.sortedWith(
                        compareBy<ChannelEntity> { if (chIsAdult(it)) 1 else 0 }
                            .thenByDescending { it.isFavorite }
                            .thenBy { it.name.lowercase() }
                    )
                    SortMode.RATING -> list.sortedWith(
                        compareBy<ChannelEntity> { if (chIsAdult(it)) 1 else 0 }
                            .thenByDescending { parseRating(it.rating) }
                            .thenByDescending { extractYear(it) }
                    )
                    SortMode.RECENT -> list // mantém ordenação de relevância vinda do SQL
                }
            } else {
                val c = k.category
                val filtered = list.filter { ch ->
                    when {
                        k.section == AppSection.RECENT -> true
                        k.section == AppSection.FAVORITES -> when (c) {
                            "Canais" -> ch.contentType == ContentType.LIVE.name
                            "Filmes" -> ch.contentType == ContentType.MOVIE.name
                            "Séries" -> ch.contentType == ContentType.SERIES.name
                            else -> true
                        }
                        else -> c.isNullOrBlank() || c == "Todas" || ch.category == c
                    }
                }
                if (k.section == AppSection.RECENT) {
                    filtered
                } else {
                    when (k.sortMode) {
                        SortMode.NAME_ASC -> filtered.sortedWith(
                            compareBy<ChannelEntity> { if (chIsAdult(it)) 1 else 0 }
                                .thenByDescending { it.isFavorite }
                                .thenBy { it.name.lowercase() }
                        )
                        SortMode.RATING -> filtered.sortedWith(
                            compareBy<ChannelEntity> { if (chIsAdult(it)) 1 else 0 }
                                .thenByDescending { parseRating(it.rating) }
                                .thenByDescending { extractYear(it) }
                        )
                        SortMode.RECENT -> {
                            if (k.section == AppSection.MOVIES || k.section == AppSection.SERIES) {
                                filtered.sortedWith(
                                    compareBy<ChannelEntity> { if (chIsAdult(it)) 1 else 0 }
                                        .thenByDescending { extractYear(it) }
                                        .thenByDescending { extractNumericId(it.streamId) }
                                )
                            } else {
                                filtered.sortedWith(
                                    compareBy<ChannelEntity> { if (chIsAdult(it)) 1 else 0 }
                                        .thenByDescending { it.isFavorite }
                                )
                            }
                        }
                    }
                }
            }
        }.flowOn(Dispatchers.Default)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val categories: StateFlow<List<String>> = combine(
        activeProfile,
        _selectedSection
    ) { profile, section ->
        profile to section
    }.flatMapLatest { (profile, section) ->
        if (profile == null) return@flatMapLatest flowOf(listOf("Todas"))
        if (section == AppSection.FAVORITES) {
            return@flatMapLatest flowOf(listOf("Todos", "Canais", "Filmes", "Séries"))
        }
        val type = when (section) {
            AppSection.LIVE -> ContentType.LIVE
            AppSection.MOVIES -> ContentType.MOVIE
            AppSection.SERIES -> ContentType.SERIES
            else -> return@flatMapLatest flowOf(listOf("Todas"))
        }
        repo.observeCategories(profile.id, type).combine(flowOf(Unit)) { cats, _ ->
            val sorted = cats.sortedWith(
                compareBy<String> { if (isAdultCategory(it)) 2 else if (isHighlightCategory(it)) 0 else 1 }
                    .thenBy { it.lowercase() }
            )
            listOf("Todas") + sorted
        }.flowOn(Dispatchers.Default)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, listOf("Todas"))

    private val yearRegex = Regex("(20\\d{2}|19\\d{2})")

    private fun chIsAdult(ch: ChannelEntity): Boolean =
        ch.isAdult || isAdultCategory(ch.category)

    private fun isHighlightCategory(name: String): Boolean {
        val lower = name.lowercase()
        return listOf("lançamento", "lancamento", "novo", "novidade", "recente", "2026", "2025", "cinema")
            .any { lower.contains(it) }
    }

    private fun extractYear(ch: ChannelEntity): Int {
        val fromYear = yearRegex.find(ch.year)?.value?.toIntOrNull()
        if (fromYear != null) return fromYear
        val fromName = yearRegex.find(ch.name)?.value?.toIntOrNull()
        return fromName ?: 0
    }

    private fun parseRating(raw: String): Double =
        raw.replace(',', '.').trim().toDoubleOrNull() ?: 0.0

    private fun extractNumericId(streamId: String): Long {
        return streamId.substringAfterLast("_").toLongOrNull() ?: 0L
    }

    private fun isAdultCategory(name: String): Boolean {
        val lower = name.lowercase()
        return listOf("+18", "adult", "xxx", "sexo", "sex", "erot", "porn", "hot", "hentai")
            .any { lower.contains(it) }
    }

    fun selectSection(section: AppSection) {
        _selectedSection.value = section
        _selectedCategory.value = if (section == AppSection.FAVORITES) "Todos" else "Todas"
        _searchQuery.value = ""
    }

    fun selectCategory(category: String) {
        _selectedCategory.value = category
    }

    fun selectSortMode(mode: SortMode) {
        _sortMode.value = mode
        parentalPrefs.setSortMode(mode.name)
    }

    fun updateSearch(query: String) {
        _searchQuery.value = query
    }

    fun clearMessage() {
        _statusMessage.value = null
    }

    fun showMessage(message: String) {
        _statusMessage.value = message
    }

    private val _selectedSeries = MutableStateFlow<ChannelEntity?>(null)
    val selectedSeries: StateFlow<ChannelEntity?> = _selectedSeries.asStateFlow()

    private val _seriesEpisodes = MutableStateFlow<List<ChannelEntity>>(emptyList())
    val seriesEpisodes: StateFlow<List<ChannelEntity>> = _seriesEpisodes.asStateFlow()

    private val _isLoadingEpisodes = MutableStateFlow(false)
    val isLoadingEpisodes: StateFlow<Boolean> = _isLoadingEpisodes.asStateFlow()

    fun openChannel(channel: ChannelEntity) {
        if (channel.isAdult && _parentalEnabled.value) {
            _pendingAdultChannel.value = channel
        } else if (channel.contentType == ContentType.SERIES.name && channel.streamId.startsWith("series_")) {
            openSeriesEpisodes(channel)
        } else {
            playChannel(channel)
        }
    }

    private fun positionKey(channel: ChannelEntity): String =
        "${channel.profileId}_${channel.streamId}"

    private fun openSeriesEpisodes(series: ChannelEntity) {
        val profile = activeProfile.value ?: return
        _selectedSeries.value = series
        _seriesEpisodes.value = emptyList()
        _isLoadingEpisodes.value = true
        viewModelScope.launch {
            val result = repo.getSeriesEpisodes(profile, series)
            _isLoadingEpisodes.value = false
            result.onSuccess { eps ->
                _seriesEpisodes.value = eps.map { ep ->
                    ep.copy(lastPositionMs = parentalPrefs.getPlaybackPosition(positionKey(ep)))
                }
                if (eps.isEmpty()) {
                    _statusMessage.value = "Nenhum episódio encontrado para esta série."
                }
            }.onFailure { err ->
                _statusMessage.value = "Erro ao carregar episódios: ${err.message}"
                _selectedSeries.value = null
            }
        }
    }

    fun closeSeriesEpisodes() {
        _selectedSeries.value = null
        _seriesEpisodes.value = emptyList()
    }

    fun playEpisode(episode: ChannelEntity) {
        playChannel(episode)
    }

    fun submitParentalPin(pin: String): Boolean {
        val ok = parentalPrefs.verifyPin(pin)
        if (ok) {
            _pendingAdultChannel.value?.let { ch ->
                if (ch.contentType == ContentType.SERIES.name && ch.streamId.startsWith("series_")) {
                    openSeriesEpisodes(ch)
                } else {
                    playChannel(ch)
                }
            }
            _pendingAdultChannel.value = null
        }
        return ok
    }

    fun cancelParentalDialog() {
        _pendingAdultChannel.value = null
    }

    private fun playChannel(channel: ChannelEntity) {
        val prev = _playingChannel.value
        if (prev != null && prev.streamUrl != channel.streamUrl) {
            previousChannel = prev
            _hasPreviousChannel.value = true
        }
        val resolvedChannel = when {
            channel.streamId.startsWith("ep_") -> {
                channel.copy(lastPositionMs = parentalPrefs.getPlaybackPosition(positionKey(channel)))
            }
            channel.contentType != ContentType.LIVE.name -> {
                val saved = parentalPrefs.getPlaybackPosition(positionKey(channel))
                channel.copy(lastPositionMs = if (saved > 5000L) saved else channel.lastPositionMs)
            }
            else -> channel
        }
        _playingChannel.value = resolvedChannel
        viewModelScope.launch {
            repo.markWatched(channel.id)
            _currentEpg.value = repo.getUpcomingEpg(channel.profileId, channel.epgChannelId)
        }
    }

    fun returnToPreviousChannel() {
        val prev = previousChannel ?: return
        openChannel(prev)
    }

    fun jumpToChannelNumber(number: Int) {
        val list = channels.value
        val index = number - 1
        if (index in list.indices) {
            openChannel(list[index])
        } else {
            _statusMessage.value = "Canal $number não encontrado nesta lista."
        }
    }

    fun getFallbackUrlFor(channel: ChannelEntity): String? {
        val profile = activeProfile.value ?: return null
        val backup = _backupServerUrl.value
        if (backup.isBlank()) return null
        return RemoteConfigManager.buildFallbackStreamUrl(channel.streamUrl, profile.serverUrl, backup)
    }

    fun closePlayer() {
        _playingChannel.value = null
    }

    fun playAdjacentChannel(offset: Int) {
        val current = _playingChannel.value ?: return
        val list = channels.value
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.id == current.id }
        if (idx < 0) return
        val nextIdx = (idx + offset + list.size) % list.size
        openChannel(list[nextIdx])
    }

    fun toggleFavorite(channel: ChannelEntity) {
        viewModelScope.launch {
            val newState = !channel.isFavorite
            repo.setFavorite(channel.id, newState)
            if (_playingChannel.value?.id == channel.id) {
                _playingChannel.value = channel.copy(isFavorite = newState)
            }
        }
    }

    fun activateProfile(profile: ProfileEntity) {
        viewModelScope.launch {
            repo.activateProfile(profile.id)
            _statusMessage.value = "Perfil ativo: ${profile.name}"
        }
    }

    fun deleteProfile(profile: ProfileEntity) {
        viewModelScope.launch {
            repo.deleteProfile(profile)
            _statusMessage.value = "Perfil removido."
        }
    }

    fun savePlaybackPosition(channel: ChannelEntity, positionMs: Long) {
        parentalPrefs.savePlaybackPosition(positionKey(channel), positionMs)
        if (channel.streamId.startsWith("ep_")) {
            _seriesEpisodes.value = _seriesEpisodes.value.map { ep ->
                if (ep.streamId == channel.streamId) ep.copy(lastPositionMs = positionMs) else ep
            }
        } else {
            viewModelScope.launch {
                repo.savePlaybackPosition(channel.id, positionMs)
            }
        }
    }

    fun savePlaybackPosition(channelId: Long, positionMs: Long) {
        viewModelScope.launch {
            repo.savePlaybackPosition(channelId, positionMs)
        }
    }

    fun checkAutoSyncIfNeeded() {
        val profile = activeProfile.value ?: return
        if (_isSyncing.value) return
        val last = parentalPrefs.getLastSyncTime(profile.id)
        val now = System.currentTimeMillis()
        if (now - last >= ParentalPreferences.AUTO_SYNC_INTERVAL_MS) {
            refreshActiveProfile(silent = true)
        }
    }

    fun refreshActiveProfile(silent: Boolean = false) {
        val profile = activeProfile.value ?: return
        viewModelScope.launch {
            if (!silent) _isSyncing.value = true
            val result = repo.saveAndSyncProfile(profile)
            if (!silent) _isSyncing.value = false
            result.onSuccess { count ->
                parentalPrefs.setLastSyncTime(profile.id, System.currentTimeMillis())
                if (!silent) _statusMessage.value = "Lista atualizada! $count itens sincronizados."
            }.onFailure { err ->
                if (!silent) _statusMessage.value = "Erro ao atualizar lista: ${err.message}"
            }
        }
    }

    fun addAndSyncProfile(
        name: String,
        type: ProfileType,
        serverUrl: String,
        username: String = "",
        password: String = "",
        epgUrl: String = ""
    ) {
        viewModelScope.launch {
            _isSyncing.value = true
            val profile = ProfileEntity(
                name = name.ifBlank { "Patoense TV" },
                type = type.name,
                serverUrl = serverUrl.trim(),
                username = username.trim(),
                password = password.trim(),
                epgUrl = epgUrl.trim()
            )
            val result = repo.saveAndSyncProfile(profile)
            _isSyncing.value = false
            result.onSuccess { count ->
                activeProfile.value?.id?.let { parentalPrefs.setLastSyncTime(it, System.currentTimeMillis()) }
                _statusMessage.value = "Lista sincronizada! $count itens carregados."
                _selectedSection.value = AppSection.LIVE
            }.onFailure { err ->
                _statusMessage.value = "Erro ao sincronizar: ${err.message}"
            }
        }
    }

    fun setParentalEnabled(enabled: Boolean) {
        parentalPrefs.setEnabled(enabled)
        _parentalEnabled.value = enabled
    }

    fun setParentalPin(pin: String) {
        if (pin.length == 4) {
            parentalPrefs.setPin(pin)
            _statusMessage.value = "PIN parental atualizado!"
        }
    }

    fun setBufferMode(mode: String) {
        parentalPrefs.setBufferMode(mode)
        _bufferMode.value = mode
        _statusMessage.value = "Modo de buffer alterado para $mode."
    }

    fun setLowMemoryMode(enabled: Boolean) {
        parentalPrefs.setLowMemoryMode(enabled)
        _lowMemoryMode.value = enabled
        _statusMessage.value = if (enabled) {
            "Economia de memória ativada (capas desativadas)."
        } else {
            "Economia de memória desativada."
        }
    }

    fun saveBackupServerUrl(url: String) {
        RemoteConfigManager.setBackupServerUrl(app, url)
        _backupServerUrl.value = url.trim().trimEnd('/')
        _statusMessage.value = "Servidor reserva (DNS secundário) salvo."
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun clearCacheAndResetPlayer() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val loader = Coil.imageLoader(app)
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
            }
            runCatching {
                app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
            }
            _playingChannel.value = null
            _statusMessage.value = "Cache limpo e player reiniciado com sucesso!"
        }
    }

    fun runDiagnostics() {
        if (_isRunningDiagnostics.value) return
        viewModelScope.launch {
            _isRunningDiagnostics.value = true
            val versionStr = runCatching {
                val pi = app.packageManager.getPackageInfo(app.packageName, 0)
                val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    pi.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    pi.versionCode.toLong()
                }
                "v${pi.versionName} (código $code)"
            }.getOrDefault("v2.0.0")

            val netType = detectNetworkType()
            val server = activeProfile.value?.serverUrl?.trim()?.trimEnd('/').orEmpty()
                .ifBlank { "http://luinsponps.com" }

            var pingMs: Long? = null
            var downloadMbps: Double? = null
            var statusText = "Sem conexão"

            withContext(Dispatchers.IO) {
                try {
                    val startPing = System.currentTimeMillis()
                    val pingReq = Request.Builder().url(server).head().build()
                    NetworkClient.okHttpClient.newCall(pingReq).execute().use { resp ->
                        pingMs = (System.currentTimeMillis() - startPing).coerceAtLeast(1L)
                        statusText = if (resp.code in 200..499) "Servidor online (HTTP ${resp.code})" else "Resposta HTTP ${resp.code}"
                    }
                } catch (e: Exception) {
                    statusText = "Falha ao conectar no servidor: ${e.message ?: "timeout"}"
                }

                // Teste rápido de velocidade (até 256 KB)
                runCatching {
                    val dlUrl = RemoteConfigManager.getConfigUrl(app)
                    val startDl = System.nanoTime()
                    var totalBytes = 0L
                    val dlReq = Request.Builder().url(dlUrl).build()
                    NetworkClient.okHttpClient.newCall(dlReq).execute().use { resp ->
                        val input = resp.body?.byteStream()
                        val buf = ByteArray(8192)
                        while (input != null && totalBytes < 262_144L) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            totalBytes += read
                        }
                    }
                    val elapsedSec = (System.nanoTime() - startDl) / 1_000_000_000.0
                    if (totalBytes > 0 && elapsedSec > 0.001) {
                        downloadMbps = ((totalBytes * 8.0) / 1_000_000.0) / elapsedSec
                    }
                }
            }

            _diagnosticResult.value = DiagnosticResult(
                appVersion = versionStr,
                networkType = netType,
                serverUrl = server,
                pingMs = pingMs,
                downloadMbps = downloadMbps,
                statusText = statusText
            )
            _isRunningDiagnostics.value = false
        }
    }

    private fun detectNetworkType(): String {
        return runCatching {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val net = cm.activeNetwork ?: return "Sem conexão"
                val caps = cm.getNetworkCapabilities(net) ?: return "Sem conexão"
                when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Cabo (Ethernet)"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Dados Móveis"
                    else -> "Conectado"
                }
            } else {
                "Conectado"
            }
        }.getOrDefault("Desconhecido")
    }

    private val _availableUpdate = MutableStateFlow<RemoteAppConfig?>(null)
    val availableUpdate: StateFlow<RemoteAppConfig?> = _availableUpdate.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    fun getRemoteConfigUrl(): String = RemoteConfigManager.getConfigUrl(app)

    fun saveRemoteConfigUrl(url: String) {
        if (url.isNotBlank()) {
            RemoteConfigManager.setConfigUrl(app, url)
            _statusMessage.value = "URL do servidor de atualização salva."
        }
    }

    fun checkForUpdates(silent: Boolean = false) {
        val url = RemoteConfigManager.getConfigUrl(app)
        if (url.contains("SEU-SERVIDOR.com")) {
            if (!silent) {
                _statusMessage.value = "Configure a URL real do config.json nas Configurações."
            }
            return
        }
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            val result = RemoteConfigManager.fetchConfig(url)
            _isCheckingUpdate.value = false
            result.onSuccess { cfg ->
                if (cfg.backupServerUrl.isNotBlank()) {
                    RemoteConfigManager.setBackupServerUrl(app, cfg.backupServerUrl)
                    _backupServerUrl.value = cfg.backupServerUrl.trim().trimEnd('/')
                }
                val currentCode = try {
                    val pi = app.packageManager.getPackageInfo(app.packageName, 0)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        pi.longVersionCode.toInt()
                    } else {
                        @Suppress("DEPRECATION")
                        pi.versionCode
                    }
                } catch (_: Exception) {
                    1
                }
                if (cfg.latestVersionCode > currentCode && cfg.apkUrl.isNotBlank()) {
                    _availableUpdate.value = cfg
                } else if (!silent) {
                    _statusMessage.value = "Patoense TV já está na versão mais recente."
                }
            }.onFailure { err ->
                if (!silent) {
                    _statusMessage.value = "Falha ao verificar atualização: ${err.message}"
                }
            }
        }
    }

    fun dismissUpdateDialog() {
        val current = _availableUpdate.value
        if (current?.forceUpdate != true) {
            _availableUpdate.value = null
        }
    }

    fun downloadUpdate() {
        val cfg = _availableUpdate.value ?: return
        runCatching {
            RemoteConfigManager.enqueueApkDownload(app, cfg.apkUrl, cfg.latestVersionName)
            _statusMessage.value = "Baixando Patoense TV v${cfg.latestVersionName}..."
            if (!cfg.forceUpdate) _availableUpdate.value = null
        }.onFailure { err ->
            _statusMessage.value = "Erro ao iniciar download: ${err.message}"
        }
    }
}
