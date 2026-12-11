package com.focusblock.app

import org.junit.Assert.assertEquals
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
        always: Set<String> = emptySet(),
        windows2: List<BlockWindow> = emptyList()
    ) = BlockState(
        enabled = enabled,
        windows = windows2.ifEmpty { listOfNotNull(window) },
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

    @Test
    fun nextTransitionFindsWindowEnd() {
        val s = state(window = BlockWindow(days = setOf(1), startMinutes = 22 * 60, endMinutes = 7 * 60))
        val next = BlockPolicy.nextTransitionAt(s, at("2026-01-05T23:00")) // Monday 23:00
        // window end is inclusive, so blocking flips off at 07:01
        assertEquals(at("2026-01-06T07:01"), next)
    }

    @Test
    fun nextTransitionFindsNextWindowStart() {
        val s = state(window = BlockWindow(days = setOf(1), startMinutes = 22 * 60, endMinutes = 7 * 60))
        val next = BlockPolicy.nextTransitionAt(s, at("2026-01-07T12:00")) // Wednesday noon
        assertEquals(at("2026-01-12T22:00"), next) // next Monday 22:00
    }

    @Test
    fun nextTransitionHandlesMultipleWindows() {
        val s = state(
            window = null,
            windows2 = listOf(
                BlockWindow(days = setOf(1, 2, 3, 4, 5), startMinutes = 9 * 60, endMinutes = 12 * 60),
                BlockWindow(days = setOf(1, 2, 3, 4, 5), startMinutes = 13 * 60, endMinutes = 17 * 60)
            )
        )
        assertEquals(at("2026-01-05T13:00"), BlockPolicy.nextTransitionAt(s, at("2026-01-05T12:30")))
        assertEquals(at("2026-01-06T09:00"), BlockPolicy.nextTransitionAt(s, at("2026-01-05T18:00")))
    }

    @Test
    fun nextTransitionIsNullWhenDisabled() {
        val s = state(enabled = false, window = weekdayWindow())
        assertEquals(null, BlockPolicy.nextTransitionAt(s, at("2026-01-05T12:00")))
    }

    @Test
    fun activeWindowAtReturnsTheWindowBlockingNow() {
        val s = state(
            window = null,
            windows2 = listOf(
                BlockWindow(id = "morning", days = setOf(1), startMinutes = 9 * 60, endMinutes = 12 * 60),
                BlockWindow(id = "afternoon", days = setOf(1), startMinutes = 13 * 60, endMinutes = 17 * 60)
            )
        )
        assertEquals("morning", BlockPolicy.activeWindowAt(s, at("2026-01-05T10:00"))?.id)
        assertEquals("afternoon", BlockPolicy.activeWindowAt(s, at("2026-01-05T14:00"))?.id)
        assertEquals(null, BlockPolicy.activeWindowAt(s, at("2026-01-05T12:30")))
    }

    @Test
    fun delegateHomeOutsideWindowsWhenNormalLauncherSet() {
        val s = state(window = weekdayWindow())
        assertTrue(BlockPolicy.shouldDelegateHome(s, veryPermanent = false, normalLauncherSet = true, at("2026-01-05T20:00")))
        assertFalse(BlockPolicy.shouldDelegateHome(s, veryPermanent = false, normalLauncherSet = true, at("2026-01-05T12:00")))
    }

    @Test
    fun blockSurfaceOnlyWhenScreenOnAndUnlocked() {
        assertTrue(BlockPolicy.canShowBlockSurface(screenOn = true, deviceLocked = false))
        assertFalse(BlockPolicy.canShowBlockSurface(screenOn = true, deviceLocked = true))
        assertFalse(BlockPolicy.canShowBlockSurface(screenOn = false, deviceLocked = false))
        assertFalse(BlockPolicy.canShowBlockSurface(screenOn = false, deviceLocked = true))
    }

    @Test
    fun delegateHomeRules() {
        val s = state(window = weekdayWindow())
        // no normal launcher chosen: never delegate
        assertFalse(BlockPolicy.shouldDelegateHome(s, veryPermanent = false, normalLauncherSet = false, at("2026-01-05T20:00")))
        // very permanent mode keeps the focus home
        assertFalse(BlockPolicy.shouldDelegateHome(s, veryPermanent = true, normalLauncherSet = true, at("2026-01-05T20:00")))
        // blocking disabled: delegate
        val off = state(enabled = false, window = weekdayWindow())
        assertTrue(BlockPolicy.shouldDelegateHome(off, veryPermanent = false, normalLauncherSet = true, at("2026-01-05T12:00")))
    }
}
