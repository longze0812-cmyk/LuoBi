package com.luobi.app.data.backup

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Build
import androidx.datastore.preferences.core.edit
import androidx.room.withTransaction
import com.luobi.app.BuildConfig
import com.luobi.app.data.local.DailyNoteEntity
import com.luobi.app.data.local.DailyPhotoEntity
import com.luobi.app.data.local.DailyReviewEntity
import com.luobi.app.data.local.GoalEntity
import com.luobi.app.data.local.LocalPhotoManager
import com.luobi.app.data.local.LocalResourceManager
import com.luobi.app.data.local.LuoBiDatabase
import com.luobi.app.data.local.LuoBiPrefKeys
import com.luobi.app.data.local.PhotoAttachmentEntity
import com.luobi.app.data.local.ResourceFolderEntity
import com.luobi.app.data.local.ResourceItemEntity
import com.luobi.app.data.local.StuckPointEntity
import com.luobi.app.data.local.StudySessionEntity
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.data.local.SubjectGroupEntity
import com.luobi.app.data.local.TodoEntity
import com.luobi.app.data.local.WeeklyReviewEntity
import com.luobi.app.data.local.luobiDataStore
import com.luobi.app.reminder.EveningReviewReminderScheduler
import com.luobi.app.security.LocalBiometricKeyWrapper
import com.luobi.app.security.SecretVaultManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BackupExportSummary(
    val exportedAtMillis: Long,
    val totalZipBytes: Long,
    val sessionCount: Int,
    val todoCount: Int,
    val photoFileCount: Int,
    val resourceItemCount: Int,
    val resourceFileCount: Int,
    val lockedItemCount: Int,
)

data class BackupInspectResult(
    val isValid: Boolean,
    val errorMessage: String? = null,
    val exportedAtMillis: Long = 0L,
    val exportedAtDisplay: String = "",
    val appVersionName: String = "",
    val dbSchemaVersion: Int = 0,
    val hasVaultPassphrase: Boolean = false,
    val sessionCount: Int = 0,
    val todoCount: Int = 0,
    val reviewCount: Int = 0,
    val stuckPointCount: Int = 0,
    val photoFileCount: Int = 0,
    val resourceItemCount: Int = 0,
    val resourceFileCount: Int = 0,
    val lockedItemCount: Int = 0,
)

data class RestoreSummary(
    val restoredAtMillis: Long,
    val hasVaultPassphrase: Boolean,
    val sessionCount: Int,
    val todoCount: Int,
    val photoFileCount: Int,
    val resourceItemCount: Int,
    val resourceFileCount: Int,
)

/**
 * 落笔本地 .zip 一键备份 / 恢复引擎（SAF 驱动，纯离线，跨设备可还原私密锁）：
 * - 备份包包含：
 *   1. manifest.json（结构版本、备份时间、条目汇总）
 *   2. database/luobi.db（checkpoint 后的完整 Room 数据库，含所有目标/科目/专注/待办/复盘/卡点/资料与 AES-256-GCM 密文）
 *   3. prefs/preferences.json（DataStore 偏好 + 跨设备通用 vaultSalt & vaultVerifier；主动剔除本机生物识别包装键）
 *   4. files/luobi_photos/（全部待办与卡点照片文件，含最多 9 张附件）
 *   5. files/luobi_resources/（全部导入的 PDF / Word 文档文件）
 */
