package com.focusblock.app

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.content.ContextCompat

class BlockMonitorService : AccessibilityService() {

    val store by lazy { ScheduleStore(this) }
    private val handler = Handler(Looper.getMainLooper())
    private val overlay by lazy { BlockOverlay(this) }
    private val foregroundSource = AccessibilityForegroundSource(this)
    private var lastBlockedPackage: String? = null
    private var lastShownAt: Long = 0L
    private val expiryCheckRunnable = Runnable { checkForeground(null, windowScanNeeded = true) }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    AppLog.d("screen off")
                    handler.removeCallbacks(expiryCheckRunnable)
                    lastBlockedPackage = null
                    if (BlockUiState.isVisible) overlay.dismiss()
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    AppLog.d("${intent.action} -> re-scan")
                    checkForeground(null, windowScanNeeded = true)
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        AppLog.d("accessibility service connected")
        foregroundSource.setListener { pkg, windowScanNeeded -> checkForeground(pkg, windowScanNeeded) }
        try {
            ContextCompat.registerReceiver(
                this,
                screenReceiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_USER_PRESENT)
                },
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (t: Throwable) {
            AppLog.e("registerReceiver failed; continuing without screen receiver", t)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        foregroundSource.onEvent(event)
    }

    private fun checkForeground(eventPkg: String?, windowScanNeeded: Boolean) {
        // Never show a block surface while the device is locked or the screen
        // is off: a full-screen window over the keyguard hides the system's
        // biometric prompt, and showing one must not wake the display. The next
        // window event or ACTION_SCREEN_ON re-evaluates.
        if (!BlockPolicy.canShowBlockSurface(
                screenOn = DeviceLockState.isScreenOn(this),
                deviceLocked = DeviceLockState.isDeviceLocked(this)
            )
        ) {
            lastBlockedPackage = null
            handler.removeCallbacks(expiryCheckRunnable)
            if (BlockUiState.isVisible) {
                AppLog.d("gate: device locked or screen off, dismissing block surface")
                overlay.dismiss()
            }
            return
        }

        val allowancePending = TempUnlockRegistry.hasAny()
        if (!store.isBlockingActiveNow() && !allowancePending) {
            lastBlockedPackage = null
            handler.removeCallbacks(expiryCheckRunnable)
            if (BlockUiState.isVisible) overlay.dismiss()
            return
        }

        if (eventPkg != null) {
            if (eventPkg == packageName) {
                if (BlockUiState.isVisible) {
                    // FocusBlock itself is in the foreground: never leave the
                    // block surface up over our own home screen.
                    overlay.dismiss()
                } else {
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
            AppLog.d("block: $pkg temporarily allowed for ${remainingMs}ms")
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
            AppLog.e("overlay.show($pkg) failed, falling back to BlockActivity", t)
            false
        }
        if (!shownAsOverlay) {
            AppLog.d("block: starting BlockActivity for $pkg")
            val intent = Intent(this, BlockActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(BlockActivity.EXTRA_PACKAGE, pkg)
            }
            startActivity(intent)
        } else {
            AppLog.d("block: overlay shown for $pkg")
        }
    }

    private fun findVisibleBlockedPackage(): String? {
        val windowList = runCatching { windows }.getOrNull() ?: return null
        val appWindows = windowList.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        if (appWindows.isEmpty()) return null
        // Only the window the user is interacting with counts as foreground;
        // fall back to the top-most application window by layer. Background app
        // windows (behind the keyguard or another app) must not trigger a block.
        val foreground = appWindows.firstOrNull { runCatching { it.isActive }.getOrDefault(false) }
            ?: appWindows.maxByOrNull { runCatching { it.layer }.getOrDefault(0) }
        val rootPkg = runCatching { foreground?.root?.packageName?.toString() }.getOrNull()
            ?: return null
        return if (rootPkg != packageName && store.isBlockingActiveFor(rootPkg)) rootPkg else null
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
        AppLog.d("accessibility service destroyed")
        runCatching { unregisterReceiver(screenReceiver) }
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
