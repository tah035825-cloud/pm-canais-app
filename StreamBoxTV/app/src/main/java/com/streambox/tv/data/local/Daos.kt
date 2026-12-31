package com.streambox.tv.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profiles ORDER BY isActive DESC, createdAt DESC")
    fun observeAll(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ProfileEntity?

    @Query("SELECT * FROM profiles WHERE isActive = 1 LIMIT 1")
    suspend fun getActive(): ProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: ProfileEntity): Long

    @Update
    suspend fun update(profile: ProfileEntity)

    @Delete
    suspend fun delete(profile: ProfileEntity)

    @Query("UPDATE profiles SET isActive = 0")
    suspend fun deactivateAll()

    @Query("UPDATE profiles SET isActive = 1 WHERE id = :id")
    suspend fun activate(id: Long)
}

@Dao
interface ChannelDao {
    @Query("SELECT * FROM channels WHERE profileId = :profileId AND contentType = :type ORDER BY isAdult ASC, id DESC LIMIT 200")
    fun observeByType(profileId: Long, type: String): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE profileId = :profileId AND isFavorite = 1 ORDER BY name ASC")
    fun observeFavorites(profileId: Long): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE profileId = :profileId AND lastWatchedAt > 0 ORDER BY lastWatchedAt DESC LIMIT 50")
    fun observeRecent(profileId: Long): Flow<List<ChannelEntity>>

    @Query("UPDATE channels SET lastWatchedAt = :timestamp WHERE id = :id")
    suspend fun markWatched(id: Long, timestamp: Long)

    @Query("UPDATE channels SET lastPositionMs = :positionMs WHERE id = :id")
    suspend fun savePlaybackPosition(id: Long, positionMs: Long)

    @Query("SELECT DISTINCT category FROM channels WHERE profileId = :profileId AND contentType = :type ORDER BY category ASC")
    fun observeCategories(profileId: Long, type: String): Flow<List<String>>

    @Query("SELECT * FROM channels WHERE profileId = :profileId AND contentType = :type AND category = :category ORDER BY id DESC LIMIT 120")
    fun observeByCategory(profileId: Long, type: String, category: String): Flow<List<ChannelEntity>>

    @Query(
        "SELECT * FROM channels WHERE profileId = :profileId " +
            "AND (name LIKE '%' || :query || '%' OR category LIKE '%' || :query || '%') " +
            "ORDER BY isAdult ASC, " +
            "CASE WHEN name LIKE :query || '%' THEN 0 ELSE 1 END, " +
            "CASE WHEN contentType = 'LIVE' THEN 0 WHEN contentType = 'MOVIE' THEN 1 ELSE 2 END, " +
            "name ASC LIMIT 200"
    )
    suspend fun search(profileId: Long, query: String): List<ChannelEntity>

    @Query(
        "SELECT * FROM channels WHERE profileId = :profileId " +
            "AND (name LIKE '%' || :query || '%' OR category LIKE '%' || :query || '%') " +
            "ORDER BY isAdult ASC, " +
            "CASE WHEN name LIKE :query || '%' THEN 0 ELSE 1 END, " +
            "CASE WHEN contentType = 'LIVE' THEN 0 WHEN contentType = 'MOVIE' THEN 1 ELSE 2 END, " +
            "name ASC LIMIT 200"
    )
    fun observeSearch(profileId: Long, query: String): Flow<List<ChannelEntity>>

    @Query("UPDATE channels SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("SELECT streamId FROM channels WHERE profileId = :profileId AND isFavorite = 1")
    suspend fun getFavoriteStreamIds(profileId: Long): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(channels: List<ChannelEntity>)

    @Query("DELETE FROM channels WHERE profileId = :profileId")
    suspend fun deleteByProfile(profileId: Long)
}

@Dao
interface EpgDao {
    @Query(
        "SELECT * FROM epg_programs WHERE profileId = :profileId AND channelId = :channelId " +
            "AND endTimeMs >= :nowMs ORDER BY startTimeMs ASC LIMIT 10"
    )
    suspend fun getUpcomingForChannel(profileId: Long, channelId: String, nowMs: Long): List<EpgProgramEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(programs: List<EpgProgramEntity>)

    @Query("DELETE FROM epg_programs WHERE profileId = :profileId")
    suspend fun deleteByProfile(profileId: Long)
}
