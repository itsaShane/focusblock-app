package com.focusblock.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo

class BlockMonitorService : AccessibilityService() {

    val store by lazy { ScheduleStore(this) }
    private val handler = Handler(Looper.getMainLooper())
    private val overlay by lazy { BlockOverlay(this) }
    private val foregroundSource = AccessibilityForegroundSource(this)
    private var lastBlockedPackage: String? = null
    private var lastShownAt: Long = 0L
    private val expiryCheckRunnable = Runnable { checkForeground(null, windowScanNeeded = true) }

    override fun onServiceConnected() {
        super.onServiceConnected()
        foregroundSource.setListener { pkg, windowScanNeeded -> checkForeground(pkg, windowScanNeeded) }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        foregroundSource.onEvent(event)
    }

    private fun checkForeground(eventPkg: String?, windowScanNeeded: Boolean) {
        val allowancePending = TempUnlockRegistry.hasAny()
        if (!store.isBlockingActiveNow() && !allowancePending) {
            lastBlockedPackage = null
            handler.removeCallbacks(expiryCheckRunnable)
            if (BlockUiState.isVisible) overlay.dismiss()
            return
        }

        if (eventPkg != null) {
            if (eventPkg == packageName) {
                if (!BlockUiState.isVisible) {
                    lastBlockedPackage = null
                    BlockUiState.clearDismissed()
                }
                scheduleRechecks()
                return
            }
            if (!isIgnoredSystemPackage(eventPkg)) {
                if (store.isBlockingActiveFor(eventPkg)) {
                    BlockUiState.clearDismissed()
                    handleBlockedPackage(eventPkg)
                } else {
                    lastBlockedPackage = null
                    BlockUiState.clearDismissed()
                    if (BlockUiState.isVisible && BlockUiState.activePackage != eventPkg) {
                        overlay.dismiss()
                    }
                    // Foreground package is known and allowed: skip the window scan
                    // unless an unlock allowance may expire in the meantime.
                    if (allowancePending) {
                        maybeScanWindows(windowScanNeeded)
                    }
                }
                scheduleRechecks()
                return
            }
        }

        maybeScanWindows(windowScanNeeded)
        scheduleRechecks()
    }

    private fun maybeScanWindows(windowScanNeeded: Boolean) {
        val visibleBlocked = findVisibleBlockedPackage()
        if (visibleBlocked != null) {
            val recentlyDismissed = windowScanNeeded &&
                visibleBlocked == BlockUiState.lastDismissedPackage &&
                System.currentTimeMillis() - BlockUiState.lastDismissedAt < DISMISS_GRACE_MS
            if (!recentlyDismissed) {
                handleBlockedPackage(visibleBlocked)
            }
        }
    }

    private fun handleBlockedPackage(pkg: String) {
        val remainingMs = store.temporaryAllowanceRemainingMs(pkg)
        if (remainingMs > 0L) {
            scheduleRechecks()
            return
        }

        if (BlockUiState.isVisible && BlockUiState.activePackage == pkg) return

        val now = System.currentTimeMillis()
        if (pkg == lastBlockedPackage && now - lastShownAt < BURST_DEBOUNCE_MS) return

        lastBlockedPackage = pkg
        lastShownAt = now

        val shownAsOverlay = try {
            overlay.show(pkg)
            true
        } catch (t: Throwable) {
            false
        }
        if (!shownAsOverlay) {
            val intent = Intent(this, BlockActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(BlockActivity.EXTRA_PACKAGE, pkg)
            }
            startActivity(intent)
        }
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

    /**
     * Re-evaluates the foreground app periodically while blocking is active and
     * exactly when a temporary unlock allowance expires, so an unlocked app gets
     * re-blocked even if no window event fires while it stays open.
     */
    private fun scheduleRechecks() {
        val now = System.currentTimeMillis()
        var delay = if (store.isBlockingActiveNow()) PERIODIC_RECHECK_MS else Long.MAX_VALUE
        TempUnlockRegistry.soonestExpiryMs()?.let { expiry ->
            delay = minOf(delay, expiry - now + 100L)
        }
        handler.removeCallbacks(expiryCheckRunnable)
        if (delay == Long.MAX_VALUE) return
        handler.postDelayed(expiryCheckRunnable, delay.coerceAtLeast(500L))
    }

    override fun onInterrupt() {
        lastBlockedPackage = null
        handler.removeCallbacks(expiryCheckRunnable)
    }

    override fun onDestroy() {
        handler.removeCallbacks(expiryCheckRunnable)
        overlay.dismiss()
        super.onDestroy()
    }

    private companion object {
        const val BURST_DEBOUNCE_MS = 350L
        const val DISMISS_GRACE_MS = 1000L
        const val PERIODIC_RECHECK_MS = 30_000L
    }
}
