package com.psx.screener.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.psx.screener.data.network.RetrofitClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "psx_screener_prefs")

data class UserPreferences(
    val backendUrl: String = RetrofitClient.DEFAULT_BASE_URL,
    val shariahOnly: Boolean = false,
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val BACKEND_URL = stringPreferencesKey("backend_url")
        val SHARIAH_ONLY = booleanPreferencesKey("shariah_only")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            backendUrl = prefs[Keys.BACKEND_URL] ?: RetrofitClient.DEFAULT_BASE_URL,
            shariahOnly = prefs[Keys.SHARIAH_ONLY] ?: false,
        )
    }

    suspend fun setBackendUrl(url: String) {
        val normalized = RetrofitClient.normalizeBaseUrl(url)
        context.dataStore.edit { prefs ->
            prefs[Keys.BACKEND_URL] = normalized
        }
    }

    suspend fun setShariahOnly(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SHARIAH_ONLY] = enabled
        }
    }
}
