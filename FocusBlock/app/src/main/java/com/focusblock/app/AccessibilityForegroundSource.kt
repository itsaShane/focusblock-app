package com.focusblock.app

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/** [ForegroundSource] backed by accessibility window events. */
class AccessibilityForegroundSource(private val service: AccessibilityService) : ForegroundSource {

    private var listener: ((String?, Boolean) -> Unit)? = null

    override fun setListener(listener: (String?, Boolean) -> Unit) {
        this.listener = listener
    }

    fun onEvent(event: AccessibilityEvent) {
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) return
        val pkg = if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            event.packageName?.toString()
        } else {
            null
        }
        listener?.invoke(pkg, type == AccessibilityEvent.TYPE_WINDOWS_CHANGED)
    }

    override fun start() {}
    override fun stop() {}
}
