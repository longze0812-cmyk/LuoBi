package com.luobi.app.data.repository

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.room.withTransaction
import com.luobi.app.data.local.DailyNoteEntity
import com.luobi.app.data.local.DailyReviewEntity
import com.luobi.app.data.local.DemoPhotoGenerator
import com.luobi.app.data.local.DemoResourceGenerator
import com.luobi.app.data.local.GoalEntity
import com.luobi.app.data.local.ImportedResourceFile
import com.luobi.app.data.local.LocalPhotoManager
import com.luobi.app.data.local.LocalResourceManager
import com.luobi.app.data.local.LuoBiDatabase
import com.luobi.app.data.local.LuoBiPrefKeys
import com.luobi.app.data.local.PhotoAttachmentEntity
import com.luobi.app.data.local.ResourceFolderEntity
import com.luobi.app.data.local.ResourceItemEntity
import com.luobi.app.data.local.ResourceTypes
import com.luobi.app.data.local.StuckPointEntity
import com.luobi.app.data.local.StudySessionEntity
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.data.local.SubjectGroupEntity
import com.luobi.app.data.local.TodoEntity
import com.luobi.app.data.local.WeeklyReviewEntity
import com.luobi.app.data.local.luobiDataStore
import com.luobi.app.reminder.EveningReviewReminderScheduler
import com.luobi.app.security.LocalBiometricKeyWrapper
import com.luobi.app.security.SecretAccountPayload
import com.luobi.app.security.SecretVaultManager
import com.luobi.app.security.VaultCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

data class AppPreferencesState(
    val selectedSubjectId: Long? = null,
    val dailyGoalMinutes: Int = 240,
    val hapticsEnabled: Boolean = true,
    val firstThingDoneEpochDay: Long = -1L,
    val demoDataLoaded: Boolean = false,
    val goalMotto: String = "静水流深，一日一进",
    val notificationGuideDismissed: Boolean = false,
    // Stage 4: Reminders, Backup & Private Vault
    val eveningReviewEnabled: Boolean = false,
    val eveningReviewHour: Int = 22,
    val eveningReviewMinute: Int = 0,
    val backupReminderEnabled: Boolean = true,
    val lastBackupMillis: Long = 0L,
    val hasVaultPassphrase: Boolean = false,
    val vaultAutoLockSeconds: Int = 180,
    val vaultBiometricEnabled: Boolean = false,
    val vaultSaltB64: String = "",
    val vaultVerifierB64: String = "",
    val vaultBiometricWrappedKey: String = "",
    // Stage 5: Goal background photo & poster styling
    val goalBgPhotoPath: String = "",
    val goalBgScrimLevel: Int = 1,
    val goalPosterRatio: String = "3:4",
)

data class LocalStorageStats(
    val photoCount: Int,
    val photoBytes: Long,
    val resourceFileCount: Int,
    val resourceBytes: Long,
    val cacheBytes: Long,
)

data class DeletedTodoSnapshot(
    val todo: TodoEntity,
    val photos: List<PhotoAttachmentEntity>,
    val linkedStuckPointId: Long? = null,
)

data class DeletedStuckPointSnapshot(
    val stuckPoint: StuckPointEntity,
    val photos: List<PhotoAttachmentEntity>,
)

