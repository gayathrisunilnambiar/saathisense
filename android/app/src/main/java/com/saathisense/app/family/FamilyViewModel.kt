package com.saathisense.app.family

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saathisense.app.data.api.AlertDto
import com.saathisense.app.data.api.SaathiSenseApi
import com.saathisense.app.data.api.WellnessScoreDto
import com.saathisense.app.data.supabase.AlertReadRow
import com.saathisense.app.data.supabase.AlertRow
import com.saathisense.app.data.supabase.DailySignalRow
import com.saathisense.app.data.supabase.UserRow
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.Instant
import javax.inject.Inject

data class FamilyUiState(
    val elderName: String = "",
    val elderUid: String = "",
    val todayCheckedIn: Boolean = false,
    val lastCheckInTime: String = "",
    val recentScores: List<WellnessScoreDto> = emptyList(),
    val alerts: List<AlertDto> = emptyList(),
    val familyMembers: List<FamilyMember> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null
)

data class FamilyMember(
    val uid: String,
    val name: String,
    val alertsHandled: Int = 0
)

@HiltViewModel
class FamilyViewModel @Inject constructor(
    private val supabase: SupabaseClient,
    private val api: SaathiSenseApi
) : ViewModel() {

    private val _uiState = MutableStateFlow(FamilyUiState())
    val uiState: StateFlow<FamilyUiState> = _uiState.asStateFlow()

    private var alertsChannel: io.github.jan.supabase.realtime.RealtimeChannel? = null

    init {
        loadFamilyData()
    }

    private fun loadFamilyData() {
        viewModelScope.launch {
            val uid = supabase.auth.currentUserOrNull()?.id ?: return@launch
            try {
                val users = supabase.from("users")
                    .select { filter { eq("id", uid) } }
                    .decodeList<UserRow>()
                val familyUser = users.firstOrNull() ?: return@launch
                val elderUid = familyUser.elderId ?: ""
                if (elderUid.isEmpty()) {
                    _uiState.value = _uiState.value.copy(isLoading = false)
                    return@launch
                }

                val elderUsers = supabase.from("users")
                    .select { filter { eq("id", elderUid) } }
                    .decodeList<UserRow>()
                val elderName = elderUsers.firstOrNull()?.name ?: "Elder"

                _uiState.value = _uiState.value.copy(
                    elderUid = elderUid,
                    elderName = elderName,
                )

                loadTodayCheckIn(elderUid, elderName)
                loadAlertsFromDb(elderUid)
                loadScores(elderUid)
                subscribeToAlerts(elderUid)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(isLoading = false, error = e.message)
            }
        }
    }

    private suspend fun loadTodayCheckIn(elderUid: String, elderName: String) {
        val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
        val rows = supabase.from("daily_signals")
            .select {
                filter {
                    eq("elder_id", elderUid)
                    eq("date", today)
                }
                limit(1)
            }
            .decodeList<DailySignalRow>()
        val signal = rows.firstOrNull()
        val checkedIn = signal?.moodScore?.let { it != -1f } ?: false
        _uiState.value = _uiState.value.copy(
            elderName = elderName,
            elderUid = elderUid,
            todayCheckedIn = checkedIn,
            isLoading = false,
        )
    }

    private suspend fun loadAlertsFromDb(elderUid: String) {
        val rows = supabase.from("alerts")
            .select {
                filter { eq("elder_id", elderUid) }
                order("created_at", ascending = false)
                limit(50)
            }
            .decodeList<AlertRow>()
        _uiState.value = _uiState.value.copy(alerts = rows.map { it.toDto() })
    }

    private suspend fun loadScores(elderUid: String) {
        try {
            val scores = api.getScores(elderUid)
            _uiState.value = _uiState.value.copy(recentScores = scores)
        } catch (e: Exception) {
            // Backend may not be up during development — swallow gracefully
        }
    }

    private fun subscribeToAlerts(elderUid: String) {
        val channel = supabase.channel("family-alerts-$elderUid")
        alertsChannel = channel

        val insertFlow = channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "alerts"
            filter = "elder_id=eq.$elderUid"
        }
        val updateFlow = channel.postgresChangeFlow<PostgresAction.Update>(schema = "public") {
            table = "alerts"
            filter = "elder_id=eq.$elderUid"
        }

        merge(insertFlow, updateFlow)
            .onEach { viewModelScope.launch { loadAlertsFromDb(elderUid) } }
            .launchIn(viewModelScope)

        viewModelScope.launch { channel.subscribe() }
    }

    fun claimAction(alertId: String, action: String) {
        viewModelScope.launch {
            val uid = supabase.auth.currentUserOrNull()?.id ?: return@launch
            supabase.from("alerts").update(buildJsonObject {
                put("status", "claimed")
                put("claimed_by", uid)
                put("claimed_action", action)
                put("claimed_at", Instant.now().toString())
            }) {
                filter { eq("id", alertId) }
            }
        }
    }

    fun resolveAlert(alertId: String, outcome: String) {
        viewModelScope.launch {
            supabase.from("alerts").update(buildJsonObject {
                put("status", "resolved")
                put("outcome", outcome)
                put("resolved_at", Instant.now().toString())
            }) {
                filter { eq("id", alertId) }
            }
        }
    }

    fun markAlertRead(alertId: String) {
        viewModelScope.launch {
            val uid = supabase.auth.currentUserOrNull()?.id ?: return@launch
            // Update the alert status for the UI.
            supabase.from("alerts").update(buildJsonObject {
                put("status", "read")
            }) {
                filter { eq("id", alertId) }
            }
            // Insert a read receipt so all family members can see who has viewed the alert.
            supabase.from("alert_reads").upsert(buildJsonObject {
                put("alert_id", alertId)
                put("user_id", uid)
            })
        }
    }

    suspend fun getAlertReads(alertId: String): List<AlertReadRow> = runCatching {
        supabase.from("alert_reads")
            .select { filter { eq("alert_id", alertId) } }
            .decodeList<AlertReadRow>()
    }.getOrDefault(emptyList())

    override fun onCleared() {
        super.onCleared()
        viewModelScope.launch {
            alertsChannel?.unsubscribe()
        }
    }
}
