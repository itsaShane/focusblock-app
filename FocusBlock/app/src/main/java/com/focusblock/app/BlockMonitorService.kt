package com.focusblock.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo

class BlockMonitorService : AccessibilityService() {

    private val store by lazy { ScheduleStore(this) }
    private val handler = Handler(Looper.getMainLooper())
    private var lastBlockedPackage: String? = null
    private var lastShownAt: Long = 0L
    private val expiryCheckRunnable = Runnable { checkForeground(null, isWindowChangeOnly = true) }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) return

        val pkg = if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            event.packageName?.toString()
        } else {
            null
        }
        checkForeground(pkg, isWindowChangeOnly = (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED))
    }

    private fun checkForeground(eventPkg: String?, isWindowChangeOnly: Boolean) {
        if (!store.isBlockingActiveNow()) {
            lastBlockedPackage = null
            return
        }

        if (eventPkg != null) {
            if (eventPkg == packageName) {
                if (!BlockActivity.isVisible) {
                    lastBlockedPackage = null
                    BlockActivity.clearDismissed()
                }
                return
            }
            if (!isIgnoredSystemPackage(eventPkg)) {
                if (store.isBlockingActiveFor(eventPkg)) {
                    BlockActivity.clearDismissed()
                    handleBlockedPackage(eventPkg)
                    return
                } else {
                    lastBlockedPackage = null
                    BlockActivity.clearDismissed()
                }
            }
        }

        val visibleBlocked = findVisibleBlockedPackage()
        if (visibleBlocked != null) {
            val recentlyDismissed = isWindowChangeOnly &&
                visibleBlocked == BlockActivity.lastDismissedPackage &&
                System.currentTimeMillis() - BlockActivity.lastDismissedAt < DISMISS_GRACE_MS
            if (!recentlyDismissed) {
                handleBlockedPackage(visibleBlocked)
            }
        }
    }

    private fun handleBlockedPackage(pkg: String) {
        val remainingMs = store.temporaryAllowanceRemainingMs(pkg)
        if (remainingMs > 0L) {
            scheduleExpiryRecheck(remainingMs + 100L)
            return
        }

        if (BlockActivity.isVisible && BlockActivity.activePackage == pkg) return

        val now = System.currentTimeMillis()
        if (pkg == lastBlockedPackage && now - lastShownAt < BURST_DEBOUNCE_MS) return

        lastBlockedPackage = pkg
        lastShownAt = now

        val intent = Intent(this, BlockActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(BlockActivity.EXTRA_PACKAGE, pkg)
        }
        startActivity(intent)
    }

    private fun findVisibleBlockedPackage(): String? {
        val windowList = runCatching { windows }.getOrNull() ?: return null
        for (window in windowList) {
            if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val rootPkg = runCatching { window.root?.packageName?.toString() }.getOrNull()
                ?: continue
            if (rootPkg != packageName && store.isBlockingActiveFor(rootPkg)) {
                return rootPkg
            }
        }
        return null
    }

    private fun isIgnoredSystemPackage(pkg: String): Boolean {
        if (pkg == "android" || pkg == "com.android.systemui") return true
        val defaultIme = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD
        )
        val imePkg = defaultIme?.substringBefore('/')
        return imePkg != null && pkg == imePkg
    }

    private fun scheduleExpiryRecheck(delayMs: Long) {
        handler.removeCallbacks(expiryCheckRunnable)
        handler.postDelayed(expiryCheckRunnable, delayMs)
    }

    override fun onInterrupt() {
        lastBlockedPackage = null
        handler.removeCallbacks(expiryCheckRunnable)
    }

    override fun onDestroy() {
        handler.removeCallbacks(expiryCheckRunnable)
        super.onDestroy()
    }

    private companion object {
        const val BURST_DEBOUNCE_MS = 350L
        const val DISMISS_GRACE_MS = 1000L
    }
}