class LuoBiRepository(
    private val context: Context,
    private val database: LuoBiDatabase,
    private val vaultManager: SecretVaultManager,
) {
    private val subjectDao = database.subjectDao()
    private val sessionDao = database.studySessionDao()
    private val todayDao = database.todayDao()
    private val calendarReviewDao = database.calendarReviewDao()
    private val resourceDao = database.resourceDao()
    private val dataStore = context.luobiDataStore
    private val vaultChangeMutex = Mutex()

    // 固化全库观察 Flow 引用，避免 Compose 重组时每次调用生成新 Flow 触发 Room 取消/重订阅与全表重查风暴
    private val allGroupsFlow: Flow<List<SubjectGroupEntity>> by lazy { subjectDao.observeAllGroups() }
    private val allSubjectsFlow: Flow<List<SubjectEntity>> by lazy { subjectDao.observeAllSubjects() }
    private val activeSubjectsFlow: Flow<List<SubjectEntity>> by lazy { subjectDao.observeActiveSubjects() }
    private val allSessionsFlow: Flow<List<StudySessionEntity>> by lazy { sessionDao.observeAllSessions() }
    private val primaryGoalFlow: Flow<GoalEntity?> by lazy { todayDao.observePrimaryGoal() }
    private val allTodosFlow: Flow<List<TodoEntity>> by lazy { calendarReviewDao.observeAllTodos() }
    private val allPhotosFlow: Flow<List<PhotoAttachmentEntity>> by lazy { calendarReviewDao.observeAllPhotos() }
    private val allDailyReviewsFlow: Flow<List<DailyReviewEntity>> by lazy { calendarReviewDao.observeAllDailyReviews() }
    private val allNotesFlow: Flow<List<DailyNoteEntity>> by lazy { calendarReviewDao.observeAllNotes() }
    private val allStuckPointsFlow: Flow<List<StuckPointEntity>> by lazy { calendarReviewDao.observeAllStuckPoints() }
    private val allWeeklyReviewsFlow: Flow<List<WeeklyReviewEntity>> by lazy { calendarReviewDao.observeAllWeeklyReviews() }
    private val allResourceFoldersFlow: Flow<List<ResourceFolderEntity>> by lazy { resourceDao.observeAllFolders() }
    private val allResourceItemsFlow: Flow<List<ResourceItemEntity>> by lazy { resourceDao.observeAllItems() }

    val preferencesFlow: Flow<AppPreferencesState> = dataStore.data.map { prefs ->
        val salt = prefs[LuoBiPrefKeys.VAULT_SALT_B64].orEmpty()
        val verifier = prefs[LuoBiPrefKeys.VAULT_VERIFIER_B64].orEmpty()
        AppPreferencesState(
            selectedSubjectId = prefs[LuoBiPrefKeys.SELECTED_SUBJECT_ID],
            dailyGoalMinutes = prefs[LuoBiPrefKeys.DAILY_GOAL_MINUTES] ?: 240,
            hapticsEnabled = prefs[LuoBiPrefKeys.HAPTICS_ENABLED] ?: true,
            firstThingDoneEpochDay = prefs[LuoBiPrefKeys.FIRST_THING_DONE_EPOCH_DAY] ?: -1L,
            demoDataLoaded = prefs[LuoBiPrefKeys.DEMO_DATA_LOADED] ?: false,
            goalMotto = prefs[LuoBiPrefKeys.GOAL_MOTTO] ?: "静水流深，一日一进",
            notificationGuideDismissed = prefs[LuoBiPrefKeys.NOTIFICATION_GUIDE_DISMISSED] ?: false,
            eveningReviewEnabled = prefs[LuoBiPrefKeys.EVENING_REVIEW_ENABLED] ?: false,
            eveningReviewHour = prefs[LuoBiPrefKeys.EVENING_REVIEW_HOUR] ?: 22,
            eveningReviewMinute = prefs[LuoBiPrefKeys.EVENING_REVIEW_MINUTE] ?: 0,
            backupReminderEnabled = prefs[LuoBiPrefKeys.BACKUP_REMINDER_ENABLED] ?: true,
            lastBackupMillis = prefs[LuoBiPrefKeys.LAST_BACKUP_MILLIS] ?: 0L,
            hasVaultPassphrase = salt.isNotBlank() && verifier.isNotBlank(),
            vaultAutoLockSeconds = prefs[LuoBiPrefKeys.VAULT_AUTO_LOCK_SECONDS] ?: 180,
            vaultBiometricEnabled = prefs[LuoBiPrefKeys.VAULT_BIOMETRIC_ENABLED] ?: false,
            vaultSaltB64 = salt,
            vaultVerifierB64 = verifier,
            vaultBiometricWrappedKey = prefs[LuoBiPrefKeys.VAULT_BIOMETRIC_WRAPPED_KEY].orEmpty(),
            goalBgPhotoPath = prefs[LuoBiPrefKeys.GOAL_BG_PHOTO_PATH].orEmpty(),
            goalBgScrimLevel = (prefs[LuoBiPrefKeys.GOAL_BG_SCRIM_LEVEL] ?: 1).coerceIn(0, 2),
            goalPosterRatio = prefs[LuoBiPrefKeys.GOAL_POSTER_RATIO] ?: "3:4",
        )
    }

    fun observeAllGroups(): Flow<List<SubjectGroupEntity>> = allGroupsFlow
    fun observeAllSubjects(): Flow<List<SubjectEntity>> = allSubjectsFlow
    fun observeActiveSubjects(): Flow<List<SubjectEntity>> = activeSubjectsFlow

    fun observeAllSessions(): Flow<List<StudySessionEntity>> = allSessionsFlow
    fun observeSessionsByDate(date: LocalDate): Flow<List<StudySessionEntity>> =
        sessionDao.observeSessionsByDate(date.toEpochDay())

    fun observePrimaryGoal(): Flow<GoalEntity?> = primaryGoalFlow
    fun observeTodosByDate(date: LocalDate): Flow<List<TodoEntity>> =
        todayDao.observeTodosByDate(date.toEpochDay())

    fun observeAllTodos(): Flow<List<TodoEntity>> = allTodosFlow
    fun observeAllPhotos(): Flow<List<PhotoAttachmentEntity>> = allPhotosFlow
    fun observeAllDailyReviews(): Flow<List<DailyReviewEntity>> = allDailyReviewsFlow
    fun observeAllNotes(): Flow<List<DailyNoteEntity>> = allNotesFlow
    fun observeAllStuckPoints(): Flow<List<StuckPointEntity>> = allStuckPointsFlow
    fun observeAllWeeklyReviews(): Flow<List<WeeklyReviewEntity>> = allWeeklyReviewsFlow
    fun observeAllResourceFolders(): Flow<List<ResourceFolderEntity>> = allResourceFoldersFlow
    fun observeAllResourceItems(): Flow<List<ResourceItemEntity>> = allResourceItemsFlow

    fun observeReviewByDate(date: LocalDate): Flow<DailyReviewEntity?> =
        todayDao.observeReviewByDate(date.toEpochDay())

    fun observeLatestFirstThing(today: LocalDate): Flow<DailyReviewEntity?> =
        todayDao.observeLatestFirstThing(today.toEpochDay())

    fun observeNotesByDate(date: LocalDate): Flow<List<DailyNoteEntity>> =
        todayDao.observeNotesByDate(date.toEpochDay())

    fun observeRecentNotes(limit: Int = 20): Flow<List<DailyNoteEntity>> =
        todayDao.observeRecentNotes(limit)

    // --- Preferences ---

    suspend fun setSelectedSubjectId(subjectId: Long) {
        dataStore.edit { it[LuoBiPrefKeys.SELECTED_SUBJECT_ID] = subjectId }
    }

    suspend fun setDailyGoalMinutes(minutes: Int) {
        dataStore.edit { it[LuoBiPrefKeys.DAILY_GOAL_MINUTES] = minutes.coerceIn(15, 1440) }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        dataStore.edit { it[LuoBiPrefKeys.HAPTICS_ENABLED] = enabled }
    }

    suspend fun setFirstThingDoneForToday(today: LocalDate, done: Boolean) {
        dataStore.edit {
            it[LuoBiPrefKeys.FIRST_THING_DONE_EPOCH_DAY] = if (done) today.toEpochDay() else -1L
        }
    }

    suspend fun setGoalMotto(motto: String) {
        dataStore.edit { it[LuoBiPrefKeys.GOAL_MOTTO] = motto.trim() }
    }

    suspend fun setNotificationGuideDismissed(dismissed: Boolean) {
        dataStore.edit { it[LuoBiPrefKeys.NOTIFICATION_GUIDE_DISMISSED] = dismissed }
    }

    suspend fun setEveningReviewReminder(enabled: Boolean, hour: Int, minute: Int) {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        dataStore.edit {
            it[LuoBiPrefKeys.EVENING_REVIEW_ENABLED] = enabled
            it[LuoBiPrefKeys.EVENING_REVIEW_HOUR] = safeHour
            it[LuoBiPrefKeys.EVENING_REVIEW_MINUTE] = safeMinute
        }
        EveningReviewReminderScheduler.schedule(context, enabled, safeHour, safeMinute)
    }

    suspend fun syncEveningReviewScheduleIfNeeded() {
        val prefs = preferencesFlow.first()
        EveningReviewReminderScheduler.schedule(
            context = context,
            enabled = prefs.eveningReviewEnabled,
            hour = prefs.eveningReviewHour,
            minute = prefs.eveningReviewMinute,
        )
    }

    suspend fun setBackupReminderEnabled(enabled: Boolean) {
        dataStore.edit { it[LuoBiPrefKeys.BACKUP_REMINDER_ENABLED] = enabled }
    }

    suspend fun setVaultAutoLockSeconds(seconds: Int) {
        val safe = seconds.coerceAtLeast(0)
        vaultManager.updateAutoLockSeconds(safe)
        dataStore.edit { it[LuoBiPrefKeys.VAULT_AUTO_LOCK_SECONDS] = safe }
    }

    // --- Private Vault Management ---

    suspend fun setupVaultPassphrase(passphrase: String): Boolean {
        if (passphrase.length < 6) return false
        val (salt, verifier) = vaultManager.setupPassphrase(passphrase)
        dataStore.edit { prefs ->
            prefs[LuoBiPrefKeys.VAULT_SALT_B64] = salt
            prefs[LuoBiPrefKeys.VAULT_VERIFIER_B64] = verifier
            prefs[LuoBiPrefKeys.VAULT_BIOMETRIC_ENABLED] = false
            prefs.remove(LuoBiPrefKeys.VAULT_BIOMETRIC_WRAPPED_KEY)
        }
        return true
    }

    suspend fun unlockVaultWithPassphrase(passphrase: String): Boolean {
        val prefs = preferencesFlow.first()
        return vaultManager.unlockWithPassphrase(
            passphrase = passphrase,
            saltBase64 = prefs.vaultSaltB64,
            verifierCiphertext = prefs.vaultVerifierB64,
        )
    }

    suspend fun unlockVaultWithBiometric(): Boolean {
        val prefs = preferencesFlow.first()
        if (!prefs.vaultBiometricEnabled || prefs.vaultBiometricWrappedKey.isBlank()) return false
        return vaultManager.unlockWithWrappedBiometricKey(
            wrappedBase64 = prefs.vaultBiometricWrappedKey,
            verifierCiphertext = prefs.vaultVerifierB64,
        )
    }

    suspend fun setVaultBiometricEnabled(enabled: Boolean): Boolean {
        if (!enabled) {
            LocalBiometricKeyWrapper.clearWrapKey()
            dataStore.edit {
                it[LuoBiPrefKeys.VAULT_BIOMETRIC_ENABLED] = false
                it.remove(LuoBiPrefKeys.VAULT_BIOMETRIC_WRAPPED_KEY)
            }
            return true
        }
        val wrapped = vaultManager.wrapCurrentMasterKeyForBiometric() ?: return false
        dataStore.edit {
            it[LuoBiPrefKeys.VAULT_BIOMETRIC_ENABLED] = true
            it[LuoBiPrefKeys.VAULT_BIOMETRIC_WRAPPED_KEY] = wrapped
        }
        return true
    }

    /**
     * 验旧改主口令并对全部已加密私密条目进行单事务全量重加密（加互斥锁防并发漏加密，DataStore 写入异常时自动回滚密文）。
     */
    suspend fun changeVaultPassphrase(
        oldPassphrase: String,
        newPassphrase: String,
    ): Result<Int> = vaultChangeMutex.withLock {
        withContext(Dispatchers.Default) {
            if (newPassphrase.length < 6) {
                return@withContext Result.failure(IllegalArgumentException("新主口令长度至少 6 位"))
            }
            val prefs = preferencesFlow.first()
            if (!prefs.hasVaultPassphrase) {
                return@withContext Result.failure(IllegalStateException("尚未设置私密主口令"))
            }

            val oldChars = oldPassphrase.toCharArray()
            val oldKey = try {
                VaultCrypto.deriveMasterKey(oldChars, prefs.vaultSaltB64)
            } finally {
                oldChars.fill('\u0000')
            }
            if (!VaultCrypto.verifyMasterKey(oldKey, prefs.vaultVerifierB64)) {
                VaultCrypto.wipeBytes(oldKey)
                return@withContext Result.failure(IllegalArgumentException("旧主口令不正确"))
            }

            val newSalt = VaultCrypto.generateSaltBase64()
            val newChars = newPassphrase.toCharArray()
            val newKey = try {
                VaultCrypto.deriveMasterKey(newChars, newSalt)
            } finally {
                newChars.fill('\u0000')
            }
            val newVerifier = VaultCrypto.createVerifier(newKey)

            var originalLockedItems: List<ResourceItemEntity> = emptyList()
            var dbCommitted = false
            try {
                var updatedCount = 0
                database.withTransaction {
                    val lockedItems = resourceDao.getAllLockedItemsOnce()
                    originalLockedItems = lockedItems
                    val reencrypted = lockedItems.map { item ->
                        val plain = if (VaultCrypto.isEncryptedPayload(item.content)) {
                            VaultCrypto.decryptString(item.content, oldKey)
                                ?: throw IllegalStateException("重加密时解密条目失败")
                        } else {
                            item.content
                        }
                        val newCipher = VaultCrypto.encryptString(plain, newKey)
                        item.copy(content = newCipher, updatedAtMillis = System.currentTimeMillis())
                    }
                    if (reencrypted.isNotEmpty()) {
                        resourceDao.updateItems(reencrypted)
                    }
                    updatedCount = reencrypted.size
                }
                dbCommitted = true

                val rewrapped = if (prefs.vaultBiometricEnabled) {
                    LocalBiometricKeyWrapper.wrapMasterKey(newKey)
                } else {
                    null
                }
                dataStore.edit { store ->
                    store[LuoBiPrefKeys.VAULT_SALT_B64] = newSalt
                    store[LuoBiPrefKeys.VAULT_VERIFIER_B64] = newVerifier
                    if (prefs.vaultBiometricEnabled && rewrapped != null) {
                        store[LuoBiPrefKeys.VAULT_BIOMETRIC_WRAPPED_KEY] = rewrapped
                    } else if (prefs.vaultBiometricEnabled) {
                        store[LuoBiPrefKeys.VAULT_BIOMETRIC_ENABLED] = false
                        store.remove(LuoBiPrefKeys.VAULT_BIOMETRIC_WRAPPED_KEY)
                    }
                }
                vaultManager.replaceUnlockedKey(newKey)
                Result.success(updatedCount)
            } catch (e: Exception) {
                if (dbCommitted && originalLockedItems.isNotEmpty()) {
                    runCatching {
                        database.withTransaction {
                            resourceDao.updateItems(originalLockedItems)
                        }
                    }
                }
                VaultCrypto.wipeBytes(newKey)
                Result.failure(e)
            } finally {
                VaultCrypto.wipeBytes(oldKey)
            }
        }
    }

    // --- Resources Library (Folders & 5 Resource Types) ---

    suspend fun createResourceFolder(parentId: Long?, name: String): Long {
        val clean = name.trim()
        val all = resourceDao.getAllFoldersOnce()
        val maxOrder = all.filter { it.parentId == parentId }.maxOfOrNull { it.sortOrder } ?: -1
        return resourceDao.insertFolder(
            ResourceFolderEntity(
                parentId = parentId,
                name = clean,
                sortOrder = maxOrder + 1,
            ),
        )
    }

    suspend fun renameResourceFolder(folder: ResourceFolderEntity, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        resourceDao.updateFolder(folder.copy(name = clean))
    }

    suspend fun deleteResourceFolder(folder: ResourceFolderEntity) {
        database.withTransaction {
            resourceDao.reparentChildFolders(folder.id, folder.parentId)
            resourceDao.moveItemsOutOfFolder(folder.id, folder.parentId)
            resourceDao.deleteFolderById(folder.id)
        }
    }

    suspend fun importDocumentResource(
        uri: Uri,
        expectedType: String,
    ): ImportedResourceFile? {
        return LocalResourceManager.importDocumentUri(context, uri, expectedType)
    }

    suspend fun saveImportedDocumentResource(
        imported: ImportedResourceFile,
        title: String,
        folderId: Long?,
        subjectId: Long?,
        isPinned: Boolean = false,
    ): Long {
        val now = System.currentTimeMillis()
        val cleanTitle = title.trim().ifBlank {
            imported.originalFileName.substringBeforeLast('.')
        }
        return resourceDao.insertItem(
            ResourceItemEntity(
                folderId = folderId,
                subjectId = subjectId,
                type = imported.resolvedType,
                title = cleanTitle,
                localRelativePath = imported.relativePath,
                isPinned = isPinned,
                isLocked = false,
                lastOpenedMillis = now,
                createdAtMillis = now,
                updatedAtMillis = now,
                fileSizeBytes = imported.fileSizeBytes,
                originalFileName = imported.originalFileName,
            ),
        )
    }

    /**
     * 保存纯文字文档（支持私密锁动态加解密）。
     */
    suspend fun saveNoteResource(
        existing: ResourceItemEntity?,
        title: String,
        plainBody: String,
        folderId: Long?,
        subjectId: Long?,
        isPinned: Boolean,
        isLocked: Boolean,
    ): Long? {
        val now = System.currentTimeMillis()
        val cleanTitle = title.trim().ifBlank { "无标题文档" }
        val storedContent = if (isLocked) {
            vaultManager.encrypt(plainBody) ?: return null
        } else {
            plainBody
        }
        return if (existing == null) {
            resourceDao.insertItem(
                ResourceItemEntity(
                    folderId = folderId,
                    subjectId = subjectId,
                    type = ResourceTypes.NOTE,
                    title = cleanTitle,
                    content = storedContent,
                    isPinned = isPinned,
                    isLocked = isLocked,
                    lastOpenedMillis = now,
                    createdAtMillis = now,
                    updatedAtMillis = now,
                ),
            )
        } else {
            resourceDao.updateItem(
                existing.copy(
                    folderId = folderId,
                    subjectId = subjectId,
                    title = cleanTitle,
                    content = storedContent,
                    isPinned = isPinned,
                    isLocked = isLocked,
                    updatedAtMillis = now,
                ),
            )
            existing.id
        }
    }

    suspend fun saveLinkResource(
        existing: ResourceItemEntity?,
        title: String,
        url: String,
        note: String,
        folderId: Long?,
        subjectId: Long?,
        isPinned: Boolean,
    ): Long {
        val now = System.currentTimeMillis()
        val cleanUrl = LocalResourceManager.normalizeWebUrl(url)
        val cleanTitle = title.trim().ifBlank { LocalResourceManager.extractHostDisplay(cleanUrl) }
        return if (existing == null) {
            resourceDao.insertItem(
                ResourceItemEntity(
                    folderId = folderId,
                    subjectId = subjectId,
                    type = ResourceTypes.LINK,
                    title = cleanTitle,
                    content = note.trim(),
                    url = cleanUrl,
                    isPinned = isPinned,
                    isLocked = false,
                    lastOpenedMillis = now,
                    createdAtMillis = now,
                    updatedAtMillis = now,
                ),
            )
        } else {
            resourceDao.updateItem(
                existing.copy(
                    folderId = folderId,
                    subjectId = subjectId,
                    title = cleanTitle,
                    content = note.trim(),
                    url = cleanUrl,
                    isPinned = isPinned,
                    updatedAtMillis = now,
                ),
            )
            existing.id
        }
    }

    /**
     * 保存账号密码卡片（始终开启私密锁，网址/账号/密码/备注整体 AES-256-GCM 加密存入 content，url 留空不落明文）。
     */
    suspend fun saveSecretAccountResource(
        existing: ResourceItemEntity?,
        platformName: String,
        payload: SecretAccountPayload,
        folderId: Long?,
        subjectId: Long?,
        isPinned: Boolean,
    ): Long? {
        val now = System.currentTimeMillis()
        val encrypted = vaultManager.encrypt(payload.toJsonString()) ?: return null
        val cleanTitle = platformName.trim().ifBlank { "未命名账号" }
        return if (existing == null) {
            resourceDao.insertItem(
                ResourceItemEntity(
                    folderId = folderId,
                    subjectId = subjectId,
                    type = ResourceTypes.SECRET_ACCOUNT,
                    title = cleanTitle,
                    content = encrypted,
                    url = "",
                    isPinned = isPinned,
                    isLocked = true,
                    lastOpenedMillis = now,
                    createdAtMillis = now,
                    updatedAtMillis = now,
                ),
            )
        } else {
            resourceDao.updateItem(
                existing.copy(
                    folderId = folderId,
                    subjectId = subjectId,
                    title = cleanTitle,
                    content = encrypted,
                    url = "",
                    isPinned = isPinned,
                    isLocked = true,
                    updatedAtMillis = now,
                ),
            )
            existing.id
        }
    }

    suspend fun updateResourceMeta(
        item: ResourceItemEntity,
        title: String,
        folderId: Long?,
        subjectId: Long?,
        isPinned: Boolean,
    ) {
        val cleanTitle = title.trim().ifBlank { item.title }
        resourceDao.updateItem(
            item.copy(
                title = cleanTitle,
                folderId = folderId,
                subjectId = subjectId,
                isPinned = isPinned,
                updatedAtMillis = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun toggleResourcePinned(item: ResourceItemEntity) {
        resourceDao.setItemPinned(item.id, !item.isPinned, System.currentTimeMillis())
    }

    suspend fun markResourceOpened(itemId: Long) {
        resourceDao.markItemOpened(itemId, System.currentTimeMillis())
    }

    suspend fun deleteResourceItem(item: ResourceItemEntity) {
        resourceDao.deleteItemById(item.id)
        if (item.localRelativePath.isNotBlank() &&
            resourceDao.countReferencesForResourcePath(item.localRelativePath) == 0
        ) {
            withContext(Dispatchers.IO) {
                LocalResourceManager.deleteFileQuietly(context, item.localRelativePath)
            }
        }
    }

    suspend fun discardImportedResourceFile(relativePath: String) {
        withContext(Dispatchers.IO) {
            LocalResourceManager.deleteFileQuietly(context, relativePath)
        }
    }

    fun decryptResourceNote(item: ResourceItemEntity): String? {
        if (!item.isLocked) return item.content
        return vaultManager.decrypt(item.content)
    }

    fun decryptSecretAccount(item: ResourceItemEntity): SecretAccountPayload? {
        val plain = vaultManager.decrypt(item.content) ?: return null
        return SecretAccountPayload.fromJsonString(plain)
    }

    // --- Storage & Cache Maintenance ---

    suspend fun calculateLocalStorageStats(): LocalStorageStats = withContext(Dispatchers.IO) {
        val photos = LocalPhotoManager.photosDir(context).listFiles()?.filter { it.isFile }.orEmpty()
        val resources = LocalResourceManager.resourcesDir(context).listFiles()?.filter { it.isFile }.orEmpty()
        val cacheBytes = dirSizeBytes(context.cacheDir)
        LocalStorageStats(
            photoCount = photos.size,
            photoBytes = photos.sumOf { it.length() },
            resourceFileCount = resources.size,
            resourceBytes = resources.sumOf { it.length() },
            cacheBytes = cacheBytes,
        )
    }

    suspend fun cleanCacheAndOrphans(): Long = withContext(Dispatchers.IO) {
        var freed = 0L
        // 通过 Coil 官方接口安全清理图片磁盘缓存，避免直接 deleteRecursively 破坏活跃日志
        val imageCacheDir = File(context.cacheDir, "image_cache")
        val beforeImageCache = dirSizeBytes(imageCacheDir)
        runCatching {
            coil.Coil.imageLoader(context).diskCache?.clear()
        }
        val afterImageCache = dirSizeBytes(imageCacheDir)
        freed += (beforeImageCache - afterImageCache).coerceAtLeast(0L)

        val now = System.currentTimeMillis()
        context.cacheDir.listFiles()?.forEach { child ->
            if (child.name == "image_cache") return@forEach
            // 保护近 5 分钟内可能正在使用中的临时导出/恢复/拍照缓存
            val recentlyTouched = (now - child.lastModified()) < 5 * 60_000L
            if (recentlyTouched && (child.name == "camera_tmp" || child.name.startsWith("luobi_") || child.name.startsWith("restore_staging_"))) {
                return@forEach
            }
            val size = if (child.isDirectory) dirSizeBytes(child) else child.length()
            if (child.deleteRecursively()) freed += size
        }
        val referencedPhotos = calendarReviewDao.getAllReferencedPaths().toMutableSet()
        val activeGoalBg = preferencesFlow.first().goalBgPhotoPath
        if (activeGoalBg.isNotBlank()) referencedPhotos += activeGoalBg
        LocalPhotoManager.photosDir(context).listFiles()?.forEach { f ->
            if (f.isFile) {
                val rel = "${LocalPhotoManager.PHOTO_DIR_NAME}/${f.name}"
                if (rel !in referencedPhotos) {
                    val len = f.length()
                    if (f.delete()) freed += len
                }
            }
        }
        val referencedRes = resourceDao.getAllReferencedResourcePaths().toSet()
        freed += LocalResourceManager.pruneOrphanResourceFiles(context, referencedRes)
        freed
    }

    private fun dirSizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) total += f.length()
        }
        return total
    }

    // --- Stage Groups ---

    suspend fun addStageGroup(name: String): Long {
        val existing = subjectDao.getAllGroupsOnce()
        val maxOrder = existing.maxOfOrNull { it.sortOrder } ?: -1
        return subjectDao.insertGroup(
            SubjectGroupEntity(
                name = name.trim(),
                isArchived = false,
                sortOrder = maxOrder + 1,
            ),
        )
    }

    suspend fun renameStageGroup(group: SubjectGroupEntity, newName: String) {
        subjectDao.updateGroup(group.copy(name = newName.trim()))
    }

    suspend fun setGroupArchived(groupId: Long, archived: Boolean) {
        subjectDao.setGroupArchived(groupId, archived)
    }

    suspend fun moveGroupOrder(groups: List<SubjectGroupEntity>, fromIndex: Int, toIndex: Int) {
        if (fromIndex !in groups.indices || toIndex !in groups.indices || fromIndex == toIndex) return
        val mutable = groups.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        val updated = mutable.mapIndexed { idx, item -> item.copy(sortOrder = idx) }
        subjectDao.updateGroups(updated)
    }

    suspend fun deleteEmptyGroup(groupId: Long): Boolean {
        val subjects = subjectDao.getSubjectsByGroupOnce(groupId)
        if (subjects.isNotEmpty()) return false
        subjectDao.deleteGroupById(groupId)
        return true
    }

    // --- Subjects ---

    suspend fun ensureDefaultGroup(): Long {
        val activeGroups = subjectDao.getAllGroupsOnce().filter { !it.isArchived }
        if (activeGroups.isNotEmpty()) return activeGroups.first().id
        return addStageGroup("当前阶段")
    }

    suspend fun addSubject(
        groupId: Long,
        name: String,
        colorId: String,
        dailyGoalMinutes: Int,
        weeklyGoalMinutes: Int,
    ): Long {
        val existing = subjectDao.getSubjectsByGroupOnce(groupId)
        val maxOrder = existing.maxOfOrNull { it.sortOrder } ?: -1
        return subjectDao.insertSubject(
            SubjectEntity(
                groupId = groupId,
                name = name.trim(),
                colorId = colorId,
                dailyGoalMinutes = dailyGoalMinutes.coerceAtLeast(0),
                weeklyGoalMinutes = weeklyGoalMinutes.coerceAtLeast(0),
                isArchived = false,
                sortOrder = maxOrder + 1,
            ),
        )
    }

    suspend fun updateSubject(subject: SubjectEntity) {
        subjectDao.updateSubject(
            subject.copy(
                name = subject.name.trim(),
                dailyGoalMinutes = subject.dailyGoalMinutes.coerceAtLeast(0),
                weeklyGoalMinutes = subject.weeklyGoalMinutes.coerceAtLeast(0),
            ),
        )
    }

    suspend fun setSubjectArchived(subjectId: Long, archived: Boolean) {
        subjectDao.setSubjectArchived(subjectId, archived)
    }

    suspend fun countSessionsForSubject(subjectId: Long): Int =
        sessionDao.countSessionsForSubject(subjectId)

    suspend fun deleteSubject(subjectId: Long) {
        database.withTransaction {
            calendarReviewDao.clearSubjectFromTodos(subjectId)
            calendarReviewDao.clearSubjectFromStuckPoints(subjectId)
            resourceDao.clearSubjectFromResources(subjectId)
            subjectDao.deleteSubjectById(subjectId)
        }
        dataStore.edit { prefs ->
            if (prefs[LuoBiPrefKeys.SELECTED_SUBJECT_ID] == subjectId) {
                prefs.remove(LuoBiPrefKeys.SELECTED_SUBJECT_ID)
            }
        }
    }

    suspend fun moveSubjectOrder(subjectsInGroup: List<SubjectEntity>, fromIndex: Int, toIndex: Int) {
        if (fromIndex !in subjectsInGroup.indices || toIndex !in subjectsInGroup.indices || fromIndex == toIndex) return
        val mutable = subjectsInGroup.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        val updated = mutable.mapIndexed { idx, item -> item.copy(sortOrder = idx) }
        subjectDao.updateSubjects(updated)
    }

    // --- Study Sessions ---

    suspend fun recordStudySession(
        subjectId: Long,
        startTimeMillis: Long,
        endTimeMillis: Long,
        durationSeconds: Long,
        note: String = "",
        isManualEntry: Boolean = false,
        dateOverride: LocalDate? = null,
    ): Long {
        val zone = ZoneId.systemDefault()
        val cleanNote = note.trim()
        val safeDuration = durationSeconds.coerceAtLeast(1L)
        if (dateOverride != null) {
            return sessionDao.insertSession(
                StudySessionEntity(
                    subjectId = subjectId,
                    dateEpochDay = dateOverride.toEpochDay(),
                    startTimeMillis = startTimeMillis,
                    endTimeMillis = endTimeMillis,
                    durationSeconds = safeDuration,
                    note = cleanNote,
                    isManualEntry = isManualEntry,
                ),
            )
        }

        // 实时专注跨午夜（如 23:40 -> 00:15）自动按 00:00 拆分归入对应两天，保证打卡连续天数与每日统计精准
        val segments = splitStudySessionAcrossMidnight(
            startTimeMillis = startTimeMillis,
            endTimeMillis = endTimeMillis,
            durationSeconds = safeDuration,
            zone = zone,
        )
        if (segments.size == 1) {
            val seg = segments.first()
            return sessionDao.insertSession(
                StudySessionEntity(
                    subjectId = subjectId,
                    dateEpochDay = seg.date.toEpochDay(),
                    startTimeMillis = seg.startTimeMillis,
                    endTimeMillis = seg.endTimeMillis,
                    durationSeconds = seg.durationSeconds,
                    note = cleanNote,
                    isManualEntry = isManualEntry,
                ),
            )
        }

        var lastId = 0L
        database.withTransaction {
            segments.forEach { seg ->
                lastId = sessionDao.insertSession(
                    StudySessionEntity(
                        subjectId = subjectId,
                        dateEpochDay = seg.date.toEpochDay(),
                        startTimeMillis = seg.startTimeMillis,
                        endTimeMillis = seg.endTimeMillis,
                        durationSeconds = seg.durationSeconds,
                        note = cleanNote,
                        isManualEntry = isManualEntry,
                    ),
                )
            }
        }
        return lastId
    }

    suspend fun recordManualStudySession(
        subjectId: Long,
        date: LocalDate,
        startHour: Int,
        startMinute: Int,
        durationMinutes: Int,
        note: String = "",
    ) {
        val zone = ZoneId.systemDefault()
        val startZdt = date.atTime(LocalTime.of(startHour, startMinute)).atZone(zone)
        val endZdt = startZdt.plusMinutes(durationMinutes.toLong())
        val startMs = startZdt.toInstant().toEpochMilli()
        val endMs = endZdt.toInstant().toEpochMilli()
        val totalSeconds = (durationMinutes * 60L).coerceAtLeast(60L)

        val nextDate = date.plusDays(1)
        val midnightMs = nextDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val crossesMidnight = endMs > midnightMs
        val today = LocalDate.now()

        if (crossesMidnight && !nextDate.isAfter(today)) {
            val firstSec = ((midnightMs - startMs) / 1000L).coerceAtLeast(1L)
            val secondSec = ((endMs - midnightMs) / 1000L).coerceAtLeast(1L)
            database.withTransaction {
                sessionDao.insertSession(
                    StudySessionEntity(
                        subjectId = subjectId,
                        dateEpochDay = date.toEpochDay(),
                        startTimeMillis = startMs,
                        endTimeMillis = midnightMs,
                        durationSeconds = firstSec,
                        note = note.trim(),
                        isManualEntry = true,
                    ),
                )
                sessionDao.insertSession(
                    StudySessionEntity(
                        subjectId = subjectId,
                        dateEpochDay = nextDate.toEpochDay(),
                        startTimeMillis = midnightMs,
                        endTimeMillis = endMs,
                        durationSeconds = secondSec,
                        note = note.trim(),
                        isManualEntry = true,
                    ),
                )
            }
        } else {
            sessionDao.insertSession(
                StudySessionEntity(
                    subjectId = subjectId,
                    dateEpochDay = date.toEpochDay(),
                    startTimeMillis = startMs,
                    endTimeMillis = endMs,
                    durationSeconds = totalSeconds,
                    note = note.trim(),
                    isManualEntry = true,
                ),
            )
        }
    }

    suspend fun updateStudySession(session: StudySessionEntity) {
        sessionDao.updateSession(session.copy(note = session.note.trim()))
    }

    suspend fun deleteStudySession(sessionId: Long) {
        sessionDao.deleteSessionById(sessionId)
    }

    // --- Goal ---

    suspend fun savePrimaryGoal(title: String, targetDate: LocalDate, motto: String) {
        database.withTransaction {
            todayDao.deleteAllGoals()
            todayDao.insertGoal(
                GoalEntity(
                    title = title.trim(),
                    targetDateEpochDay = targetDate.toEpochDay(),
                    isPrimary = true,
                    isHidden = false,
                    sortOrder = 0,
                ),
            )
        }
        setGoalMotto(motto)
    }

    suspend fun savePrimaryGoalWithStyle(
        title: String,
        targetDate: LocalDate,
        motto: String,
        bgPhotoPath: String,
        scrimLevel: Int,
        posterRatio: String,
    ) {
        val oldBgPath = preferencesFlow.first().goalBgPhotoPath
        val cleanBg = bgPhotoPath.trim()
        database.withTransaction {
            todayDao.deleteAllGoals()
            todayDao.insertGoal(
                GoalEntity(
                    title = title.trim(),
                    targetDateEpochDay = targetDate.toEpochDay(),
                    isPrimary = true,
                    isHidden = false,
                    sortOrder = 0,
                ),
            )
        }
        dataStore.edit { prefs ->
            prefs[LuoBiPrefKeys.GOAL_MOTTO] = motto.trim()
            prefs[LuoBiPrefKeys.GOAL_BG_PHOTO_PATH] = cleanBg
            prefs[LuoBiPrefKeys.GOAL_BG_SCRIM_LEVEL] = scrimLevel.coerceIn(0, 2)
            prefs[LuoBiPrefKeys.GOAL_POSTER_RATIO] = posterRatio
        }
        if (oldBgPath.isNotBlank() && oldBgPath != cleanBg) {
            finalizeDeletedPhotoFiles(listOf(oldBgPath))
        }
    }

    suspend fun clearPrimaryGoal() {
        val oldBgPath = preferencesFlow.first().goalBgPhotoPath
        database.withTransaction {
            todayDao.deleteAllGoals()
        }
        dataStore.edit { prefs ->
            prefs.remove(LuoBiPrefKeys.GOAL_BG_PHOTO_PATH)
        }
        if (oldBgPath.isNotBlank()) {
            finalizeDeletedPhotoFiles(listOf(oldBgPath))
        }
    }

    suspend fun importGoalBackgroundPhoto(uri: Uri): String? {
        return LocalPhotoManager.importAndCompressUri(context, uri)
    }

    suspend fun discardTempGoalPhoto(relativePath: String) {
        if (relativePath.isBlank()) return
        val activeBg = preferencesFlow.first().goalBgPhotoPath
        if (relativePath != activeBg) {
            finalizeDeletedPhotoFiles(listOf(relativePath))
        }
    }

    // --- Todos & Photos (Stage 3 Full Offline System) ---

    suspend fun importLocalPhotos(uris: List<Uri>): List<String> {
        return uris.mapNotNull { uri -> LocalPhotoManager.importAndCompressUri(context, uri) }
    }

    suspend fun addTodo(
        title: String,
        date: LocalDate,
        subjectId: Long? = null,
        note: String = "",
        isFirstThing: Boolean = false,
        isStuckPoint: Boolean = false,
        photoRelativePaths: List<String> = emptyList(),
    ): Long {
        val now = System.currentTimeMillis()
        val epochDay = date.toEpochDay()
        return database.withTransaction {
            if (isFirstThing) {
                calendarReviewDao.clearFirstThingForDate(epochDay)
            }
            val todoId = todayDao.insertTodo(
                TodoEntity(
                    title = title.trim(),
                    dateEpochDay = epochDay,
                    subjectId = subjectId,
                    isDone = false,
                    note = note.trim(),
                    isFirstThing = isFirstThing,
                    isStuckPoint = isStuckPoint,
                    createdAtMillis = now,
                ),
            )
            if (photoRelativePaths.isNotEmpty()) {
                calendarReviewDao.insertPhotos(
                    photoRelativePaths.mapIndexed { idx, path ->
                        PhotoAttachmentEntity(
                            todoId = todoId,
                            relativePath = path,
                            sortOrder = idx,
                            createdAtMillis = now,
                        )
                    },
                )
            }
            if (isStuckPoint) {
                calendarReviewDao.insertStuckPoint(
                    StuckPointEntity(
                        sourceDateEpochDay = epochDay,
                        subjectId = subjectId,
                        content = title.trim(),
                        isResolved = false,
                        createdAtMillis = now,
                        sourceTodoId = todoId,
                        detailNote = note.trim(),
                    ),
                )
            }
            todoId
        }
    }

    suspend fun saveTodoDetail(
        existing: TodoEntity?,
        title: String,
        date: LocalDate,
        subjectId: Long?,
        isDone: Boolean,
        note: String,
        isFirstThing: Boolean,
        isStuckPoint: Boolean,
        keptPhotoPaths: List<String>,
        removedPhotoPaths: List<String>,
    ): Long {
        val cleanTitle = title.trim()
        val cleanNote = note.trim()
        val now = System.currentTimeMillis()
        val epochDay = date.toEpochDay()

        val savedTodoId = database.withTransaction {
            val todoId = if (existing == null) {
                if (isFirstThing) {
                    calendarReviewDao.clearFirstThingForDate(epochDay)
                }
                todayDao.insertTodo(
                    TodoEntity(
                        title = cleanTitle,
                        dateEpochDay = epochDay,
                        subjectId = subjectId,
                        isDone = isDone,
                        completedAtMillis = if (isDone) now else null,
                        note = cleanNote,
                        isFirstThing = isFirstThing,
                        isStuckPoint = isStuckPoint,
                        createdAtMillis = now,
                    ),
                )
            } else {
                if (isFirstThing) {
                    calendarReviewDao.clearFirstThingForDate(epochDay, excludeTodoId = existing.id)
                }
                val completedAt = when {
                    isDone && existing.completedAtMillis != null -> existing.completedAtMillis
                    isDone -> now
                    else -> null
                }
                calendarReviewDao.updateTodo(
                    existing.copy(
                        title = cleanTitle,
                        dateEpochDay = epochDay,
                        subjectId = subjectId,
                        isDone = isDone,
                        completedAtMillis = completedAt,
                        note = cleanNote,
                        isFirstThing = isFirstThing,
                        isStuckPoint = isStuckPoint,
                        createdAtMillis = if (existing.createdAtMillis > 0L) existing.createdAtMillis else now,
                    ),
                )
                existing.id
            }

            // 同步照片列表
            calendarReviewDao.deletePhotosForTodo(todoId)
            if (keptPhotoPaths.isNotEmpty()) {
                calendarReviewDao.insertPhotos(
                    keptPhotoPaths.mapIndexed { idx, relPath ->
                        PhotoAttachmentEntity(
                            todoId = todoId,
                            relativePath = relPath,
                            sortOrder = idx,
                            createdAtMillis = now,
                        )
                    },
                )
            }

            // 同步待解卡点池
            val linkedStuck = calendarReviewDao.getStuckPointBySourceTodoId(todoId)
            if (isStuckPoint) {
                if (linkedStuck == null) {
                    calendarReviewDao.insertStuckPoint(
                        StuckPointEntity(
                            sourceDateEpochDay = epochDay,
                            subjectId = subjectId,
                            content = cleanTitle,
                            isResolved = false,
                            createdAtMillis = now,
                            sourceTodoId = todoId,
                            detailNote = cleanNote,
                        ),
                    )
                } else {
                    calendarReviewDao.updateStuckPoint(
                        linkedStuck.copy(
                            subjectId = subjectId,
                            content = cleanTitle,
                            detailNote = if (cleanNote.isNotBlank()) cleanNote else linkedStuck.detailNote,
                        ),
                    )
                }
            } else if (linkedStuck != null && !linkedStuck.isResolved && linkedStuck.causeAndSolution.isBlank()) {
                // 取消标记且未填写解法心得时移除自动同步项；已解决或有心得的卡点保留历史记录
                calendarReviewDao.deleteStuckPointById(linkedStuck.id)
            }

            todoId
        }

        // 事务提交后清理已删除且不再被任何记录引用的孤立照片文件
        if (removedPhotoPaths.isNotEmpty()) {
            finalizeDeletedPhotoFiles(removedPhotoPaths)
        }
        return savedTodoId
    }

    suspend fun toggleTodoDone(todo: TodoEntity) {
        val nextDone = !todo.isDone
        todayDao.setTodoDone(
            id = todo.id,
            isDone = nextDone,
            completedAtMillis = if (nextDone) System.currentTimeMillis() else null,
        )
    }

    suspend fun deferTodoToDate(todo: TodoEntity, targetDate: LocalDate) {
        val targetEpoch = targetDate.toEpochDay()
        if (todo.dateEpochDay == targetEpoch) return
        database.withTransaction {
            val targetExistingFirst = calendarReviewDao.getFirstThingTodoForDate(targetEpoch)
            val keepFirstThing = todo.isFirstThing && targetExistingFirst == null
            calendarReviewDao.updateTodo(
                todo.copy(
                    dateEpochDay = targetEpoch,
                    isFirstThing = keepFirstThing,
                ),
            )
        }
    }

    /**
     * 删除待办并返回用于「撤销」Snackbar 的快照；此时先不删物理图片，待撤销窗口结束后再调 finalizeDeletedPhotoFiles。
     */
    suspend fun deleteTodoWithSnapshot(todoId: Long): DeletedTodoSnapshot? {
        return database.withTransaction {
            val todo = calendarReviewDao.getTodoById(todoId) ?: return@withTransaction null
            val photos = calendarReviewDao.getPhotosForTodo(todoId)
            val linkedStuck = calendarReviewDao.getStuckPointBySourceTodoId(todoId)
            if (linkedStuck != null) {
                calendarReviewDao.clearSourceTodoFromStuckPoints(todoId)
            }
            calendarReviewDao.deletePhotosForTodo(todoId)
            todayDao.deleteTodoById(todoId)
            DeletedTodoSnapshot(
                todo = todo,
                photos = photos,
                linkedStuckPointId = linkedStuck?.id,
            )
        }
    }

    suspend fun restoreDeletedTodo(snapshot: DeletedTodoSnapshot) {
        database.withTransaction {
            if (snapshot.todo.isFirstThing) {
                calendarReviewDao.clearFirstThingForDate(snapshot.todo.dateEpochDay)
            }
            val restoredId = todayDao.insertTodo(snapshot.todo)
            if (snapshot.photos.isNotEmpty()) {
                calendarReviewDao.insertPhotos(
                    snapshot.photos.map { it.copy(id = 0, todoId = restoredId) },
                )
            }
            if (snapshot.linkedStuckPointId != null) {
                calendarReviewDao.setSourceTodoForStuckPoint(snapshot.linkedStuckPointId, restoredId)
            }
        }
    }

    suspend fun deleteSinglePhotoById(photo: PhotoAttachmentEntity) {
        calendarReviewDao.deletePhotoById(photo.id)
        finalizeDeletedPhotoFiles(listOf(photo.relativePath))
    }

    suspend fun finalizeDeletedPhotoFiles(relativePaths: List<String>) {
        if (relativePaths.isEmpty()) return
        val activeGoalBg = preferencesFlow.first().goalBgPhotoPath
        val toDelete = relativePaths.distinct().filter { path ->
            path.isNotBlank() && path != activeGoalBg && calendarReviewDao.countReferencesForPath(path) == 0
        }
        if (toDelete.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                toDelete.forEach { path ->
                    LocalPhotoManager.deleteFileQuietly(context, path)
                }
            }
        }
    }

    suspend fun cleanupOrphanPhotos(protectedPaths: Set<String> = emptySet()) {
        val referenced = calendarReviewDao.getAllReferencedPaths().toMutableSet()
        val activeGoalBg = preferencesFlow.first().goalBgPhotoPath
        if (activeGoalBg.isNotBlank()) referenced += activeGoalBg
        LocalPhotoManager.pruneOrphanFiles(context, referenced, protectedPaths)
    }

    // --- Daily Reviews & Next-Day First Thing Sync ---

    suspend fun getFirstThingTodoForDate(date: LocalDate): TodoEntity? {
        return calendarReviewDao.getFirstThingTodoForDate(date.toEpochDay())
    }

    suspend fun saveDailyReview(
        date: LocalDate,
        stamp: String,
        harvest: String,
        weakness: String,
        nextFirstThing: String,
        syncToNextDayFirstThing: Boolean,
    ) {
        val cleanFirstThing = nextFirstThing.trim()
        val now = System.currentTimeMillis()
        database.withTransaction {
            todayDao.upsertReview(
                DailyReviewEntity(
                    dateEpochDay = date.toEpochDay(),
                    stamp = stamp,
                    templateType = "general",
                    fieldOne = harvest.trim(),
                    fieldTwo = weakness.trim(),
                    nextFirstThing = cleanFirstThing,
                    updatedAtMillis = now,
                ),
            )
            if (syncToNextDayFirstThing && cleanFirstThing.isNotBlank()) {
                val nextEpoch = date.plusDays(1).toEpochDay()
                val existingNextFirst = calendarReviewDao.getFirstThingTodoForDate(nextEpoch)
                if (existingNextFirst != null) {
                    calendarReviewDao.updateTodo(
                        existingNextFirst.copy(
                            title = cleanFirstThing,
                            isDone = false,
                            completedAtMillis = null,
                        ),
                    )
                } else {
                    todayDao.insertTodo(
                        TodoEntity(
                            title = cleanFirstThing,
                            dateEpochDay = nextEpoch,
                            isFirstThing = true,
                            createdAtMillis = now,
                        ),
                    )
                }
            }
        }
    }

    // --- Spark Notes & Conversions ---

    suspend fun addSparkNote(content: String, date: LocalDate = LocalDate.now()): Long {
        return todayDao.insertNote(
            DailyNoteEntity(
                dateEpochDay = date.toEpochDay(),
                content = content.trim(),
                createdAtMillis = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun deleteSparkNote(noteId: Long) {
        todayDao.deleteNoteById(noteId)
    }

    suspend fun restoreSparkNote(note: DailyNoteEntity): Long {
        return todayDao.insertNote(note.copy(id = 0))
    }

    suspend fun convertSparkNoteToTodo(
        note: DailyNoteEntity,
        targetDate: LocalDate = LocalDate.ofEpochDay(note.dateEpochDay),
        subjectId: Long? = null,
    ): Long {
        return addTodo(
            title = note.content.trim(),
            date = targetDate,
            subjectId = subjectId,
        )
    }

    suspend fun convertSparkNoteToStuckPoint(
        note: DailyNoteEntity,
        subjectId: Long? = null,
    ): Long {
        return calendarReviewDao.insertStuckPoint(
            StuckPointEntity(
                sourceDateEpochDay = note.dateEpochDay,
                subjectId = subjectId,
                content = note.content.trim(),
                isResolved = false,
                createdAtMillis = System.currentTimeMillis(),
            ),
        )
    }

    // --- Stuck Points (Blockers Pool) ---

    suspend fun saveStuckPointDetail(
        existing: StuckPointEntity?,
        content: String,
        subjectId: Long?,
        detailNote: String,
        causeAndSolution: String,
        isResolved: Boolean,
        keptPhotoPaths: List<String>,
        removedPhotoPaths: List<String>,
        sourceDate: LocalDate = LocalDate.now(),
    ): Long {
        val cleanContent = content.trim()
        val cleanNote = detailNote.trim()
        val cleanSolution = causeAndSolution.trim()
        val now = System.currentTimeMillis()
        val todayEpoch = LocalDate.now().toEpochDay()

        val savedId = database.withTransaction {
            val id = if (existing == null) {
                calendarReviewDao.insertStuckPoint(
                    StuckPointEntity(
                        sourceDateEpochDay = sourceDate.toEpochDay(),
                        subjectId = subjectId,
                        content = cleanContent,
                        isResolved = isResolved,
                        resolvedDateEpochDay = if (isResolved) todayEpoch else null,
                        createdAtMillis = now,
                        detailNote = cleanNote,
                        causeAndSolution = cleanSolution,
                    ),
                )
            } else {
                calendarReviewDao.updateStuckPoint(
                    existing.copy(
                        subjectId = subjectId,
                        content = cleanContent,
                        detailNote = cleanNote,
                        causeAndSolution = cleanSolution,
                        isResolved = isResolved,
                        resolvedDateEpochDay = when {
                            isResolved && existing.resolvedDateEpochDay != null -> existing.resolvedDateEpochDay
                            isResolved -> todayEpoch
                            else -> null
                        },
                    ),
                )
                existing.id
            }

            // 仅重写挂载在该 stuckPointId 下的专属照片（来自关联 todoId 的照片如被移除则从 todo 下移除）
            val existingLinkedTodoId = existing?.sourceTodoId
            val linkedTodoPhotos = if (existingLinkedTodoId != null) {
                calendarReviewDao.getPhotosForTodo(existingLinkedTodoId)
            } else {
                emptyList()
            }
            val linkedTodoPathSet = linkedTodoPhotos.map { it.relativePath }.toSet()

            // 如果用户在卡点详情删掉了某张原本挂在关联 todo 上的照片，也同步摘掉
            if (existingLinkedTodoId != null && removedPhotoPaths.isNotEmpty()) {
                val removedSet = removedPhotoPaths.toSet()
                linkedTodoPhotos.filter { it.relativePath in removedSet }.forEach {
                    calendarReviewDao.deletePhotoById(it.id)
                }
            }

            val ownPhotos = keptPhotoPaths.filter { it !in linkedTodoPathSet }
            calendarReviewDao.deletePhotosForStuckPoint(id)
            if (ownPhotos.isNotEmpty()) {
                calendarReviewDao.insertPhotos(
                    ownPhotos.mapIndexed { idx, path ->
                        PhotoAttachmentEntity(
                            stuckPointId = id,
                            relativePath = path,
                            sortOrder = idx,
                            createdAtMillis = now,
                        )
                    },
                )
            }
            id
        }

        if (removedPhotoPaths.isNotEmpty()) {
            finalizeDeletedPhotoFiles(removedPhotoPaths)
        }
        return savedId
    }

    suspend fun setStuckPointResolved(id: Long, resolved: Boolean) {
        calendarReviewDao.setStuckPointResolved(
            id = id,
            resolved = resolved,
            resolvedDateEpochDay = if (resolved) LocalDate.now().toEpochDay() else null,
        )
    }

    suspend fun deleteStuckPointWithSnapshot(id: Long): DeletedStuckPointSnapshot? {
        return database.withTransaction {
            val item = calendarReviewDao.getStuckPointById(id) ?: return@withTransaction null
            val photos = calendarReviewDao.getPhotosForStuckPoint(id)
            calendarReviewDao.deletePhotosForStuckPoint(id)
            calendarReviewDao.deleteStuckPointById(id)
            if (item.sourceTodoId != null) {
                calendarReviewDao.setTodoStuckFlag(item.sourceTodoId, false)
            }
            DeletedStuckPointSnapshot(stuckPoint = item, photos = photos)
        }
    }

    suspend fun restoreDeletedStuckPoint(snapshot: DeletedStuckPointSnapshot) {
        database.withTransaction {
            val restoredId = calendarReviewDao.insertStuckPoint(snapshot.stuckPoint)
            if (snapshot.photos.isNotEmpty()) {
                calendarReviewDao.insertPhotos(
                    snapshot.photos.map { it.copy(id = 0, stuckPointId = restoredId) },
                )
            }
            if (snapshot.stuckPoint.sourceTodoId != null) {
                calendarReviewDao.setTodoStuckFlag(snapshot.stuckPoint.sourceTodoId, true)
            }
        }
    }

    // --- Weekly Reviews ---

    suspend fun saveWeeklyReview(
        weekStart: LocalDate,
        highlights: String,
        blockersReflection: String,
        nextWeekAdjustment: String,
    ) {
        calendarReviewDao.upsertWeeklyReview(
            WeeklyReviewEntity(
                weekStartEpochDay = weekStart.toEpochDay(),
                highlights = highlights.trim(),
                blockersReflection = blockersReflection.trim(),
                nextWeekAdjustment = nextWeekAdjustment.trim(),
                updatedAtMillis = System.currentTimeMillis(),
            ),
        )
    }

    // --- Demo Data Management ---

    suspend fun loadDemoData() {
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        val thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

        fun millisAt(date: LocalDate, hour: Int, minute: Int): Long =
            date.atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()

        // 清理旧照片与旧演示文档并离线生成（全部放入 IO 线程避免阻塞主线程）
        data class DemoAssets(
            val mathDiagramPath: String,
            val dsDiagramPath: String,
            val demoPdf: ImportedResourceFile,
            val demoDocx: ImportedResourceFile,
        )
        val demoAssets = withContext(Dispatchers.IO) {
            LocalPhotoManager.clearAllPhotoFiles(context)
            LocalResourceManager.clearAllResourceFiles(context)
            DemoAssets(
                mathDiagramPath = DemoPhotoGenerator.generateMathPolarDiagram(context),
                dsDiagramPath = DemoPhotoGenerator.generateBinaryTreeDiagram(context),
                demoPdf = DemoResourceGenerator.generateDemoMathPdf(context),
                demoDocx = DemoResourceGenerator.generateDemoWordDocx(context),
            )
        }
        val mathDiagramPath = demoAssets.mathDiagramPath
        val dsDiagramPath = demoAssets.dsDiagramPath
        val demoPdf = demoAssets.demoPdf
        val demoDocx = demoAssets.demoDocx

        var firstSubjectId = 0L

        database.withTransaction {
            sessionDao.deleteAllSessions()
            subjectDao.deleteAllSubjects()
            subjectDao.deleteAllGroups()
            todayDao.deleteAllGoals()
            todayDao.deleteAllTodos()
            todayDao.deleteAllReviews()
            todayDao.deleteAllNotes()
            calendarReviewDao.deleteAllPhotos()
            calendarReviewDao.deleteAllDailyPhotos()
            calendarReviewDao.deleteAllStuckPoints()
            calendarReviewDao.deleteAllWeeklyReviews()
            resourceDao.deleteAllItems()
            resourceDao.deleteAllFolders()

            // Primary Goal
            todayDao.insertGoal(
                GoalEntity(
                    title = "考研初试",
                    targetDateEpochDay = today.plusDays(128).toEpochDay(),
                    isPrimary = true,
                    sortOrder = 0,
                ),
            )

            // Active Stage Group + 5 Subjects
            val activeGroupId = subjectDao.insertGroup(
                SubjectGroupEntity(name = "2026 冲刺强化阶段", isArchived = false, sortOrder = 0),
            )
            val mathId = subjectDao.insertSubject(
                SubjectEntity(
                    groupId = activeGroupId,
                    name = "高等数学",
                    colorId = "indigo",
                    dailyGoalMinutes = 90,
                    weeklyGoalMinutes = 600,
                    sortOrder = 0,
                ),
            )
            firstSubjectId = mathId
            val englishId = subjectDao.insertSubject(
                SubjectEntity(
                    groupId = activeGroupId,
                    name = "英语阅读与作文",
                    colorId = "amber",
                    dailyGoalMinutes = 60,
                    weeklyGoalMinutes = 360,
                    sortOrder = 1,
                ),
            )
            val dsId = subjectDao.insertSubject(
                SubjectEntity(
                    groupId = activeGroupId,
                    name = "专业课 · 数据结构",
                    colorId = "bamboo",
                    dailyGoalMinutes = 60,
                    weeklyGoalMinutes = 420,
                    sortOrder = 2,
                ),
            )
            val politicsId = subjectDao.insertSubject(
                SubjectEntity(
                    groupId = activeGroupId,
                    name = "思想政治",
                    colorId = "bean",
                    dailyGoalMinutes = 30,
                    weeklyGoalMinutes = 210,
                    sortOrder = 3,
                ),
            )
            val coaId = subjectDao.insertSubject(
                SubjectEntity(
                    groupId = activeGroupId,
                    name = "计算机组成原理",
                    colorId = "slate",
                    dailyGoalMinutes = 30,
                    weeklyGoalMinutes = 180,
                    sortOrder = 4,
                ),
            )

            // Archived Stage Group
            val archivedGroupId = subjectDao.insertGroup(
                SubjectGroupEntity(name = "春季基础打底（已结课）", isArchived = true, sortOrder = 1),
            )
            val vocabId = subjectDao.insertSubject(
                SubjectEntity(
                    groupId = archivedGroupId,
                    name = "词汇与长难句",
                    colorId = "gamboge",
                    dailyGoalMinutes = 45,
                    isArchived = true,
                    sortOrder = 0,
                ),
            )
            val linearId = subjectDao.insertSubject(
                SubjectEntity(
                    groupId = archivedGroupId,
                    name = "线代基础讲义",
                    colorId = "ochre",
                    dailyGoalMinutes = 60,
                    isArchived = true,
                    sortOrder = 1,
                ),
            )

            // Study sessions (65+ days, exact 12-day continuous streak ending today)
            val sessions = mutableListOf<StudySessionEntity>()
            fun addSession(
                subjectId: Long,
                daysAgo: Long,
                startHour: Int,
                startMin: Int,
                durationMinutes: Int,
                note: String = "",
                manual: Boolean = false,
            ) {
                val date = today.minusDays(daysAgo)
                val startMs = millisAt(date, startHour, startMin)
                val durSec = durationMinutes * 60L
                sessions += StudySessionEntity(
                    subjectId = subjectId,
                    dateEpochDay = date.toEpochDay(),
                    startTimeMillis = startMs,
                    endTimeMillis = startMs + durSec * 1000L,
                    durationSeconds = durSec,
                    note = note,
                    isManualEntry = manual,
                )
            }

            // Today: 145 min (2h 25m)
            addSession(mathId, 0, 8, 30, 65, "二重积分极坐标换元 12 道例题")
            addSession(englishId, 0, 10, 15, 45, "2022 英语阅读 Text 2 精读与生词")
            addSession(dsId, 0, 14, 0, 35, "二叉树非递归遍历手写复习", manual = true)

            val recentPattern = listOf(
                Triple(mathId, 75, "中值定理综合题"),
                Triple(englishId, 50, "真题长难句拆解"),
                Triple(dsId, 60, "图的最短路径算法"),
                Triple(politicsId, 35, "马原辩证法刷题"),
                Triple(coaId, 45, "Cache 映射计算"),
            )
            for (d in 1L..11L) {
                val primary = recentPattern[(d.toInt()) % recentPattern.size]
                val secondary = recentPattern[(d.toInt() + 1) % recentPattern.size]
                val bonus = if (d % 3L == 0L) 30 else if (d % 2L == 0L) 15 else 0
                addSession(primary.first, d, 9, 0, primary.second + bonus, primary.third)
                addSession(secondary.first, d, 14, 30, secondary.second, secondary.third)
                if (d % 2L == 1L) {
                    val tertiary = recentPattern[(d.toInt() + 2) % recentPattern.size]
                    addSession(tertiary.first, d, 19, 30, 35 + (d.toInt() * 3 % 25), tertiary.third)
                }
            }

            val activeIds = listOf(mathId, englishId, dsId, politicsId, coaId)
            for (d in 13L..34L) {
                if (d == 18L || d == 25L || d == 31L) continue
                val s1 = activeIds[(d.toInt() * 2) % activeIds.size]
                val s2 = activeIds[(d.toInt() * 2 + 1) % activeIds.size]
                val dur1 = 45 + ((d.toInt() * 17) % 55)
                val dur2 = 30 + ((d.toInt() * 13) % 45)
                addSession(s1, d, 9, 15, dur1, "阶段强化训练")
                if (d % 3L != 0L) {
                    addSession(s2, d, 15, 0, dur2, "错题复盘巩固")
                }
            }

            for (d in 36L..72L) {
                if (d % 4L == 0L || d % 7L == 0L) continue
                val subj = if (d % 2L == 0L) vocabId else linearId
                val dur = 40 + ((d.toInt() * 11) % 50)
                addSession(subj, d, 10, 0, dur, "春季基础阶段积累")
                if (d % 3L == 1L) {
                    val other = if (subj == vocabId) linearId else vocabId
                    addSession(other, d, 16, 0, 35 + ((d.toInt() * 7) % 30), "基础巩固")
                }
            }
            sessionDao.insertSessions(sessions)

            // Multi-day Todos with notes, photos, first-thing & stuck-point flags
            val todayFirstThingId = todayDao.insertTodo(
                TodoEntity(
                    title = "先把高数讲义 P42 那道曲面积分重做一遍，再核对昨天的错题本思路",
                    dateEpochDay = today.toEpochDay(),
                    subjectId = mathId,
                    isDone = false,
                    isFirstThing = true,
                    note = "昨晚卡在极坐标区域边界判定，今天先重画草图，再对照雅可比行列式 r 核对步骤。",
                    sortOrder = 0,
                    createdAtMillis = millisAt(today.minusDays(1), 22, 15),
                ),
            )
            val mathTodoId = todayDao.insertTodo(
                TodoEntity(
                    title = "完成高数二重积分 12 道例题并整理极坐标易错步骤",
                    dateEpochDay = today.toEpochDay(),
                    subjectId = mathId,
                    isDone = false,
                    isStuckPoint = true,
                    note = "重点复盘偏心圆 r = 2cosθ 的角度上下限，已附手绘错题草图与栈帧笔记方便对照。",
                    sortOrder = 1,
                    createdAtMillis = millisAt(today, 8, 20),
                ),
            )
            val englishTodoId = todayDao.insertTodo(
                TodoEntity(
                    title = "精读 2022 英语阅读 Text 2 并整理生词",
                    dateEpochDay = today.toEpochDay(),
                    subjectId = englishId,
                    isDone = true,
                    completedAtMillis = millisAt(today, 11, 5),
                    note = "拆解第 3 段长难句倒装结构，生词已记入当日闪念。",
                    sortOrder = 2,
                    createdAtMillis = millisAt(today, 8, 22),
                ),
            )
            val dsTodoId = todayDao.insertTodo(
                TodoEntity(
                    title = "复习数据结构二叉树非递归遍历模板",
                    dateEpochDay = today.toEpochDay(),
                    subjectId = dsId,
                    isDone = false,
                    isStuckPoint = true,
                    note = "后序非递归遍历容易漏掉 prev 指针回溯判断，手写一遍栈帧变化过程。",
                    sortOrder = 3,
                    createdAtMillis = millisAt(today, 13, 50),
                ),
            )

            // Yesterday & earlier todos (for calendar markers & weekly completion stats)
            todayDao.insertTodo(
                TodoEntity(
                    title = "整理马原辩证法 20 道高频单选错题",
                    dateEpochDay = today.minusDays(1).toEpochDay(),
                    subjectId = politicsId,
                    isDone = true,
                    completedAtMillis = millisAt(today.minusDays(1), 17, 40),
                    note = "区分矛盾的同一性与斗争性表述陷阱。",
                    createdAtMillis = millisAt(today.minusDays(1), 9, 0),
                ),
            )
            todayDao.insertTodo(
                TodoEntity(
                    title = "刷完 Cache 组相联映射计算题 6 道",
                    dateEpochDay = today.minusDays(1).toEpochDay(),
                    subjectId = coaId,
                    isDone = false,
                    note = "昨天时间不够剩最后 2 道主存地址划分题，可一键顺延至今天。",
                    createdAtMillis = millisAt(today.minusDays(1), 14, 0),
                ),
            )
            todayDao.insertTodo(
                TodoEntity(
                    title = "英语真题 2021 Text 4 精翻与长难句笔记",
                    dateEpochDay = today.minusDays(2).toEpochDay(),
                    subjectId = englishId,
                    isDone = true,
                    completedAtMillis = millisAt(today.minusDays(2), 16, 20),
                    createdAtMillis = millisAt(today.minusDays(2), 9, 30),
                ),
            )
            todayDao.insertTodo(
                TodoEntity(
                    title = "默写图的最短路径 Dijkstra 与 Floyd 模板",
                    dateEpochDay = today.minusDays(3).toEpochDay(),
                    subjectId = dsId,
                    isDone = true,
                    completedAtMillis = millisAt(today.minusDays(3), 20, 10),
                    createdAtMillis = millisAt(today.minusDays(3), 10, 0),
                ),
            )
            todayDao.insertTodo(
                TodoEntity(
                    title = "完成高数中值定理专项小测（45 分钟限时）",
                    dateEpochDay = today.plusDays(1).toEpochDay(),
                    subjectId = mathId,
                    isDone = false,
                    note = "优先练罗尔定理构造辅助函数的 3 类常见题型。",
                    createdAtMillis = millisAt(today, 15, 0),
                ),
            )

            // Attach the 2 offline hand-drawn demo diagrams
            calendarReviewDao.insertPhotos(
                listOf(
                    PhotoAttachmentEntity(
                        todoId = mathTodoId,
                        relativePath = mathDiagramPath,
                        sortOrder = 0,
                        createdAtMillis = millisAt(today, 9, 40),
                    ),
                    PhotoAttachmentEntity(
                        todoId = mathTodoId,
                        relativePath = dsDiagramPath,
                        sortOrder = 1,
                        createdAtMillis = millisAt(today, 9, 42),
                    ),
                    PhotoAttachmentEntity(
                        todoId = dsTodoId,
                        relativePath = dsDiagramPath,
                        sortOrder = 0,
                        createdAtMillis = millisAt(today, 14, 30),
                    ),
                ),
            )

            // Daily Reviews across recent days (leaving today unstamped initially so user can stamp live,
            // while yesterday/2d/3d/5d ago show rich vermilion stamp markers on the calendar)
            todayDao.upsertReview(
                DailyReviewEntity(
                    dateEpochDay = today.minusDays(1).toEpochDay(),
                    stamp = "笃定",
                    templateType = "general",
                    fieldOne = "上午数学进入状态很快，中值定理综合题独立做出 4 道；下午马原刷题正确率回升到 85%。",
                    fieldTwo = "晚间计组 Cache 题读题略急，主存块内偏移位数算错 1 次。",
                    nextFirstThing = "先把高数讲义 P42 那道曲面积分重做一遍，再核对昨天的错题本思路",
                    updatedAtMillis = millisAt(today.minusDays(1), 22, 15),
                ),
            )
            todayDao.upsertReview(
                DailyReviewEntity(
                    dateEpochDay = today.minusDays(2).toEpochDay(),
                    stamp = "平稳",
                    templateType = "general",
                    fieldOne = "英语真题精读节奏很稳，拆通了 3 个嵌套定语从句。",
                    fieldTwo = "午休超时 20 分钟，下午开局稍慢。",
                    nextFirstThing = "早上先刷 20 道马原单选找手感",
                    updatedAtMillis = millisAt(today.minusDays(2), 22, 5),
                ),
            )
            todayDao.upsertReview(
                DailyReviewEntity(
                    dateEpochDay = today.minusDays(3).toEpochDay(),
                    stamp = "走神",
                    templateType = "general",
                    fieldOne = "默写完图的最短路径代码，边界条件写全了。",
                    fieldTwo = "晚上看了一眼手机导致走神 15 分钟，明天手机放书包里。",
                    nextFirstThing = "限时 35 分钟做完英语 2021 Text 4",
                    updatedAtMillis = millisAt(today.minusDays(3), 22, 30),
                ),
            )
            todayDao.upsertReview(
                DailyReviewEntity(
                    dateEpochDay = today.minusDays(5).toEpochDay(),
                    stamp = "笃定",
                    templateType = "general",
                    fieldOne = "全天按计划推进 3 门主课，收尾轻松。",
                    fieldTwo = "高数草稿纸太乱，演算时翻找费时间。",
                    nextFirstThing = "把本周错题按题型归类贴好标签",
                    updatedAtMillis = millisAt(today.minusDays(5), 21, 50),
                ),
            )

            // Stuck Points Pool (3 unresolved + 1 resolved with solution notes)
            calendarReviewDao.insertStuckPoints(
                listOf(
                    StuckPointEntity(
                        sourceDateEpochDay = today.toEpochDay(),
                        subjectId = mathId,
                        content = "二重积分极坐标换元：偏心圆区域上限与雅可比行列式易漏",
                        isResolved = false,
                        createdAtMillis = millisAt(today, 9, 45),
                        sourceTodoId = mathTodoId,
                        detailNote = "遇到圆心不在原点的区域（如 x²+y²≤2x）容易直接把上限写成常数 2，或忘记乘 r。",
                        causeAndSolution = "先画草图从原点引射线解出 r(θ)=2cosθ；列式先写雅可比 r dr dθ，再填被积函数。",
                    ),
                    StuckPointEntity(
                        sourceDateEpochDay = today.toEpochDay(),
                        subjectId = dsId,
                        content = "二叉树后序非递归遍历：如何判断右子树已访问过",
                        isResolved = false,
                        createdAtMillis = millisAt(today, 14, 35),
                        sourceTodoId = dsTodoId,
                        detailNote = "手写时经常反复压入右孩子导致死循环。",
                        causeAndSolution = "维护 prev 记录最近一次出栈访问的节点，当 cur.right == null || cur.right == prev 时即可出栈。",
                    ),
                    StuckPointEntity(
                        sourceDateEpochDay = today.minusDays(1).toEpochDay(),
                        subjectId = coaId,
                        content = "组相联 Cache 地址划分：Tag / 组号 / 块内偏移位数易混",
                        isResolved = false,
                        createdAtMillis = millisAt(today.minusDays(1), 20, 20),
                        detailNote = "按字节编址与按字编址切换时，块内偏移位数经常多算或少算 2 位。",
                        causeAndSolution = "",
                    ),
                    StuckPointEntity(
                        sourceDateEpochDay = today.minusDays(4).toEpochDay(),
                        subjectId = englishId,
                        content = "阅读理解态度题中 ambivalent 与 indifferent 辨析",
                        isResolved = true,
                        resolvedDateEpochDay = today.minusDays(2).toEpochDay(),
                        createdAtMillis = millisAt(today.minusDays(4), 16, 10),
                        detailNote = "真题里常把两者当干扰项互换。",
                        causeAndSolution = "ambivalent = 矛盾纠结（正反兼有）；indifferent = 漠不关心（真题常为陪跑错项）。已做完 5 道真题复验掌握。",
                    ),
                ),
            )

            // Weekly Reviews (this week & last week)
            calendarReviewDao.upsertWeeklyReview(
                WeeklyReviewEntity(
                    weekStartEpochDay = thisMonday.toEpochDay(),
                    highlights = "本周高数二重积分与数据结构树/图专题推进稳健，连续专注节奏保持良好，英语阅读精读方法已经顺手。",
                    blockersReflection = "偏心圆极坐标换元和后序非递归栈帧还不够熟练；周三晚间被消息打断一次，晚自习开手机飞行模式最省心。",
                    nextWeekAdjustment = "1. 每天早上前 60 分钟固定主攻高数错题复盘；\n2. 计组 Cache 映射专题集中刷完 10 道真题并清掉卡点；\n3. 保持每晚 22:00 一分钟落印复盘。",
                    updatedAtMillis = millisAt(today, 17, 20),
                ),
            )
            calendarReviewDao.upsertWeeklyReview(
                WeeklyReviewEntity(
                    weekStartEpochDay = thisMonday.minusWeeks(1).toEpochDay(),
                    highlights = "完成高数多元微分收尾与英语 2021 真题 4 篇精读，全周累计专注突破 16 小时。",
                    blockersReflection = "草稿纸演算偏乱，回查错因耗时长。",
                    nextWeekAdjustment = "启用分区草稿纸习惯，每道题标清题号再演算。",
                    updatedAtMillis = millisAt(thisMonday.minusDays(1), 21, 45),
                ),
            )

            // Spark notes for today & yesterday
            todayDao.insertNote(
                DailyNoteEntity(
                    dateEpochDay = today.toEpochDay(),
                    content = "极坐标换元时记得检查 r 的下限是否穿过原点，别漏掉雅可比行列式 r。",
                    createdAtMillis = millisAt(today, 9, 12),
                ),
            )
            todayDao.insertNote(
                DailyNoteEntity(
                    dateEpochDay = today.toEpochDay(),
                    content = "英语完形高频词组：attribute A to B / account for，晚点整理进错词本。",
                    createdAtMillis = millisAt(today, 10, 48),
                ),
            )
            todayDao.insertNote(
                DailyNoteEntity(
                    dateEpochDay = today.minusDays(1).toEpochDay(),
                    content = "写计组题前先在草稿纸顶部标明「按字节编址还是按字编址」，防低级失误。",
                    createdAtMillis = millisAt(today.minusDays(1), 19, 55),
                ),
            )

            // Stage 4: Multi-level Resource Folders & Demo Items (PDF / Word / Note / Link)
            val rootStudyFolderId = resourceDao.insertFolder(
                ResourceFolderEntity(parentId = null, name = "2026 考研冲刺资料", sortOrder = 0),
            )
            val mathFolderId = resourceDao.insertFolder(
                ResourceFolderEntity(parentId = rootStudyFolderId, name = "高数讲义与错题", sortOrder = 0),
            )
            val csFolderId = resourceDao.insertFolder(
                ResourceFolderEntity(parentId = rootStudyFolderId, name = "408 专业课提纲", sortOrder = 1),
            )
            val webFolderId = resourceDao.insertFolder(
                ResourceFolderEntity(parentId = null, name = "常用学习网址", sortOrder = 1),
            )

            resourceDao.insertItem(
                ResourceItemEntity(
                    folderId = mathFolderId,
                    subjectId = mathId,
                    type = ResourceTypes.PDF,
                    title = "高数二重积分极坐标速查讲义",
                    localRelativePath = demoPdf.relativePath,
                    isPinned = true,
                    isLocked = false,
                    lastOpenedMillis = millisAt(today, 9, 5),
                    createdAtMillis = millisAt(today.minusDays(2), 20, 0),
                    updatedAtMillis = millisAt(today, 9, 5),
                    fileSizeBytes = demoPdf.fileSizeBytes,
                    originalFileName = demoPdf.originalFileName,
                ),
            )
            resourceDao.insertItem(
                ResourceItemEntity(
                    folderId = csFolderId,
                    subjectId = dsId,
                    type = ResourceTypes.WORD,
                    title = "数据结构树与图高频考点提纲",
                    localRelativePath = demoDocx.relativePath,
                    isPinned = true,
                    isLocked = false,
                    lastOpenedMillis = millisAt(today, 14, 10),
                    createdAtMillis = millisAt(today.minusDays(3), 18, 30),
                    updatedAtMillis = millisAt(today, 14, 10),
                    fileSizeBytes = demoDocx.fileSizeBytes,
                    originalFileName = demoDocx.originalFileName,
                ),
            )
            resourceDao.insertItem(
                ResourceItemEntity(
                    folderId = mathFolderId,
                    subjectId = mathId,
                    type = ResourceTypes.NOTE,
                    title = "偏心圆换元与中值定理易错清单",
                    content = "2026年12月24日\n──────────\n1. 见到 x²+y² ≤ 2ax 先画偏心圆草图，θ 范围常为 [-π/2, π/2]，切忌套用整圆 [0, 2π]。\n2. 辅助函数构造优先检查 f'(x)+g'(x)f(x) 形式，乘以 e^{g(x)} 还原。\n\n参考在线公式推导与讲义目录：\nhttps://tutorial.math.lamar.edu/Classes/CalcIII/DIPolarCoords.aspx\n也可回看学校题库 www.icourse163.org 强化篇第 4 讲。",
                    isPinned = false,
                    isLocked = false,
                    lastOpenedMillis = millisAt(today, 11, 20),
                    createdAtMillis = millisAt(today.minusDays(1), 21, 10),
                    updatedAtMillis = millisAt(today, 11, 20),
                ),
            )
            resourceDao.insertItem(
                ResourceItemEntity(
                    folderId = webFolderId,
                    subjectId = null,
                    type = ResourceTypes.LINK,
                    title = "中国研究生招生信息网（研招网）",
                    url = "https://yz.chsi.com.cn",
                    content = "查报名公告、准考证下载与院校专业目录",
                    isPinned = true,
                    isLocked = false,
                    lastOpenedMillis = millisAt(today.minusDays(1), 16, 0),
                    createdAtMillis = millisAt(today.minusDays(5), 10, 0),
                    updatedAtMillis = millisAt(today.minusDays(1), 16, 0),
                ),
            )
            resourceDao.insertItem(
                ResourceItemEntity(
                    folderId = webFolderId,
                    subjectId = coaId,
                    type = ResourceTypes.LINK,
                    title = "中国大学 MOOC · 计算机组成原理",
                    url = "https://www.icourse163.org",
                    content = "重点二刷第 4 章 Cache 组相联映射与流水线冒险",
                    isPinned = false,
                    isLocked = false,
                    lastOpenedMillis = millisAt(today.minusDays(2), 19, 0),
                    createdAtMillis = millisAt(today.minusDays(6), 15, 0),
                    updatedAtMillis = millisAt(today.minusDays(2), 19, 0),
                ),
            )

            // Keep unused IDs cleanly referenced
            @Suppress("UNUSED_VARIABLE")
            val _refs = listOf(todayFirstThingId, englishTodoId)
        }

        dataStore.edit { prefs ->
            prefs[LuoBiPrefKeys.SELECTED_SUBJECT_ID] = firstSubjectId
            prefs[LuoBiPrefKeys.DAILY_GOAL_MINUTES] = 240
            prefs[LuoBiPrefKeys.FIRST_THING_DONE_EPOCH_DAY] = -1L
            prefs[LuoBiPrefKeys.DEMO_DATA_LOADED] = true
            prefs[LuoBiPrefKeys.GOAL_MOTTO] = "静水流深，一日一进"
            prefs.remove(LuoBiPrefKeys.GOAL_BG_PHOTO_PATH)
            prefs[LuoBiPrefKeys.GOAL_BG_SCRIM_LEVEL] = 1
        }
    }

    suspend fun clearAllData() {
        vaultManager.lock()
        LocalBiometricKeyWrapper.clearWrapKey()
        EveningReviewReminderScheduler.schedule(context, enabled = false, hour = 22, minute = 0)
        database.withTransaction {
            sessionDao.deleteAllSessions()
            subjectDao.deleteAllSubjects()
            subjectDao.deleteAllGroups()
            todayDao.deleteAllGoals()
            todayDao.deleteAllTodos()
            todayDao.deleteAllReviews()
            todayDao.deleteAllNotes()
            calendarReviewDao.deleteAllPhotos()
            calendarReviewDao.deleteAllDailyPhotos()
            calendarReviewDao.deleteAllStuckPoints()
            calendarReviewDao.deleteAllWeeklyReviews()
            resourceDao.deleteAllItems()
            resourceDao.deleteAllFolders()
        }
        LocalPhotoManager.clearAllPhotoFiles(context)
        LocalResourceManager.clearAllResourceFiles(context)
        dataStore.edit { prefs ->
            prefs.remove(LuoBiPrefKeys.SELECTED_SUBJECT_ID)
            prefs[LuoBiPrefKeys.FIRST_THING_DONE_EPOCH_DAY] = -1L
            prefs[LuoBiPrefKeys.DEMO_DATA_LOADED] = false
            prefs[LuoBiPrefKeys.EVENING_REVIEW_ENABLED] = false
            prefs.remove(LuoBiPrefKeys.VAULT_SALT_B64)
            prefs.remove(LuoBiPrefKeys.VAULT_VERIFIER_B64)
            prefs[LuoBiPrefKeys.VAULT_BIOMETRIC_ENABLED] = false
            prefs.remove(LuoBiPrefKeys.VAULT_BIOMETRIC_WRAPPED_KEY)
            prefs.remove(LuoBiPrefKeys.GOAL_BG_PHOTO_PATH)
            prefs[LuoBiPrefKeys.GOAL_BG_SCRIM_LEVEL] = 1
        }
    }

    data class SessionDaySegment(
        val date: LocalDate,
        val startTimeMillis: Long,
        val endTimeMillis: Long,
        val durationSeconds: Long,
    )

    companion object {
        /**
         * 将可能跨午夜 00:00 的学习时段按自然日边界拆分，同时按墙上时钟占比分配实际专注秒数
         * （兼顾中途暂停场景，确保各段秒数之和严格等于 durationSeconds）。
         */
        fun splitStudySessionAcrossMidnight(
            startTimeMillis: Long,
            endTimeMillis: Long,
            durationSeconds: Long,
            zone: ZoneId = ZoneId.systemDefault(),
        ): List<SessionDaySegment> {
            val safeDur = durationSeconds.coerceAtLeast(1L)
            val effectiveEnd = maxOf(endTimeMillis, startTimeMillis + safeDur * 1000L)
            val startDate = java.time.Instant.ofEpochMilli(startTimeMillis).atZone(zone).toLocalDate()
            val endDate = java.time.Instant.ofEpochMilli(effectiveEnd).atZone(zone).toLocalDate()
            if (!endDate.isAfter(startDate)) {
                return listOf(SessionDaySegment(startDate, startTimeMillis, effectiveEnd, safeDur))
            }

            // 按自然日切分墙上时间窗口（最多拆 3 天防止异常系统时钟跳转）
            val windows = mutableListOf<Triple<LocalDate, Long, Long>>()
            var cursorDate = startDate
            var cursorStart = startTimeMillis
            var guard = 0
            while (cursorStart < effectiveEnd && guard < 3) {
                val nextMidnight = cursorDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val segEnd = minOf(effectiveEnd, nextMidnight)
                if (segEnd > cursorStart) {
                    windows += Triple(cursorDate, cursorStart, segEnd)
                }
                cursorStart = segEnd
                cursorDate = cursorDate.plusDays(1)
                guard++
            }
            if (windows.size <= 1) {
                return listOf(SessionDaySegment(startDate, startTimeMillis, effectiveEnd, safeDur))
            }

            val totalWallMs = windows.sumOf { it.third - it.second }.coerceAtLeast(1L)
            var remainingSec = safeDur
            return windows.mapIndexedNotNull { idx, (d, s, e) ->
                val segSec = if (idx == windows.lastIndex) {
                    remainingSec
                } else {
                    val share = ((e - s).toDouble() / totalWallMs.toDouble() * safeDur.toDouble()).toLong()
                    share.coerceIn(1L, (remainingSec - 1L).coerceAtLeast(1L))
                }
                if (segSec <= 0L) null
                else {
                    remainingSec -= segSec
                    SessionDaySegment(d, s, e, segSec)
                }
            }.ifEmpty {
                listOf(SessionDaySegment(startDate, startTimeMillis, effectiveEnd, safeDur))
            }
        }

        fun calculateStreakDays(
            sessions: List<StudySessionEntity>,
            today: LocalDate = LocalDate.now(),
        ): Int {
            if (sessions.isEmpty()) return 0
            val activeDays = sessions
                .filter { it.durationSeconds > 0L }
                .map { it.dateEpochDay }
                .toHashSet()
            val todayEpoch = today.toEpochDay()
            var cursor = when {
                todayEpoch in activeDays -> todayEpoch
                (todayEpoch - 1L) in activeDays -> todayEpoch - 1L
                else -> return 0
            }
            var streak = 0
            while (cursor in activeDays) {
                streak++
                cursor--
            }
            return streak
        }
    }
}
