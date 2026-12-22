package com.streambox.tv.data.remote.model

import com.google.gson.annotations.SerializedName

data class XtreamAuthResponse(
    @SerializedName("user_info") val userInfo: XtreamUserInfo? = null,
    @SerializedName("server_info") val serverInfo: XtreamServerInfo? = null
)

data class XtreamUserInfo(
    @SerializedName("username") val username: String? = null,
    @SerializedName("status") val status: String? = null,
    @SerializedName("exp_date") val expDate: String? = null,
    @SerializedName("active_cons") val activeCons: String? = null,
    @SerializedName("max_connections") val maxConnections: String? = null
)

data class XtreamServerInfo(
    @SerializedName("url") val url: String? = null,
    @SerializedName("port") val port: String? = null,
    @SerializedName("server_protocol") val protocol: String? = null
)

data class XtreamCategory(
    @SerializedName("category_id") val categoryId: String? = null,
    @SerializedName("category_name") val categoryName: String? = null
)

data class XtreamStream(
    @SerializedName("stream_id") val streamId: Long? = null,
    @SerializedName("series_id") val seriesId: Long? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("stream_icon") val streamIcon: String? = null,
    @SerializedName("cover") val cover: String? = null,
    @SerializedName("epg_channel_id") val epgChannelId: String? = null,
    @SerializedName("category_id") val categoryId: String? = null,
    @SerializedName("container_extension") val containerExtension: String? = null,
    @SerializedName("plot") val plot: String? = null,
    @SerializedName("rating") val rating: String? = null,
    @SerializedName("releaseDate") val releaseDate: String? = null,
    @SerializedName("is_adult") val isAdult: String? = null
)

data class XtreamSeriesInfoResponse(
    @SerializedName("episodes") val episodes: Map<String, List<XtreamEpisode>>? = null
)

data class XtreamEpisode(
    @SerializedName("id") val id: String? = null,
    @SerializedName("episode_num") val episodeNum: Int? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("container_extension") val containerExtension: String? = null,
    @SerializedName("season") val season: Int? = null
)
