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

    private fun dayNumber(dayOfWeek: DayOfWeek): Int = dayOfWeek.value
}
