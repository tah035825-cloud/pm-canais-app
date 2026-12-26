package com.streambox.tv.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.streambox.tv.data.remote.NetworkClient

@OptIn(UnstableApi::class)
object PlayerFactory {
    private val dataSourceFactory by lazy {
        OkHttpDataSource.Factory(NetworkClient.okHttpClient)
            .setUserAgent("PatoenseTV/1.8 (Android TV)")
            .setDefaultRequestProperties(mapOf("Accept-Encoding" to "identity"))
    }

    fun create(context: Context, bufferMode: String = "NORMAL", lowMemoryMode: Boolean = false): ExoPlayer {
        // Buffers ajustados para abertura mais rápida e menos travamentos em IPTV/HLS
        val (minBuffer, maxBuffer, playBuffer, rebuffer) = when {
            lowMemoryMode -> intArrayOf(4_000, 15_000, 1_000, 2_000)
            bufferMode == "LOW_LATENCY" -> intArrayOf(2_000, 12_000, 800, 1_500)
            bufferMode == "STABLE" -> intArrayOf(18_000, 65_000, 2_500, 5_000)
            else -> intArrayOf(8_000, 45_000, 1_200, 2_500)
        }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(minBuffer, maxBuffer, playBuffer, rebuffer)
            .setBackBuffer(if (lowMemoryMode) 10_000 else 30_000, true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val trackSelector = DefaultTrackSelector(context).apply {
            setParameters(
                buildUponParameters()
                    .setAllowVideoMixedMimeTypeAdaptiveness(true)
                    .setAllowAudioMixedMimeTypeAdaptiveness(true)
                    .setAllowMultipleAdaptiveSelections(true)
            )
        }

        val renderersFactory = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setEnableDecoderFallback(true)

        return ExoPlayer.Builder(context, renderersFactory)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setLoadControl(loadControl)
            .setSeekParameters(SeekParameters.PREVIOUS_SYNC)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    fun buildMediaSource(url: String): MediaSource {
        val mediaItem = buildMediaItem(url)
        val lower = url.lowercase()
        return if (lower.contains(".m3u8")) {
            HlsMediaSource.Factory(dataSourceFactory)
                .setAllowChunklessPreparation(true)
                .createMediaSource(mediaItem)
        } else {
            DefaultMediaSourceFactory(dataSourceFactory).createMediaSource(mediaItem)
        }
    }

    fun buildMediaItem(url: String): MediaItem {
        val builder = MediaItem.Builder().setUri(url)
        val lower = url.lowercase()
        when {
            lower.contains(".m3u8") -> builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            lower.endsWith(".mp4") -> builder.setMimeType(MimeTypes.VIDEO_MP4)
            lower.endsWith(".mkv") -> builder.setMimeType(MimeTypes.VIDEO_MATROSKA)
        }
        return builder.build()
    }

    fun friendlyError(error: PlaybackException): String {
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "Falha de rede ao conectar no stream. Tentando reconectar..."
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                "Servidor retornou erro ao acessar o canal."
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ->
                "Decodificador não suportado neste dispositivo."
            else -> "Erro ao reproduzir: ${error.errorCodeName}"
        }
    }
}
