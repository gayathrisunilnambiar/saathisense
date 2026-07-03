package com.saathisense.app.sensing

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.*
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.TimeUnit

// ── Shared session state keys (SharedPreferences "gds_session") ───────────────
internal const val GDS_PREFS = "gds_session"
internal const val KEY_WEEK_START = "week_start"
internal const val KEY_CURRENT_Q = "current_q"
internal const val KEY_Q1_ANS = "q1_ans"   // -1 = unanswered, 0 = no, 1 = yes
internal const val KEY_Q2_ANS = "q2_ans"
internal const val KEY_Q3_ANS = "q3_ans"
internal const val KEY_RETRY_COUNT = "retry_count"

// ── Notification constants ─────────────────────────────────────────────────────
internal const val GDS_NOTIFICATION_ID = 2001
private const val GDS_CHANNEL = "saathisense_gds"

internal val GDS_QUESTIONS = listOf(
    "Are you basically satisfied with your life?",
    "Do you feel that your life is empty?",
    "Do you feel happy most of the time?",
)

// ── Worker ─────────────────────────────────────────────────────────────────────
@HiltWorker
class GdsDeliveryWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val questionNum = inputData.getInt(KEY_QUESTION_NUM, 1)

        if (questionNum == 1) {
            // Fresh weekly session — record Sunday's date as the week identifier.
            val weekStart = LocalDate.now()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
                .format(DateTimeFormatter.ISO_LOCAL_DATE)
            applicationContext.getSharedPreferences(GDS_PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_WEEK_START, weekStart)
                .putInt(KEY_CURRENT_Q, 1)
                .putInt(KEY_Q1_ANS, -1)
                .putInt(KEY_Q2_ANS, -1)
                .putInt(KEY_Q3_ANS, -1)
                .putInt(KEY_RETRY_COUNT, 0)
                .apply()
        }

        showGdsQuestion(applicationContext, questionNum)
        return Result.success()
    }

    companion object {
        const val KEY_QUESTION_NUM = "question_num"

        fun scheduleWeeklyJob(context: Context) {
            val request = PeriodicWorkRequestBuilder<GdsDeliveryWorker>(7, TimeUnit.DAYS)
                .setInputData(workDataOf(KEY_QUESTION_NUM to 1))
                .setInitialDelay(computeDelayUntilSunday19h(), TimeUnit.MILLISECONDS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresBatteryNotLow(true)
                        .build()
                )
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "gds_weekly",
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        private fun computeDelayUntilSunday19h(): Long {
            val now = LocalDateTime.now()
            var target = now.toLocalDate()
                .with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
                .atTime(19, 0)
            // If today is Sunday but 19:00 has already passed, move to next Sunday.
            if (!now.isBefore(target)) target = target.plusWeeks(1)
            return target.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() -
                    System.currentTimeMillis()
        }
    }
}

// ── Notification helper — used by GdsDeliveryWorker and GdsAnswerReceiver ──────
internal fun showGdsQuestion(context: Context, questionNum: Int) {
    ensureGdsChannel(context)

    fun pendingAnswer(answeredYes: Boolean): PendingIntent {
        val intent = Intent(context, GdsAnswerReceiver::class.java).apply {
            action = GdsAnswerReceiver.ACTION_ANSWER
            putExtra(GdsAnswerReceiver.EXTRA_QUESTION_NUM, questionNum)
            putExtra(GdsAnswerReceiver.EXTRA_ANSWERED_YES, answeredYes)
        }
        // Request codes must be unique per question+answer combination.
        val requestCode = questionNum * 10 + if (answeredYes) 1 else 2
        return PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    val dismissPi = PendingIntent.getBroadcast(
        context,
        questionNum * 10 + 3,
        Intent(context, GdsAnswerReceiver::class.java).apply {
            action = GdsAnswerReceiver.ACTION_DISMISSED
            putExtra(GdsAnswerReceiver.EXTRA_QUESTION_NUM, questionNum)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val notification = NotificationCompat.Builder(context, GDS_CHANNEL)
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle("SaathiSense Weekly Check-in  (Q$questionNum / 3)")
        .setContentText(GDS_QUESTIONS[questionNum - 1])
        .setStyle(NotificationCompat.BigTextStyle().bigText(GDS_QUESTIONS[questionNum - 1]))
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setAutoCancel(false)
        .setDeleteIntent(dismissPi)
        .addAction(0, "Yes", pendingAnswer(true))
        .addAction(0, "No", pendingAnswer(false))
        .build()

    (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
        .notify(GDS_NOTIFICATION_ID, notification)
}

private fun ensureGdsChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val channel = NotificationChannel(
            GDS_CHANNEL,
            "GDS-3 Weekly Check-in",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = "Weekly mental wellness screening questions" }
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(channel)
    }
}
