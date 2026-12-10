package com.focusblock.app

import android.app.Application

class FocusBlockApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ScheduleStore(this).applyThemeMode()
    }
}
