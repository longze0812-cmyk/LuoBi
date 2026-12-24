package com.luobi.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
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

    // Stage 2 preferences
    val SELECTED_SUBJECT_ID = longPreferencesKey("selected_subject_id")
    val DAILY_GOAL_MINUTES = intPreferencesKey("daily_goal_minutes")
    val FIRST_THING_DONE_EPOCH_DAY = longPreferencesKey("first_thing_done_epoch_day")
    val DEMO_DATA_LOADED = booleanPreferencesKey("demo_data_loaded")
    val GOAL_MOTTO = stringPreferencesKey("goal_motto")
    val NOTIFICATION_GUIDE_DISMISSED = booleanPreferencesKey("notification_guide_dismissed")
}
