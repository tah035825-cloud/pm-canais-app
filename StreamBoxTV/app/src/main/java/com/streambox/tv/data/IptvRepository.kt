package com.streambox.tv.data

import android.content.Context
import android.net.Uri
import com.streambox.tv.data.local.AppDatabase
import com.streambox.tv.data.local.ChannelEntity
import com.streambox.tv.data.local.ContentType
import com.streambox.tv.data.local.ProfileEntity
import com.streambox.tv.data.local.ProfileType
import com.streambox.tv.data.parser.M3uParser
import com.streambox.tv.data.parser.XmltvParser
import com.streambox.tv.data.remote.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

class IptvRepository(private val context: Context, private val db: AppDatabase) {
    val profilesFlow = db.profileDao().observeAll()

    fun observeChannels(profileId: Long, type: ContentType) =
        db.channelDao().observeByType(profileId, type.name)

    fun observeByCategory(profileId: Long, type: ContentType, category: String) =
        db.channelDao().observeByCategory(profileId, type.name, category)

    fun observeFavorites(profileId: Long) =
        db.channelDao().observeFavorites(profileId)

    fun observeRecent(profileId: Long) =
        db.channelDao().observeRecent(profileId)

    fun observeCategories(profileId: Long, type: ContentType) =
        db.channelDao().observeCategories(profileId, type.name)

    suspend fun setFavorite(channelId: Long, favorite: Boolean) = withContext(Dispatchers.IO) {
        db.channelDao().setFavorite(channelId, favorite)
    }

    suspend fun markWatched(channelId: Long) = withContext(Dispatchers.IO) {
        db.channelDao().markWatched(channelId, System.currentTimeMillis())
    }

    suspend fun savePlaybackPosition(channelId: Long, positionMs: Long) = withContext(Dispatchers.IO) {
        db.channelDao().savePlaybackPosition(channelId, positionMs)
    }

    suspend fun search(profileId: Long, query: String) = withContext(Dispatchers.IO) {
        db.channelDao().search(profileId, query)
    }

    fun observeSearch(profileId: Long, query: String) =
        db.channelDao().observeSearch(profileId, query)

    suspend fun getUpcomingEpg(profileId: Long, epgChannelId: String) = withContext(Dispatchers.IO) {
        if (epgChannelId.isBlank()) emptyList()
        else db.epgDao().getUpcomingForChannel(profileId, epgChannelId, System.currentTimeMillis())
    }

