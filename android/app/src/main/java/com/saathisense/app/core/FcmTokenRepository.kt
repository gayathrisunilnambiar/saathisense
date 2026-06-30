package com.saathisense.app.core

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.saathisense.app.data.supabase.UserTokenRow
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FcmTokenRepository @Inject constructor(
    private val supabase: SupabaseClient,
    private val dataStore: DataStore<Preferences>,
) {

    // Called by FCMService.onNewToken.
    suspend fun onTokenReceived(token: String) {
        val uid = supabase.auth.currentUserOrNull()?.id
        if (uid != null) {
            appendTokenToUser(uid, token)
        } else {
            dataStore.edit { it[KEY_PENDING_FCM_TOKEN] = token }
        }
    }

    // Called after every successful sign-in or sign-up.
    suspend fun flushPendingToken() {
        val uid = supabase.auth.currentUserOrNull()?.id ?: return
        val token = dataStore.data.first()[KEY_PENDING_FCM_TOKEN] ?: return
        appendTokenToUser(uid, token)
        dataStore.edit { it.remove(KEY_PENDING_FCM_TOKEN) }
    }

    private suspend fun appendTokenToUser(uid: String, token: String) {
        val rows = supabase.from("users")
            .select { filter { eq("id", uid) } }
            .decodeList<UserTokenRow>()
        val existing = rows.firstOrNull()?.fcmTokens ?: emptyList()
        if (token in existing) return
        val updated = existing + token
        supabase.from("users").update(buildJsonObject {
            put("fcm_tokens", buildJsonArray { updated.forEach { add(JsonPrimitive(it)) } })
        }) {
            filter { eq("id", uid) }
        }
    }

    companion object {
        val KEY_PENDING_FCM_TOKEN = stringPreferencesKey("pending_fcm_token")
    }
}
