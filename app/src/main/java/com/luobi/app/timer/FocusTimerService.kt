package com.luobi.app.timer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.luobi.app.LuoBiApplication
import com.luobi.app.MainActivity
import com.luobi.app.R
import com.luobi.app.ui.components.formatTimerClock

/**
 * Android 15 兼容的专注计时前台服务（specialUse 类型）：
 * - 使用系统原生 Chronometer 在通知栏顺滑走时，无需每秒唤醒刷新通知，省电且契合 vivo OriginOS 后台策略。
 * - 支持通知栏快捷暂停 / 继续以及点击直达专注页。
 */
class FocusTimerService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_SYNC
        val app = application as? LuoBiApplication
        val controller = app?.timerController

        when (action) {
            ACTION_PAUSE_FROM_NOTIFICATION -> {
                controller?.pause()
            }

            ACTION_RESUME_FROM_NOTIFICATION -> {
                controller?.resume()
            }

            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_COMPLETE -> {
                val subjectName = intent?.getStringExtra(EXTRA_SUBJECT_NAME) ?: "专注"
                val durationMinutes = intent?.getIntExtra(EXTRA_DURATION_MINUTES, 25) ?: 25
                postCompletionNotification(this, subjectName, durationMinutes)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val store = TimerStateStore(this)
        val snapshot = store.read()
        if (snapshot.status == TimerStatus.IDLE || snapshot.status == TimerStatus.COMPLETED) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildOngoingNotification(snapshot, store.currentBootCount())
        try {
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
        } catch (_: Exception) {
            // 防御极端 OEM 后台限制，避免崩溃；纯本地单调时钟计时仍然完整保留。
            stopSelf()
        }

        return START_STICKY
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
            .setSmallIcon(R.drawable.ic_launcher_placeholder)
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

            val pauseIntent = Intent(this, FocusTimerService::class.java).apply {
                this.action = ACTION_PAUSE_FROM_NOTIFICATION
            }
            val pausePi = PendingIntent.getService(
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

            val resumeIntent = Intent(this, FocusTimerService::class.java).apply {
                this.action = ACTION_RESUME_FROM_NOTIFICATION
            }
            val resumePi = PendingIntent.getService(
                this,
                102,
                resumeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "继续专注", resumePi)
        }

        return builder.build()
    }

    companion object {
        const val CHANNEL_ONGOING = "luobi_focus_ongoing"
        const val CHANNEL_COMPLETE = "luobi_focus_complete"
        private const val ONGOING_NOTIFICATION_ID = 2001
        private const val COMPLETE_NOTIFICATION_ID = 2002

        const val ACTION_SYNC = "com.luobi.app.timer.SYNC"
        const val ACTION_STOP = "com.luobi.app.timer.STOP"
        const val ACTION_COMPLETE = "com.luobi.app.timer.COMPLETE"
        const val ACTION_PAUSE_FROM_NOTIFICATION = "com.luobi.app.timer.PAUSE_NOTIF"
        const val ACTION_RESUME_FROM_NOTIFICATION = "com.luobi.app.timer.RESUME_NOTIF"
        const val EXTRA_SUBJECT_NAME = "extra_subject_name"
        const val EXTRA_DURATION_MINUTES = "extra_duration_minutes"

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

        fun syncForeground(context: Context) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_SYNC
            }
            try {
                context.startForegroundService(intent)
            } catch (_: Exception) {
                // 若受后台启动策略限制，忽略异常，不影响纯本地单调时钟计时
            }
        }

        fun stopService(context: Context) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
                context.stopService(Intent(context, FocusTimerService::class.java))
            }
        }

        fun notifyCompleted(context: Context, subjectName: String, durationMinutes: Int) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_COMPLETE
                putExtra(EXTRA_SUBJECT_NAME, subjectName)
                putExtra(EXTRA_DURATION_MINUTES, durationMinutes)
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
                postCompletionNotification(context, subjectName, durationMinutes)
            }
        }

        private fun postCompletionNotification(
            context: Context,
            subjectName: String,
            durationMinutes: Int,
        ) {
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
                .setSmallIcon(R.drawable.ic_launcher_placeholder)
                .setContentTitle("本轮专注已完成 · $subjectName")
                .setContentText("已专注 $durationMinutes 分钟，点此落笔记录收获")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            try {
                manager.notify(COMPLETE_NOTIFICATION_ID, notification)
            } catch (_: SecurityException) {
                // 未授通知权限时安静跳过
            }
        }
    }
}
