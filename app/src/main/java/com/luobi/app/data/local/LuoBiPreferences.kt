package com.luobi.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore

val Context.luobiDataStore: DataStore<Preferences> by preferencesDataStore(name = "luobi_prefs")

object LuoBiPrefKeys {
    val EVENING_REVIEW_ENABLED = booleanPreferencesKey("evening_review_enabled")
    val EVENING_REVIEW_HOUR = intPreferencesKey("evening_review_hour")
    val EVENING_REVIEW_MINUTE = intPreferencesKey("evening_review_minute")
    val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
    val BACKUP_REMINDER_ENABLED = booleanPreferencesKey("backup_reminder_enabled")
    val LAST_REVIEW_TEMPLATE = stringPreferencesKey("last_review_template")
}
