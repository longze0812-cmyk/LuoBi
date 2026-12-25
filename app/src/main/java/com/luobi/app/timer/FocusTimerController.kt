package com.luobi.app.timer

import android.content.Context
import android.os.SystemClock
import com.luobi.app.data.repository.LuoBiRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class FocusTimerUiState(
    val status: TimerStatus = TimerStatus.IDLE,
    val mode: TimerMode = TimerMode.COUNTDOWN,
    val subjectId: Long = -1L,
    val subjectName: String = "",
    val targetDurationSeconds: Long = 25 * 60L,
    val elapsedMs: Long = 0L,
    val sessionStartWallMs: Long = 0L,
) {
    val elapsedSeconds: Long
        get() = elapsedMs / 1000L

    val remainingMs: Long
        get() = if (mode == TimerMode.COUNTDOWN) {
            (targetDurationSeconds * 1000L - elapsedMs).coerceAtLeast(0L)
        } else {
            0L
        }

    val remainingSeconds: Long
        get() = (remainingMs + 999L) / 1000L // 倒计时向上取整，25:00 -> 24:59 更自然

    val displaySeconds: Long
        get() = when {
            status == TimerStatus.IDLE && mode == TimerMode.COUNTDOWN -> targetDurationSeconds
            status == TimerStatus.IDLE && mode == TimerMode.STOPWATCH -> 0L
            mode == TimerMode.COUNTDOWN -> remainingSeconds
            else -> elapsedSeconds
        }

    /**
     * 进度环值（0f..1f）：
     * - 倒计时：已完成进度比例（从 0 平滑扫向 1）。
     * - 正计时：每 60 秒一圈顺滑扫动，呈现柔和心流节奏。
     */
    val ringProgress: Float
        get() = when {
            status == TimerStatus.IDLE -> 0f
            mode == TimerMode.COUNTDOWN -> {
                val targetMs = (targetDurationSeconds * 1000L).coerceAtLeast(1000L)
                (elapsedMs.toFloat() / targetMs.toFloat()).coerceIn(0f, 1f)
            }

            else -> {
                ((elapsedMs % 60_000L).toFloat() / 60_000f).coerceIn(0f, 1f)
            }
        }

    val isActiveSession: Boolean
        get() = status == TimerStatus.RUNNING || status == TimerStatus.PAUSED || status == TimerStatus.COMPLETED
}

