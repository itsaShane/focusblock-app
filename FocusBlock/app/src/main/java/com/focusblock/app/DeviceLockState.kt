package com.focusblock.app

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager

/**
 * Reads the device lock/screen state. Needs no permissions.
 *
 * Block surfaces must never be shown while the device is locked or the
 * screen is off: a full-screen window over the keyguard hides the system's
 * biometric prompt (e.g. an NFC payment approval), and showing a surface must
 * never wake the display.
 */
object DeviceLockState {

    fun isDeviceLocked(context: Context): Boolean {
        val keyguard = context.getSystemService(KeyguardManager::class.java) ?: return false
        return keyguard.isDeviceLocked || keyguard.isKeyguardLocked
    }

    fun isScreenOn(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isInteractive == true

    fun isLockedOrScreenOff(context: Context): Boolean =
        isDeviceLocked(context) || !isScreenOn(context)
}
