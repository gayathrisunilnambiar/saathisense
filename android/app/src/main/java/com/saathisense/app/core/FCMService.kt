package com.saathisense.app.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.saathisense.app.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

private const val CHANNEL_ALERT = "saathisense_alerts"

@AndroidEntryPoint
class FCMService : FirebaseMessagingService() {

    @Inject
    lateinit var auth: FirebaseAuth

    @Inject
    lateinit var firestore: FirebaseFirestore

    override fun onNewToken(token: String) {
        val uid = auth.currentUser?.uid ?: return
        CoroutineScope(Dispatchers.IO).launch {
            firestore.collection("users").document(uid)
                .collection("fcmTokens").document(token)
                .set(mapOf("token" to token, "updatedAt" to System.currentTimeMillis()))
                .await()
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val alertId = data["alertId"] ?: return
        val tier = data["tier"]?.toIntOrNull() ?: 1
        val elderUid = data["elderUid"] ?: ""
        val body = data["message"] ?: ""
        val title = data["title"] ?: buildTitle(tier)

        createAlertChannel()
        showAlertNotification(alertId, tier, title, body, elderUid)
    }

    private fun buildTitle(tier: Int): String {
        val badge = when (tier) {
            1 -> "🟡"
            2 -> "🟠"
            else -> "🔴"
        }
        return "SaathiSense $badge"
    }

    private fun showAlertNotification(
        alertId: String,
        tier: Int,
        title: String,
        body: String,
        elderUid: String
    ) {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager

        val viewIntent = Intent(this, MainActivity::class.java).apply {
            putExtra("alertId", alertId)
            putExtra("navigateTo", "coordination")
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val viewPi = PendingIntent.getActivity(
            this, alertId.hashCode(), viewIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val priority = if (tier >= 3) NotificationCompat.PRIORITY_MAX
        else NotificationCompat.PRIORITY_HIGH

        val notification = NotificationCompat.Builder(this, CHANNEL_ALERT)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(priority)
            .setContentIntent(viewPi)
            .setAutoCancel(true)
            .addAction(0, "View", viewPi)
            .build()

        nm.notify(alertId.hashCode(), notification)
    }

    private fun createAlertChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ALERT,
                "SaathiSense Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Wellness alerts for family members"
            }
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
    }
}
