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
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

sealed class JoinUiState {
    object Idle : JoinUiState()
    object Loading : JoinUiState()
    data class Error(val message: String) : JoinUiState()
    object Success : JoinUiState()
}

@HiltViewModel
class ElderJoinViewModel @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore
) : ViewModel() {

    private val _uiState = MutableStateFlow<JoinUiState>(JoinUiState.Idle)
    val uiState: StateFlow<JoinUiState> = _uiState.asStateFlow()

    fun joinWithCode(code: String) {
        viewModelScope.launch {
            _uiState.value = JoinUiState.Loading
            try {
                val linkDoc = firestore.collection("family_links").document(code).get().await()
                if (!linkDoc.exists() || linkDoc.getBoolean("used") == true) {
                    _uiState.value = JoinUiState.Error("Invalid or already used code. Please check with your family member.")
                    return@launch
                }

                val familyUid = linkDoc.getString("familyUid") ?: throw Exception("Invalid link data")
                val elderName = linkDoc.getString("elderName") ?: "Elder"
                @Suppress("UNCHECKED_CAST")
                val elderProfile = linkDoc.get("elderProfile") as? Map<String, Any> ?: emptyMap()

                val result = auth.signInAnonymously().await()
                val elderUid = result.user?.uid ?: throw Exception("Auth failed")

                val batch = firestore.batch()
                batch.set(
                    firestore.collection("users").document(elderUid),
                    mapOf(
                        "role" to "ELDER",
                        "familyUid" to familyUid,
                        "name" to elderName,
                        "profile" to elderProfile,
                        "joinedAt" to System.currentTimeMillis()
                    )
                )
                batch.update(
                    firestore.collection("users").document(familyUid),
                    "elderUid", elderUid
                )
                batch.update(
                    firestore.collection("family_links").document(code),
                    "used", true
                )
                batch.commit().await()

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
            modifier = Modifier.fillMaxWidth().height(64.dp)
        ) {
            if (uiState is JoinUiState.Loading) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            } else {
                Text("Join", fontSize = 22.sp)
            }
        }
    }
}
