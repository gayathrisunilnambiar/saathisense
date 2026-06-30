package com.saathisense.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saathisense.app.core.models.AuthState
import com.saathisense.app.data.supabase.UserRow
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.SessionStatus
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val supabase: SupabaseClient
) : ViewModel() {

    private val _authState = MutableStateFlow<AuthState>(AuthState.Loading)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    init {
        observeSessionStatus()
    }

    private fun observeSessionStatus() {
        viewModelScope.launch {
            supabase.auth.sessionStatus.collect { status ->
                when (status) {
                    is SessionStatus.Authenticated -> fetchRole(status.session.user?.id ?: "")
                    is SessionStatus.NotAuthenticated -> _authState.value = AuthState.Unauthenticated
                    else -> _authState.value = AuthState.Loading
                }
            }
        }
    }

    private suspend fun fetchRole(uid: String) {
        if (uid.isEmpty()) {
            _authState.value = AuthState.Unauthenticated
            return
        }
        _authState.value = AuthState.Loading
        try {
            val rows = supabase.from("users")
                .select {
                    filter { eq("id", uid) }
                    limit(1)
                }
                .decodeList<UserRow>()
            val role = rows.firstOrNull()?.role ?: "FAMILY"
            _authState.value = AuthState.Authenticated(uid = uid, role = role)
        } catch (e: Exception) {
            _authState.value = AuthState.Unauthenticated
        }
    }
}
