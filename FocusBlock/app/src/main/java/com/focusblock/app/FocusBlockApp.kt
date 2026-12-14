package com.focusblock.app

import android.app.Application

class FocusBlockApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
        AppLog.installCrashHandler()
        AppLog.d("process start")
        ScheduleStore(this).applyThemeMode()
    }
}