    suspend fun getSeriesEpisodes(profile: ProfileEntity, series: ChannelEntity): Result<List<ChannelEntity>> =
        withContext(Dispatchers.IO) {
            try {
                val base = profile.serverUrl.trim().trimEnd('/')
                val rawSeriesId = series.streamId.removePrefix("series_")
                val api = NetworkClient.createXtreamService("$base/")
                val info = api.getSeriesInfo(profile.username, profile.password, rawSeriesId)
                val episodeList = mutableListOf<ChannelEntity>()

                info.episodes.orEmpty().toSortedMap(compareBy { it.toIntOrNull() ?: 999 }).forEach { (seasonKey, eps) ->
                    eps.sortedBy { it.episodeNum ?: 0 }.forEach { ep ->
                        val epId = ep.id ?: return@forEach
                        val ext = ep.containerExtension.orEmpty().ifBlank { "mp4" }
                        val epNum = ep.episodeNum ?: 0
                        val epTitle = ep.title.orEmpty().ifBlank { "Episódio $epNum" }
                        episodeList.add(
                            series.copy(
                                id = series.id, // mantém referência ao registro da série para favoritos/histórico
                                streamId = "ep_$epId",
                                name = "T${seasonKey}E${epNum.toString().padStart(2, '0')} • $epTitle",
                                streamUrl = "$base/series/${profile.username}/${profile.password}/$epId.$ext",
                                contentType = ContentType.MOVIE.name,
                                lastPositionMs = 0L
                            )
                        )
                    }
                }
                Result.success(episodeList)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun activateProfile(profileId: Long) = withContext(Dispatchers.IO) {
        db.profileDao().deactivateAll()
        db.profileDao().activate(profileId)
    }

    suspend fun deleteProfile(profile: ProfileEntity) = withContext(Dispatchers.IO) {
        db.channelDao().deleteByProfile(profile.id)
        db.epgDao().deleteByProfile(profile.id)
        db.profileDao().delete(profile)
    }

    suspend fun saveAndSyncProfile(profile: ProfileEntity): Result<Int> = withContext(Dispatchers.IO) {
        try {
            db.profileDao().deactivateAll()
            val id = if (profile.id == 0L) {
                db.profileDao().insert(profile.copy(isActive = true))
            } else {
                db.profileDao().update(profile.copy(isActive = true))
                profile.id
            }

            val savedProfile = profile.copy(id = id, isActive = true)
            val count = when (ProfileType.valueOf(savedProfile.type)) {
                ProfileType.XTREAM_CODES -> syncXtreamWithFallback(savedProfile)
                ProfileType.M3U_URL -> syncM3uUrl(savedProfile)
                ProfileType.M3U_FILE -> syncM3uFile(savedProfile)
            }

            if (savedProfile.epgUrl.isNotBlank()) {
                runCatching { syncXmltv(savedProfile.id, savedProfile.epgUrl) }
            }
            Result.success(count)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun syncXtreamWithFallback(profile: ProfileEntity): Int {
        return try {
            syncXtream(profile, profile.serverUrl)
        } catch (primaryErr: Exception) {
            val backup = com.streambox.tv.data.remote.RemoteConfigManager.getBackupServerUrl(context)
            if (backup.isNotBlank() && !backup.equals(profile.serverUrl.trim().trimEnd('/'), ignoreCase = true)) {
                syncXtream(profile, backup)
            } else {
                throw primaryErr
            }
        }
    }

    private suspend fun syncXtream(profile: ProfileEntity, serverUrl: String): Int {
        val base = serverUrl.trim().trimEnd('/')
        val api = NetworkClient.createXtreamService("$base/")
        api.authenticate(profile.username, profile.password)

        val liveCats = runCatching { api.getLiveCategories(profile.username, profile.password) }
            .getOrDefault(emptyList()).associate { it.categoryId.orEmpty() to (it.categoryName ?: "Ao Vivo") }
        val vodCats = runCatching { api.getVodCategories(profile.username, profile.password) }
            .getOrDefault(emptyList()).associate { it.categoryId.orEmpty() to (it.categoryName ?: "Filmes") }
        val seriesCats = runCatching { api.getSeriesCategories(profile.username, profile.password) }
            .getOrDefault(emptyList()).associate { it.categoryId.orEmpty() to (it.categoryName ?: "Séries") }

        val items = mutableListOf<ChannelEntity>()

        runCatching { api.getLiveStreams(profile.username, profile.password) }.getOrDefault(emptyList())
            .forEach { s ->
                val sid = s.streamId ?: return@forEach
                val catName = liveCats[s.categoryId.orEmpty()] ?: "Ao Vivo"
                items.add(
                    ChannelEntity(
                        profileId = profile.id,
                        streamId = "live_$sid",
                        name = s.name.orEmpty().ifBlank { "Canal $sid" },
                        category = catName,
                        logoUrl = s.streamIcon.orEmpty(),
                        streamUrl = "$base/live/${profile.username}/${profile.password}/$sid.m3u8",
                        epgChannelId = s.epgChannelId.orEmpty(),
                        contentType = ContentType.LIVE.name,
                        isAdult = s.isAdult == "1" || catName.contains("adult", true) || catName.contains("+18")
                    )
                )
            }

        runCatching { api.getVodStreams(profile.username, profile.password) }.getOrDefault(emptyList())
            .forEach { s ->
                val sid = s.streamId ?: return@forEach
                val ext = s.containerExtension.orEmpty().ifBlank { "mp4" }
                val catName = vodCats[s.categoryId.orEmpty()] ?: "Filmes"
                items.add(
                    ChannelEntity(
                        profileId = profile.id,
                        streamId = "vod_$sid",
                        name = s.name.orEmpty().ifBlank { "Filme $sid" },
                        category = catName,
                        logoUrl = s.streamIcon.orEmpty(),
                        streamUrl = "$base/movie/${profile.username}/${profile.password}/$sid.$ext",
                        contentType = ContentType.MOVIE.name,
                        isAdult = s.isAdult == "1" || catName.contains("adult", true) || catName.contains("+18"),
                        plot = s.plot.orEmpty(),
                        rating = s.rating.orEmpty()
                    )
                )
            }

        runCatching { api.getSeries(profile.username, profile.password) }.getOrDefault(emptyList())
            .forEach { s ->
                val sid = s.seriesId ?: return@forEach
                val catName = seriesCats[s.categoryId.orEmpty()] ?: "Séries"
                items.add(
                    ChannelEntity(
                        profileId = profile.id,
                        streamId = "series_$sid",
                        name = s.name.orEmpty().ifBlank { "Série $sid" },
                        category = catName,
                        logoUrl = s.cover.orEmpty(),
                        streamUrl = "$base/series/${profile.username}/${profile.password}/$sid.m3u8",
                        contentType = ContentType.SERIES.name,
                        isAdult = catName.contains("adult", true) || catName.contains("+18"),
                        plot = s.plot.orEmpty(),
                        rating = s.rating.orEmpty(),
                        year = s.releaseDate.orEmpty()
                    )
                )
            }

        replaceChannelsPreservingFavorites(profile.id, items)
        return items.size
    }

    private suspend fun syncM3uUrl(profile: ProfileEntity): Int {
        val request = Request.Builder().url(profile.serverUrl.trim()).build()
        NetworkClient.okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("Erro HTTP ${response.code} ao baixar lista M3U8")
            val stream = response.body?.byteStream() ?: error("Lista M3U8 vazia")
            val items = M3uParser.parse(profile.id, stream)
            replaceChannelsPreservingFavorites(profile.id, items)
            return items.size
        }
    }

    private suspend fun syncM3uFile(profile: ProfileEntity): Int {
        val uri = Uri.parse(profile.serverUrl.trim())
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val items = M3uParser.parse(profile.id, stream)
            replaceChannelsPreservingFavorites(profile.id, items)
            return items.size
        } ?: error("Não foi possível abrir o arquivo M3U8")
    }

    private suspend fun replaceChannelsPreservingFavorites(profileId: Long, items: List<ChannelEntity>) {
        val favIds = db.channelDao().getFavoriteStreamIds(profileId).toHashSet()
        val merged = if (favIds.isEmpty()) {
            items
        } else {
            items.map { ch ->
                if (ch.streamId in favIds) ch.copy(isFavorite = true) else ch
            }
        }
        db.channelDao().deleteByProfile(profileId)
        db.channelDao().insertAll(merged)
    }

    private suspend fun syncXmltv(profileId: Long, epgUrl: String) {
        val request = Request.Builder().url(epgUrl.trim()).build()
        NetworkClient.okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return
            val stream = response.body?.byteStream() ?: return
            val programs = XmltvParser.parse(profileId, stream)
            db.epgDao().deleteByProfile(profileId)
            db.epgDao().insertAll(programs)
        }
    }
}
