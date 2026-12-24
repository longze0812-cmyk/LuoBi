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
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.luobi.app.MainActivity
import com.luobi.app.R
import com.luobi.app.data.local.LuoBiPrefKeys
import com.luobi.app.data.local.luobiDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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

    fun schedule(context: Context, enabled: Boolean, hour: Int, minute: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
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
        val triggerCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis() + 5_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        try {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerCal.timeInMillis,
                pendingIntent,
            )
        } catch (_: SecurityException) {
            alarmManager.set(
                AlarmManager.RTC_WAKEUP,
                triggerCal.timeInMillis,
                pendingIntent,
            )
        }
    }

    fun showReminderNotification(context: Context) {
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
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = context.luobiDataStore.data.first()
                val enabled = prefs[LuoBiPrefKeys.EVENING_REVIEW_ENABLED] ?: false
                if (enabled) {
                    EveningReviewReminderScheduler.showReminderNotification(context)
                    val hour = prefs[LuoBiPrefKeys.EVENING_REVIEW_HOUR] ?: 22
                    val minute = prefs[LuoBiPrefKeys.EVENING_REVIEW_MINUTE] ?: 0
                    EveningReviewReminderScheduler.schedule(context, true, hour, minute)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * 手机重启或应用覆盖更新后，自动向系统重新登记已开启的「晚间复盘轻提醒」，
 * 防止重启后定时提醒失效。
 */
class EveningReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = context.luobiDataStore.data.first()
                val enabled = prefs[LuoBiPrefKeys.EVENING_REVIEW_ENABLED] ?: false
                if (enabled) {
                    val hour = prefs[LuoBiPrefKeys.EVENING_REVIEW_HOUR] ?: 22
                    val minute = prefs[LuoBiPrefKeys.EVENING_REVIEW_MINUTE] ?: 0
                    EveningReviewReminderScheduler.schedule(context, true, hour, minute)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
