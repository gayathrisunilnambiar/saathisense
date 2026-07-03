package com.saathisense.app.elder

import android.app.AppOpsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import androidx.core.content.ContextCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saathisense.app.data.room.CheckIn
import com.saathisense.app.data.room.CheckInDao
import com.saathisense.app.data.room.DailySignal
import com.saathisense.app.data.room.DailySignalDao
import com.saathisense.app.data.supabase.UserRow
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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

data class DebugInfo(
    val authUid: String?,
    val role: String,
    val usageStatsGranted: Boolean,
    val callLogGranted: Boolean,
    val lastSignal: DailySignal?,
    val lastSyncTimestamp: Long?,
)

@HiltViewModel
class ElderViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val supabase: SupabaseClient,
    private val checkInDao: CheckInDao,
    private val dailySignalDao: DailySignalDao,
    private val dataStore: DataStore<Preferences>,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ElderUiState())
    val uiState: StateFlow<ElderUiState> = _uiState.asStateFlow()

    private val _debugInfo = MutableStateFlow<DebugInfo?>(null)
    val debugInfo: StateFlow<DebugInfo?> = _debugInfo.asStateFlow()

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

    fun loadDebugInfo(role: String) {
        viewModelScope.launch {
            _debugInfo.value = null  // reset so the overlay shows a loading state

            try {
                val uid = supabase.auth.currentUserOrNull()?.id

                val appOps = appContext.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
                val usageStatsMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    appOps.unsafeCheckOpNoThrow(
                        AppOpsManager.OPSTR_GET_USAGE_STATS,
                        Process.myUid(),
                        appContext.packageName,
                    )
                } else {
                    @Suppress("DEPRECATION")
                    appOps.checkOpNoThrow(
                        AppOpsManager.OPSTR_GET_USAGE_STATS,
                        Process.myUid(),
                        appContext.packageName,
                    )
                }

                val callLogGranted = ContextCompat.checkSelfPermission(
                    appContext,
                    android.Manifest.permission.READ_CALL_LOG,
                ) == PackageManager.PERMISSION_GRANTED

                val lastSignal = uid?.let { dailySignalDao.getRecent(it, 1).firstOrNull() }
                val lastSync = dataStore.data.first()[KEY_LAST_SYNC_TS]

                _debugInfo.value = DebugInfo(
                    authUid = uid,
                    role = role,
                    usageStatsGranted = usageStatsMode == AppOpsManager.MODE_ALLOWED,
                    callLogGranted = callLogGranted,
                    lastSignal = lastSignal,
                    lastSyncTimestamp = lastSync,
                )
            } catch (e: Exception) {
                _debugInfo.value = DebugInfo(
                    authUid = null,
                    role = role,
                    usageStatsGranted = false,
                    callLogGranted = false,
                    lastSignal = null,
                    lastSyncTimestamp = null,
                )
            }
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

    companion object {
        private val KEY_LAST_SYNC_TS = longPreferencesKey("last_sync_timestamp")
    }
}
