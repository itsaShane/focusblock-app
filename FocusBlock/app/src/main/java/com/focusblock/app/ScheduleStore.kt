package com.focusblock.app

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import java.security.SecureRandom
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Calendar
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class ScheduleStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        migrateLegacyPermanentMode()
        migrateLegacyWindow()
    }

    private fun migrateLegacyPermanentMode() {
        if (prefs.getBoolean(KEY_MIGRATED, false)) return
        val legacyPermanent = prefs.getBoolean(KEY_PERMANENT, false)
        prefs.edit().putBoolean(KEY_MIGRATED, true).apply()
        if (legacyPermanent) {
            val all = prefs.getString(KEY_BLOCKED, null).orEmpty()
            prefs.edit()
                .putBoolean(KEY_PERMANENT, false)
                .putString(KEY_PERMANENT_PACKAGES, all)
                .apply()
        }
    }

    private fun migrateLegacyWindow() {
        if (prefs.contains(KEY_WINDOWS)) return
        val legacy = BlockWindow(days = days, startMinutes = startMinutes, endMinutes = endMinutes)
        prefs.edit().putString(KEY_WINDOWS, WindowCodec.encode(listOf(legacy))).apply()
    }

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    /** Legacy single-window keys, still used to seed the first window on migration. */
    val startMinutes: Int
        get() = prefs.getInt(KEY_START, 22 * 60)

    val endMinutes: Int
        get() = prefs.getInt(KEY_END, 7 * 60)

    val days: Set<Int>
        get() {
            val raw = prefs.getString(KEY_DAYS, null) ?: return DEFAULT_DAYS
            return raw.split(",").mapNotNull { it.toIntOrNull() }.toSet()
        }

    var windows: List<BlockWindow>
        get() = WindowCodec.decode(prefs.getString(KEY_WINDOWS, null).orEmpty())
        set(value) = prefs.edit().putString(KEY_WINDOWS, WindowCodec.encode(value)).apply()

    var blockedPackages: Set<String>
        get() {
            val raw = prefs.getString(KEY_BLOCKED, null) ?: return emptySet()
            return raw.split("\n").filter { it.isNotBlank() }.toSet()
        }
        set(value) {
            prefs.edit().putString(KEY_BLOCKED, value.sorted().joinToString("\n")).apply()
        }

    val permanentlyBlockedPackages: Set<String>
        get() {
            val stored = prefs.getString(KEY_PERMANENT_PACKAGES, null)
                ?.split("\n")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
            return stored intersect blockedPackages
        }

    fun setAppLocks(timedPackages: Set<String>, permanentPackages: Set<String>) {
        val all = timedPackages + permanentPackages
        val updatedAll = if (veryPermanentEnabled) blockedPackages + all else all
        val updatedPermanent = if (veryPermanentEnabled) {
            permanentlyBlockedPackages + permanentPackages
        } else {
            permanentPackages
        }
        prefs.edit()
            .putString(KEY_BLOCKED, updatedAll.sorted().joinToString("\n"))
            .putString(KEY_PERMANENT_PACKAGES, updatedPermanent.sorted().joinToString("\n"))
            .apply()
    }

    /** Drops a package from both block lists, e.g. after the app was uninstalled. */
    fun removePackage(packageName: String) {
        if (packageName !in blockedPackages) return
        prefs.edit()
            .putString(KEY_BLOCKED, (blockedPackages - packageName).sorted().joinToString("\n"))
            .putString(
                KEY_PERMANENT_PACKAGES,
                (permanentlyBlockedPackages - packageName).sorted().joinToString("\n")
            )
            .apply()
    }

    var veryPermanentEnabled: Boolean
        get() = prefs.getBoolean(KEY_VERY_PERMANENT, false)
        set(value) {
            val all = blockedPackages
            prefs.edit()
                .putBoolean(KEY_VERY_PERMANENT, value)
                .putBoolean(KEY_ENABLED, value)
                .putString(KEY_PERMANENT_PACKAGES, all.sorted().joinToString("\n"))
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

    /** The user's regular launcher, shown via home-handoff outside focus windows. */
    var normalLauncherPackage: String?
        get() = prefs.getString(KEY_NORMAL_LAUNCHER, null)
        set(value) {
            // With no default home set, the system chooser resolves to the
            // framework package "android"; never persist that as a launcher.
            prefs.edit().putString(KEY_NORMAL_LAUNCHER, if (value == "android") null else value).apply()
        }

    var redirectEnabled: Boolean
        get() = prefs.getBoolean(KEY_REDIRECT_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_REDIRECT_ENABLED, value).apply()

    var setupCompleted: Boolean
        get() = prefs.getBoolean(
            KEY_SETUP_COMPLETED,
            // Users upgrading from before the setup checklist already have
            // config, so don't send them through setup again.
            prefs.contains(KEY_ENABLED) || prefs.contains(KEY_BLOCKED)
        )
        set(value) = prefs.edit().putBoolean(KEY_SETUP_COMPLETED, value).apply()

    fun shouldDelegateHome(): Boolean =
        BlockPolicy.shouldDelegateHome(
            currentState(),
            veryPermanentEnabled,
            normalLauncherPackage != null,
            ZonedDateTime.now()
        )

    var alwaysModeExplained: Boolean
        get() = prefs.getBoolean(KEY_ALWAYS_EXPLAINED, false)
        set(value) = prefs.edit().putBoolean(KEY_ALWAYS_EXPLAINED, value).apply()

    var themeMode: Int
        get() = prefs.getInt(KEY_THEME_MODE, THEME_SYSTEM)
        set(value) = prefs.edit().putInt(KEY_THEME_MODE, value).apply()

    fun applyThemeMode() {
        val nightMode = when (themeMode) {
            THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            THEME_DARK -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        AppCompatDelegate.setDefaultNightMode(nightMode)
    }

    fun isBlocked(packageName: String): Boolean = blockedPackages.contains(packageName)

    fun isPermanentlyBlocked(packageName: String): Boolean =
        permanentlyBlockedPackages.contains(packageName)

    private fun currentState(): BlockState = BlockState(
        enabled = enabled,
        windows = windows,
        timedPackages = blockedPackages - permanentlyBlockedPackages,
        alwaysPackages = permanentlyBlockedPackages
    )

    fun isBlockingActiveFor(packageName: String): Boolean =
        BlockPolicy.shouldBlock(currentState(), packageName, ZonedDateTime.now())

    fun isBlockingActiveNow(): Boolean =
        veryPermanentEnabled || BlockPolicy.isAnyBlockingActive(currentState(), ZonedDateTime.now())

    fun allowTemporarily(packageName: String, durationMs: Long = TEMP_UNLOCK_MS) {
        TempUnlockRegistry.allow(packageName, durationMs)
    }

    fun isTemporarilyAllowed(packageName: String): Boolean =
        TempUnlockRegistry.remainingMs(packageName) > 0L

    fun temporaryAllowanceRemainingMs(packageName: String): Long =
        TempUnlockRegistry.remainingMs(packageName)

    fun isActiveNow(now: Calendar = Calendar.getInstance()): Boolean {
        val at = now.toInstant().atZone(ZoneId.systemDefault())
        return BlockPolicy.isActiveAt(currentState(), at)
    }

    /** End time of the window currently blocking (used on the block screen). */
    fun blockedUntilLabel(at: ZonedDateTime = ZonedDateTime.now()): String {
        val active = BlockPolicy.activeWindowAt(currentState(), at)
        return timeLabel(active?.endMinutes ?: windows.firstOrNull()?.endMinutes ?: endMinutes)
    }

    /** Label of the next time blocking switches on or off, or null if none. */
    fun nextTransitionLabel(at: ZonedDateTime = ZonedDateTime.now()): String? =
        BlockPolicy.nextTransitionAt(currentState(), at)
            ?.let { timeLabel(it.hour * 60 + it.minute) }

    fun timeLabel(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        return String.format("%02d:%02d", h, m)
    }

    companion object {
        const val THEME_SYSTEM = 0
        const val THEME_LIGHT = 1
        const val THEME_DARK = 2

        private const val PREFS_NAME = "focusblock_schedule"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_START = "start_minutes"
        private const val KEY_END = "end_minutes"
        private const val KEY_DAYS = "days"
        private const val KEY_WINDOWS = "windows"
        private const val KEY_BLOCKED = "blocked_packages"
        private const val KEY_PERMANENT = "permanent_enabled"
        private const val KEY_PERMANENT_PACKAGES = "permanent_packages"
        private const val KEY_MIGRATED = "lock_modes_migrated"
        private const val KEY_VERY_PERMANENT = "very_permanent_enabled"
        private const val KEY_HIDE_SELF = "hide_self_from_menu"
        private const val KEY_NORMAL_LAUNCHER = "normal_launcher_package"
        private const val KEY_REDIRECT_ENABLED = "redirect_enabled"
        private const val KEY_SETUP_COMPLETED = "setup_completed"
        private const val KEY_ALWAYS_EXPLAINED = "always_mode_explained"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_SALT = "pattern_salt"
        private const val KEY_PATTERN_HASH = "pattern_hash"
        private const val PBKDF2_ITERATIONS = 10000
        private const val TEMP_UNLOCK_MS = 60_000L
        private val DEFAULT_DAYS = setOf(1, 2, 3, 4, 5, 6, 7)
    }
}
