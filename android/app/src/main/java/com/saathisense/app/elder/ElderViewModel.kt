package com.saathisense.app.elder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.saathisense.app.data.room.CheckIn
import com.saathisense.app.data.room.CheckInDao
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject

data class ElderUiState(
    val elderName: String = "",
    val todayCheckIn: CheckIn? = null,
    val streakDays: Int = 0,
    val familyPhoneNumber: String = "",
    val isLoading: Boolean = true
)

@HiltViewModel
class ElderViewModel @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val checkInDao: CheckInDao
) : ViewModel() {

    private val _uiState = MutableStateFlow(ElderUiState())
    val uiState: StateFlow<ElderUiState> = _uiState.asStateFlow()

    private val today: String
        get() = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

    init {
        loadElderData()
    }

    private fun loadElderData() {
        viewModelScope.launch {
            val uid = auth.currentUser?.uid ?: return@launch
            try {
                val doc = firestore.collection("users").document(uid).get().await()
                val name = doc.getString("name") ?: "Friend"
                val familyUid = doc.getString("familyUid") ?: ""
                val familyPhone = if (familyUid.isNotEmpty()) {
                    firestore.collection("users").document(familyUid).get().await()
                        .getString("phone") ?: ""
                } else ""

                val todayCheckIn = checkInDao.getByDate(today)
                val streak = computeStreak()

                _uiState.value = ElderUiState(
                    elderName = name,
                    todayCheckIn = todayCheckIn,
                    streakDays = streak,
                    familyPhoneNumber = familyPhone,
                    isLoading = false
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(isLoading = false)
            }
        }
    }

    fun recordCheckIn(moodScore: Int) {
        viewModelScope.launch {
            val checkIn = CheckIn(
                date = today,
                moodScore = moodScore,
                recordedAt = System.currentTimeMillis(),
                synced = false
            )
            checkInDao.insert(checkIn)

            val uid = auth.currentUser?.uid ?: return@launch
            firestore.collection("users").document(uid)
                .collection("check_ins").document(today)
                .set(mapOf("moodScore" to moodScore, "recordedAt" to checkIn.recordedAt))
                .await()

            checkInDao.markSynced(listOf(today))

            val streak = computeStreak()
            _uiState.value = _uiState.value.copy(
                todayCheckIn = checkIn,
                streakDays = streak
            )
        }
    }

    private suspend fun computeStreak(): Int {
        var streak = 0
        var date = LocalDate.now()
        while (true) {
            val dateStr = date.format(DateTimeFormatter.ISO_LOCAL_DATE)
            val checkIn = checkInDao.getByDate(dateStr) ?: break
            streak++
            date = date.minusDays(1)
        }
        return streak
    }
}
