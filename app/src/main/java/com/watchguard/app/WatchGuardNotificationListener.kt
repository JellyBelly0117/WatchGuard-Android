
package com.watchguard.app

import android.app.Notification
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class WatchGuardNotificationListener : NotificationListenerService() {

    companion object {
        @Volatile
        var isConnected = false

        @Volatile
        var activeNotificationCount = 0

        @Volatile
        var possibleOtpCount = 0
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
        refreshNotifications()
    }

    override fun onListenerDisconnected() {
        isConnected = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        refreshNotifications()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        refreshNotifications()
    }

    private fun refreshNotifications() {
        try {
            val notifications =
                activeNotifications ?: emptyArray()

            val otpKeys = notifications
                .filter { isPossibleOtp(it.notification.extras) }
                .map { it.key }
                .toSet()

            activeNotificationCount = notifications.size
            possibleOtpCount = otpKeys.size

            BluetoothPolicy.replaceOtpKeys(
                applicationContext,
                otpKeys
            )

        } catch (_: SecurityException) {
            // Notification access may temporarily be unavailable.
        } catch (_: Exception) {
            // Prevent notification monitoring from crashing.
        }
    }

    private fun isPossibleOtp(extras: Bundle?): Boolean {
        if (extras == null) return false

        val title = extras.getCharSequence(
            Notification.EXTRA_TITLE
        )?.toString() ?: ""

        val text = extras.getCharSequence(
            Notification.EXTRA_TEXT
        )?.toString() ?: ""

        val bigText = extras.getCharSequence(
            Notification.EXTRA_BIG_TEXT
        )?.toString() ?: ""

        val combined = "$title $text $bigText"

        val otpKeywords = Regex(
            """\b(otp|one[- ]time password|verification code|security code|login code|authentication code|passcode)\b""",
            RegexOption.IGNORE_CASE
        )

        val numericCode = Regex(
            """\b\d{4,8}\b"""
        )

        return otpKeywords.containsMatchIn(combined) &&
            numericCode.containsMatchIn(combined)
    }
}
