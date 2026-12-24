package com.luobi.app

import android.app.Application
import com.luobi.app.data.local.LuoBiDatabase

class LuoBiApplication : Application() {
    val database: LuoBiDatabase by lazy {
        LuoBiDatabase.getInstance(this)
    }
}
