package com.focusblock.app

import java.util.concurrent.ConcurrentHashMap

/**
 * Process-wide record of packages temporarily unlocked via the pattern.
 * Deliberately not persisted: a process death simply ends the allowance.
 */
object TempUnlockRegistry {

    private val allowed = ConcurrentHashMap<String, Long>()

    fun allow(packageName: String, durationMs: Long, nowMs: Long = System.currentTimeMillis()) {
        allowed[packageName] = nowMs + durationMs
    }

    fun remainingMs(packageName: String, nowMs: Long = System.currentTimeMillis()): Long {
        val expiry = allowed[packageName] ?: return 0L
        val remaining = expiry - nowMs
        if (remaining <= 0L) {
            allowed.remove(packageName)
            return 0L
        }
        return remaining
    }

    /** Earliest absolute expiry across all allowances, or null if none. Expired entries are pruned. */
    fun soonestExpiryMs(nowMs: Long = System.currentTimeMillis()): Long? {
        pruneExpired(nowMs)
        return allowed.values.minOrNull()
    }

    fun hasAny(nowMs: Long = System.currentTimeMillis()): Boolean {
        pruneExpired(nowMs)
        return allowed.isNotEmpty()
    }

    fun clear() {
        allowed.clear()
    }

    private fun pruneExpired(nowMs: Long) {
        allowed.entries.removeIf { it.value <= nowMs }
    }
}
