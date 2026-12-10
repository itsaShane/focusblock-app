package com.focusblock.app

/**
 * Source of "which app is in the foreground" events. The accessibility-based
 * implementation is the default; a UsageStats-based implementation can be
 * swapped in without touching the enforcement logic.
 */
interface ForegroundSource {
    fun setListener(listener: (eventPackage: String?, windowScanNeeded: Boolean) -> Unit)
    fun start()
    fun stop()
}
