package com.saathisense.app.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.firebase.auth.FirebaseAuth
import com.saathisense.app.elder.scheduleCheckInAlarmIfElder
import com.saathisense.app.sensing.SensingWorker

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        SensingWorker.scheduleDailyJob(context)
        scheduleCheckInAlarmIfElder(context)
    }
}

fun scheduleCheckInAlarmIfElder(context: Context) {
    // Re-schedule check-in notification on boot (ELDER role only)
    // The alarm is set in ElderHomeScreen on first launch; re-schedule it here
    val prefs = context.getSharedPreferences("saathisense_prefs", Context.MODE_PRIVATE)
    val isElder = prefs.getBoolean("is_elder", false)
    if (isElder) {
        val intent = Intent(context, com.saathisense.app.elder.CheckInNotificationReceiver::class.java)
        val pi = android.app.PendingIntent.getBroadcast(
            context, 0, intent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        val am = context.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
        val calendar = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 8)
            set(java.util.Calendar.MINUTE, 30)
            set(java.util.Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(java.util.Calendar.DAY_OF_YEAR, 1)
        }
        am.setInexactRepeating(
            android.app.AlarmManager.RTC_WAKEUP,
            calendar.timeInMillis,
            android.app.AlarmManager.INTERVAL_DAY,
            pi
        )
    }
}
