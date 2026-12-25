package com.luobi.app

import com.luobi.app.data.backup.BackupRestoreManager
import com.luobi.app.reminder.EveningReviewReminderScheduler
import com.luobi.app.timer.TimerMode
import com.luobi.app.timer.TimerSnapshot
import com.luobi.app.timer.TimerStatus
import com.luobi.app.ui.components.subjectColorOptionOf
import com.luobi.app.ui.theme.LuoBiSubjectPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.Calendar

class OptimizationRegressionTest {

    @Test
    fun timerSnapshotUsesMonotonicClockOnSameBootEvenWhenWallClockJumps() {
        val snap = TimerSnapshot(
            status = TimerStatus.RUNNING,
            mode = TimerMode.COUNTDOWN,
            targetDurationSeconds = 25 * 60L,
            accumulatedMs = 10_000L,
            segmentStartElapsedRealtimeMs = 100_000L,
            segmentStartWallMs = 1_700_000_000_000L,
            bootCount = 5,
        )
        // Simulate system wall clock jumped backward by 1 hour while monotonic advanced 30s
        val elapsed = snap.computeElapsedMs(
            nowElapsedRealtimeMs = 130_000L,
            nowWallMs = 1_700_000_000_000L - 3_600_000L,
            currentBootCount = 5,
        )
        assertEquals(40_000L, elapsed)
    }

    @Test
    fun timerSnapshotFallsBackToWallDeltaAfterRebootAndUsesMonotonicWhenBootCountUnavailable() {
        val snapRebooted = TimerSnapshot(
            status = TimerStatus.RUNNING,
            mode = TimerMode.STOPWATCH,
            accumulatedMs = 5_000L,
            segmentStartElapsedRealtimeMs = 500_000L,
            segmentStartWallMs = 1_700_000_000_000L,
            bootCount = 5,
        )
        val afterRebootElapsed = snapRebooted.computeElapsedMs(
            nowElapsedRealtimeMs = 20_000L,
            nowWallMs = 1_700_000_060_000L,
            currentBootCount = 6,
        )
        assertEquals(65_000L, afterRebootElapsed)

        // When ROM blocks BOOT_COUNT (-1), still prefer monotonic clock while non-decreasing
        val snapUnknownBoot = snapRebooted.copy(bootCount = -1, segmentStartElapsedRealtimeMs = 100_000L)
        val monoElapsed = snapUnknownBoot.computeElapsedMs(
            nowElapsedRealtimeMs = 145_000L,
            nowWallMs = 1_700_000_000_000L - 600_000L,
            currentBootCount = -1,
        )
        assertEquals(50_000L, monoElapsed)
    }

    @Test
    fun eveningReminderForceNextDayPreventsSameDayDuplicateTrigger() {
        // Pretend alarm woke 15 seconds early at 21:59:45 for a 22:00 reminder
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 25, 21, 59, 45)
            set(Calendar.MILLISECOND, 0)
        }
        val earlyNow = cal.timeInMillis

        val normalNext = EveningReviewReminderScheduler.computeNextTriggerMillis(
            hour = 22,
            minute = 0,
            nowMillis = earlyNow,
            forceNextDay = false,
        )
        val forcedNext = EveningReviewReminderScheduler.computeNextTriggerMillis(
            hour = 22,
            minute = 0,
            nowMillis = earlyNow,
            forceNextDay = true,
        )
        assertEquals(15_000L, normalNext - earlyNow)
        assertTrue(
            "forceNextDay must push trigger into next calendar day (~24h later)",
            forcedNext - normalNext >= 23L * 3600L * 1000L,
        )
    }

    @Test
    fun backupReadBytesLimitedGuardsAgainstOversizedMetadata() {
        val okBytes = ByteArray(1024) { 42 }
        val readOk = BackupRestoreManager.readBytesLimited(ByteArrayInputStream(okBytes), 2048)
        assertEquals(1024, readOk.size)

        val tooLarge = ByteArray(4096) { 7 }
        try {
            BackupRestoreManager.readBytesLimited(ByteArrayInputStream(tooLarge), 2048)
            fail("Expected IllegalStateException when payload exceeds limit")
        } catch (_: IllegalStateException) {
            // Expected guard
        }
    }

    @Test
    fun subjectColorLookupUsesFastMapWithSafeFallback() {
        val last = LuoBiSubjectPalette.last()
        assertEquals(last, subjectColorOptionOf(last.id))
        assertEquals(LuoBiSubjectPalette.first(), subjectColorOptionOf("non_existent_color"))
    }
}
