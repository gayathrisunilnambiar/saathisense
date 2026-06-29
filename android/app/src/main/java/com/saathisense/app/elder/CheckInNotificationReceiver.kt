package com.saathisense.app.elder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.saathisense.app.MainActivity
import com.saathisense.app.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject

private const val CHANNEL_ID = "check_in_channel"
private const val NOTIFICATION_ID = 1001

// Action constants for notification quick replies
const val ACTION_MOOD_1 = "com.saathisense.app.MOOD_1"
const val ACTION_MOOD_2 = "com.saathisense.app.MOOD_2"
const val ACTION_MOOD_3 = "com.saathisense.app.MOOD_3"
const val ACTION_MOOD_4 = "com.saathisense.app.MOOD_4"
const val ACTION_MOOD_5 = "com.saathisense.app.MOOD_5"
const val EXTRA_MOOD_SCORE = "mood_score"

@AndroidEntryPoint
class CheckInNotificationReceiver : BroadcastReceiver() {

    @Inject
    lateinit var checkInDao: com.saathisense.app.data.room.CheckInDao

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_MOOD_1, ACTION_MOOD_2, ACTION_MOOD_3, ACTION_MOOD_4, ACTION_MOOD_5 -> {
                val score = intent.getIntExtra(EXTRA_MOOD_SCORE, 3)
                recordMoodFromNotification(context, score)
            }
            else -> showCheckInNotification(context)
        }
    }

    private fun showCheckInNotification(context: Context) {
        createNotificationChannel(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val openAppIntent = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val emojis = listOf("😊" to 1, "🙂" to 2, "😐" to 3, "😔" to 4, "😢" to 5)
        val actions = emojis.map { (emoji, score) ->
            val actionIntent = Intent(context, CheckInNotificationReceiver::class.java).apply {
                action = "com.saathisense.app.MOOD_$score"
                putExtra(EXTRA_MOOD_SCORE, score)
            }
            val pi = PendingIntent.getBroadcast(
                context, score,
                actionIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            NotificationCompat.Action.Builder(0, emoji, pi).build()
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Good morning! How are you feeling today?")
            .setContentText("Tap an emoji to check in  😊🙂😐😔😢")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openAppIntent)
            .setAutoCancel(true)
            .apply { actions.forEach { addAction(it) } }
            .build()

        nm.notify(NOTIFICATION_ID, notification)
    }

    private fun recordMoodFromNotification(context: Context, score: Int) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIFICATION_ID)

        CoroutineScope(Dispatchers.IO).launch {
            val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
            checkInDao.insert(
                com.saathisense.app.data.room.CheckIn(
                    date = today,
                    moodScore = score,
                    recordedAt = System.currentTimeMillis(),
                    synced = false
                )
            )
        }

        // Show confirmation notification
        createNotificationChannel(context)
        val nm2 = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val confirmNotification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Thank you!")
            .setContentText("Check-in recorded ✓")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        nm2.notify(NOTIFICATION_ID + 1, confirmNotification)
    }

    private fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Daily Check-in",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Daily mood check-in reminder"
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }
}
