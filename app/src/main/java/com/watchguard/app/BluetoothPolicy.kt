package com.watchguard.app

import android.content.Context

object BluetoothPolicy {

    private const val PREFS = "watchguard_settings"
    private const val SYNC_UNTIL = "sync_window_until"
    private const val OTP_KEYS = "active_otp_keys"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun startSyncWindow(context: Context) {
        prefs(context).edit()
            .putLong(SYNC_UNTIL,
                System.currentTimeMillis() + 10 * 60 * 1000)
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
        val keys = prefs(context).getStringSet(OTP_KEYS, emptySet())
            ?.toMutableSet() ?: mutableSetOf()

        keys.add(key)

        prefs(context).edit()
            .putStringSet(OTP_KEYS, keys)
            .apply()

        applyPolicy(context)
    }

    fun removeOtp(context: Context, key: String) {
        val keys = prefs(context).getStringSet(OTP_KEYS, emptySet())
            ?.toMutableSet() ?: mutableSetOf()

        keys.remove(key)

        prefs(context).edit()
            .putStringSet(OTP_KEYS, keys)
            .apply()

        applyPolicy(context)
    }

    fun replaceOtpKeys(context: Context, keys: Set<String>) {
        prefs(context).edit()
            .putStringSet(OTP_KEYS, keys.toSet())
            .apply()

        applyPolicy(context)
    }

    fun applyPolicy(context: Context) {
        val settings = prefs(context)

        val syncActive =
            settings.getLong(SYNC_UNTIL, 0L) > System.currentTimeMillis()

        val otpActive =
            !settings.getStringSet(OTP_KEYS, emptySet()).isNullOrEmpty()

        val automationEnabled =
            settings.getBoolean(
                "bluetooth_automation_enabled", false
            )

        val shouldBeOn = automationEnabled && (syncActive || otpActive)

        WatchGuardAccessibilityService.requestBluetoothState(
            context,
            shouldBeOn
        )
    }
}