class BackupRestoreManager(
    private val context: Context,
    private val database: LuoBiDatabase,
    private val vaultManager: SecretVaultManager,
    private val onBeforeRestore: () -> Unit = {},
) {
    private val ioMutex = Mutex()

    companion object {
        private const val FORMAT_VERSION = 1
        private const val ENTRY_MANIFEST = "manifest.json"
        private const val ENTRY_DB = "database/luobi.db"
        private const val ENTRY_PREFS = "prefs/preferences.json"
        private const val PREFIX_PHOTOS = "files/${LocalPhotoManager.PHOTO_DIR_NAME}/"
        private const val PREFIX_RESOURCES = "files/${LocalResourceManager.RESOURCE_DIR_NAME}/"
        private const val MAX_META_JSON_BYTES = 4 * 1024 * 1024
        private const val MAX_TOTAL_UNZIP_BYTES = 512L * 1024L * 1024L

        private val displayTimeFormatter: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm")
        private val fileTimeFormatter: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd_HHmm")

        fun suggestedBackupFileName(nowMillis: Long = System.currentTimeMillis()): String {
            val stamp = Instant.ofEpochMilli(nowMillis)
                .atZone(ZoneId.systemDefault())
                .toLocalDateTime()
                .format(fileTimeFormatter)
            return "落笔备份_$stamp.zip"
        }

        fun formatBackupTime(millis: Long): String {
            if (millis <= 0L) return "尚未备份"
            return Instant.ofEpochMilli(millis)
                .atZone(ZoneId.systemDefault())
                .toLocalDateTime()
                .format(displayTimeFormatter)
        }

        /**
         * 循环读满指定字节数组（或直至流结束），避免 ZipInputStream 分块返回不足字节导致误报损坏。
         */
        internal fun readUpTo(input: InputStream, buffer: ByteArray): Int {
            var total = 0
            while (total < buffer.size) {
                val n = input.read(buffer, total, buffer.size - total)
                if (n < 0) break
                total += n
            }
            return total
        }

        internal fun readBytesLimited(input: InputStream, maxBytes: Int): ByteArray {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > maxBytes) {
                    throw IllegalStateException("备份元数据体积异常，已中止解析")
                }
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }

        private fun copyLimited(input: InputStream, output: OutputStream, maxRemainingBytes: Long): Long {
            val buf = ByteArray(16384)
            var copied = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                copied += n
                if (copied > maxRemainingBytes) {
                    throw IllegalStateException("备份包解压体积超过安全上限，已中止恢复")
                }
                output.write(buf, 0, n)
            }
            return copied
        }
    }

    suspend fun exportBackupToUri(targetUri: Uri): Result<BackupExportSummary> = withContext(Dispatchers.IO) {
        val tempZip = File(context.cacheDir, "luobi_export_${System.currentTimeMillis()}.zip")
        try {
            val summary = buildBackupZipFile(tempZip)
            context.contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
                FileInputStream(tempZip).use { input ->
                    input.copyTo(out)
                }
                out.flush()
            } ?: return@withContext Result.failure(IllegalStateException("无法写入目标备份位置"))

            context.luobiDataStore.edit { prefs ->
                prefs[LuoBiPrefKeys.LAST_BACKUP_MILLIS] = summary.exportedAtMillis
            }
            Result.success(summary)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            tempZip.delete()
        }
    }

    /**
     * 生成完整 .zip 备份到指定本地 File（同时供 SAF 导出与真机自测检验）。
     */
    suspend fun buildBackupZipFile(outputFile: File): BackupExportSummary = ioMutex.withLock {
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val tempDbSnapshot = File(context.cacheDir, "luobi_db_snapshot_$now.db")
            try {
                // 1. 生成一致的 SQLite 数据库快照（API 30+ 优先 VACUUM INTO 避免 WAL 热拷贝竞争，低版本回退 checkpoint）
                val dbFileToPack = createConsistentDbSnapshot(tempDbSnapshot) ?: run {
                    try {
                        database.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
                    } catch (_: Exception) {
                    }
                    context.getDatabasePath("luobi.db")
                }

                val prefs = context.luobiDataStore.data.first()

                val photoFiles = LocalPhotoManager.photosDir(context)
                    .listFiles()
                    ?.filter { it.isFile }
                    .orEmpty()
                val resourceFiles = LocalResourceManager.resourcesDir(context)
                    .listFiles()
                    ?.filter { it.isFile }
                    .orEmpty()

                val sessionCount = database.studySessionDao().countAllSessions()
                val todoCount = database.calendarReviewDao().countAllTodos()
                val reviewCount = database.calendarReviewDao().countAllDailyReviews()
                val stuckPointCount = database.calendarReviewDao().countAllStuckPoints()
                val folderCount = database.resourceDao().countAllFolders()
                val resourceCount = database.resourceDao().countAllItems()
                val lockedCount = database.resourceDao().countLockedItems()
                val hasVault = !prefs[LuoBiPrefKeys.VAULT_SALT_B64].isNullOrBlank() &&
                    !prefs[LuoBiPrefKeys.VAULT_VERIFIER_B64].isNullOrBlank()

                val prefsJson = JSONObject().apply {
                    put("eveningReviewEnabled", prefs[LuoBiPrefKeys.EVENING_REVIEW_ENABLED] ?: false)
                    put("eveningReviewHour", prefs[LuoBiPrefKeys.EVENING_REVIEW_HOUR] ?: 22)
                    put("eveningReviewMinute", prefs[LuoBiPrefKeys.EVENING_REVIEW_MINUTE] ?: 0)
                    put("hapticsEnabled", prefs[LuoBiPrefKeys.HAPTICS_ENABLED] ?: true)
                    put("backupReminderEnabled", prefs[LuoBiPrefKeys.BACKUP_REMINDER_ENABLED] ?: true)
                    put("lastReviewTemplate", prefs[LuoBiPrefKeys.LAST_REVIEW_TEMPLATE] ?: "general")
                    prefs[LuoBiPrefKeys.SELECTED_SUBJECT_ID]?.let { put("selectedSubjectId", it) }
                    put("dailyGoalMinutes", prefs[LuoBiPrefKeys.DAILY_GOAL_MINUTES] ?: 240)
                    put("firstThingDoneEpochDay", prefs[LuoBiPrefKeys.FIRST_THING_DONE_EPOCH_DAY] ?: -1L)
                    put("goalMotto", prefs[LuoBiPrefKeys.GOAL_MOTTO] ?: "静水流深，一日一进")
                    put("notificationGuideDismissed", prefs[LuoBiPrefKeys.NOTIFICATION_GUIDE_DISMISSED] ?: false)
                    put("vaultAutoLockSeconds", prefs[LuoBiPrefKeys.VAULT_AUTO_LOCK_SECONDS] ?: 180)
                    // 跨设备可恢复的 PBKDF2 盐与校验密文（绝不含明文口令，亦不导出本机 Keystore 包装密钥）
                    put("vaultSaltB64", prefs[LuoBiPrefKeys.VAULT_SALT_B64] ?: "")
                    put("vaultVerifierB64", prefs[LuoBiPrefKeys.VAULT_VERIFIER_B64] ?: "")
                    // 目标倒计时背景照片路径与风格
                    put("goalBgPhotoPath", prefs[LuoBiPrefKeys.GOAL_BG_PHOTO_PATH] ?: "")
                    put("goalBgScrimLevel", prefs[LuoBiPrefKeys.GOAL_BG_SCRIM_LEVEL] ?: 1)
                    put("goalPosterRatio", prefs[LuoBiPrefKeys.GOAL_POSTER_RATIO] ?: "3:4")
                }

                val manifestJson = JSONObject().apply {
                    put("formatVersion", FORMAT_VERSION)
                    put("appId", context.packageName)
                    put("appVersionName", BuildConfig.VERSION_NAME)
                    put("exportedAtMillis", now)
                    put("exportedAtDisplay", formatBackupTime(now))
                    put("dbSchemaVersion", LuoBiDatabase.CURRENT_VERSION)
                    put("hasVaultPassphrase", hasVault)
                    put(
                        "counts",
                        JSONObject().apply {
                            put("sessions", sessionCount)
                            put("todos", todoCount)
                            put("dailyReviews", reviewCount)
                            put("stuckPoints", stuckPointCount)
                            put("photoFiles", photoFiles.size)
                            put("resourceFolders", folderCount)
                            put("resourceItems", resourceCount)
                            put("resourceFiles", resourceFiles.size)
                            put("lockedItems", lockedCount)
                        },
                    )
                }

                ZipOutputStream(FileOutputStream(outputFile)).use { zos ->
                    writeStringEntry(zos, ENTRY_MANIFEST, manifestJson.toString(2))
                    writeStringEntry(zos, ENTRY_PREFS, prefsJson.toString(2))
                    if (dbFileToPack.exists()) {
                        writeFileEntry(zos, ENTRY_DB, dbFileToPack)
                    }
                    photoFiles.forEach { file ->
                        writeFileEntry(zos, PREFIX_PHOTOS + file.name, file)
                    }
                    resourceFiles.forEach { file ->
                        writeFileEntry(zos, PREFIX_RESOURCES + file.name, file)
                    }
                }

                BackupExportSummary(
                    exportedAtMillis = now,
                    totalZipBytes = outputFile.length(),
                    sessionCount = sessionCount,
                    todoCount = todoCount,
                    photoFileCount = photoFiles.size,
                    resourceItemCount = resourceCount,
                    resourceFileCount = resourceFiles.size,
                    lockedItemCount = lockedCount,
                )
            } finally {
                tempDbSnapshot.delete()
            }
        }
    }

    private fun createConsistentDbSnapshot(targetFile: File): File? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return try {
            if (targetFile.exists()) targetFile.delete()
            val escaped = targetFile.absolutePath.replace("'", "''")
            database.openHelper.writableDatabase.execSQL("VACUUM INTO '$escaped'")
            targetFile.takeIf { it.exists() && it.length() > 0L }
        } catch (_: Exception) {
            targetFile.delete()
            null
        }
    }

    /**
     * 校验备份 .zip 结构合法性并返回摘要（用于恢复前的明确覆盖确认弹窗）。
     */
    suspend fun inspectBackupUri(uri: Uri): BackupInspectResult = withContext(Dispatchers.IO) {
        val tempZip = File(context.cacheDir, "luobi_inspect_${System.currentTimeMillis()}.zip")
        try {
            val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempZip).use { output -> input.copyTo(output) }
            } ?: return@withContext BackupInspectResult(false, "无法读取所选备份文件")
            if (copied <= 0L) {
                return@withContext BackupInspectResult(false, "所选文件为空")
            }
            inspectBackupFile(tempZip)
        } catch (_: Exception) {
            BackupInspectResult(false, "无法打开所选文件，请确认它是落笔导出的 .zip 备份包")
        } finally {
            tempZip.delete()
        }
    }

    suspend fun inspectBackupFile(zipFile: File): BackupInspectResult = withContext(Dispatchers.IO) {
        try {
            var manifestText: String? = null
            var hasValidSqliteHeader = false
            var photoCount = 0
            var resourceFileCount = 0

            ZipInputStream(FileInputStream(zipFile)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name
                    if (name.contains("..") || name.startsWith("/") || name.startsWith("\\")) {
                        return@withContext BackupInspectResult(false, "备份包路径异常，已拒绝加载")
                    }
                    when {
                        name == ENTRY_MANIFEST -> {
                            manifestText = readBytesLimited(zis, MAX_META_JSON_BYTES).toString(Charsets.UTF_8)
                        }
                        name == ENTRY_DB -> {
                            val header = ByteArray(16)
                            val read = readUpTo(zis, header)
                            if (read == 16 && String(header, Charsets.US_ASCII) == "SQLite format 3\u0000") {
                                hasValidSqliteHeader = true
                            }
                        }
                        name.startsWith(PREFIX_PHOTOS) && !entry.isDirectory -> photoCount++
                        name.startsWith(PREFIX_RESOURCES) && !entry.isDirectory -> resourceFileCount++
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            if (manifestText.isNullOrBlank()) {
                return@withContext BackupInspectResult(false, "缺少 manifest.json，不是有效的落笔备份包")
            }
            if (!hasValidSqliteHeader) {
                return@withContext BackupInspectResult(false, "缺少有效数据库文件 database/luobi.db")
            }

            val obj = JSONObject(manifestText!!)
            val formatVersion = obj.optInt("formatVersion", -1)
            val schemaVersion = obj.optInt("dbSchemaVersion", 0)
            if (formatVersion != FORMAT_VERSION) {
                return@withContext BackupInspectResult(false, "不支持的备份包格式版本（v$formatVersion）")
            }
            if (schemaVersion > LuoBiDatabase.CURRENT_VERSION) {
                return@withContext BackupInspectResult(
                    false,
                    "该备份包由更高版本落笔导出（Schema v$schemaVersion），请先更新应用后再恢复",
                )
            }

            val counts = obj.optJSONObject("counts")
            val exportedAt = obj.optLong("exportedAtMillis", 0L)
            BackupInspectResult(
                isValid = true,
                exportedAtMillis = exportedAt,
                exportedAtDisplay = obj.optString("exportedAtDisplay", formatBackupTime(exportedAt)),
                appVersionName = obj.optString("appVersionName", ""),
                dbSchemaVersion = schemaVersion,
                hasVaultPassphrase = obj.optBoolean("hasVaultPassphrase", false),
                sessionCount = counts?.optInt("sessions", 0) ?: 0,
                todoCount = counts?.optInt("todos", 0) ?: 0,
                reviewCount = counts?.optInt("dailyReviews", 0) ?: 0,
                stuckPointCount = counts?.optInt("stuckPoints", 0) ?: 0,
                photoFileCount = photoCount,
                resourceItemCount = counts?.optInt("resourceItems", 0) ?: 0,
                resourceFileCount = resourceFileCount,
                lockedItemCount = counts?.optInt("lockedItems", 0) ?: 0,
            )
        } catch (_: Exception) {
            BackupInspectResult(false, "备份包解析失败或文件已损坏")
        }
    }

    /**
     * 完整校验并覆盖恢复：
     * 1. 先解压到 staging 目录校验完整；
     * 2. 清空内存私密锁与本机生物识别包装键；
     * 3. 通过只读 SQLite 读取 staging 库全部表并在 Room 单事务内按原 ID 覆盖写入（无需重启 App，界面实时更新）；
     * 4. 覆盖还原 filesDir/luobi_photos/ 与 filesDir/luobi_resources/；
     * 5. 覆盖还原 DataStore（含 vaultSalt & vaultVerifier，确保输入原主口令可解密全部私密项）。
     */
    suspend fun restoreFromBackupUri(uri: Uri): Result<RestoreSummary> = withContext(Dispatchers.IO) {
        val tempZip = File(context.cacheDir, "luobi_restore_${System.currentTimeMillis()}.zip")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempZip).use { output -> input.copyTo(output) }
            } ?: return@withContext Result.failure(IllegalStateException("无法读取备份文件"))
            restoreFromBackupFile(tempZip)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            tempZip.delete()
        }
    }

    suspend fun restoreFromBackupFile(zipFile: File): Result<RestoreSummary> = ioMutex.withLock {
        withContext(Dispatchers.IO) {
            val stamp = System.currentTimeMillis()
            val stagingDir = File(context.cacheDir, "restore_staging_$stamp")
            val newPhotosDir = File(context.filesDir, "${LocalPhotoManager.PHOTO_DIR_NAME}_new_$stamp")
            val bakPhotosDir = File(context.filesDir, "${LocalPhotoManager.PHOTO_DIR_NAME}_bak_$stamp")
            val newResourcesDir = File(context.filesDir, "${LocalResourceManager.RESOURCE_DIR_NAME}_new_$stamp")
            val bakResourcesDir = File(context.filesDir, "${LocalResourceManager.RESOURCE_DIR_NAME}_bak_$stamp")
            var photosSwapped = false
            var resourcesSwapped = false

            try {
                val inspect = inspectBackupFile(zipFile)
                if (!inspect.isValid) {
                    return@withContext Result.failure(IllegalArgumentException(inspect.errorMessage ?: "备份包校验失败"))
                }

                stagingDir.mkdirs()
                newPhotosDir.mkdirs()
                newResourcesDir.mkdirs()
                val stagedDbFile = File(stagingDir, "luobi.db")
                var prefsJsonText: String? = null
                var totalUnzippedBytes = 0L

                ZipInputStream(FileInputStream(zipFile)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        if (!entry.isDirectory && !name.contains("..") && !name.startsWith("/") && !name.startsWith("\\")) {
                            val remaining = (MAX_TOTAL_UNZIP_BYTES - totalUnzippedBytes).coerceAtLeast(0L)
                            when {
                                name == ENTRY_DB -> {
                                    FileOutputStream(stagedDbFile).use { fos ->
                                        totalUnzippedBytes += copyLimited(zis, fos, remaining)
                                    }
                                }
                                name == ENTRY_PREFS -> {
                                    val bytes = readBytesLimited(zis, MAX_META_JSON_BYTES)
                                    totalUnzippedBytes += bytes.size
                                    prefsJsonText = bytes.toString(Charsets.UTF_8)
                                }
                                name.startsWith(PREFIX_PHOTOS) -> {
                                    val fileName = name.removePrefix(PREFIX_PHOTOS)
                                    if (fileName.isNotBlank() && !fileName.contains("/") && !fileName.contains("\\")) {
                                        FileOutputStream(File(newPhotosDir, fileName)).use { fos ->
                                            totalUnzippedBytes += copyLimited(zis, fos, remaining)
                                        }
                                    }
                                }
                                name.startsWith(PREFIX_RESOURCES) -> {
                                    val fileName = name.removePrefix(PREFIX_RESOURCES)
                                    if (fileName.isNotBlank() && !fileName.contains("/") && !fileName.contains("\\")) {
                                        FileOutputStream(File(newResourcesDir, fileName)).use { fos ->
                                            totalUnzippedBytes += copyLimited(zis, fos, remaining)
                                        }
                                    }
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }

                if (!stagedDbFile.exists() || stagedDbFile.length() == 0L) {
                    return@withContext Result.failure(IllegalStateException("备份数据库解压失败"))
                }

                // 预先解析数据库与偏好 JSON，确认全部完好后再改动现网数据
                val dump = readDatabaseDump(stagedDbFile)
                val pObj = prefsJsonText?.let { JSONObject(it) }
                val restoredPhotoCount = newPhotosDir.listFiles()?.count { it.isFile } ?: 0
                val restoredResourceCount = newResourcesDir.listFiles()?.count { it.isFile } ?: 0

                // 停止运行中计时器、清空私密锁与本机生物识别包装键
                onBeforeRestore()
                vaultManager.lock()
                LocalBiometricKeyWrapper.clearWrapKey()

                // 先用同级目录原子 rename 切换文件并保留 .bak，若后续 DB 或 DataStore 失败可完整回滚
                val livePhotosDir = LocalPhotoManager.photosDir(context)
                val liveResourcesDir = LocalResourceManager.resourcesDir(context)
                if (!swapDirWithBackup(livePhotosDir, newPhotosDir, bakPhotosDir)) {
                    throw IllegalStateException("照片目录切换失败，已中止恢复")
                }
                photosSwapped = true
                if (!swapDirWithBackup(liveResourcesDir, newResourcesDir, bakResourcesDir)) {
                    throw IllegalStateException("资料文件目录切换失败，已中止恢复")
                }
                resourcesSwapped = true

                // 单事务按原 ID 覆盖全部 Room 表（保留原主键与关联）
                database.withTransaction {
                    database.studySessionDao().deleteAllSessions()
                    database.subjectDao().deleteAllSubjects()
                    database.subjectDao().deleteAllGroups()
                    database.todayDao().deleteAllGoals()
                    database.todayDao().deleteAllTodos()
                    database.todayDao().deleteAllReviews()
                    database.todayDao().deleteAllNotes()
                    database.calendarReviewDao().deleteAllPhotos()
                    database.calendarReviewDao().deleteAllDailyPhotos()
                    database.calendarReviewDao().deleteAllStuckPoints()
                    database.calendarReviewDao().deleteAllWeeklyReviews()
                    database.resourceDao().deleteAllItems()
                    database.resourceDao().deleteAllFolders()

                    if (dump.goals.isNotEmpty()) database.todayDao().insertGoals(dump.goals)
                    if (dump.groups.isNotEmpty()) database.subjectDao().insertGroups(dump.groups)
                    if (dump.subjects.isNotEmpty()) database.subjectDao().insertSubjects(dump.subjects)
                    if (dump.sessions.isNotEmpty()) database.studySessionDao().insertSessions(dump.sessions)
                    if (dump.todos.isNotEmpty()) database.todayDao().insertTodos(dump.todos)
                    if (dump.photos.isNotEmpty()) database.calendarReviewDao().insertPhotos(dump.photos)
                    if (dump.notes.isNotEmpty()) database.todayDao().insertNotes(dump.notes)
                    if (dump.dailyPhotos.isNotEmpty()) database.calendarReviewDao().insertDailyPhotos(dump.dailyPhotos)
                    if (dump.dailyReviews.isNotEmpty()) database.todayDao().upsertReviews(dump.dailyReviews)
                    if (dump.stuckPoints.isNotEmpty()) database.calendarReviewDao().insertStuckPoints(dump.stuckPoints)
                    if (dump.weeklyReviews.isNotEmpty()) database.calendarReviewDao().upsertWeeklyReviews(dump.weeklyReviews)
                    if (dump.resourceFolders.isNotEmpty()) database.resourceDao().insertFolders(dump.resourceFolders)
                    if (dump.resourceItems.isNotEmpty()) database.resourceDao().insertItems(dump.resourceItems)
                }

                // Restore DataStore preferences (including cross-device vault salt & verifier)
                var restoredHasVault = false
                var restoredEveningEnabled = false
                var restoredEveningHour = 22
                var restoredEveningMinute = 0
                var restoredAutoLockSeconds = 180
                context.luobiDataStore.edit { prefs ->
                    prefs.remove(LuoBiPrefKeys.VAULT_BIOMETRIC_ENABLED)
                    prefs.remove(LuoBiPrefKeys.VAULT_BIOMETRIC_WRAPPED_KEY)
                    if (pObj != null) {
                        restoredEveningEnabled = pObj.optBoolean("eveningReviewEnabled", false)
                        restoredEveningHour = pObj.optInt("eveningReviewHour", 22).coerceIn(0, 23)
                        restoredEveningMinute = pObj.optInt("eveningReviewMinute", 0).coerceIn(0, 59)
                        restoredAutoLockSeconds = pObj.optInt("vaultAutoLockSeconds", 180).coerceAtLeast(0)
                        prefs[LuoBiPrefKeys.EVENING_REVIEW_ENABLED] = restoredEveningEnabled
                        prefs[LuoBiPrefKeys.EVENING_REVIEW_HOUR] = restoredEveningHour
                        prefs[LuoBiPrefKeys.EVENING_REVIEW_MINUTE] = restoredEveningMinute
                        prefs[LuoBiPrefKeys.HAPTICS_ENABLED] = pObj.optBoolean("hapticsEnabled", true)
                        prefs[LuoBiPrefKeys.BACKUP_REMINDER_ENABLED] = pObj.optBoolean("backupReminderEnabled", true)
                        prefs[LuoBiPrefKeys.LAST_REVIEW_TEMPLATE] = pObj.optString("lastReviewTemplate", "general")
                        if (pObj.has("selectedSubjectId")) {
                            prefs[LuoBiPrefKeys.SELECTED_SUBJECT_ID] = pObj.optLong("selectedSubjectId")
                        } else {
                            prefs.remove(LuoBiPrefKeys.SELECTED_SUBJECT_ID)
                        }
                        prefs[LuoBiPrefKeys.DAILY_GOAL_MINUTES] = pObj.optInt("dailyGoalMinutes", 240)
                        prefs[LuoBiPrefKeys.FIRST_THING_DONE_EPOCH_DAY] = pObj.optLong("firstThingDoneEpochDay", -1L)
                        prefs[LuoBiPrefKeys.GOAL_MOTTO] = pObj.optString("goalMotto", "静水流深，一日一进")
                        prefs[LuoBiPrefKeys.NOTIFICATION_GUIDE_DISMISSED] = pObj.optBoolean("notificationGuideDismissed", false)
                        prefs[LuoBiPrefKeys.VAULT_AUTO_LOCK_SECONDS] = restoredAutoLockSeconds
                        val salt = pObj.optString("vaultSaltB64", "")
                        val verifier = pObj.optString("vaultVerifierB64", "")
                        if (salt.isNotBlank() && verifier.isNotBlank()) {
                            prefs[LuoBiPrefKeys.VAULT_SALT_B64] = salt
                            prefs[LuoBiPrefKeys.VAULT_VERIFIER_B64] = verifier
                            restoredHasVault = true
                        } else {
                            prefs.remove(LuoBiPrefKeys.VAULT_SALT_B64)
                            prefs.remove(LuoBiPrefKeys.VAULT_VERIFIER_B64)
                        }
                        val goalBg = pObj.optString("goalBgPhotoPath", "")
                        if (goalBg.isNotBlank()) {
                            prefs[LuoBiPrefKeys.GOAL_BG_PHOTO_PATH] = goalBg
                        } else {
                            prefs.remove(LuoBiPrefKeys.GOAL_BG_PHOTO_PATH)
                        }
                        prefs[LuoBiPrefKeys.GOAL_BG_SCRIM_LEVEL] = pObj.optInt("goalBgScrimLevel", 1).coerceIn(0, 2)
                        prefs[LuoBiPrefKeys.GOAL_POSTER_RATIO] = pObj.optString("goalPosterRatio", "3:4")
                    }
                    prefs[LuoBiPrefKeys.VAULT_BIOMETRIC_ENABLED] = false
                    prefs[LuoBiPrefKeys.LAST_BACKUP_MILLIS] = inspect.exportedAtMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
                }

                // 同步恢复后的自动上锁时长与晚间复盘本地定时提醒
                vaultManager.updateAutoLockSeconds(restoredAutoLockSeconds)
                EveningReviewReminderScheduler.schedule(
                    context = context,
                    enabled = restoredEveningEnabled,
                    hour = restoredEveningHour,
                    minute = restoredEveningMinute,
                )

                // 全部成功后清理回滚备份目录
                bakPhotosDir.deleteRecursively()
                bakResourcesDir.deleteRecursively()

                Result.success(
                    RestoreSummary(
                        restoredAtMillis = System.currentTimeMillis(),
                        hasVaultPassphrase = restoredHasVault,
                        sessionCount = dump.sessions.size,
                        todoCount = dump.todos.size,
                        photoFileCount = restoredPhotoCount,
                        resourceItemCount = dump.resourceItems.size,
                        resourceFileCount = restoredResourceCount,
                    ),
                )
            } catch (e: Exception) {
                if (resourcesSwapped) {
                    rollbackDirSwap(LocalResourceManager.resourcesDir(context), bakResourcesDir)
                }
                if (photosSwapped) {
                    rollbackDirSwap(LocalPhotoManager.photosDir(context), bakPhotosDir)
                }
                Result.failure(e)
            } finally {
                stagingDir.deleteRecursively()
                newPhotosDir.deleteRecursively()
                newResourcesDir.deleteRecursively()
            }
        }
    }

    private fun swapDirWithBackup(liveDir: File, newDir: File, backupDir: File): Boolean {
        if (backupDir.exists()) backupDir.deleteRecursively()
        if (liveDir.exists() && !liveDir.renameTo(backupDir)) {
            return false
        }
        if (!newDir.renameTo(liveDir)) {
            if (backupDir.exists()) backupDir.renameTo(liveDir)
            return false
        }
        return true
    }

    private fun rollbackDirSwap(liveDir: File, backupDir: File) {
        if (!backupDir.exists()) return
        runCatching {
            if (liveDir.exists()) liveDir.deleteRecursively()
            backupDir.renameTo(liveDir)
        }
    }

    private data class FullDatabaseDump(
        val goals: List<GoalEntity>,
        val groups: List<SubjectGroupEntity>,
        val subjects: List<SubjectEntity>,
        val sessions: List<StudySessionEntity>,
        val todos: List<TodoEntity>,
        val photos: List<PhotoAttachmentEntity>,
        val notes: List<DailyNoteEntity>,
        val dailyPhotos: List<DailyPhotoEntity>,
        val dailyReviews: List<DailyReviewEntity>,
        val stuckPoints: List<StuckPointEntity>,
        val weeklyReviews: List<WeeklyReviewEntity>,
        val resourceFolders: List<ResourceFolderEntity>,
        val resourceItems: List<ResourceItemEntity>,
    )

    private fun readDatabaseDump(dbFile: File): FullDatabaseDump {
        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        return try {
            fun tableExists(name: String): Boolean {
                db.rawQuery(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
                    arrayOf(name),
                ).use { return it.moveToFirst() }
            }

            fun <T> queryTable(table: String, mapper: (Cursor) -> T): List<T> {
                if (!tableExists(table)) return emptyList()
                val list = mutableListOf<T>()
                db.rawQuery("SELECT * FROM `$table`", null).use { c ->
                    while (c.moveToNext()) {
                        list += mapper(c)
                    }
                }
                return list
            }

            FullDatabaseDump(
                goals = queryTable("goals") { c ->
                    GoalEntity(
                        id = c.longCol("id"),
                        title = c.strCol("title"),
                        targetDateEpochDay = c.longCol("targetDateEpochDay"),
                        isPrimary = c.boolCol("isPrimary"),
                        isHidden = c.boolCol("isHidden"),
                        sortOrder = c.intCol("sortOrder"),
                    )
                },
                groups = queryTable("subject_groups") { c ->
                    SubjectGroupEntity(
                        id = c.longCol("id"),
                        name = c.strCol("name"),
                        isArchived = c.boolCol("isArchived"),
                        sortOrder = c.intCol("sortOrder"),
                    )
                },
                subjects = queryTable("subjects") { c ->
                    SubjectEntity(
                        id = c.longCol("id"),
                        groupId = c.longCol("groupId"),
                        name = c.strCol("name"),
                        colorId = c.strCol("colorId", "indigo"),
                        dailyGoalMinutes = c.intCol("dailyGoalMinutes"),
                        weeklyGoalMinutes = c.intCol("weeklyGoalMinutes"),
                        isArchived = c.boolCol("isArchived"),
                        sortOrder = c.intCol("sortOrder"),
                    )
                },
                sessions = queryTable("study_sessions") { c ->
                    StudySessionEntity(
                        id = c.longCol("id"),
                        subjectId = c.longCol("subjectId"),
                        dateEpochDay = c.longCol("dateEpochDay"),
                        startTimeMillis = c.longCol("startTimeMillis"),
                        endTimeMillis = c.longCol("endTimeMillis"),
                        durationSeconds = c.longCol("durationSeconds"),
                        note = c.strCol("note"),
                        isManualEntry = c.boolCol("isManualEntry"),
                    )
                },
                todos = queryTable("todos") { c ->
                    TodoEntity(
                        id = c.longCol("id"),
                        title = c.strCol("title"),
                        dateEpochDay = c.longCol("dateEpochDay"),
                        subjectId = c.nullableLongCol("subjectId"),
                        isDone = c.boolCol("isDone"),
                        isDailyRepeat = c.boolCol("isDailyRepeat"),
                        sortOrder = c.intCol("sortOrder"),
                        completedAtMillis = c.nullableLongCol("completedAtMillis"),
                        note = c.strCol("note"),
                        isFirstThing = c.boolCol("isFirstThing"),
                        isStuckPoint = c.boolCol("isStuckPoint"),
                        createdAtMillis = c.longCol("createdAtMillis"),
                    )
                },
                photos = queryTable("photo_attachments") { c ->
                    PhotoAttachmentEntity(
                        id = c.longCol("id"),
                        todoId = c.nullableLongCol("todoId"),
                        stuckPointId = c.nullableLongCol("stuckPointId"),
                        relativePath = c.strCol("relativePath"),
                        sortOrder = c.intCol("sortOrder"),
                        createdAtMillis = c.longCol("createdAtMillis"),
                    )
                },
                notes = queryTable("daily_notes") { c ->
                    DailyNoteEntity(
                        id = c.longCol("id"),
                        dateEpochDay = c.longCol("dateEpochDay"),
                        content = c.strCol("content"),
                        createdAtMillis = c.longCol("createdAtMillis"),
                    )
                },
                dailyPhotos = queryTable("daily_photos") { c ->
                    DailyPhotoEntity(
                        id = c.longCol("id"),
                        dateEpochDay = c.longCol("dateEpochDay"),
                        relativePath = c.strCol("relativePath"),
                        createdAtMillis = c.longCol("createdAtMillis"),
                    )
                },
                dailyReviews = queryTable("daily_reviews") { c ->
                    DailyReviewEntity(
                        dateEpochDay = c.longCol("dateEpochDay"),
                        stamp = c.nullableStrCol("stamp"),
                        templateType = c.strCol("templateType", "general"),
                        fieldOne = c.strCol("fieldOne"),
                        fieldTwo = c.strCol("fieldTwo"),
                        nextFirstThing = c.strCol("nextFirstThing"),
                        updatedAtMillis = c.longCol("updatedAtMillis"),
                    )
                },
                stuckPoints = queryTable("stuck_points") { c ->
                    StuckPointEntity(
                        id = c.longCol("id"),
                        sourceDateEpochDay = c.longCol("sourceDateEpochDay"),
                        subjectId = c.nullableLongCol("subjectId"),
                        content = c.strCol("content"),
                        isResolved = c.boolCol("isResolved"),
                        resolvedDateEpochDay = c.nullableLongCol("resolvedDateEpochDay"),
                        createdAtMillis = c.longCol("createdAtMillis"),
                        sourceTodoId = c.nullableLongCol("sourceTodoId"),
                        detailNote = c.strCol("detailNote"),
                        causeAndSolution = c.strCol("causeAndSolution"),
                    )
                },
                weeklyReviews = queryTable("weekly_reviews") { c ->
                    WeeklyReviewEntity(
                        weekStartEpochDay = c.longCol("weekStartEpochDay"),
                        nextWeekAdjustment = c.strCol("nextWeekAdjustment"),
                        updatedAtMillis = c.longCol("updatedAtMillis"),
                        highlights = c.strCol("highlights"),
                        blockersReflection = c.strCol("blockersReflection"),
                    )
                },
                resourceFolders = queryTable("resource_folders") { c ->
                    ResourceFolderEntity(
                        id = c.longCol("id"),
                        parentId = c.nullableLongCol("parentId"),
                        name = c.strCol("name"),
                        sortOrder = c.intCol("sortOrder"),
                    )
                },
                resourceItems = queryTable("resource_items") { c ->
                    ResourceItemEntity(
                        id = c.longCol("id"),
                        folderId = c.nullableLongCol("folderId"),
                        subjectId = c.nullableLongCol("subjectId"),
                        type = c.strCol("type", "note"),
                        title = c.strCol("title"),
                        content = c.strCol("content"),
                        url = c.strCol("url"),
                        localRelativePath = c.strCol("localRelativePath"),
                        isPinned = c.boolCol("isPinned"),
                        isLocked = c.boolCol("isLocked"),
                        lastOpenedMillis = c.longCol("lastOpenedMillis"),
                        createdAtMillis = c.longCol("createdAtMillis"),
                        updatedAtMillis = c.longCol("updatedAtMillis"),
                        fileSizeBytes = c.longCol("fileSizeBytes"),
                        originalFileName = c.strCol("originalFileName"),
                    )
                },
            )
        } finally {
            db.close()
        }
    }

    private fun writeStringEntry(zos: ZipOutputStream, entryName: String, content: String) {
        zos.putNextEntry(ZipEntry(entryName))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun writeFileEntry(zos: ZipOutputStream, entryName: String, file: File) {
        zos.putNextEntry(ZipEntry(entryName))
        FileInputStream(file).use { fis -> fis.copyTo(zos) }
        zos.closeEntry()
    }

    private fun Cursor.strCol(name: String, default: String = ""): String {
        val idx = getColumnIndex(name)
        return if (idx >= 0 && !isNull(idx)) getString(idx) else default
    }

    private fun Cursor.nullableStrCol(name: String): String? {
        val idx = getColumnIndex(name)
        return if (idx >= 0 && !isNull(idx)) getString(idx) else null
    }

    private fun Cursor.longCol(name: String, default: Long = 0L): Long {
        val idx = getColumnIndex(name)
        return if (idx >= 0 && !isNull(idx)) getLong(idx) else default
    }

    private fun Cursor.nullableLongCol(name: String): Long? {
        val idx = getColumnIndex(name)
        return if (idx >= 0 && !isNull(idx)) getLong(idx) else null
    }

    private fun Cursor.intCol(name: String, default: Int = 0): Int {
        val idx = getColumnIndex(name)
        return if (idx >= 0 && !isNull(idx)) getInt(idx) else default
    }

    private fun Cursor.boolCol(name: String, default: Boolean = false): Boolean {
        val idx = getColumnIndex(name)
        return if (idx >= 0 && !isNull(idx)) getInt(idx) != 0 else default
    }
}
