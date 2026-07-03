package com.saathisense.app.data.room

import androidx.room.*

@Entity(tableName = "gds_responses")
data class GdsResponse(
    @PrimaryKey val weekStart: String,  // "YYYY-MM-DD" of the Sunday GDS was delivered
    val elderUid: String,
    val q1Yes: Boolean? = null,
    val q2Yes: Boolean? = null,
    val q3Yes: Boolean? = null,
    val complete: Boolean = false,
    val synced: Boolean = false,
)

@Dao
interface GdsResponseDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(response: GdsResponse)

    @Query("SELECT * FROM gds_responses WHERE synced = 0 AND complete = 1")
    suspend fun getUnsyncedComplete(): List<GdsResponse>

    @Query("UPDATE gds_responses SET synced = 1 WHERE weekStart IN (:weekStarts)")
    suspend fun markSynced(weekStarts: List<String>)
}
