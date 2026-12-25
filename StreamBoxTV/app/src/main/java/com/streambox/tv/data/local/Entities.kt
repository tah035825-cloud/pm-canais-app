package com.streambox.tv.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class ProfileType {
    XTREAM_CODES,
    M3U_URL,
    M3U_FILE
}

enum class ContentType {
    LIVE,
    MOVIE,
    SERIES
}

@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String, // ProfileType.name
    val serverUrl: String, // URL base Xtream ou URL/path M3U8
    val username: String = "",
    val password: String = "",
    val epgUrl: String = "",
    val isActive: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "channels",
    indices = [Index(value = ["profileId", "contentType", "category"])]
)
data class ChannelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val streamId: String,
    val name: String,
    val category: String,
    val logoUrl: String = "",
    val streamUrl: String,
    val epgChannelId: String = "",
    val contentType: String = ContentType.LIVE.name,
    val isAdult: Boolean = false,
    val isFavorite: Boolean = false,
    val lastWatchedAt: Long = 0L,
    val lastPositionMs: Long = 0L,
    val plot: String = "",
    val rating: String = "",
    val year: String = ""
)

@Entity(tableName = "epg_programs")
data class EpgProgramEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val channelId: String,
    val title: String,
    val description: String = "",
    val startTimeMs: Long,
    val endTimeMs: Long
)
