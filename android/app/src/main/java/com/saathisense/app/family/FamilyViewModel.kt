package com.saathisense.app.family

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.saathisense.app.data.api.AlertDto
import com.saathisense.app.data.api.SaathiSenseApi
import com.saathisense.app.data.api.WellnessScoreDto
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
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
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val api: SaathiSenseApi
) : ViewModel() {

    private val _uiState = MutableStateFlow(FamilyUiState())
    val uiState: StateFlow<FamilyUiState> = _uiState.asStateFlow()

    init {
        loadFamilyData()
    }

    private fun loadFamilyData() {
        viewModelScope.launch {
            val uid = auth.currentUser?.uid ?: return@launch
            try {
                val familyDoc = firestore.collection("users").document(uid).get().await()
                val elderUid = familyDoc.getString("elderUid") ?: ""
                if (elderUid.isEmpty()) {
                    _uiState.value = _uiState.value.copy(isLoading = false)
                    return@launch
                }

                val elderDoc = firestore.collection("users").document(elderUid).get().await()
                val elderName = elderDoc.getString("name") ?: "Elder"

                // Listen to elder check-ins in real time
                listenToElderCheckins(elderUid, elderName)
                loadScoresAndAlerts(elderUid, elderName)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(isLoading = false, error = e.message)
            }
        }
    }

    private fun listenToElderCheckins(elderUid: String, elderName: String) {
        val today = java.time.LocalDate.now().toString()
        firestore.collection("users").document(elderUid)
            .collection("check_ins").document(today)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot != null && snapshot.exists()) {
                    val ts = snapshot.getLong("recordedAt") ?: 0L
                    val time = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault())
                        .format(java.util.Date(ts))
                    _uiState.value = _uiState.value.copy(
                        elderName = elderName,
                        elderUid = elderUid,
                        todayCheckedIn = true,
                        lastCheckInTime = time,
                        isLoading = false
                    )
                } else {
                    _uiState.value = _uiState.value.copy(
                        elderName = elderName,
                        elderUid = elderUid,
                        todayCheckedIn = false,
                        isLoading = false
                    )
                }
            }

        // Real-time alerts listener
        firestore.collection("alerts")
            .whereEqualTo("elderUid", elderUid)
            .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, _ ->
                val alerts = snapshot?.documents?.mapNotNull { doc ->
                    try {
                        AlertDto(
                            id = doc.id,
                            elderUid = doc.getString("elderUid") ?: "",
                            tier = (doc.getLong("tier") ?: 1L).toInt(),
                            consecutiveAnomalousDays = (doc.getLong("consecutiveAnomalousDays") ?: 0L).toInt(),
                            topSignal = doc.getString("topSignal") ?: "",
                            suggestedActions = (doc.get("suggestedActions") as? List<*>)
                                ?.filterIsInstance<String>() ?: emptyList(),
                            createdAt = doc.getLong("createdAt") ?: 0L,
                            status = doc.getString("status") ?: "unread"
                        )
                    } catch (e: Exception) { null }
                } ?: emptyList()
                _uiState.value = _uiState.value.copy(alerts = alerts)
            }
    }

    private suspend fun loadScoresAndAlerts(elderUid: String, elderName: String) {
        try {
            val token = auth.currentUser?.getIdToken(false)?.await()?.token ?: return
            val scores = api.getScores("Bearer $token", elderUid)
            _uiState.value = _uiState.value.copy(recentScores = scores)
        } catch (e: Exception) {
            // Backend may not be up during development — swallow gracefully
        }
    }

    fun claimAction(alertId: String, action: String) {
        viewModelScope.launch {
            val uid = auth.currentUser?.uid ?: return@launch
            val familyDoc = firestore.collection("users").document(uid).get().await()
            val claimantName = familyDoc.getString("email") ?: "A family member"

            firestore.collection("alerts").document(alertId)
                .update(
                    mapOf(
                        "status" to "claimed",
                        "claimedBy" to uid,
                        "claimedByName" to claimantName,
                        "claimedAction" to action,
                        "claimedAt" to System.currentTimeMillis()
                    )
                ).await()
        }
    }

    fun resolveAlert(alertId: String, outcome: String) {
        viewModelScope.launch {
            firestore.collection("alerts").document(alertId)
                .update(
                    mapOf(
                        "status" to "resolved",
                        "outcome" to outcome,
                        "resolvedAt" to System.currentTimeMillis()
                    )
                ).await()
        }
    }

    fun markAlertRead(alertId: String) {
        viewModelScope.launch {
            firestore.collection("alerts").document(alertId)
                .update("status", "read").await()
        }
    }
}
