package com.saathisense.app.auth

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saathisense.app.core.FcmTokenRepository
import com.saathisense.app.data.supabase.FamilyLinkRow
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.time.Instant
import javax.inject.Inject

sealed class JoinUiState {
    object Idle : JoinUiState()
    object Loading : JoinUiState()
    data class Error(val message: String) : JoinUiState()
    object Success : JoinUiState()
}

@HiltViewModel
class ElderJoinViewModel @Inject constructor(
    private val supabase: SupabaseClient,
    private val fcmTokenRepository: FcmTokenRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<JoinUiState>(JoinUiState.Idle)
    val uiState: StateFlow<JoinUiState> = _uiState.asStateFlow()

    fun joinWithCode(code: String) {
        viewModelScope.launch {
            _uiState.value = JoinUiState.Loading
            try {
                // 1. Validate the join code.
                val links = supabase.from("family_links")
                    .select { filter { eq("code", code) } }
                    .decodeList<FamilyLinkRow>()
                val link = links.firstOrNull()

                if (link == null || link.used) {
                    _uiState.value = JoinUiState.Error(
                        "Invalid or already used code. Please check with your family member."
                    )
                    return@launch
                }

                val expiresAt = runCatching { Instant.parse(link.expiresAt) }.getOrNull()
                if (expiresAt != null && Instant.now().isAfter(expiresAt)) {
                    _uiState.value = JoinUiState.Error("This code has expired. Ask your family member for a new one.")
                    return@launch
                }

                // 2. Sign in anonymously.
                supabase.auth.signInAnonymously()
                val elderUid = supabase.auth.currentUserOrNull()?.id
                    ?: throw Exception("Anonymous sign-in failed")

                // 3. Create the elder's user record.
                supabase.from("users").insert(buildJsonObject {
                    put("id", elderUid)
                    put("role", "ELDER")
                    put("name", link.elderName)
                    put("family_id", link.familyId)
                })

                // 4. Insert elder profile from the stored JSON blob.
                val p = link.elderProfile
                if (p != null) {
                    supabase.from("elder_profiles").insert(buildJsonObject {
                        put("elder_id", elderUid)
                        p["age"]?.jsonPrimitive?.intOrNull?.let { put("age", it) }
                        p["neighbourhood"]?.jsonPrimitive?.contentOrNull?.let { put("neighbourhood", it) }
                        p["mobilityLevel"]?.jsonPrimitive?.contentOrNull?.let { put("mobility_level", it) }
                        p["preferredWakeHour"]?.jsonPrimitive?.intOrNull?.let { put("preferred_wake_hour", it) }
                        p["preferredWakeMinute"]?.jsonPrimitive?.intOrNull?.let { put("preferred_wake_minute", it) }
                        p["phone"]?.jsonPrimitive?.contentOrNull?.let { put("whatsapp_phone", it) }
                        val langs = p["languages"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
                        putJsonArray("languages") { langs.forEach { add(it) } }
                        val interests = p["interests"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
                        putJsonArray("interests") { interests.forEach { add(it) } }
                    })
                }

                // 5. Link the family user to this elder and mark the code as used.
                supabase.from("users").update(buildJsonObject {
                    put("elder_id", elderUid)
                }) {
                    filter { eq("id", link.familyId) }
                }

                supabase.from("family_links").update(buildJsonObject {
                    put("used", true)
                    put("used_at", Instant.now().toString())
                    put("elder_id", elderUid)
                }) {
                    filter { eq("code", code) }
                }

                fcmTokenRepository.flushPendingToken()
                _uiState.value = JoinUiState.Success
            } catch (e: Exception) {
                _uiState.value = JoinUiState.Error(e.message ?: "Failed to join. Please try again.")
            }
        }
    }
}

@Composable
fun ElderJoinScreen(
    onJoined: () -> Unit,
    viewModel: ElderJoinViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    var code by remember { mutableStateOf("") }

    LaunchedEffect(uiState) {
        if (uiState is JoinUiState.Success) onJoined()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Welcome!",
            style = MaterialTheme.typography.displayMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Enter the 6-digit code your family shared with you",
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(32.dp))

        OutlinedTextField(
            value = code,
            onValueChange = { if (it.length <= 6) code = it.filter { c -> c.isDigit() } },
            label = { Text("6-digit code") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.displayMedium.copy(textAlign = TextAlign.Center)
        )

        if (uiState is JoinUiState.Error) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = (uiState as JoinUiState.Error).message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.height(32.dp))

        Button(
            onClick = { viewModel.joinWithCode(code) },
            enabled = code.length == 6 && uiState !is JoinUiState.Loading,
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
        ) {
            if (uiState is JoinUiState.Loading) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            } else {
                Text("Join", fontSize = 22.sp)
            }
        }
    }
}
