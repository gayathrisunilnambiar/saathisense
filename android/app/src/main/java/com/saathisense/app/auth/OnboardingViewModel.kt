package com.saathisense.app.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saathisense.app.core.FcmTokenRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import javax.inject.Inject

data class ElderProfile(
    val name: String = "",
    val age: Int = 0,
    val languages: List<String> = emptyList(),
    val neighbourhood: String = "",
    val interests: List<String> = emptyList(),
    val mobilityLevel: String = "Mobile",
    val preferredWakeHour: Int = 7,
    val preferredWakeMinute: Int = 0,
    val phone: String = ""
)

sealed class OnboardingUiState {
    object Idle : OnboardingUiState()
    object Loading : OnboardingUiState()
    data class Step2(val familyUid: String) : OnboardingUiState()
    data class Step3(val joinCode: String, val elderName: String) : OnboardingUiState()
    data class Error(val message: String) : OnboardingUiState()
    object Done : OnboardingUiState()
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val supabase: SupabaseClient,
    private val fcmTokenRepository: FcmTokenRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<OnboardingUiState>(OnboardingUiState.Idle)
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    fun createFamilyAccount(email: String, password: String) {
        viewModelScope.launch {
            _uiState.value = OnboardingUiState.Loading
            try {
                supabase.auth.signUpWith(Email) {
                    this.email = email
                    this.password = password
                }
                val uid = supabase.auth.currentUserOrNull()?.id
                    ?: throw Exception("No user ID returned after sign-up")

                supabase.from("users").insert(buildJsonObject {
                    put("id", uid)
                    put("role", "FAMILY")
                    put("name", email.substringBefore("@"))
                })

                fcmTokenRepository.flushPendingToken()
                _uiState.value = OnboardingUiState.Step2(uid)
            } catch (e: Exception) {
                _uiState.value = OnboardingUiState.Error(e.message ?: "Account creation failed")
            }
        }
    }

    fun registerElderAndGenerateCode(familyUid: String, profile: ElderProfile) {
        viewModelScope.launch {
            _uiState.value = OnboardingUiState.Loading
            try {
                val code = generateJoinCode()
                val profileJson = buildJsonObject {
                    put("name", profile.name)
                    put("age", profile.age)
                    putJsonArray("languages") { profile.languages.forEach { add(it) } }
                    put("neighbourhood", profile.neighbourhood)
                    putJsonArray("interests") { profile.interests.forEach { add(it) } }
                    put("mobilityLevel", profile.mobilityLevel)
                    put("preferredWakeHour", profile.preferredWakeHour)
                    put("preferredWakeMinute", profile.preferredWakeMinute)
                    put("phone", profile.phone)
                }

                supabase.from("family_links").insert(buildJsonObject {
                    put("code", code)
                    put("family_id", familyUid)
                    put("elder_name", profile.name)
                    put("elder_profile", profileJson)
                    put("used", false)
                })

                // Update the family user's name to the name they provided.
                supabase.from("users").update(buildJsonObject {
                    put("name", profile.name.ifEmpty { "Family" })
                }) {
                    filter { eq("id", familyUid) }
                }

                _uiState.value = OnboardingUiState.Step3(code, profile.name)
            } catch (e: Exception) {
                _uiState.value = OnboardingUiState.Error(e.message ?: "Registration failed")
            }
        }
    }

    fun completeOnboarding() {
        _uiState.value = OnboardingUiState.Done
    }

    private fun generateJoinCode(): String {
        val chars = "0123456789"
        return (1..6).map { chars.random() }.joinToString("")
    }
}
