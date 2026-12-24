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

    // Stage 4: Backup & Private Vault preferences
    val LAST_BACKUP_MILLIS = longPreferencesKey("last_backup_millis")
    val VAULT_SALT_B64 = stringPreferencesKey("vault_salt_b64")
    val VAULT_VERIFIER_B64 = stringPreferencesKey("vault_verifier_b64")
    val VAULT_AUTO_LOCK_SECONDS = intPreferencesKey("vault_auto_lock_seconds")
    val VAULT_BIOMETRIC_ENABLED = booleanPreferencesKey("vault_biometric_enabled")
    val VAULT_BIOMETRIC_WRAPPED_KEY = stringPreferencesKey("vault_biometric_wrapped_key")

    // Stage 5: Long-term Goal Background Photo & Poster Preferences
    val GOAL_BG_PHOTO_PATH = stringPreferencesKey("goal_bg_photo_path")
    val GOAL_BG_SCRIM_LEVEL = intPreferencesKey("goal_bg_scrim_level") // 0 = 清透, 1 = 适中, 2 = 深邃
    val GOAL_POSTER_RATIO = stringPreferencesKey("goal_poster_ratio") // "3:4", "1:1", "9:16"
}
