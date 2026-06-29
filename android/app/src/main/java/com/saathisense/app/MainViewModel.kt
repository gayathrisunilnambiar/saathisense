package com.saathisense.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.saathisense.app.core.models.AuthState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore
) : ViewModel() {

    private val _authState = MutableStateFlow<AuthState>(AuthState.Loading)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    init {
        observeAuthState()
    }

    private fun observeAuthState() {
        auth.addAuthStateListener { firebaseAuth ->
            val user = firebaseAuth.currentUser
            if (user == null) {
                _authState.value = AuthState.Unauthenticated
            } else {
                viewModelScope.launch {
                    fetchRole(user.uid)
                }
            }
        }
    }

    private suspend fun fetchRole(uid: String) {
        _authState.value = AuthState.Loading
        try {
            val doc = firestore.collection("users").document(uid).get().await()
            val role = doc.getString("role") ?: "FAMILY"
            _authState.value = AuthState.Authenticated(uid = uid, role = role)
        } catch (e: Exception) {
            _authState.value = AuthState.Unauthenticated
        }
    }
}
