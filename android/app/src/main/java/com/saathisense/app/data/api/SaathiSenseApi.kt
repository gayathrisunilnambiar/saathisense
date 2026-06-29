package com.saathisense.app.data.api

import com.saathisense.app.data.room.DailySignal
import retrofit2.http.*

data class SignalBatchRequest(val signals: List<SignalDto>)

data class SignalDto(
    val date: String,
    val elderUid: String,
    val moodScore: Float,
    val gds3Score: Float,
    val entertainmentMin: Float,
    val socialMin: Float,
    val totalScreenMin: Float,
    val callCount: Int,
    val callDurationMin: Float,
    val firstUnlockHour: Float
)

data class WellnessScoreDto(
    val elderUid: String,
    val date: String,
    val prediction: Int,
    val confidence: Float,
    val deltaVector: Map<String, Float>,
    val topSignal: String,
    val status: String
)

data class AlertDto(
    val id: String,
    val elderUid: String,
    val tier: Int,
    val consecutiveAnomalousDays: Int,
    val topSignal: String,
    val suggestedActions: List<String>,
    val createdAt: Long,
    val status: String
)

fun DailySignal.toDto() = SignalDto(
    date = date,
    elderUid = elderUid,
    moodScore = moodScore,
    gds3Score = gds3Score,
    entertainmentMin = entertainmentMin,
    socialMin = socialMin,
    totalScreenMin = totalScreenMin,
    callCount = callCount,
    callDurationMin = callDurationMin,
    firstUnlockHour = firstUnlockHour
)

interface SaathiSenseApi {
    @POST("api/signals/batch")
    suspend fun uploadSignals(
        @Header("Authorization") bearerToken: String,
        @Body request: SignalBatchRequest
    )

    @GET("api/scores/{elderUid}")
    suspend fun getScores(
        @Header("Authorization") bearerToken: String,
        @Path("elderUid") elderUid: String
    ): List<WellnessScoreDto>

    @GET("api/alerts/{elderUid}")
    suspend fun getAlerts(
        @Header("Authorization") bearerToken: String,
        @Path("elderUid") elderUid: String
    ): List<AlertDto>

    @GET("health")
    suspend fun healthCheck()
}
