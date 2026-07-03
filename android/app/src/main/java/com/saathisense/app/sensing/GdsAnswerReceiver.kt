package com.saathisense.app.sensing

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.*
import java.util.concurrent.TimeUnit

class GdsAnswerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_ANSWER -> handleAnswer(context, intent)
            ACTION_DISMISSED -> handleDismiss(context, intent)
        }
    }

    private fun handleAnswer(context: Context, intent: Intent) {
        val qNum = intent.getIntExtra(EXTRA_QUESTION_NUM, 1)
        val answeredYes = intent.getBooleanExtra(EXTRA_ANSWERED_YES, false)

        val prefs = context.getSharedPreferences(GDS_PREFS, Context.MODE_PRIVATE)
        prefs.edit()
            .putInt(answerKey(qNum), if (answeredYes) 1 else 0)
            .putInt(KEY_RETRY_COUNT, 0)
            .apply()

        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .cancel(GDS_NOTIFICATION_ID)

        if (qNum < 3) {
            prefs.edit().putInt(KEY_CURRENT_Q, qNum + 1).apply()
            showGdsQuestion(context, qNum + 1)
        } else {
            // All three answered — hand off to GdsCompletionWorker.
            val weekStart = prefs.getString(KEY_WEEK_START, "") ?: ""
            val q1Yes = prefs.getInt(KEY_Q1_ANS, -1) == 1
            val q2Yes = prefs.getInt(KEY_Q2_ANS, -1) == 1
            val q3Yes = prefs.getInt(KEY_Q3_ANS, -1) == 1

            WorkManager.getInstance(context).enqueue(
                OneTimeWorkRequestBuilder<GdsCompletionWorker>()
                    .setInputData(workDataOf(
                        GdsCompletionWorker.KEY_WEEK_START to weekStart,
                        GdsCompletionWorker.KEY_Q1_YES to q1Yes,
                        GdsCompletionWorker.KEY_Q2_YES to q2Yes,
                        GdsCompletionWorker.KEY_Q3_YES to q3Yes,
                        GdsCompletionWorker.KEY_COMPLETE to true,
                    ))
                    .build()
            )
            prefs.edit().clear().apply()
        }
    }

    private fun handleDismiss(context: Context, intent: Intent) {
        val qNum = intent.getIntExtra(EXTRA_QUESTION_NUM, 1)
        val prefs = context.getSharedPreferences(GDS_PREFS, Context.MODE_PRIVATE)
        val retryCount = prefs.getInt(KEY_RETRY_COUNT, 0)

        if (retryCount < 2) {
            prefs.edit().putInt(KEY_RETRY_COUNT, retryCount + 1).apply()
            // Re-show the same question 2 hours later.
            WorkManager.getInstance(context).enqueue(
                OneTimeWorkRequestBuilder<GdsDeliveryWorker>()
                    .setInputData(workDataOf(GdsDeliveryWorker.KEY_QUESTION_NUM to qNum))
                    .setInitialDelay(2, TimeUnit.HOURS)
                    .build()
            )
        } else {
            // Max retries exhausted — record this week as incomplete.
            val weekStart = prefs.getString(KEY_WEEK_START, "") ?: ""
            if (weekStart.isNotEmpty()) {
                WorkManager.getInstance(context).enqueue(
                    OneTimeWorkRequestBuilder<GdsCompletionWorker>()
                        .setInputData(workDataOf(
                            GdsCompletionWorker.KEY_WEEK_START to weekStart,
                            GdsCompletionWorker.KEY_COMPLETE to false,
                        ))
                        .build()
                )
            }
            prefs.edit().clear().apply()
        }
    }

    private fun answerKey(q: Int) = when (q) {
        1 -> KEY_Q1_ANS
        2 -> KEY_Q2_ANS
        else -> KEY_Q3_ANS
    }

    companion object {
        const val ACTION_ANSWER = "com.saathisense.app.GDS_ANSWER"
        const val ACTION_DISMISSED = "com.saathisense.app.GDS_DISMISSED"
        const val EXTRA_QUESTION_NUM = "question_num"
        const val EXTRA_ANSWERED_YES = "answered_yes"
    }
}
