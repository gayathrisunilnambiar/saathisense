package com.saathisense.app.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Locale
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
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore
) : ViewModel() {

    private val _uiState = MutableStateFlow<OnboardingUiState>(OnboardingUiState.Idle)
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    fun createFamilyAccount(email: String, password: String) {
        viewModelScope.launch {
            _uiState.value = OnboardingUiState.Loading
            try {
                val result = auth.createUserWithEmailAndPassword(email, password).await()
                val uid = result.user?.uid ?: throw Exception("No UID returned")
                firestore.collection("users").document(uid).set(
                    mapOf("role" to "FAMILY", "email" to email, "createdAt" to System.currentTimeMillis())
                ).await()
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
                val profileMap = mapOf(
                    "name" to profile.name,
                    "age" to profile.age,
                    "languages" to profile.languages,
                    "neighbourhood" to profile.neighbourhood,
                    "interests" to profile.interests,
                    "mobilityLevel" to profile.mobilityLevel,
                    "preferredWakeHour" to profile.preferredWakeHour,
                    "preferredWakeMinute" to profile.preferredWakeMinute,
                    "phone" to profile.phone
                )
                firestore.collection("family_links").document(code).set(
                    mapOf(
                        "familyUid" to familyUid,
                        "elderName" to profile.name,
                        "elderProfile" to profileMap,
                        "createdAt" to System.currentTimeMillis(),
                        "used" to false
                    )
                ).await()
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
