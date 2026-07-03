package com.saathisense.app.sensing

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.hilt.work.HiltWorker
import androidx.work.*
import com.saathisense.app.data.api.SaathiSenseApi
import com.saathisense.app.data.api.SignalBatchRequest
import com.saathisense.app.data.api.toDto
import com.saathisense.app.data.room.DailySignalDao
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val dailySignalDao: DailySignalDao,
    private val api: SaathiSenseApi,
    private val dataStore: DataStore<Preferences>,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            val unsynced = dailySignalDao.getUnsynced()
            if (unsynced.isEmpty()) return Result.success()

            // Auth token is added automatically by the OkHttpClient interceptor.
            api.uploadSignals(
                request = SignalBatchRequest(signals = unsynced.map { it.toDto() })
            )

            dailySignalDao.markSynced(unsynced.map { it.date })
            dataStore.edit { it[KEY_LAST_SYNC_TS] = System.currentTimeMillis() }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        val KEY_LAST_SYNC_TS = longPreferencesKey("last_sync_timestamp")
    }
}
