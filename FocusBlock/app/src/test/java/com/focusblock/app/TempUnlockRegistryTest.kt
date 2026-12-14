package com.focusblock.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TempUnlockRegistryTest {

    @Before
    fun reset() {
        TempUnlockRegistry.clear()
    }

    @Test
    fun allowanceIsCountedDown() {
        TempUnlockRegistry.allow("com.instagram.android", 60_000, nowMs = 1_000)
        assertTrue(TempUnlockRegistry.remainingMs("com.instagram.android", nowMs = 1_000) == 60_000L)
        assertTrue(TempUnlockRegistry.remainingMs("com.instagram.android", nowMs = 31_000) == 30_000L)
    }

    @Test
    fun expiredAllowanceIsRemoved() {
        TempUnlockRegistry.allow("com.instagram.android", 60_000, nowMs = 1_000)
        assertEquals(0L, TempUnlockRegistry.remainingMs("com.instagram.android", nowMs = 61_000))
        // and it stays gone
        assertEquals(0L, TempUnlockRegistry.remainingMs("com.instagram.android", nowMs = 62_000))
    }

    @Test
    fun unknownPackageHasNoAllowance() {
        assertEquals(0L, TempUnlockRegistry.remainingMs("com.twitter.android", nowMs = 0))
    }

    @Test
    fun expiredAllowancesArePrunedFromQueries() {
        TempUnlockRegistry.allow("com.instagram.android", 60_000, nowMs = 1_000)
        assertTrue(TempUnlockRegistry.hasAny(nowMs = 30_000))
        assertEquals(61_000L, TempUnlockRegistry.soonestExpiryMs(nowMs = 30_000))
        assertTrue(!TempUnlockRegistry.hasAny(nowMs = 61_000))
        assertEquals(null, TempUnlockRegistry.soonestExpiryMs(nowMs = 61_000))
    }
}
