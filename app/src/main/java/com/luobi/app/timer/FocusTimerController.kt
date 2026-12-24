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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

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

    private var snapshot: TimerSnapshot = store.read()
    private val _uiState = MutableStateFlow(buildUiState(snapshot))
    val uiState: StateFlow<FocusTimerUiState> = _uiState.asStateFlow()

    private var tickerJob: Job? = null

    init {
        FocusTimerService.ensureChannels(context)
        reconcileAfterRestore()
    }

    private fun reconcileAfterRestore() {
        val currentBoot = store.currentBootCount()
        if (snapshot.status == TimerStatus.RUNNING) {
            val elapsedMs = snapshot.computeElapsedMs(currentBootCount = currentBoot)
            if (snapshot.mode == TimerMode.COUNTDOWN && elapsedMs >= snapshot.targetDurationSeconds * 1000L) {
                snapshot = snapshot.copy(
                    status = TimerStatus.COMPLETED,
                    accumulatedMs = snapshot.targetDurationSeconds * 1000L,
                )
                store.writeSync(snapshot)
                _uiState.value = buildUiState(snapshot)
                FocusTimerService.cancelCountdownAlarm(context)
                FocusTimerService.stopService(context)
            } else {
                _uiState.value = buildUiState(snapshot)
                startTicker()
                if (snapshot.mode == TimerMode.COUNTDOWN) {
                    val remain = (snapshot.targetDurationSeconds * 1000L - elapsedMs).coerceAtLeast(1_000L)
                    FocusTimerService.scheduleCountdownAlarm(context, remain)
                }
                FocusTimerService.syncForeground(context)
            }
        } else {
            _uiState.value = buildUiState(snapshot)
        }
    }

    /**
     * Activity onResume 或从后台/息屏返回时立即校准显示，零延迟。
     */
    fun refreshNow() {
        if (snapshot.status != TimerStatus.RUNNING) {
            _uiState.value = buildUiState(snapshot)
            return
        }
        val elapsedMs = snapshot.computeElapsedMs(currentBootCount = store.currentBootCount())
        if (snapshot.mode == TimerMode.COUNTDOWN && elapsedMs >= snapshot.targetDurationSeconds * 1000L) {
            onCountdownCompleted()
        } else {
            _uiState.value = buildUiState(snapshot)
        }
    }

    fun selectSubjectIfIdle(subjectId: Long, subjectName: String) {
        if (snapshot.status != TimerStatus.IDLE) return
        snapshot = snapshot.copy(subjectId = subjectId, subjectName = subjectName)
        store.writeSync(snapshot)
        _uiState.value = buildUiState(snapshot)
    }

    fun setMode(mode: TimerMode) {
        if (snapshot.status != TimerStatus.IDLE) return
        snapshot = snapshot.copy(mode = mode)
        store.writeSync(snapshot)
        _uiState.value = buildUiState(snapshot)
    }

    fun setTargetMinutes(minutes: Int) {
        if (snapshot.status != TimerStatus.IDLE) return
        val clampedSec = minutes.coerceIn(1, 240) * 60L
        snapshot = snapshot.copy(targetDurationSeconds = clampedSec)
        store.writeSync(snapshot)
        _uiState.value = buildUiState(snapshot)
    }

    fun start(subjectId: Long, subjectName: String) {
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
        )
        store.writeSync(snapshot)
        _uiState.value = buildUiState(snapshot)
        startTicker()
        if (snapshot.mode == TimerMode.COUNTDOWN) {
            FocusTimerService.scheduleCountdownAlarm(context, snapshot.targetDurationSeconds * 1000L)
        } else {
            FocusTimerService.cancelCountdownAlarm(context)
        }
        FocusTimerService.syncForeground(context)
    }

    fun pause() {
        if (snapshot.status != TimerStatus.RUNNING) return
        val elapsedMs = snapshot.computeElapsedMs(currentBootCount = store.currentBootCount())
        snapshot = snapshot.copy(
            status = TimerStatus.PAUSED,
            accumulatedMs = elapsedMs,
        )
        store.writeSync(snapshot)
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
        )
        store.writeSync(snapshot)
        _uiState.value = buildUiState(snapshot)
        startTicker()
        if (snapshot.mode == TimerMode.COUNTDOWN) {
            val remainingMs = (snapshot.targetDurationSeconds * 1000L - snapshot.accumulatedMs).coerceAtLeast(1_000L)
            FocusTimerService.scheduleCountdownAlarm(context, remainingMs)
        }
        FocusTimerService.syncForeground(context)
    }

    suspend fun finishAndSave(note: String): Long? {
        if (snapshot.status == TimerStatus.IDLE) return null
        val finalElapsedMs = snapshot.computeElapsedMs(currentBootCount = store.currentBootCount())
        val durationSeconds = when {
            snapshot.status == TimerStatus.COMPLETED && snapshot.mode == TimerMode.COUNTDOWN ->
                snapshot.targetDurationSeconds
            else -> (finalElapsedMs / 1000L).coerceAtLeast(1L)
        }
        val subjectId = snapshot.subjectId
        val startWall = if (snapshot.sessionStartWallMs > 0L) {
            snapshot.sessionStartWallMs
        } else {
            System.currentTimeMillis() - durationSeconds * 1000L
        }
        val endWall = System.currentTimeMillis()

        val savedId = if (subjectId > 0L) {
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

        resetToIdle()
        return savedId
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
        )
        store.writeSync(snapshot)
        _uiState.value = buildUiState(snapshot)
        FocusTimerService.cancelCountdownAlarm(context)
        FocusTimerService.stopService(context)
    }

    private fun onCountdownCompleted() {
        stopTicker()
        FocusTimerService.cancelCountdownAlarm(context)
        val subjectName = snapshot.subjectName.ifBlank { "专注学习" }
        val durationMinutes = (snapshot.targetDurationSeconds / 60L).toInt().coerceAtLeast(1)
        snapshot = snapshot.copy(
            status = TimerStatus.COMPLETED,
            accumulatedMs = snapshot.targetDurationSeconds * 1000L,
        )
        store.writeSync(snapshot)
        _uiState.value = buildUiState(snapshot)
        FocusTimerService.notifyCompleted(context, subjectName, durationMinutes)
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive && snapshot.status == TimerStatus.RUNNING) {
                val elapsedMs = snapshot.computeElapsedMs(currentBootCount = store.currentBootCount())
                if (snapshot.mode == TimerMode.COUNTDOWN && elapsedMs >= snapshot.targetDurationSeconds * 1000L) {
                    onCountdownCompleted()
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
