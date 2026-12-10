package com.focusblock.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class BlockPolicyTest {

    private val zone = ZoneId.of("Europe/Berlin")

    private fun at(localIso: String): ZonedDateTime =
        ZonedDateTime.of(LocalDateTime.parse(localIso), zone)

    private fun state(
        enabled: Boolean = true,
        window: BlockWindow? = null,
        timed: Set<String> = emptySet(),
        always: Set<String> = emptySet()
    ) = BlockState(
        enabled = enabled,
        windows = listOfNotNull(window),
        timedPackages = timed,
        alwaysPackages = always
    )

    private fun weekdayWindow() = BlockWindow(
        days = setOf(1, 2, 3, 4, 5),
        startMinutes = 9 * 60,
        endMinutes = 17 * 60
    )

    @Test
    fun disabledStateIsNeverActive() {
        val s = state(enabled = false, window = weekdayWindow())
        assertFalse(BlockPolicy.isActiveAt(s, at("2026-01-05T12:00"))) // Monday noon
    }

    @Test
    fun weekdayWindowBoundariesAreInclusive() {
        val s = state(window = weekdayWindow())
        assertTrue(BlockPolicy.isActiveAt(s, at("2026-01-05T09:00")))  // Monday 09:00
        assertTrue(BlockPolicy.isActiveAt(s, at("2026-01-07T12:00")))  // Wednesday noon
        assertTrue(BlockPolicy.isActiveAt(s, at("2026-01-05T17:00")))  // Monday 17:00
        assertFalse(BlockPolicy.isActiveAt(s, at("2026-01-05T08:59")))
        assertFalse(BlockPolicy.isActiveAt(s, at("2026-01-05T17:01")))
        assertFalse(BlockPolicy.isActiveAt(s, at("2026-01-10T12:00"))) // Saturday
    }

    @Test
    fun overnightWindowCrossesMidnight() {
        val s = state(window = BlockWindow(days = setOf(1), startMinutes = 22 * 60, endMinutes = 7 * 60))
        assertTrue(BlockPolicy.isActiveAt(s, at("2026-01-05T22:00")))  // Monday 22:00
        assertTrue(BlockPolicy.isActiveAt(s, at("2026-01-05T23:59")))
        assertTrue(BlockPolicy.isActiveAt(s, at("2026-01-06T00:00")))  // Tuesday 00:00
        assertTrue(BlockPolicy.isActiveAt(s, at("2026-01-06T07:00")))  // Tuesday 07:00
        assertFalse(BlockPolicy.isActiveAt(s, at("2026-01-05T21:59")))
        assertFalse(BlockPolicy.isActiveAt(s, at("2026-01-06T07:01")))
        // Tuesday 22:00 is not covered: Tuesday is not a selected day
        assertFalse(BlockPolicy.isActiveAt(s, at("2026-01-06T22:00")))
    }

    @Test
    fun overnightWindowWrapsSundayIntoMonday() {
        val s = state(window = BlockWindow(days = setOf(7), startMinutes = 22 * 60, endMinutes = 7 * 60))
        assertTrue(BlockPolicy.isActiveAt(s, at("2026-01-04T23:00")))  // Sunday 23:00
        assertTrue(BlockPolicy.isActiveAt(s, at("2026-01-05T03:00")))  // Monday 03:00 (yesterday = Sunday)
        assertFalse(BlockPolicy.isActiveAt(s, at("2026-01-05T23:00"))) // Monday 23:00
    }

    @Test
    fun equalStartAndEndIsActiveOnlyAtThatMinute() {
        val s = state(window = BlockWindow(days = setOf(1), startMinutes = 22 * 60, endMinutes = 22 * 60))
        assertTrue(BlockPolicy.isActiveAt(s, at("2026-01-05T22:00")))
        assertFalse(BlockPolicy.isActiveAt(s, at("2026-01-05T22:01")))
        assertFalse(BlockPolicy.isActiveAt(s, at("2026-01-05T21:59")))
    }

    @Test
    fun dstSpringForwardUsesWallClock() {
        // Europe/Berlin 2026-03-29: 02:00 does not exist, clocks jump to 03:00
        val s = state(window = BlockWindow(days = setOf(7), startMinutes = 60, endMinutes = 4 * 60))
        assertTrue(BlockPolicy.isActiveAt(s, at("2026-03-29T01:30")))
        assertTrue(BlockPolicy.isActiveAt(s, at("2026-03-29T02:30"))) // resolves to 03:30
        assertTrue(BlockPolicy.isActiveAt(s, at("2026-03-29T03:59")))
        assertFalse(BlockPolicy.isActiveAt(s, at("2026-03-29T04:01")))
    }

    @Test
    fun alwaysAppsAreBlockedRegardlessOfSchedule() {
        val s = state(enabled = true, always = setOf("com.instagram.android"))
        assertTrue(BlockPolicy.shouldBlock(s, "com.instagram.android", at("2026-01-10T03:00"))) // Saturday 3am
    }

    @Test
    fun alwaysAppsStayBlockedWhenMasterSwitchIsOff() {
        val s = state(enabled = false, always = setOf("com.instagram.android"))
        assertTrue(BlockPolicy.shouldBlock(s, "com.instagram.android", at("2026-01-05T12:00")))
    }

    @Test
    fun timedAppsAreBlockedOnlyInsideTheWindow() {
        val s = state(window = weekdayWindow(), timed = setOf("com.instagram.android"))
        assertTrue(BlockPolicy.shouldBlock(s, "com.instagram.android", at("2026-01-05T12:00")))
        assertFalse(BlockPolicy.shouldBlock(s, "com.instagram.android", at("2026-01-05T20:00")))
        assertFalse(BlockPolicy.shouldBlock(s, "com.twitter.android", at("2026-01-05T12:00")))
    }

    @Test
    fun anyBlockingActiveReflectsAlwaysAppsAndSchedule() {
        val timedOnly = state(window = weekdayWindow())
        assertFalse(BlockPolicy.isAnyBlockingActive(timedOnly, at("2026-01-05T20:00")))
        assertTrue(BlockPolicy.isAnyBlockingActive(timedOnly, at("2026-01-05T12:00")))
        val withAlways = state(always = setOf("a"))
        assertTrue(BlockPolicy.isAnyBlockingActive(withAlways, at("2026-01-10T03:00")))
    }
}
