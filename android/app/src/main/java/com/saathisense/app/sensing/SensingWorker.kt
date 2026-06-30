package com.saathisense.app.sensing

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.database.Cursor
import android.provider.CallLog
import androidx.hilt.work.HiltWorker
import androidx.work.*
import com.saathisense.app.data.room.CheckInDao
import com.saathisense.app.data.room.DailySignal
import com.saathisense.app.data.room.DailySignalDao
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

data class ScreenTimeSignals(
    val entertainmentMinutes: Float,
    val socialMinutes: Float,
    val totalMinutes: Float
)

data class CallSignals(
    val callCount: Int,
    val totalDurationMinutes: Float
)

@HiltWorker
class SensingWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val checkInDao: CheckInDao,
    private val dailySignalDao: DailySignalDao,
    private val supabase: SupabaseClient
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val uid = supabase.auth.currentUserOrNull()?.id ?: return Result.failure()
        val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

        val screenTime = collectScreenTime()
        val callSignals = collectCallLog()
        val firstUnlock = collectFirstUnlock()
        val todayCheckIn = checkInDao.getByDate(today)

        val signal = DailySignal(
            date = today,
            elderUid = uid,
            moodScore = todayCheckIn?.moodScore?.toFloat() ?: -1f,
            gds3Score = -1f, // filled in by GDS delivery worker or interpolated
            entertainmentMin = screenTime.entertainmentMinutes,
            socialMin = screenTime.socialMinutes,
            totalScreenMin = screenTime.totalMinutes,
            callCount = callSignals.callCount,
            callDurationMin = callSignals.totalDurationMinutes,
            firstUnlockHour = firstUnlock,
            synced = false
        )
        dailySignalDao.insert(signal)

        // Chain sync worker
        val syncRequest = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        WorkManager.getInstance(applicationContext).enqueue(syncRequest)

        return Result.success()
    }

    private fun collectScreenTime(): ScreenTimeSignals {
        val usm = applicationContext.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val endTime = System.currentTimeMillis()
        val startTime = endTime - TimeUnit.HOURS.toMillis(24)

        val stats = try {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startTime, endTime)
        } catch (e: Exception) {
            return ScreenTimeSignals(0f, 0f, 0f)
        }

        val entertainmentPackages = setOf(
            "com.google.android.youtube",
            "in.startv.hotstar",
            "com.hotstar.android",
            "com.amazon.avod.thirdpartyclient",
            "com.netflix.mediaclient",
            "com.mxtech.videoplayer.ad"
        )
        val socialPackages = setOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.facebook.katana",
            "com.google.android.talk",
            "org.telegram.messenger"
        )

        val entMin = stats.filter { it.packageName in entertainmentPackages }
            .sumOf { it.totalTimeInForeground } / 60_000f
        val socialMin = stats.filter { it.packageName in socialPackages }
            .sumOf { it.totalTimeInForeground } / 60_000f
        val totalMin = stats.sumOf { it.totalTimeInForeground } / 60_000f

        return ScreenTimeSignals(entMin, socialMin, totalMin)
    }

    private fun collectCallLog(): CallSignals {
        val cursor: Cursor? = try {
            applicationContext.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.TYPE, CallLog.Calls.DURATION, CallLog.Calls.DATE),
                "${CallLog.Calls.DATE} > ?",
                arrayOf((System.currentTimeMillis() - TimeUnit.HOURS.toMillis(24)).toString()),
                null
            )
        } catch (e: Exception) {
            return CallSignals(0, 0f)
        }

        var callCount = 0
        var totalDuration = 0L

        cursor?.use { c ->
            val typeIdx = c.getColumnIndex(CallLog.Calls.TYPE)
            val durIdx = c.getColumnIndex(CallLog.Calls.DURATION)
            while (c.moveToNext()) {
                val type = c.getInt(typeIdx)
                if (type == CallLog.Calls.INCOMING_TYPE || type == CallLog.Calls.OUTGOING_TYPE) {
                    callCount++
                    totalDuration += c.getLong(durIdx)
                }
            }
        }

        return CallSignals(callCount, totalDuration / 60f)
    }

    private fun collectFirstUnlock(): Float {
        val usm = applicationContext.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val midnightMs = LocalDate.now()
            .atStartOfDay(ZoneId.systemDefault())
            .toInstant().toEpochMilli()

        return try {
            val events = usm.queryEvents(midnightMs, System.currentTimeMillis())
            val event = UsageEvents.Event()
            var firstInteractive = -1f

            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == UsageEvents.Event.SCREEN_INTERACTIVE) {
                    val cal = java.util.Calendar.getInstance().apply { timeInMillis = event.timeStamp }
                    firstInteractive = cal.get(java.util.Calendar.HOUR_OF_DAY) +
                            cal.get(java.util.Calendar.MINUTE) / 60f
                    break
                }
            }
            firstInteractive
        } catch (e: Exception) {
            -1f
        }
    }

    companion object {
        fun scheduleDailyJob(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .build()

            val request = PeriodicWorkRequestBuilder<SensingWorker>(1, TimeUnit.DAYS)
                .setConstraints(constraints)
                .setInitialDelay(computeDelayUntil23h(), TimeUnit.MILLISECONDS)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "daily_sensing",
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        private fun computeDelayUntil23h(): Long {
            val now = LocalDateTime.now()
            var target = now.toLocalDate().atTime(23, 0)
            if (now.isAfter(target)) target = target.plusDays(1)
            return target.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() -
                    System.currentTimeMillis()
        }
    }
}
