package com.saathisense.app.data.supabase

import com.saathisense.app.data.api.AlertDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class UserRow(
    val id: String,
    val role: String,
    val name: String,
    @SerialName("elder_id") val elderId: String? = null,
    @SerialName("family_id") val familyId: String? = null,
)

@Serializable
data class FamilyLinkRow(
    val code: String,
    @SerialName("family_id") val familyId: String,
    @SerialName("elder_name") val elderName: String,
    @SerialName("elder_profile") val elderProfile: JsonObject? = null,
    val used: Boolean = false,
    @SerialName("expires_at") val expiresAt: String = "",
)

@Serializable
data class AlertRow(
    val id: String,
    @SerialName("elder_id") val elderId: String,
    val tier: Int,
    @SerialName("consecutive_anomalous_days") val consecutiveAnomalousDays: Int,
    @SerialName("top_signal") val topSignal: String,
    @SerialName("suggested_actions") val suggestedActions: List<String>,
    @SerialName("created_at") val createdAt: String = "",
    val status: String,
) {
    fun toDto() = AlertDto(
        id = id,
        elderUid = elderId,
        tier = tier,
        consecutiveAnomalousDays = consecutiveAnomalousDays,
        topSignal = topSignal,
        suggestedActions = suggestedActions,
        createdAt = runCatching {
            java.time.Instant.parse(createdAt).toEpochMilli()
        }.getOrDefault(0L),
        status = status,
    )
}

@Serializable
data class DailySignalRow(
    val date: String,
    @SerialName("mood_score") val moodScore: Float? = null,
)

@Serializable
data class ElderPhoneRow(
    @SerialName("whatsapp_phone") val whatsappPhone: String? = null,
)

@Serializable
data class AlertReadRow(
    @SerialName("alert_id") val alertId: String,
    @SerialName("user_id") val userId: String,
    @SerialName("read_at") val readAt: String = "",
)

@Serializable
data class UserTokenRow(
    @SerialName("fcm_tokens") val fcmTokens: List<String> = emptyList(),
)
