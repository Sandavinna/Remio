package com.remio.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(name = "remio_session")

class SessionStore(private val context: Context) {

    private val userIdKey = longPreferencesKey("current_user_id")

    val sessionUserIdFlow: Flow<Long?> =
        context.sessionDataStore.data
            .map { prefs -> (prefs[userIdKey] ?: 0L).takeIf { it > 0L } }
            .distinctUntilChanged()

    suspend fun setCurrentUserId(id: Long) {
        context.sessionDataStore.edit { it[userIdKey] = id }
    }

    suspend fun clearSession() {
        context.sessionDataStore.edit { it.remove(userIdKey) }
    }

    suspend fun readCurrentUserId(): Long? =
        context.sessionDataStore.data.first().let { prefs ->
            (prefs[userIdKey] ?: 0L).takeIf { it > 0L }
        }
}
