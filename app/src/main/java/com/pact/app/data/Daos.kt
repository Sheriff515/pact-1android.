package com.pact.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM schedules ORDER BY startMinute")
    fun observeAll(): Flow<List<ScheduleEntity>>

    @Query("SELECT * FROM schedules")
    suspend fun getAll(): List<ScheduleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(s: ScheduleEntity): Long

    @Query("DELETE FROM schedules WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM schedules")
    suspend fun deleteAll()
}

@Dao
interface DomainDao {
    @Query("SELECT * FROM custom_domains ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<CustomDomainEntity>>

    @Query("SELECT * FROM custom_domains")
    suspend fun getAll(): List<CustomDomainEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(d: CustomDomainEntity)

    @Query("DELETE FROM custom_domains WHERE `key` = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM custom_domains")
    suspend fun deleteAll()
}

@Dao
interface EventDao {
    @Insert
    suspend fun insert(e: EventEntity): Long

    @Query("SELECT * FROM events WHERE timestamp >= :since ORDER BY timestamp DESC")
    fun observeSince(since: Long): Flow<List<EventEntity>>

    @Query("SELECT * FROM events WHERE timestamp >= :since ORDER BY timestamp DESC")
    suspend fun since(since: Long): List<EventEntity>

    @Query("DELETE FROM events WHERE timestamp < :before")
    suspend fun deleteBefore(before: Long)
}

@Dao
interface RequestDao {
    @Insert
    suspend fun insert(r: AccessRequestEntity): Long

    @Update
    suspend fun update(r: AccessRequestEntity)

    @Query("SELECT * FROM access_requests ORDER BY requestedAt DESC LIMIT 100")
    fun observeRecent(): Flow<List<AccessRequestEntity>>

    @Query("SELECT * FROM access_requests WHERE id = :id")
    suspend fun get(id: Long): AccessRequestEntity?

    @Query("SELECT * FROM access_requests WHERE status = 'GRANTED' AND grantedUntil > :now")
    fun observeActiveGrants(now: Long): Flow<List<AccessRequestEntity>>

    @Query("SELECT * FROM access_requests WHERE status = 'GRANTED' AND grantedUntil > :since")
    fun observeGranted(since: Long): Flow<List<AccessRequestEntity>>

    @Query("SELECT * FROM access_requests WHERE targetType = :type AND target = :target AND status = 'WAITING' ORDER BY requestedAt DESC LIMIT 1")
    suspend fun findWaiting(type: String, target: String): AccessRequestEntity?
}
