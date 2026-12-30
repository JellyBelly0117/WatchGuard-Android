package com.watchguard.app

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.app.Notification
import android.os.Bundle

class WatchGuardNotificationListener : NotificationListenerService() {

    companion object {
        @Volatile
        var isConnected = false

        @Volatile
        var activeNotificationCount = 0

        @Volatile
        var possibleOtpCount = 0

        private val possibleOtpKeys = mutableSetOf<String>()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
        refreshCounts()
    }

    override fun onListenerDisconnected() {
        isConnected = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (isPossibleOtp(sbn.notification.extras)) {
            synchronized(possibleOtpKeys) {
                possibleOtpKeys.add(sbn.key)
            }
        }
        refreshCounts()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        synchronized(possibleOtpKeys) {
            possibleOtpKeys.remove(sbn.key)
        }
        refreshCounts()
    }

    private fun refreshCounts() {
        try {
            val notifications = activeNotifications ?: emptyArray()
            val activeKeys = notifications.map { it.key }.toSet()

            synchronized(possibleOtpKeys) {
                possibleOtpKeys.retainAll(activeKeys)
                activeNotificationCount = notifications.size
                possibleOtpCount = possibleOtpKeys.size
            }
        } catch (_: Exception) {
            // Notification access may temporarily be unavailable.
        }
    }

    private fun isPossibleOtp(extras: Bundle?): Boolean {
        if (extras == null) return false

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val combined = "$title $text"

        val otpKeywords = Regex(
            """\b(otp|one.time password|verification code|security code|login code)\b""",
            RegexOption.IGNORE_CASE
        )

        val numericCode = Regex("""\b\d{4,8}\b""")

        return otpKeywords.containsMatchIn(combined) ||
                numericCode.containsMatchIn(combined)
    }
}
