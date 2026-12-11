package com.focusblock.app

import java.time.DayOfWeek
import java.time.ZonedDateTime

/**
 * One blocking window: [days] uses ISO numbering (1 = Monday .. 7 = Sunday),
 * [startMinutes]/[endMinutes] are minutes since midnight. A window where
 * start > end crosses midnight (e.g. 22:00-07:00).
 */
data class BlockWindow(
    val id: String = "",
    val label: String = "",
    val days: Set<Int>,
    val startMinutes: Int,
    val endMinutes: Int
)

data class BlockState(
    val enabled: Boolean,
    val windows: List<BlockWindow>,
    val timedPackages: Set<String>,
    val alwaysPackages: Set<String>
)

/**
 * Pure decision logic for blocking. No Android dependencies so it can be
 * unit-tested on the JVM; all callers pass an explicit point in time.
 */
object BlockPolicy {

    fun isActiveAt(state: BlockState, at: ZonedDateTime): Boolean =
        state.enabled && state.windows.any { isWindowActive(it, at) }

    fun isWindowActive(window: BlockWindow, at: ZonedDateTime): Boolean {
        val minutes = at.hour * 60 + at.minute
        val today = dayNumber(at.dayOfWeek)
        return if (window.startMinutes <= window.endMinutes) {
            window.days.contains(today) && minutes in window.startMinutes..window.endMinutes
        } else {
            val yesterday = dayNumber(at.minusDays(1).dayOfWeek)
            (minutes >= window.startMinutes && window.days.contains(today)) ||
                (minutes <= window.endMinutes && window.days.contains(yesterday))
        }
    }

    fun shouldBlock(state: BlockState, packageName: String, at: ZonedDateTime): Boolean =
        packageName in state.alwaysPackages ||
            (packageName in state.timedPackages && isActiveAt(state, at))

    fun isAnyBlockingActive(state: BlockState, at: ZonedDateTime): Boolean =
        state.alwaysPackages.isNotEmpty() || isActiveAt(state, at)

    /**
     * Whether the FocusBlock home screen should hand off to the user's normal
     * launcher: only when a normal launcher is chosen, very-permanent mode is
     * off, and no schedule window is currently active. The enabled flag is part
     * of [isActiveAt], so disabling blocking also hands the home back.
     */
    fun shouldDelegateHome(
        state: BlockState,
        veryPermanent: Boolean,
        normalLauncherSet: Boolean,
        at: ZonedDateTime
    ): Boolean = normalLauncherSet && !veryPermanent && !isActiveAt(state, at)

    /**
     * Whether a block surface may be shown at all. It must never appear while
     * the device is locked or the screen is off: a full-screen window over the
     * keyguard hides the system's biometric prompt (e.g. an NFC payment
     * approval), and showing one must never wake the display.
     */
    fun canShowBlockSurface(screenOn: Boolean, deviceLocked: Boolean): Boolean =
        screenOn && !deviceLocked

    fun activeWindowAt(state: BlockState, at: ZonedDateTime): BlockWindow? =
        state.windows.firstOrNull { isWindowActive(it, at) }

    /**
     * Earliest instant after [at] at which the active/inactive state actually
     * flips, scanning the next 8 days of window boundaries. Window ends are
     * inclusive, so the off-flip happens one minute after endMinutes. Null when
     * disabled or no windows exist.
     */
    fun nextTransitionAt(state: BlockState, at: ZonedDateTime): ZonedDateTime? {
        if (!state.enabled || state.windows.isEmpty()) return null
        var best: ZonedDateTime? = null
        for (offset in 0..8L) {
            val date = at.toLocalDate().plusDays(offset)
            for (w in state.windows) {
                for (minutes in setOf(w.startMinutes, w.endMinutes + 1)) {
                    val candidate = if (minutes >= 24 * 60) {
                        ZonedDateTime.of(date.plusDays(1).atStartOfDay(), at.zone)
                    } else {
                        ZonedDateTime.of(date.atTime(minutes / 60, minutes % 60), at.zone)
                    }
                    if (!candidate.isAfter(at)) continue
                    val before = isActiveAt(state, candidate.minusMinutes(1))
                    val after = isActiveAt(state, candidate)
                    if (before != after && (best == null || candidate.isBefore(best))) {
                        best = candidate
                    }
                }
            }
        }
        return best
    }

    private fun dayNumber(dayOfWeek: DayOfWeek): Int = dayOfWeek.value
}
