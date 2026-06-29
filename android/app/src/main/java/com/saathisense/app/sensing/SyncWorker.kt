package com.saathisense.app.sensing

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.*
import com.google.firebase.auth.FirebaseAuth
import com.saathisense.app.data.api.SaathiSenseApi
import com.saathisense.app.data.api.SignalBatchRequest
import com.saathisense.app.data.api.toDto
import com.saathisense.app.data.room.DailySignalDao
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.tasks.await

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val dailySignalDao: DailySignalDao,
    private val api: SaathiSenseApi,
    private val auth: FirebaseAuth
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            val unsynced = dailySignalDao.getUnsynced()
            if (unsynced.isEmpty()) return Result.success()

            val token = auth.currentUser?.getIdToken(false)?.await()?.token
                ?: return Result.retry()

            api.uploadSignals(
                bearerToken = "Bearer $token",
                request = SignalBatchRequest(signals = unsynced.map { it.toDto() })
            )

            dailySignalDao.markSynced(unsynced.map { it.date })
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
