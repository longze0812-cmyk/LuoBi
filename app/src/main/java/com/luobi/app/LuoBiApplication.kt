package com.luobi.app

import android.app.Application
import com.luobi.app.data.backup.BackupRestoreManager
import com.luobi.app.data.local.LuoBiDatabase
import com.luobi.app.data.repository.LuoBiRepository
import com.luobi.app.security.SecretVaultManager
import com.luobi.app.timer.FocusTimerController

class LuoBiApplication : Application() {
    val database: LuoBiDatabase by lazy {
        LuoBiDatabase.getInstance(this)
    }

    val vaultManager: SecretVaultManager by lazy {
        SecretVaultManager()
    }

    val repository: LuoBiRepository by lazy {
        LuoBiRepository(this, database, vaultManager)
    }

    val backupRestoreManager: BackupRestoreManager by lazy {
        BackupRestoreManager(this, database, vaultManager)
    }

    val timerController: FocusTimerController by lazy {
        FocusTimerController(this, repository)
    }
}