class FocusTimerController(
    private val context: Context,
    private val repository: LuoBiRepository,
) {
    private val store = TimerStateStore(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val saveMutex = Mutex()

    private var snapshot: TimerSnapshot = store.read()
    private val _uiState = MutableStateFlow(buildUiState(snapshot))
    val uiState: StateFlow<FocusTimerUiState> = _uiState.asStateFlow()

    @Volatile
    private var hasActiveUiCollector: Boolean = false
    private var tickerJob: Job? = null

    init {
        FocusTimerService.ensureChannels(context)
        reconcileAfterRestore()
        // 仅当存在前台 UI 观察者（collectAsStateWithLifecycle）时驱动 5Hz 刷新，退后台即刻暂停 ticker 省电
        scope.launch {
            _uiState.subscriptionCount
                .map { it > 0 }
                .distinctUntilChanged()
                .collect { active ->
                    hasActiveUiCollector = active
                    if (active) {
                        refreshNow()
                        if (snapshot.status == TimerStatus.RUNNING) {
                            startTickerIfObserved()
                        }
                    } else {
                        stopTicker()
                    }
                }
        }
    }

    private fun reconcileAfterRestore() {
        val currentBoot = store.currentBootCount()
        if (snapshot.status == TimerStatus.RUNNING) {
            val nowElapsed = SystemClock.elapsedRealtime()
            val nowWall = System.currentTimeMillis()
            val elapsedMs = snapshot.computeElapsedMs(
                nowElapsedRealtimeMs = nowElapsed,
                nowWallMs = nowWall,
                currentBootCount = currentBoot,
            )
            val targetMs = snapshot.targetDurationSeconds * 1000L
            if (snapshot.mode == TimerMode.COUNTDOWN && elapsedMs >= targetMs) {
                val overshootMs = (elapsedMs - targetMs).coerceAtLeast(0L)
                val completedWall = (nowWall - overshootMs).coerceAtLeast(snapshot.sessionStartWallMs)
                val shouldNotify = !snapshot.completionNotified
                val subjectName = snapshot.subjectName.ifBlank { "专注学习" }
                val durationMinutes = (snapshot.targetDurationSeconds / 60L).toInt().coerceAtLeast(1)
                snapshot = snapshot.copy(
                    status = TimerStatus.COMPLETED,
                    accumulatedMs = targetMs,
                    lastActiveWallMs = completedWall,
                    completionNotified = true,
                )
                store.write(snapshot)
                _uiState.value = buildUiState(snapshot)
                FocusTimerService.cancelCountdownAlarm(context)
                if (shouldNotify) {
                    FocusTimerService.notifyCompleted(context, subjectName, durationMinutes)
                } else {
                    FocusTimerService.stopService(context)
                }
            } else {
                // 若设备发生过重启，立即 rebase 为当前启动周期的单调时钟基准，避免后续永久退化为墙上时钟
                val rebooted = snapshot.bootCount >= 0 && currentBoot >= 0 && currentBoot != snapshot.bootCount
                if (rebooted) {
                    snapshot = snapshot.copy(
                        accumulatedMs = elapsedMs,
                        segmentStartElapsedRealtimeMs = nowElapsed,
                        segmentStartWallMs = nowWall,
                        bootCount = currentBoot,
                    )
                    store.write(snapshot)
                }
                _uiState.value = buildUiState(snapshot)
                startTickerIfObserved()
                if (snapshot.mode == TimerMode.COUNTDOWN) {
                    val remain = (targetMs - elapsedMs).coerceAtLeast(1_000L)
                    FocusTimerService.scheduleCountdownAlarm(context, remain)
                }
                FocusTimerService.syncForeground(context)
            }
        } else {
            _uiState.value = buildUiState(snapshot)
        }
    }

    /**
     * Activity onResume、回到前台或倒计时闹钟唤醒时立即校准显示，零延迟。
     */
    fun refreshNow() {
        if (snapshot.status != TimerStatus.RUNNING) {
            _uiState.value = buildUiState(snapshot)
            return
        }
        val elapsedMs = snapshot.computeElapsedMs(currentBootCount = store.currentBootCount())
        if (snapshot.mode == TimerMode.COUNTDOWN && elapsedMs >= snapshot.targetDurationSeconds * 1000L) {
            onCountdownCompleted(elapsedMs)
        } else {
            _uiState.value = buildUiState(snapshot)
        }
    }

    fun selectSubjectIfIdle(subjectId: Long, subjectName: String) {
        if (snapshot.status != TimerStatus.IDLE) return
        snapshot = snapshot.copy(subjectId = subjectId, subjectName = subjectName)
        store.write(snapshot)
        _uiState.value = buildUiState(snapshot)
    }

    fun setMode(mode: TimerMode) {
        if (snapshot.status != TimerStatus.IDLE) return
        snapshot = snapshot.copy(mode = mode)
        store.write(snapshot)
        _uiState.value = buildUiState(snapshot)
    }

    fun setTargetMinutes(minutes: Int) {
        if (snapshot.status != TimerStatus.IDLE) return
        val clampedSec = minutes.coerceIn(1, 240) * 60L
        snapshot = snapshot.copy(targetDurationSeconds = clampedSec)
        store.write(snapshot)
        _uiState.value = buildUiState(snapshot)
    }

    fun start(subjectId: Long, subjectName: String) {
        if (snapshot.status != TimerStatus.IDLE) return
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        snapshot = snapshot.copy(
            status = TimerStatus.RUNNING,
            subjectId = subjectId,
            subjectName = subjectName,
            accumulatedMs = 0L,
            segmentStartElapsedRealtimeMs = nowElapsed,
            segmentStartWallMs = nowWall,
            bootCount = store.currentBootCount(),
            sessionStartWallMs = nowWall,
            lastActiveWallMs = nowWall,
            completionNotified = false,
        )
        store.write(snapshot)
        _uiState.value = buildUiState(snapshot)
        startTickerIfObserved()
        if (snapshot.mode == TimerMode.COUNTDOWN) {
            FocusTimerService.scheduleCountdownAlarm(context, snapshot.targetDurationSeconds * 1000L)
        } else {
            FocusTimerService.cancelCountdownAlarm(context)
        }
        FocusTimerService.syncForeground(context)
    }

    fun pause() {
        if (snapshot.status != TimerStatus.RUNNING) return
        val nowWall = System.currentTimeMillis()
        val elapsedMs = snapshot.computeElapsedMs(
            nowWallMs = nowWall,
            currentBootCount = store.currentBootCount(),
        )
        snapshot = snapshot.copy(
            status = TimerStatus.PAUSED,
            accumulatedMs = elapsedMs,
            lastActiveWallMs = nowWall,
        )
        store.write(snapshot)
        stopTicker()
        FocusTimerService.cancelCountdownAlarm(context)
        _uiState.value = buildUiState(snapshot)
        FocusTimerService.syncForeground(context)
    }

    fun resume() {
        if (snapshot.status != TimerStatus.PAUSED) return
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        snapshot = snapshot.copy(
            status = TimerStatus.RUNNING,
            segmentStartElapsedRealtimeMs = nowElapsed,
            segmentStartWallMs = nowWall,
            bootCount = store.currentBootCount(),
            lastActiveWallMs = nowWall,
        )
        store.write(snapshot)
        _uiState.value = buildUiState(snapshot)
        startTickerIfObserved()
        if (snapshot.mode == TimerMode.COUNTDOWN) {
            val remainingMs = (snapshot.targetDurationSeconds * 1000L - snapshot.accumulatedMs).coerceAtLeast(1_000L)
            FocusTimerService.scheduleCountdownAlarm(context, remainingMs)
        }
        FocusTimerService.syncForeground(context)
    }

    suspend fun finishAndSave(note: String): Long? = saveMutex.withLock {
        val current = snapshot
        if (current.status == TimerStatus.IDLE) return@withLock null
        // 先停止 ticker 防止存档期间倒计时归零误弹完成通知或重入双写
        stopTicker()
        FocusTimerService.cancelCountdownAlarm(context)

        val nowWall = System.currentTimeMillis()
        val finalElapsedMs = current.computeElapsedMs(
            nowWallMs = nowWall,
            currentBootCount = store.currentBootCount(),
        )
        val durationSeconds = when {
            current.status == TimerStatus.COMPLETED && current.mode == TimerMode.COUNTDOWN ->
                current.targetDurationSeconds
            else -> (finalElapsedMs / 1000L).coerceAtLeast(1L)
        }
        val subjectId = current.subjectId
        // 延迟存档时优先使用真实完成/暂停时刻，避免前一日完成的专注被错拆到次日
        val rawEndWall = when (current.status) {
            TimerStatus.RUNNING -> nowWall
            else -> current.lastActiveWallMs.takeIf { it > 0L } ?: nowWall
        }
        val startWall = if (current.sessionStartWallMs > 0L) {
            current.sessionStartWallMs
        } else {
            rawEndWall - durationSeconds * 1000L
        }
        val endWall = maxOf(rawEndWall, startWall + durationSeconds * 1000L)

        val savedId = try {
            if (subjectId > 0L) {
                repository.recordStudySession(
                    subjectId = subjectId,
                    startTimeMillis = startWall,
                    endTimeMillis = endWall,
                    durationSeconds = durationSeconds,
                    note = note,
                    isManualEntry = false,
                )
            } else {
                null
            }
        } catch (e: Exception) {
            if (snapshot.status == TimerStatus.RUNNING) {
                startTickerIfObserved()
            }
            throw e
        }

        resetToIdle()
        savedId
    }

    fun discard() {
        resetToIdle()
    }

    private fun resetToIdle() {
        stopTicker()
        snapshot = snapshot.copy(
            status = TimerStatus.IDLE,
            accumulatedMs = 0L,
            segmentStartElapsedRealtimeMs = 0L,
            segmentStartWallMs = 0L,
            sessionStartWallMs = 0L,
            lastActiveWallMs = 0L,
            completionNotified = false,
        )
        store.write(snapshot)
        _uiState.value = buildUiState(snapshot)
        FocusTimerService.cancelCountdownAlarm(context)
        FocusTimerService.stopService(context)
    }

    private fun onCountdownCompleted(observedElapsedMs: Long? = null) {
        if (snapshot.status == TimerStatus.COMPLETED && snapshot.completionNotified) return
        stopTicker()
        FocusTimerService.cancelCountdownAlarm(context)
        val nowWall = System.currentTimeMillis()
        val targetMs = snapshot.targetDurationSeconds * 1000L
        val overshootMs = ((observedElapsedMs ?: targetMs) - targetMs).coerceAtLeast(0L)
        val completedWall = (nowWall - overshootMs).coerceAtLeast(snapshot.sessionStartWallMs)
        val subjectName = snapshot.subjectName.ifBlank { "专注学习" }
        val durationMinutes = (snapshot.targetDurationSeconds / 60L).toInt().coerceAtLeast(1)
        snapshot = snapshot.copy(
            status = TimerStatus.COMPLETED,
            accumulatedMs = targetMs,
            lastActiveWallMs = completedWall,
            completionNotified = true,
        )
        store.write(snapshot)
        _uiState.value = buildUiState(snapshot)
        FocusTimerService.notifyCompleted(context, subjectName, durationMinutes)
    }

    private fun startTickerIfObserved() {
        if (!hasActiveUiCollector || snapshot.status != TimerStatus.RUNNING) return
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive && snapshot.status == TimerStatus.RUNNING && hasActiveUiCollector) {
                val elapsedMs = snapshot.computeElapsedMs(currentBootCount = store.currentBootCount())
                if (snapshot.mode == TimerMode.COUNTDOWN && elapsedMs >= snapshot.targetDurationSeconds * 1000L) {
                    onCountdownCompleted(elapsedMs)
                    break
                }
                _uiState.value = buildUiState(snapshot)
                delay(200L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun buildUiState(snap: TimerSnapshot): FocusTimerUiState {
        return FocusTimerUiState(
            status = snap.status,
            mode = snap.mode,
            subjectId = snap.subjectId,
            subjectName = snap.subjectName,
            targetDurationSeconds = snap.targetDurationSeconds,
            elapsedMs = snap.computeElapsedMs(currentBootCount = store.currentBootCount()),
            sessionStartWallMs = snap.sessionStartWallMs,
        )
    }
}
