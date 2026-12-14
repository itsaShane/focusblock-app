package com.focusblock.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView

/**
 * Full-screen block surface drawn as a TYPE_ACCESSIBILITY_OVERLAY window: the
 * blocked app never gets a visible frame and no activity has to be launched
 * from the background. BlockActivity remains as the fallback when an OEM
 * refuses the overlay window.
 */
class BlockOverlay(private val service: BlockMonitorService) {

    private val handler = Handler(Looper.getMainLooper())
    private var view: View? = null
    private var currentPackage: String? = null

    private val dismissCheck = object : Runnable {
        override fun run() {
            val active = BlockUiState.activePackage
            if (active == null || !service.store.isBlockingActiveFor(active)) {
                dismiss()
            } else {
                updateTexts(active)
                handler.postDelayed(this, CHECK_MS)
            }
        }
    }

    /**
     * @throws if the overlay window cannot be added; the caller then falls
     * back to showing [BlockActivity].
     */
    fun show(pkg: String) {
        if (view != null && currentPackage == pkg) {
            updateTexts(pkg)
            return
        }
        dismiss()
        val v = LayoutInflater.from(service).inflate(R.layout.overlay_block, null)
        wireButtons(v, pkg)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS,
            PixelFormat.OPAQUE
        )
        params.gravity = Gravity.FILL
        applySystemBarPadding(v)
        service.getSystemService(WindowManager::class.java).addView(v, params)
        view = v
        currentPackage = pkg
        BlockUiState.isVisible = true
        BlockUiState.activePackage = pkg
        updateTexts(pkg)
        handler.postDelayed(dismissCheck, CHECK_MS)
    }

    fun dismiss() {
        handler.removeCallbacks(dismissCheck)
        val hadView = view != null
        view?.let { v ->
            runCatching { service.getSystemService(WindowManager::class.java).removeView(v) }
        }
        view = null
        currentPackage = null
        if (hadView) {
            // Only the surface that actually owns the shared state may clear it;
            // BlockActivity sets the same flags while it is the visible surface.
            BlockUiState.isVisible = false
            BlockUiState.activePackage = null
        }
    }

    private fun wireButtons(v: View, pkg: String) {
        v.findViewById<Button>(R.id.overlayHomeButton).apply {
            text = service.getString(R.string.back_home)
            setOnClickListener {
                BlockUiState.lastDismissedPackage = pkg
                BlockUiState.lastDismissedAt = System.currentTimeMillis()
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                dismiss()
            }
        }
        val unlock = v.findViewById<Button>(R.id.overlayUnlockButton)
        if (service.store.hasPattern && !service.store.veryPermanentEnabled) {
            unlock.text = service.getString(R.string.unlock_with_pattern)
            unlock.setOnClickListener {
                service.startActivity(
                    Intent(service, UnlockActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(UnlockActivity.EXTRA_TARGET_PACKAGE, pkg)
                )
                dismiss()
            }
        } else {
            unlock.visibility = View.GONE
        }
    }

    private fun updateTexts(pkg: String) {
        val v = view ?: return
        val appName = runCatching {
            val info = service.packageManager.getApplicationInfo(pkg, 0)
            service.packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(pkg)
        v.findViewById<TextView>(R.id.blockAppName).text =
            service.getString(R.string.blocked_message, appName)
        v.findViewById<TextView>(R.id.blockUntil).text =
            if (service.store.isPermanentlyBlocked(pkg)) {
                service.getString(
                    if (service.store.veryPermanentEnabled) R.string.blocked_very_permanent
                    else R.string.blocked_permanently
                )
            } else {
                service.getString(R.string.blocked_until, service.store.blockedUntilLabel())
            }
    }

    private fun applySystemBarPadding(v: View) {
        val res = service.resources
        fun systemDimen(name: String): Int {
            val id = res.getIdentifier(name, "dimen", "android")
            return if (id > 0) res.getDimensionPixelSize(id) else 0
        }
        val pad = (32 * res.displayMetrics.density).toInt()
        v.setPadding(pad, pad + systemDimen("status_bar_height"), pad, pad + systemDimen("navigation_bar_height"))
    }

    private companion object {
        const val CHECK_MS = 30_000L
    }
}
