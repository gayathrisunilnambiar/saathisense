package com.saathisense.app.sensing

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.*
import com.saathisense.app.data.room.DailySignalDao
import com.saathisense.app.data.room.GdsResponse
import com.saathisense.app.data.room.GdsResponseDao
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.time.format.DateTimeFormatter

// Writes collected GDS-3 answers to Room and syncs them to Supabase.
@HiltWorker
class GdsCompletionWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val gdsResponseDao: GdsResponseDao,
    private val dailySignalDao: DailySignalDao,
    private val supabase: SupabaseClient,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val weekStart = inputData.getString(KEY_WEEK_START) ?: return Result.failure()
        val complete = inputData.getBoolean(KEY_COMPLETE, false)
        val uid = supabase.auth.currentUserOrNull()?.id ?: return Result.failure()

        if (!complete) {
            // Mark the week as incomplete in Room; no Supabase write needed.
            gdsResponseDao.insert(
                GdsResponse(weekStart = weekStart, elderUid = uid, complete = false, synced = true)
            )
            return Result.success()
        }

        val q1Yes = inputData.getBoolean(KEY_Q1_YES, false)
        val q2Yes = inputData.getBoolean(KEY_Q2_YES, false)
        val q3Yes = inputData.getBoolean(KEY_Q3_YES, false)

        // GDS-3 scoring: Q1 No=1, Q2 Yes=1, Q3 No=1
        val score = (if (!q1Yes) 1 else 0) + (if (q2Yes) 1 else 0) + (if (!q3Yes) 1 else 0)

        // Persist to Room.
        gdsResponseDao.insert(
            GdsResponse(
                weekStart = weekStart,
                elderUid = uid,
                q1Yes = q1Yes,
                q2Yes = q2Yes,
                q3Yes = q3Yes,
                complete = true,
                synced = false,
            )
        )

        // Stamp today's DailySignal with the computed score so SyncWorker uploads it.
        val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
        dailySignalDao.getByDate(today, uid)?.let { signal ->
            dailySignalDao.insert(signal.copy(gds3Score = score.toFloat(), synced = false))
        }

        // Write individual answers to Supabase gds_responses (ML pipeline reads this table).
        return try {
            supabase.from("gds_responses").upsert(buildJsonObject {
                put("elder_id", uid)
                put("date", today)
                put("q1_yes", q1Yes)
                put("q2_yes", q2Yes)
                put("q3_yes", q3Yes)
            })

            gdsResponseDao.markSynced(listOf(weekStart))

            // Trigger SyncWorker to upload the updated DailySignal to the backend.
            WorkManager.getInstance(applicationContext).enqueue(
                OneTimeWorkRequestBuilder<SyncWorker>()
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build()
                    )
                    .build()
            )
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val KEY_WEEK_START = "week_start"
        const val KEY_Q1_YES = "q1_yes"
        const val KEY_Q2_YES = "q2_yes"
        const val KEY_Q3_YES = "q3_yes"
        const val KEY_COMPLETE = "complete"
    }
}
