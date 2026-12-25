package com.luobi.app

import com.luobi.app.data.backup.BackupRestoreManager
import com.luobi.app.data.local.DailyReviewEntity
import com.luobi.app.data.local.StudySessionEntity
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.data.local.TodoEntity
import com.luobi.app.data.repository.LuoBiRepository
import com.luobi.app.security.SecretAccountPayload
import com.luobi.app.security.SecretVaultManager
import com.luobi.app.security.VaultCrypto
import com.luobi.app.ui.calendar.buildWeeklyPlainTextReport
import com.luobi.app.ui.calendar.computeWeeklyMetrics
import com.luobi.app.ui.goal.GoalPosterAspect
import com.luobi.app.ui.goal.GoalPosterRenderer
import com.luobi.app.ui.goal.GoalPosterSpec
import com.luobi.app.ui.resources.evaluatePassphraseStrength
import com.luobi.app.ui.resources.sanitizeResourcePreviewSnippet
import com.luobi.app.ui.theme.LuoBiSubjectPalette
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStream
import java.time.LocalDate
import java.time.ZoneId

class VaultCryptoAndWeeklyReportTest {

    @Test
    fun pbkdf2AesGcmCrossDeviceRecoveryAndTamperDetection() {
        val salt = VaultCrypto.generateSaltBase64()
        val key1 = VaultCrypto.deriveMasterKey("luobi2026".toCharArray(), salt)
        val verifier = VaultCrypto.createVerifier(key1)

        // Simulate a new device restoring only salt + verifier + encrypted payload from .zip
        val key2 = VaultCrypto.deriveMasterKey("luobi2026".toCharArray(), salt)
        assertTrue(VaultCrypto.verifyMasterKey(key2, verifier))

        val wrongKey = VaultCrypto.deriveMasterKey("wrongpass".toCharArray(), salt)
        assertFalse(VaultCrypto.verifyMasterKey(wrongKey, verifier))

        val payload = SecretAccountPayload(
            url = "https://yz.chsi.com.cn",
            account = "kaoyan2026@edu.cn",
            password = "LuoBi#2026!",
            note = "统考准考证下载",
        )
        val cipherA = VaultCrypto.encryptString(payload.toJsonString(), key1)
        val cipherB = VaultCrypto.encryptString(payload.toJsonString(), key1)
        assertTrue(VaultCrypto.isEncryptedPayload(cipherA))
        assertNotEquals("Each AES-GCM encryption must use a fresh random IV", cipherA, cipherB)
        assertFalse("Ciphertext must not leak plaintext password", cipherA.contains("LuoBi#2026!"))

        val decrypted = VaultCrypto.decryptString(cipherA, key2)
        assertEquals(payload, SecretAccountPayload.fromJsonString(decrypted!!))
        assertNull(VaultCrypto.decryptString(cipherA, wrongKey))
    }

    @Test
    fun weeklyMetricsAndPlainTextReportStayConsistentAndIncludeHighlights() {
        val monday = LocalDate.of(2026, 12, 21)
        val sunday = monday.plusDays(6)
        val zone = ZoneId.systemDefault()
        val startMs = monday.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()

        val math = SubjectEntity(id = 1, groupId = 1, name = "高等数学", colorId = "indigo")
        val sessions = listOf(
            StudySessionEntity(
                id = 1,
                subjectId = 1,
                dateEpochDay = monday.toEpochDay(),
                startTimeMillis = startMs,
                endTimeMillis = startMs + 3600_000L,
                durationSeconds = 3600L,
            ),
        )
        val todos = listOf(
            TodoEntity(id = 1, title = "做题1", dateEpochDay = monday.toEpochDay(), isDone = true),
            TodoEntity(id = 2, title = "做题2", dateEpochDay = monday.toEpochDay(), isDone = false),
        )
        val reviews = listOf(
            DailyReviewEntity(
                dateEpochDay = monday.toEpochDay(),
                stamp = "笃定",
                fieldOne = "二重积分极坐标换元全部做通",
            ),
        )

        val metrics = computeWeeklyMetrics(
            weekStart = monday,
            weekEnd = sunday,
            allSessions = sessions,
            allTodos = todos,
            allPhotos = emptyList(),
            allDailyReviews = reviews,
            allStuckPoints = emptyList(),
            allSubjectsMap = mapOf(1L to math),
        )
        assertEquals(1, metrics.todosDone)
        assertEquals(2, metrics.todosTotal)
        assertEquals(50, metrics.todoCompletionPercent)
        assertEquals(1, metrics.reviewDays)

        val report = buildWeeklyPlainTextReport(
            metrics = metrics,
            allSubjectsMap = mapOf(1L to math),
            highlights = "本周稳步推进",
            blockersReflection = "无大卡点",
            nextWeekAdjustment = "保持节奏",
            includeBlockers = true,
        )
        assertTrue(report.contains("待办完成：1/2 项（50%）"))
        assertTrue(report.contains("每日复盘：已落印 1/7 天（笃定 1天）"))
        assertTrue(report.contains("本周高光摘要：12/21 二重积分极坐标换元全部做通"))
    }

    @Test
    fun resourcePreviewSanitizerStripsDividerLinesAndNormalizesSpacing() {
        val raw = "2026年12月24日\n──────────\n1. 偏心圆换元\n_________\n---\n2. 中值定理"
        val clean = sanitizeResourcePreviewSnippet(raw)
        assertFalse("Should not contain horizontal box divider", clean.contains("──"))
        assertFalse("Should not contain underscore divider", clean.contains("__"))
        assertFalse("Should not contain hyphen divider", clean.contains("--"))
        assertEquals("2026年12月24日 · 1. 偏心圆换元 · 2. 中值定理", clean)
    }

