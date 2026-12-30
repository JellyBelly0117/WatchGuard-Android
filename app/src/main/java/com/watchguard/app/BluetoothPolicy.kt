
package com.watchguard.app

import android.content.Context

object BluetoothPolicy {

    private const val PREFS = "watchguard_settings"

    private const val SYNC_UNTIL = "sync_window_until"
    private const val OTP_KEYS = "active_otp_keys"
    private const val AUTOMATION_ENABLED = "bluetooth_automation_enabled"
    private const val FAILURE_LOCKOUT = "bluetooth_failure_lockout"
    private const val PENDING_STATE = "pending_bluetooth_state"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun startSyncWindow(context: Context) {
        prefs(context).edit()
            .putLong(
                SYNC_UNTIL,
                System.currentTimeMillis() + 10 * 60 * 1000
            )
            .apply()

        applyPolicy(context)
    }

    fun endSyncWindow(context: Context) {
        prefs(context).edit()
            .putLong(SYNC_UNTIL, 0L)
            .apply()

        applyPolicy(context)
    }

    fun addOtp(context: Context, key: String) {
        synchronized(this) {
            val settings = prefs(context)
            val keys = settings.getStringSet(OTP_KEYS, emptySet())
                ?.toMutableSet() ?: mutableSetOf()

            if (!keys.add(key)) return

            settings.edit()
                .putStringSet(OTP_KEYS, keys)
                .apply()
        }

        applyPolicy(context)
    }

    fun removeOtp(context: Context, key: String) {
        synchronized(this) {
            val settings = prefs(context)
            val keys = settings.getStringSet(OTP_KEYS, emptySet())
                ?.toMutableSet() ?: mutableSetOf()

            if (!keys.remove(key)) return

            settings.edit()
                .putStringSet(OTP_KEYS, keys)
                .apply()
        }

        applyPolicy(context)
    }

    fun replaceOtpKeys(context: Context, keys: Set<String>) {
        synchronized(this) {
            val settings = prefs(context)
            val currentKeys = settings.getStringSet(OTP_KEYS, emptySet())
                ?.toSet() ?: emptySet()

            val newKeys = keys.toSet()

            if (currentKeys == newKeys) return

            settings.edit()
                .putStringSet(OTP_KEYS, newKeys)
                .apply()
        }

        applyPolicy(context)
    }

    fun shouldBluetoothBeOn(context: Context): Boolean {
        val settings = prefs(context)

        if (!settings.getBoolean(AUTOMATION_ENABLED, false)) {
            return false
        }

        val syncActive =
            settings.getLong(SYNC_UNTIL, 0L) > System.currentTimeMillis()

        val otpActive =
            !settings.getStringSet(OTP_KEYS, emptySet()).isNullOrEmpty()

        return syncActive || otpActive
    }

    fun applyPolicy(context: Context) {
        val settings = prefs(context)

        if (!settings.getBoolean(AUTOMATION_ENABLED, false)) {
            settings.edit()
                .remove(PENDING_STATE)
                .apply()
            return
        }

        if (settings.getBoolean(FAILURE_LOCKOUT, false)) {
            return
        }

        WatchGuardAccessibilityService.requestBluetoothState(
            context,
            shouldBluetoothBeOn(context)
        )
    }
}
