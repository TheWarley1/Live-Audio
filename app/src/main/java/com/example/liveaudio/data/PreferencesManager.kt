package com.example.liveaudio.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class PreferencesManager(private val context: Context) {

    private object PreferenceKeys {
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val DEFAULT_KEYWORDS = stringPreferencesKey("default_keywords")
        val AUTO_PUNCTUATION = booleanPreferencesKey("auto_punctuation")
        val TIMESTAMPS_ENABLED = booleanPreferencesKey("timestamps_enabled")
        val AUDIO_QUALITY = stringPreferencesKey("audio_quality")
    }

    val notificationsEnabled: Flow<Boolean> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            preferences[PreferenceKeys.NOTIFICATIONS_ENABLED] ?: true
        }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferenceKeys.NOTIFICATIONS_ENABLED] = enabled
        }
    }

    val languageCode: Flow<String> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            preferences[PreferenceKeys.LANGUAGE_CODE] ?: "en-US"
        }

    suspend fun setLanguageCode(code: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferenceKeys.LANGUAGE_CODE] = code
        }
    }

    val defaultKeywords: Flow<List<String>> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val keywordsString = preferences[PreferenceKeys.DEFAULT_KEYWORDS]
                ?: "design,theme,refactor,tailwind"
            keywordsString.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        }

    suspend fun setDefaultKeywords(keywords: List<String>) {
        context.dataStore.edit { preferences ->
            preferences[PreferenceKeys.DEFAULT_KEYWORDS] = keywords.joinToString(",")
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: PreferencesManager? = null

        fun getInstance(context: Context): PreferencesManager {
            return INSTANCE ?: synchronized(this) {
                val instance = PreferencesManager(context.applicationContext)
                INSTANCE = instance
                instance
            }
        }
    }
}