package com.luobi.app.timer

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

enum class TimerMode {
    STOPWATCH,
    COUNTDOWN,
}

enum class TimerStatus {
    IDLE,
    RUNNING,
    PAUSED,
    COMPLETED,
}

data class TimerSnapshot(
    val status: TimerStatus = TimerStatus.IDLE,
    val mode: TimerMode = TimerMode.COUNTDOWN,
    val subjectId: Long = -1L,
    val subjectName: String = "",
    val targetDurationSeconds: Long = 25 * 60L,
    val accumulatedMs: Long = 0L,
    val segmentStartElapsedRealtimeMs: Long = 0L,
    val segmentStartWallMs: Long = 0L,
    val bootCount: Int = -1,
    val sessionStartWallMs: Long = 0L,
    val lastActiveWallMs: Long = 0L,
    val completionNotified: Boolean = false,
) {
    /**
     * 使用单调时钟 SystemClock.elapsedRealtime()（息屏/Doze 下照常递增且不受系统改时间影响）
     * 计算精确已专注毫秒数；若设备发生重启（BOOT_COUNT 变化或单调时钟回绕），平滑回退至墙上时钟差值。
     */
    fun computeElapsedMs(
        nowElapsedRealtimeMs: Long = SystemClock.elapsedRealtime(),
        nowWallMs: Long = System.currentTimeMillis(),
        currentBootCount: Int = bootCount,
    ): Long {
        return when (status) {
            TimerStatus.IDLE -> 0L
            TimerStatus.PAUSED -> accumulatedMs.coerceAtLeast(0L)
            TimerStatus.COMPLETED -> {
                if (mode == TimerMode.COUNTDOWN) {
                    maxOf(accumulatedMs, targetDurationSeconds * 1000L)
                } else {
                    accumulatedMs.coerceAtLeast(0L)
                }
            }

            TimerStatus.RUNNING -> {
                val sameBoot = when {
                    bootCount >= 0 && currentBootCount >= 0 ->
                        currentBootCount == bootCount && nowElapsedRealtimeMs >= segmentStartElapsedRealtimeMs
                    else ->
                        // 部分受限 ROM 无法读取 BOOT_COUNT 时，只要单调时钟未倒退仍优先采用单调时钟
                        segmentStartElapsedRealtimeMs > 0L && nowElapsedRealtimeMs >= segmentStartElapsedRealtimeMs
                }
                val segmentMs = if (sameBoot) {
                    nowElapsedRealtimeMs - segmentStartElapsedRealtimeMs
                } else {
                    (nowWallMs - segmentStartWallMs).coerceAtLeast(0L)
                }
                (accumulatedMs + segmentMs).coerceAtLeast(0L)
            }
        }
    }
}

class TimerStateStore(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun currentBootCount(): Int {
        cachedBootCount?.let { return it }
        val value = try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        } catch (_: Exception) {
            -1
        }
        cachedBootCount = value
        return value
    }

    fun read(): TimerSnapshot {
        val statusName = prefs.getString(KEY_STATUS, TimerStatus.IDLE.name) ?: TimerStatus.IDLE.name
        val modeName = prefs.getString(KEY_MODE, TimerMode.COUNTDOWN.name) ?: TimerMode.COUNTDOWN.name
        val status = runCatching { TimerStatus.valueOf(statusName) }.getOrDefault(TimerStatus.IDLE)
        val mode = runCatching { TimerMode.valueOf(modeName) }.getOrDefault(TimerMode.COUNTDOWN)
        return TimerSnapshot(
            status = status,
            mode = mode,
            subjectId = prefs.getLong(KEY_SUBJECT_ID, -1L),
            subjectName = prefs.getString(KEY_SUBJECT_NAME, "") ?: "",
            targetDurationSeconds = prefs.getLong(KEY_TARGET_SECONDS, 25 * 60L).coerceAtLeast(60L),
            accumulatedMs = prefs.getLong(KEY_ACCUMULATED_MS, 0L).coerceAtLeast(0L),
            segmentStartElapsedRealtimeMs = prefs.getLong(KEY_SEG_ELAPSED_MS, 0L),
            segmentStartWallMs = prefs.getLong(KEY_SEG_WALL_MS, 0L),
            bootCount = prefs.getInt(KEY_BOOT_COUNT, -1),
            sessionStartWallMs = prefs.getLong(KEY_SESSION_START_WALL_MS, 0L),
            lastActiveWallMs = prefs.getLong(KEY_LAST_ACTIVE_WALL_MS, 0L),
            completionNotified = prefs.getBoolean(KEY_COMPLETION_NOTIFIED, false),
        )
    }

    /**
     * 通过 apply() 立即更新内存快照并异步落盘，避免主线程同步 commit() 造成掉帧或 StrictMode 告警。
     */
    fun write(snapshot: TimerSnapshot) {
        prefs.edit()
            .putString(KEY_STATUS, snapshot.status.name)
            .putString(KEY_MODE, snapshot.mode.name)
            .putLong(KEY_SUBJECT_ID, snapshot.subjectId)
            .putString(KEY_SUBJECT_NAME, snapshot.subjectName)
            .putLong(KEY_TARGET_SECONDS, snapshot.targetDurationSeconds)
            .putLong(KEY_ACCUMULATED_MS, snapshot.accumulatedMs)
            .putLong(KEY_SEG_ELAPSED_MS, snapshot.segmentStartElapsedRealtimeMs)
            .putLong(KEY_SEG_WALL_MS, snapshot.segmentStartWallMs)
            .putInt(KEY_BOOT_COUNT, snapshot.bootCount)
            .putLong(KEY_SESSION_START_WALL_MS, snapshot.sessionStartWallMs)
            .putLong(KEY_LAST_ACTIVE_WALL_MS, snapshot.lastActiveWallMs)
            .putBoolean(KEY_COMPLETION_NOTIFIED, snapshot.completionNotified)
            .apply()
    }

    companion object {
        @Volatile
        private var cachedBootCount: Int? = null

        private const val PREFS_NAME = "luobi_timer_state"
        private const val KEY_STATUS = "status"
        private const val KEY_MODE = "mode"
        private const val KEY_SUBJECT_ID = "subject_id"
        private const val KEY_SUBJECT_NAME = "subject_name"
        private const val KEY_TARGET_SECONDS = "target_seconds"
        private const val KEY_ACCUMULATED_MS = "accumulated_ms"
        private const val KEY_SEG_ELAPSED_MS = "seg_elapsed_ms"
        private const val KEY_SEG_WALL_MS = "seg_wall_ms"
        private const val KEY_BOOT_COUNT = "boot_count"
        private const val KEY_SESSION_START_WALL_MS = "session_start_wall_ms"
        private const val KEY_LAST_ACTIVE_WALL_MS = "last_active_wall_ms"
        private const val KEY_COMPLETION_NOTIFIED = "completion_notified"
    }
}
