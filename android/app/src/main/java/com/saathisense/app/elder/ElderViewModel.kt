package com.saathisense.app.elder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saathisense.app.data.room.CheckIn
import com.saathisense.app.data.room.CheckInDao
import com.saathisense.app.data.supabase.UserRow
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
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
    private val supabase: SupabaseClient,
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
            val uid = supabase.auth.currentUserOrNull()?.id ?: return@launch
            try {
                val users = supabase.from("users")
                    .select { filter { eq("id", uid) } }
                    .decodeList<UserRow>()
                val user = users.firstOrNull()
                val name = user?.name ?: "Friend"

                val todayCheckIn = checkInDao.getByDate(today)
                val streak = computeStreak()

                _uiState.value = ElderUiState(
                    elderName = name,
                    todayCheckIn = todayCheckIn,
                    streakDays = streak,
                    familyPhoneNumber = "",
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
            // SyncWorker will upload today's signal (including moodScore) to the backend.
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
