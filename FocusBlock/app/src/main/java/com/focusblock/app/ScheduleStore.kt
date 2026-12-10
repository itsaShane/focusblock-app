package com.focusblock.app

import android.content.Context
import java.security.SecureRandom
import java.util.Calendar
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class ScheduleStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    var startMinutes: Int
        get() = prefs.getInt(KEY_START, 22 * 60)
        set(value) = prefs.edit().putInt(KEY_START, value).apply()

    var endMinutes: Int
        get() = prefs.getInt(KEY_END, 7 * 60)
        set(value) = prefs.edit().putInt(KEY_END, value).apply()

    var days: Set<Int>
        get() {
            val raw = prefs.getString(KEY_DAYS, null) ?: return DEFAULT_DAYS
            return raw.split(",").mapNotNull { it.toIntOrNull() }.toSet()
        }
        set(value) = prefs.edit().putString(KEY_DAYS, value.sorted().joinToString(",")).apply()

    var blockedPackages: Set<String>
        get() {
            val raw = prefs.getString(KEY_BLOCKED, null) ?: return emptySet()
            return raw.split("\n").filter { it.isNotBlank() }.toSet()
        }
        set(value) = prefs.edit().putString(KEY_BLOCKED, value.sorted().joinToString("\n")).apply()

    var permanentEnabled: Boolean
        get() = prefs.getBoolean(KEY_PERMANENT, false)
        set(value) = prefs.edit().putBoolean(KEY_PERMANENT, value).apply()

    var veryPermanentEnabled: Boolean
        get() = prefs.getBoolean(KEY_VERY_PERMANENT, false)
        set(value) {
            prefs.edit()
                .putBoolean(KEY_VERY_PERMANENT, value)
                .putBoolean(KEY_PERMANENT, value)
                .putBoolean(KEY_ENABLED, value)
                .apply()
        }

    val hasPattern: Boolean
        get() = prefs.getString(KEY_PATTERN_HASH, null) != null

    fun setPattern(indices: List<Int>) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit()
            .putString(KEY_SALT, salt.toHex())
            .putString(KEY_PATTERN_HASH, hashPattern(indices, salt))
            .apply()
    }

    fun verifyPattern(indices: List<Int>): Boolean {
        if (!hasPattern) return false
        val saltHex = prefs.getString(KEY_SALT, null) ?: return false
        val expected = prefs.getString(KEY_PATTERN_HASH, null) ?: return false
        val actual = hashPattern(indices, saltHex.hexToBytes())
        return expected == actual
    }

    private fun hashPattern(indices: List<Int>, salt: ByteArray): String {
        val spec = PBEKeySpec(
            indices.joinToString("-").toCharArray(),
            salt,
            PBKDF2_ITERATIONS,
            256
        )
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec)
            .encoded
        return key.toHex()
    }

    private fun String.hexToBytes(): ByteArray =
        chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun ByteArray.toHex(): String =
        joinToString("") { "%02x".format(it) }

    var hideSelfFromMenu: Boolean
        get() = prefs.getBoolean(KEY_HIDE_SELF, true)
        set(value) = prefs.edit().putBoolean(KEY_HIDE_SELF, value).apply()

    fun isBlocked(packageName: String): Boolean = blockedPackages.contains(packageName)

    fun isBlockingActiveNow(): Boolean = veryPermanentEnabled || permanentEnabled || isActiveNow()

    fun allowTemporarily(packageName: String, durationMs: Long = TEMP_UNLOCK_MS) {
        temporarilyAllowed[packageName] = System.currentTimeMillis() + durationMs
    }

    fun isTemporarilyAllowed(packageName: String): Boolean {
        val expiry = temporarilyAllowed[packageName] ?: return false
        if (System.currentTimeMillis() > expiry) {
            temporarilyAllowed.remove(packageName)
            return false
        }
        return true
    }

    fun isActiveNow(now: Calendar = Calendar.getInstance()): Boolean {
        if (!enabled) return false
        val minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val today = dayOfWeek(now)
        return if (startMinutes <= endMinutes) {
            days.contains(today) && minutes >= startMinutes && minutes <= endMinutes
        } else {
            val yesterday = dayOfWeek((now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) })
            (minutes >= startMinutes && days.contains(today)) ||
                (minutes <= endMinutes && days.contains(yesterday))
        }
    }

    private fun dayOfWeek(cal: Calendar): Int = when (cal.get(Calendar.DAY_OF_WEEK)) {
        Calendar.MONDAY -> 1
        Calendar.TUESDAY -> 2
        Calendar.WEDNESDAY -> 3
        Calendar.THURSDAY -> 4
        Calendar.FRIDAY -> 5
        Calendar.SATURDAY -> 6
        Calendar.SUNDAY -> 7
        else -> 0
    }

    fun endTimeLabel(): String {
        val h = endMinutes / 60
        val m = endMinutes % 60
        return String.format("%02d:%02d", h, m)
    }

    fun timeLabel(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        return String.format("%02d:%02d", h, m)
    }

    private companion object {
        val temporarilyAllowed = java.util.concurrent.ConcurrentHashMap<String, Long>()
        const val PREFS_NAME = "focusblock_schedule"
        const val KEY_ENABLED = "enabled"
        const val KEY_START = "start_minutes"
        const val KEY_END = "end_minutes"
        const val KEY_DAYS = "days"
        const val KEY_BLOCKED = "blocked_packages"
        const val KEY_PERMANENT = "permanent_enabled"
        const val KEY_VERY_PERMANENT = "very_permanent_enabled"
        const val KEY_HIDE_SELF = "hide_self_from_menu"
        const val KEY_SALT = "pattern_salt"
        const val KEY_PATTERN_HASH = "pattern_hash"
        const val PBKDF2_ITERATIONS = 10000
        const val TEMP_UNLOCK_MS = 60_000L
        val DEFAULT_DAYS = setOf(1, 2, 3, 4, 5, 6, 7)
    }
}
