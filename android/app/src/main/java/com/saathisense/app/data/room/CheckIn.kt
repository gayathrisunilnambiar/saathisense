package com.saathisense.app.data.room

import androidx.room.*

@Entity(tableName = "check_ins")
data class CheckIn(
    @PrimaryKey val date: String,   // "YYYY-MM-DD"
    val moodScore: Int,             // 1-5
    val recordedAt: Long,           // timestamp millis
    val synced: Boolean = false
)

@Dao
interface CheckInDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(checkIn: CheckIn)

    @Query("SELECT * FROM check_ins WHERE date = :date LIMIT 1")
    suspend fun getByDate(date: String): CheckIn?

    @Query("SELECT * FROM check_ins WHERE synced = 0")
    suspend fun getUnsynced(): List<CheckIn>

    @Query("UPDATE check_ins SET synced = 1 WHERE date IN (:dates)")
    suspend fun markSynced(dates: List<String>)

    @Query("SELECT COUNT(*) FROM check_ins WHERE date >= :sinceDate")
    suspend fun countSince(sinceDate: String): Int

    @Query("SELECT * FROM check_ins ORDER BY date DESC LIMIT :limit")
    suspend fun getRecent(limit: Int): List<CheckIn>
}
