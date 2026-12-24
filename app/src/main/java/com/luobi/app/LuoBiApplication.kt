package com.luobi.app

import android.app.Application
import com.luobi.app.data.local.LuoBiDatabase
import com.luobi.app.data.repository.LuoBiRepository
import com.luobi.app.timer.FocusTimerController

class LuoBiApplication : Application() {
    val database: LuoBiDatabase by lazy {
        LuoBiDatabase.getInstance(this)
    }

    val repository: LuoBiRepository by lazy {
        LuoBiRepository(this, database)
    }

    val timerController: FocusTimerController by lazy {
        FocusTimerController(this, repository)
    }
}
