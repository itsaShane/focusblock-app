package com.focusblock.app

/**
 * Shared state for whichever block surface is currently showing — the
 * accessibility overlay by default, BlockActivity as fallback.
 */
object BlockUiState {
    @Volatile
    var isVisible: Boolean = false

    @Volatile
    var activePackage: String? = null

    @Volatile
    var lastDismissedPackage: String? = null

    @Volatile
    var lastDismissedAt: Long = 0L

    fun clearDismissed() {
        lastDismissedPackage = null
        lastDismissedAt = 0L
    }
}
