package com.luobi.app

import android.app.Application
import android.net.Uri
import com.luobi.app.data.backup.BackupExportSummary
import com.luobi.app.data.backup.BackupInspectResult
import com.luobi.app.data.backup.BackupRestoreManager
import com.luobi.app.data.backup.RestoreSummary
import com.luobi.app.data.local.LuoBiDatabase
import com.luobi.app.data.repository.LuoBiRepository
import com.luobi.app.security.SecretVaultManager
import com.luobi.app.timer.FocusTimerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

sealed interface BackupTaskEvent {
    data class ExportFinished(val result: Result<BackupExportSummary>) : BackupTaskEvent
    data class InspectFinished(val uri: Uri, val inspect: BackupInspectResult) : BackupTaskEvent
    data class RestoreFinished(val result: Result<RestoreSummary>) : BackupTaskEvent
}

class LuoBiApplication : Application() {
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: LuoBiDatabase by lazy {
        LuoBiDatabase.getInstance(this)
    }

    val vaultManager: SecretVaultManager by lazy {
        SecretVaultManager()
    }

    val repository: LuoBiRepository by lazy {
        LuoBiRepository(this, database, vaultManager)
    }

    val timerController: FocusTimerController by lazy {
        FocusTimerController(this, repository)
    }

    val backupRestoreManager: BackupRestoreManager by lazy {
        BackupRestoreManager(
            context = this,
            database = database,
            vaultManager = vaultManager,
            onBeforeRestore = { timerController.discard() },
        )
    }

    private val startupMaintenanceScheduled = AtomicBoolean(false)

    private val _isBackupBusy = MutableStateFlow(false)
    val isBackupBusy: StateFlow<Boolean> = _isBackupBusy.asStateFlow()

    private val _pendingBackupEvent = MutableStateFlow<BackupTaskEvent?>(null)
    val pendingBackupEvent: StateFlow<BackupTaskEvent?> = _pendingBackupEvent.asStateFlow()

    fun runStartupMaintenanceOnce() {
        if (!startupMaintenanceScheduled.compareAndSet(false, true)) return
        applicationScope.launch(Dispatchers.IO) {
            runCatching { repository.cleanupOrphanPhotos() }
            runCatching { repository.syncEveningReviewScheduleIfNeeded() }
        }
    }

    fun startExportBackup(uri: Uri) {
        if (_isBackupBusy.value) return
        _isBackupBusy.value = true
        applicationScope.launch {
            val result = backupRestoreManager.exportBackupToUri(uri)
            _isBackupBusy.value = false
            _pendingBackupEvent.value = BackupTaskEvent.ExportFinished(result)
        }
    }

    fun startInspectBackup(uri: Uri) {
        if (_isBackupBusy.value) return
        _isBackupBusy.value = true
        applicationScope.launch {
            val inspect = backupRestoreManager.inspectBackupUri(uri)
            _isBackupBusy.value = false
            _pendingBackupEvent.value = BackupTaskEvent.InspectFinished(uri, inspect)
        }
    }

    fun startRestoreBackup(uri: Uri) {
        if (_isBackupBusy.value) return
        _isBackupBusy.value = true
        applicationScope.launch {
            val result = backupRestoreManager.restoreFromBackupUri(uri)
            _isBackupBusy.value = false
            _pendingBackupEvent.value = BackupTaskEvent.RestoreFinished(result)
        }
    }

    fun consumeBackupEvent() {
        _pendingBackupEvent.value = null
    }
}
