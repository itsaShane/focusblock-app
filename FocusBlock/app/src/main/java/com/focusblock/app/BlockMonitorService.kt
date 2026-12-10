package com.focusblock.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

class BlockMonitorService : AccessibilityService() {

    private lateinit var store: ScheduleStore
    private var lastPackage: String? = null
    private var lastShownAt: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        store = ScheduleStore(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return
        if (!store.isBlocked(pkg)) return
        if (!store.isBlockingActiveNow()) return
        if (store.isTemporarilyAllowed(pkg)) return

        val now = System.currentTimeMillis()
        if (pkg == lastPackage && now - lastShownAt < DEBOUNCE_MS) return
        lastPackage = pkg
        lastShownAt = now

        val intent = Intent(this, BlockActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(BlockActivity.EXTRA_PACKAGE, pkg)
        }
        startActivity(intent)
    }

    override fun onInterrupt() {
        lastPackage = null
    }

    private companion object {
        const val DEBOUNCE_MS = 2000L
    }
}
