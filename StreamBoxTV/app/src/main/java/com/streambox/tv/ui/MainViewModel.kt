package com.streambox.tv.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.streambox.tv.StreamBoxApp
import com.streambox.tv.data.local.ChannelEntity
import com.streambox.tv.data.local.ContentType
import com.streambox.tv.data.local.EpgProgramEntity
import com.streambox.tv.data.local.ProfileEntity
import com.streambox.tv.data.local.ProfileType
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

enum class AppSection(val label: String) {
    LIVE("Ao Vivo"),
    MOVIES("Filmes"),
    SERIES("Séries"),
    RECENT("Vistos por último"),
    FAVORITES("Favoritos"),
    PROFILES("Perfis / Listas"),
    SETTINGS("Configurações")
}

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

    private val _playingChannel = MutableStateFlow<ChannelEntity?>(null)
    val playingChannel: StateFlow<ChannelEntity?> = _playingChannel.asStateFlow()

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

    private val _pendingAdultChannel = MutableStateFlow<ChannelEntity?>(null)
    val pendingAdultChannel: StateFlow<ChannelEntity?> = _pendingAdultChannel.asStateFlow()

    val activeProfile: StateFlow<ProfileEntity?> = profiles
        .combine(MutableStateFlow(Unit)) { list, _ ->
            list.firstOrNull { it.isActive } ?: list.firstOrNull()
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val channels: StateFlow<List<ChannelEntity>> = combine(
        activeProfile,
        _selectedSection,
        _selectedCategory,
        _searchQuery
    ) { profile, section, category, query ->
        Triple(profile, section, category to query)
    }.flatMapLatest { (profile, section, catQuery) ->
        if (profile == null) return@flatMapLatest flowOf(emptyList())
        val (category, query) = catQuery
        val hasCat = !category.isNullOrBlank() && category != "Todas"
        val flow = when (section) {
            AppSection.LIVE -> if (hasCat) repo.observeByCategory(profile.id, ContentType.LIVE, category!!) else repo.observeChannels(profile.id, ContentType.LIVE)
            AppSection.MOVIES -> if (hasCat) repo.observeByCategory(profile.id, ContentType.MOVIE, category!!) else repo.observeChannels(profile.id, ContentType.MOVIE)
            AppSection.SERIES -> if (hasCat) repo.observeByCategory(profile.id, ContentType.SERIES, category!!) else repo.observeChannels(profile.id, ContentType.SERIES)
            AppSection.RECENT -> repo.observeRecent(profile.id)
            AppSection.FAVORITES -> repo.observeFavorites(profile.id)
            else -> flowOf(emptyList())
        }
        flow.combine(flowOf(category to query)) { list, (cat, q) ->
            val filtered = list.filter { ch ->
                val matchesCat = section == AppSection.RECENT || cat.isNullOrBlank() || cat == "Todas" || ch.category == cat
                val matchesQuery = q.isBlank() || ch.name.contains(q, ignoreCase = true) ||
                    ch.category.contains(q, ignoreCase = true)
                matchesCat && matchesQuery
            }
            if (section == AppSection.RECENT) {
                filtered
            } else if (section == AppSection.MOVIES || section == AppSection.SERIES) {
                filtered.sortedWith(
                    compareBy<ChannelEntity> { if (chIsAdult(it)) 1 else 0 }
                        .thenByDescending { extractYear(it) }
                        .thenByDescending { extractNumericId(it.streamId) }
                )
            } else {
                filtered.sortedBy { ch -> if (chIsAdult(ch)) 1 else 0 }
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
        _selectedCategory.value = "Todas"
    }

    fun selectCategory(category: String) {
        _selectedCategory.value = category
    }

    fun updateSearch(query: String) {
        _searchQuery.value = query
    }

    fun clearMessage() {
        _statusMessage.value = null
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

    private fun openSeriesEpisodes(series: ChannelEntity) {
        val profile = activeProfile.value ?: return
        _selectedSeries.value = series
        _seriesEpisodes.value = emptyList()
        _isLoadingEpisodes.value = true
        viewModelScope.launch {
            val result = repo.getSeriesEpisodes(profile, series)
            _isLoadingEpisodes.value = false
            result.onSuccess { eps ->
                _seriesEpisodes.value = eps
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
        _selectedSeries.value = null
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
        _playingChannel.value = channel
        viewModelScope.launch {
            repo.markWatched(channel.id)
            _currentEpg.value = repo.getUpcomingEpg(channel.profileId, channel.epgChannelId)
        }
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

    fun savePlaybackPosition(channelId: Long, positionMs: Long) {
        viewModelScope.launch {
            repo.savePlaybackPosition(channelId, positionMs)
        }
    }

    fun refreshActiveProfile(silent: Boolean = false) {
        val profile = activeProfile.value ?: return
        viewModelScope.launch {
            if (!silent) _isSyncing.value = true
            val result = repo.saveAndSyncProfile(profile)
            if (!silent) _isSyncing.value = false
            result.onSuccess { count ->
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
                name = name.ifBlank { "Minha Lista" },
                type = type.name,
                serverUrl = serverUrl.trim(),
                username = username.trim(),
                password = password.trim(),
                epgUrl = epgUrl.trim()
            )
            val result = repo.saveAndSyncProfile(profile)
            _isSyncing.value = false
            result.onSuccess { count ->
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
                val currentCode = try {
                    app.packageManager.getPackageInfo(app.packageName, 0).longVersionCode.toInt()
                } catch (_: Exception) {
                    1
                }
                if (cfg.latestVersionCode > currentCode && cfg.apkUrl.isNotBlank()) {
                    _availableUpdate.value = cfg
                } else if (!silent) {
                    _statusMessage.value = "PM Canais já está na versão mais recente."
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
            _statusMessage.value = "Baixando PM Canais v${cfg.latestVersionName} na pasta Downloads."
            if (!cfg.forceUpdate) _availableUpdate.value = null
        }.onFailure { err ->
            _statusMessage.value = "Erro ao iniciar download: ${err.message}"
        }
    }
}
