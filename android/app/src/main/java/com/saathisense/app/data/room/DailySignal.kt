package com.saathisense.app.data.room

import androidx.room.*

@Entity(tableName = "daily_signals")
data class DailySignal(
    @PrimaryKey val date: String,       // "YYYY-MM-DD"
    val elderUid: String,
    val moodScore: Float,               // 1-5, -1 if missing
    val gds3Score: Float,               // 0-3, -1 if missing
    val entertainmentMin: Float,
    val socialMin: Float,
    val totalScreenMin: Float,
    val callCount: Int,
    val callDurationMin: Float,
    val firstUnlockHour: Float,         // -1 if unavailable
    val synced: Boolean = false
)

@Dao
interface DailySignalDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(signal: DailySignal)

    @Query("SELECT * FROM daily_signals WHERE date = :date AND elderUid = :elderUid LIMIT 1")
    suspend fun getByDate(date: String, elderUid: String): DailySignal?

    @Query("SELECT * FROM daily_signals WHERE synced = 0")
    suspend fun getUnsynced(): List<DailySignal>

    @Query("UPDATE daily_signals SET synced = 1 WHERE date IN (:dates)")
    suspend fun markSynced(dates: List<String>)

    @Query("SELECT * FROM daily_signals WHERE elderUid = :elderUid ORDER BY date DESC LIMIT :limit")
    suspend fun getRecent(elderUid: String, limit: Int): List<DailySignal>
}
