package com.luobi.app.timer

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.luobi.app.LuoBiApplication
import com.luobi.app.MainActivity
import com.luobi.app.R
import com.luobi.app.ui.components.formatTimerClock

class FocusTimerService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val startedViaForegroundApi = intent == null || intent.getBooleanExtra(EXTRA_STARTED_FOREGROUND, false)
        val store = TimerStateStore(this)
        val snapshot = store.read()

        if (snapshot.status == TimerStatus.IDLE || snapshot.status == TimerStatus.COMPLETED) {
            // 遵守 Android 8–16 契约：凡通过 startForegroundService() 拉起的请求，退出前先匹配一次 startForeground()
            if (startedViaForegroundApi) {
                startForegroundCompat(buildMinimalFallbackNotification())
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val notification = buildOngoingNotification(snapshot, store.currentBootCount())
        val promoted = startForegroundCompat(notification)
        if (!promoted) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        return START_STICKY
    }

    private fun startForegroundCompat(notification: Notification): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this,
                    ONGOING_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(ONGOING_NOTIFICATION_ID, notification)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun buildMinimalFallbackNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_luobi)
            .setContentTitle("落笔专注")
            .setContentText("正在同步专注状态")
            .setSilent(true)
            .build()
    }

    private fun buildOngoingNotification(
        snapshot: TimerSnapshot,
        currentBootCount: Int,
    ): Notification {
        val elapsedMs = snapshot.computeElapsedMs(currentBootCount = currentBootCount)
        val nowWall = System.currentTimeMillis()
        val subjectLabel = snapshot.subjectName.ifBlank { "专注学习" }

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_TIMER, true)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_luobi)
            .setContentTitle("落笔 · $subjectLabel")
            .setContentIntent(contentPendingIntent)
            .setOngoing(snapshot.status == TimerStatus.RUNNING)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        if (snapshot.status == TimerStatus.RUNNING) {
            builder.setUsesChronometer(true)
            if (snapshot.mode == TimerMode.COUNTDOWN) {
                val targetMs = snapshot.targetDurationSeconds * 1000L
                val remainingMs = (targetMs - elapsedMs).coerceAtLeast(0L)
                builder
                    .setChronometerCountDown(true)
                    .setWhen(nowWall + remainingMs)
                    .setContentText("倒计时专注中 · 目标 ${snapshot.targetDurationSeconds / 60} 分钟")
            } else {
                builder
                    .setChronometerCountDown(false)
                    .setWhen(nowWall - elapsedMs)
                    .setContentText("正计时专注中 · 切后台与息屏均精准走时")
            }

            val pauseIntent = Intent(this, FocusTimerNotificationActionReceiver::class.java).apply {
                action = ACTION_PAUSE_FROM_NOTIFICATION
            }
            val pausePi = PendingIntent.getBroadcast(
                this,
                101,
                pauseIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "暂停", pausePi)
        } else {
            val formatted = formatTimerClock(elapsedMs / 1000L)
            builder
                .setUsesChronometer(false)
                .setContentText("已暂停 · 已专注 $formatted")

            val resumeIntent = Intent(this, FocusTimerNotificationActionReceiver::class.java).apply {
                action = ACTION_RESUME_FROM_NOTIFICATION
            }
            val resumePi = PendingIntent.getBroadcast(
                this,
                102,
                resumeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val dismissIntent = Intent(this, FocusTimerNotificationActionReceiver::class.java).apply {
                action = ACTION_DISMISS_PAUSED_NOTIFICATION
            }
            val dismissPi = PendingIntent.getBroadcast(
                this,
                103,
                dismissIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.setDeleteIntent(dismissPi)
            builder.addAction(0, "继续专注", resumePi)
        }

        return builder.build()
    }

    companion object {
        const val CHANNEL_ONGOING = "luobi_focus_ongoing"
        const val CHANNEL_COMPLETE = "luobi_focus_complete"
        private const val ONGOING_NOTIFICATION_ID = 2001
        private const val COMPLETE_NOTIFICATION_ID = 2002
        private const val COUNTDOWN_ALARM_REQUEST_CODE = 2003

        const val ACTION_SYNC = "com.luobi.app.timer.SYNC"
        const val ACTION_PAUSE_FROM_NOTIFICATION = "com.luobi.app.timer.PAUSE_NOTIF"
        const val ACTION_RESUME_FROM_NOTIFICATION = "com.luobi.app.timer.RESUME_NOTIF"
        const val ACTION_DISMISS_PAUSED_NOTIFICATION = "com.luobi.app.timer.DISMISS_PAUSED"
        private const val EXTRA_STARTED_FOREGROUND = "extra_started_foreground"

        fun ensureChannels(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val ongoingChannel = NotificationChannel(
                CHANNEL_ONGOING,
                "专注计时状态",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "专注计时期间常驻通知栏，显示实时倒计时或正计时"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            val completeChannel = NotificationChannel(
                CHANNEL_COMPLETE,
                "倒计时完成提醒",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "倒计时结束时提醒你回 App 落笔存档"
            }
            manager.createNotificationChannel(ongoingChannel)
            manager.createNotificationChannel(completeChannel)
        }

        fun canPostNotifications(context: Context): Boolean {
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return false
            }
            return true
        }

        fun scheduleCountdownAlarm(context: Context, remainingMs: Long) {
            val safeRemaining = remainingMs.coerceAtLeast(1_000L)
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pi = buildCountdownAlarmPendingIntent(context)
            alarmManager.cancel(pi)
            val triggerAtElapsed = SystemClock.elapsedRealtime() + safeRemaining
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
            try {
                if (canExact) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        triggerAtElapsed,
                        pi,
                    )
                } else {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        triggerAtElapsed,
                        pi,
                    )
                }
            } catch (_: SecurityException) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtElapsed,
                    pi,
                )
            }
        }

        fun cancelCountdownAlarm(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            alarmManager.cancel(buildCountdownAlarmPendingIntent(context))
        }

        private fun buildCountdownAlarmPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, CountdownAlarmReceiver::class.java)
            return PendingIntent.getBroadcast(
                context,
                COUNTDOWN_ALARM_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        fun syncForeground(context: Context) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_SYNC
                putExtra(EXTRA_STARTED_FOREGROUND, true)
            }
            try {
                context.startForegroundService(intent)
            } catch (_: Exception) {
                // 若受 Android 12–16 后台 FGS 启动策略限制，静默跳过；本地单调时钟与闹钟仍完整工作
            }
        }

        fun stopService(context: Context) {
            try {
                context.stopService(Intent(context, FocusTimerService::class.java))
            } catch (_: Exception) {
            }
            try {
                val nm = context.getSystemService(NotificationManager::class.java)
                nm?.cancel(ONGOING_NOTIFICATION_ID)
            } catch (_: Exception) {
            }
        }

        fun notifyCompleted(context: Context, subjectName: String, durationMinutes: Int) {
            postCompletionNotification(context, subjectName, durationMinutes)
            stopService(context)
        }

        private fun postCompletionNotification(
            context: Context,
            subjectName: String,
            durationMinutes: Int,
        ) {
            if (!canPostNotifications(context)) return
            ensureChannels(context)
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_TIMER, true)
            }
            val pi = PendingIntent.getActivity(
                context,
                200,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_COMPLETE)
                .setSmallIcon(R.drawable.ic_stat_luobi)
                .setContentTitle("本轮专注已完成 · $subjectName")
                .setContentText("已专注 $durationMinutes 分钟，点此落笔记录收获")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            try {
                manager.notify(COMPLETE_NOTIFICATION_ID, notification)
            } catch (_: SecurityException) {
            }
        }
    }
}

/**
 * 通知栏动作广播接收器（暂停 / 继续 / 划掉暂停通知）：
 * 避免通过 PendingIntent.getService() 触碰 Android 12+ 后台服务启动限制，消除双重 startForegroundService 竞态。
 */
class FocusTimerNotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext as? LuoBiApplication ?: return
        when (intent?.action) {
            FocusTimerService.ACTION_PAUSE_FROM_NOTIFICATION -> app.timerController.pause()
            FocusTimerService.ACTION_RESUME_FROM_NOTIFICATION -> app.timerController.resume()
            FocusTimerService.ACTION_DISMISS_PAUSED_NOTIFICATION -> FocusTimerService.stopService(context)
        }
    }
}

/**
 * 倒计时到点唤醒接收器：
 * 确保息屏或 Doze 省电模式下，倒计时归零瞬间仍能及时校准完成状态、
 * 撤下正在倒数的常驻 Chronometer，并弹出「本轮专注已完成」轻提醒。
 */
class CountdownAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext as? LuoBiApplication
        app?.timerController?.refreshNow()
    }
}
