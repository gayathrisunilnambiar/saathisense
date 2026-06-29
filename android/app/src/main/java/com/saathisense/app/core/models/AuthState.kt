package com.saathisense.app.core.models

sealed class AuthState {
    object Loading : AuthState()
    object Unauthenticated : AuthState()
    data class Authenticated(val uid: String, val role: String) : AuthState()
}
