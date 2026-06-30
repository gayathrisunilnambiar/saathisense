package com.saathisense.app.sensing

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.*
import com.saathisense.app.data.supabase.ElderPhoneRow
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

// GDS-3 questions (standard scoring convention)
private val GDS3_QUESTIONS = listOf(
    "Are you basically satisfied with your life?",
    "Do you feel that your life is empty?",
    "Do you feel happy most of the time?"
)

@HiltWorker
class GdsDeliveryWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val supabase: SupabaseClient
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val uid = supabase.auth.currentUserOrNull()?.id ?: return Result.failure()

        val rows = supabase.from("elder_profiles")
            .select {
                filter { eq("elder_id", uid) }
                limit(1)
            }
            .decodeList<ElderPhoneRow>()
        val phone = rows.firstOrNull()?.whatsappPhone ?: return Result.failure()

        val watiToken = inputData.getString("wati_token") ?: return Result.failure()
        val watiPhoneId = inputData.getString("wati_phone_id") ?: return Result.failure()

        return try {
            sendGdsQuestionsViaWati(phone, watiToken, watiPhoneId, uid)
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    private fun sendGdsQuestionsViaWati(
        phone: String,
        token: String,
        phoneId: String,
        elderUid: String
    ) {
        val client = OkHttpClient()
        val mediaType = "application/json".toMediaType()

        GDS3_QUESTIONS.forEachIndexed { index, question ->
            val body = JSONObject().apply {
                put("messaging_product", "whatsapp")
                put("to", phone)
                put("type", "interactive")
                put("interactive", JSONObject().apply {
                    put("type", "button")
                    put("body", JSONObject().apply { put("text", "SaathiSense Weekly Check\n\nQ${index + 1}: $question") })
                    put("action", JSONObject().apply {
                        put("buttons", org.json.JSONArray().apply {
                            put(JSONObject().apply {
                                put("type", "reply")
                                put("reply", JSONObject().apply {
                                    put("id", "gds_${index + 1}_yes_${elderUid}")
                                    put("title", "Yes")
                                })
                            })
                            put(JSONObject().apply {
                                put("type", "reply")
                                put("reply", JSONObject().apply {
                                    put("id", "gds_${index + 1}_no_${elderUid}")
                                    put("title", "No")
                                })
                            })
                        })
                    })
                })
            }.toString().toRequestBody(mediaType)

            val request = Request.Builder()
                .url("https://api.wati.io/api/v1/sendInteractiveButtonsMessage?whatsappNumber=$phone")
                .addHeader("Authorization", "Bearer $token")
                .post(body)
                .build()

            client.newCall(request).execute().close()
            if (index < GDS3_QUESTIONS.size - 1) Thread.sleep(30_000)
        }
    }

    companion object {
        fun scheduleWeeklyJob(context: Context, watiToken: String, watiPhoneId: String) {
            val data = workDataOf(
                "wati_token" to watiToken,
                "wati_phone_id" to watiPhoneId
            )
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()

            val request = PeriodicWorkRequestBuilder<GdsDeliveryWorker>(7, TimeUnit.DAYS)
                .setConstraints(constraints)
                .setInputData(data)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "gds_weekly",
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
