package com.luobi.app.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.luobi.app.MainActivity
import com.luobi.app.R
import com.luobi.app.data.local.LuoBiPrefKeys
import com.luobi.app.data.local.luobiDataStore
import com.luobi.app.timer.FocusTimerService
import com.luobi.app.timer.TimerMode
import com.luobi.app.timer.TimerStateStore
import com.luobi.app.timer.TimerStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.Calendar

object EveningReviewReminderScheduler {
    const val CHANNEL_ID = "luobi_evening_review"
    private const val NOTIFICATION_ID = 3001
    private const val REQUEST_CODE = 3001

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "晚间复盘轻提醒",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "每晚温和提醒一分钟每日复盘与落印"
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    internal fun computeNextTriggerMillis(
        hour: Int,
        minute: Int,
        nowMillis: Long = System.currentTimeMillis(),
        forceNextDay: Boolean = false,
    ): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (forceNextDay) {
                add(Calendar.DAY_OF_YEAR, 1)
                if (timeInMillis <= nowMillis + 5_000L) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            } else if (timeInMillis <= nowMillis + 5_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return cal.timeInMillis
    }

    fun schedule(
        context: Context,
        enabled: Boolean,
        hour: Int,
        minute: Int,
        forceNextDay: Boolean = false,
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, EveningReviewReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        alarmManager.cancel(pendingIntent)
        if (!enabled) return

        ensureChannel(context)
        val triggerAt = computeNextTriggerMillis(
            hour = hour,
            minute = minute,
            forceNextDay = forceNextDay,
        )
        try {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                pendingIntent,
            )
        } catch (_: SecurityException) {
            alarmManager.set(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                pendingIntent,
            )
        }
    }

    fun showReminderNotification(context: Context) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        ensureChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_DAILY_REVIEW, true)
        }
        val pi = PendingIntent.getActivity(
            context,
            REQUEST_CODE + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_luobi)
            .setContentTitle("落笔 · 晚间一分钟复盘")
            .setContentText("趁今天印象还在，写两句收获与明日第一件事，落下一枚今日印章。")
            .setAutoCancel(true)
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }
}

class EveningReviewReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                runCatching {
                    withTimeout(8_000L) {
                        val prefs = context.luobiDataStore.data.first()
                        val enabled = prefs[LuoBiPrefKeys.EVENING_REVIEW_ENABLED] ?: false
                        if (enabled) {
                            EveningReviewReminderScheduler.showReminderNotification(context)
                            val hour = prefs[LuoBiPrefKeys.EVENING_REVIEW_HOUR] ?: 22
                            val minute = prefs[LuoBiPrefKeys.EVENING_REVIEW_MINUTE] ?: 0
                            // 显式排期至次日，防止系统提前唤醒或 NTP 时钟回调导致同日重复提醒
                            EveningReviewReminderScheduler.schedule(
                                context = context,
                                enabled = true,
                                hour = hour,
                                minute = minute,
                                forceNextDay = true,
                            )
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * 手机重启、应用更新、手动修改时间或跨时区后，自动重算并重新登记「晚间复盘轻提醒」，
 * 同时在重启后为未完成的运行中倒计时重新挂接唤醒闹钟（不触发后台 FGS，兼容 Android 15/16）。
 */
class EveningReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val supported = action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        if (!supported) return

        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                runCatching {
                    withTimeout(8_000L) {
                        val prefs = context.luobiDataStore.data.first()
                        val enabled = prefs[LuoBiPrefKeys.EVENING_REVIEW_ENABLED] ?: false
                        if (enabled) {
                            val hour = prefs[LuoBiPrefKeys.EVENING_REVIEW_HOUR] ?: 22
                            val minute = prefs[LuoBiPrefKeys.EVENING_REVIEW_MINUTE] ?: 0
                            EveningReviewReminderScheduler.schedule(context, true, hour, minute)
                        }

                        // 设备重启或包替换会清空系统闹钟，若存在运行中倒计时则重新登记到期闹钟
                        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                            val store = TimerStateStore(context)
                            val snap = store.read()
                            if (snap.status == TimerStatus.RUNNING && snap.mode == TimerMode.COUNTDOWN) {
                                val nowElapsed = SystemClock.elapsedRealtime()
                                val nowWall = System.currentTimeMillis()
                                val currentBoot = store.currentBootCount()
                                val elapsedMs = snap.computeElapsedMs(nowElapsed, nowWall, currentBoot)
                                val targetMs = snap.targetDurationSeconds * 1000L
                                if (elapsedMs >= targetMs) {
                                    if (!snap.completionNotified) {
                                        val completedSnap = snap.copy(
                                            status = TimerStatus.COMPLETED,
                                            accumulatedMs = targetMs,
                                            lastActiveWallMs = nowWall,
                                            completionNotified = true,
                                        )
                                        store.write(completedSnap)
                                        val subjectName = snap.subjectName.ifBlank { "专注学习" }
                                        val mins = (snap.targetDurationSeconds / 60L).toInt().coerceAtLeast(1)
                                        FocusTimerService.notifyCompleted(context, subjectName, mins)
                                    }
                                } else {
                                    if (snap.bootCount >= 0 && currentBoot >= 0 && currentBoot != snap.bootCount) {
                                        store.write(
                                            snap.copy(
                                                accumulatedMs = elapsedMs,
                                                segmentStartElapsedRealtimeMs = nowElapsed,
                                                segmentStartWallMs = nowWall,
                                                bootCount = currentBoot,
                                            ),
                                        )
                                    }
                                    FocusTimerService.scheduleCountdownAlarm(context, targetMs - elapsedMs)
                                }
                            }
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