    @Test
    fun passphraseStrengthValidationEnforcesSixCharsAndGuidesWeakInputs() {
        val (shortHint, shortStrong) = evaluatePassphraseStrength("12345")
        assertFalse(shortStrong)
        assertTrue(shortHint.contains("6"))

        val (digitsHint, digitsStrong) = evaluatePassphraseStrength("123456")
        assertFalse(digitsStrong)
        assertTrue(digitsHint.contains("字母加数字"))

        val (goodHint, goodStrong) = evaluatePassphraseStrength("luobi2026")
        assertTrue(goodStrong)
        assertTrue(goodHint.contains("稳妥"))
    }

    @Test
    fun immediateAutoLockWipesVaultKeySynchronouslyOnBackground() = runBlocking {
        val vault = SecretVaultManager()
        vault.setupPassphrase("luobi2026")
        assertTrue(vault.isCurrentlyUnlocked())

        vault.updateAutoLockSeconds(0)
        vault.onAppBackgrounded()
        assertFalse("autoLockSeconds=0 must wipe memory key immediately on background", vault.isCurrentlyUnlocked())
        assertFalse(vault.isUnlocked.value)
        assertNull(vault.encrypt("should_fail_when_locked"))
    }

    @Test
    fun liveStudySessionCrossingMidnightSplitsCleanlyAcrossBothDays() {
        val zone = ZoneId.of("Asia/Shanghai")
        val day1 = LocalDate.of(2026, 12, 24)
        val day2 = LocalDate.of(2026, 12, 25)
        val startMs = day1.atTime(23, 40).atZone(zone).toInstant().toEpochMilli()
        val endMs = day2.atTime(0, 15).atZone(zone).toInstant().toEpochMilli()

        val segments = LuoBiRepository.splitStudySessionAcrossMidnight(
            startTimeMillis = startMs,
            endTimeMillis = endMs,
            durationSeconds = 35L * 60L,
            zone = zone,
        )
        assertEquals(2, segments.size)
        assertEquals(day1, segments[0].date)
        assertEquals(20L * 60L, segments[0].durationSeconds)
        assertEquals(day2, segments[1].date)
        assertEquals(15L * 60L, segments[1].durationSeconds)
        assertEquals(35L * 60L, segments.sumOf { it.durationSeconds })
    }

    @Test
    fun goalPosterSpecComputesCountdownDaysAndScrimLevelsSafely() {
        val today = LocalDate.of(2026, 12, 25)
        val futureSpec = GoalPosterSpec(
            title = "考研初试",
            targetDate = today.plusDays(128),
            today = today,
            motto = "静水流深，一日一进",
            bgPhotoRelativePath = "",
            scrimLevel = 1,
            aspect = GoalPosterAspect.fromId("3:4"),
        )
        assertEquals(128, futureSpec.daysRemaining)
        assertEquals(1080, futureSpec.aspect.widthPx)
        assertEquals(1440, futureSpec.aspect.heightPx)

        val pastSpec = futureSpec.copy(targetDate = today.minusDays(5))
        assertEquals("Past target date should clamp cleanly at 0 days", 0, pastSpec.daysRemaining)
        assertTrue(pastSpec.isTodayOrPassed)
        assertTrue(pastSpec.targetDateBadgeLabel().contains("已达成日"))

        val todaySpec = futureSpec.copy(targetDate = today)
        assertEquals(0, todaySpec.daysRemaining)
        assertTrue(todaySpec.targetDateBadgeLabel().contains("就是今天"))

        val (lightTop, _, _) = GoalPosterRenderer.scrimAlphasForLevel(0)
        val (darkTop, _, _) = GoalPosterRenderer.scrimAlphasForLevel(2)
        assertTrue("Darker scrim must have higher alpha than light scrim", darkTop > lightTop)
    }

    @Test
    fun backupSqliteHeaderReaderHandlesChunkedStreamsReliably() {
        val raw = "SQLite format 3\u0000extra".toByteArray(Charsets.US_ASCII)
        // Simulate a ZipInputStream returning only 3 bytes per read() call
        val chunked = object : InputStream() {
            var pos = 0
            override fun read(): Int = if (pos < raw.size) raw[pos++].toInt() and 0xFF else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (pos >= raw.size) return -1
                val take = minOf(3, len, raw.size - pos)
                System.arraycopy(raw, pos, b, off, take)
                pos += take
                return take
            }
        }
        val header = ByteArray(16)
        val n = BackupRestoreManager.readUpTo(chunked, header)
        assertEquals(16, n)
        assertEquals("SQLite format 3\u0000", String(header, Charsets.US_ASCII))
    }

    @Test
    fun subjectPaletteHasExpandedUniqueColorsAndPosterHintsExcludeMomentsCopy() {
        assertEquals(20, LuoBiSubjectPalette.size)
        assertEquals(LuoBiSubjectPalette.size, LuoBiSubjectPalette.map { it.id }.toSet().size)
        assertEquals(LuoBiSubjectPalette.size, LuoBiSubjectPalette.map { it.name }.toSet().size)
        assertEquals(LuoBiSubjectPalette.size, LuoBiSubjectPalette.map { it.color }.toSet().size)
        GoalPosterAspect.entries.forEach { aspect ->
            assertFalse("Poster aspect hint should not mention 朋友圈", aspect.hint.contains("朋友圈"))
        }
    }
}
