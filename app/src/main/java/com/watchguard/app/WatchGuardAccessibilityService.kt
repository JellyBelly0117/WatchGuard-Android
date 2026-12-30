
package com.watchguard.app

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class WatchGuardAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: WatchGuardAccessibilityService? = null

        private const val PREFS = "watchguard_settings"
        private const val PENDING = "pending_bluetooth_state"
        private const val ENABLED = "bluetooth_automation_enabled"

        fun requestBluetoothState(context: Context, enabled: Boolean) {
            val prefs = context.getSharedPreferences(
                PREFS, Context.MODE_PRIVATE
            )

            if (!prefs.getBoolean(ENABLED, false)) {
                prefs.edit().remove(PENDING).apply()
                return
            }

            prefs.edit()
                .putBoolean(PENDING, enabled)
                .apply()

            instance?.processPendingRequest()
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var requestInProgress = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        processPendingRequest()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        requestInProgress = false

        if (instance === this) {
            instance = null
        }

        super.onDestroy()
    }

    fun processPendingRequest() {
        if (instance !== this || requestInProgress) return

        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        if (!prefs.getBoolean(ENABLED, false)) {
            prefs.edit().remove(PENDING).apply()
            return
        }

        if (!prefs.contains(PENDING)) return

        val desired = prefs.getBoolean(PENDING, false)

        // Consume request to prevent repeated attempts.
        prefs.edit().remove(PENDING).apply()

        requestInProgress = true

        val opened = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)

        if (!opened) {
            finishAttempt(
                false,
                "Could not open Quick Settings."
            )
            return
        }

        handler.postDelayed({

            val root = rootInActiveWindow
            val tile = root?.let { findBluetoothTile(it) }

            if (tile == null) {
                finishAttempt(
                    false,
                    "Bluetooth tile could not be found."
                )
                return@postDelayed
            }

            val current = readBluetoothState(tile)

            if (current == null) {
                finishAttempt(
                    false,
                    "Could not identify Bluetooth's current state."
                )
                return@postDelayed
            }

            if (current == desired) {
                finishAttempt(
                    true,
                    "Bluetooth is already ${stateText(desired)}."
                )
                return@postDelayed
            }

            val clickableNode = findClickableParent(tile)

            if (clickableNode == null) {
                finishAttempt(
                    false,
                    "Bluetooth tile is not clickable."
                )
                return@postDelayed
            }

            val clicked = clickableNode.performAction(
                AccessibilityNodeInfo.ACTION_CLICK
            )

            if (!clicked) {
                finishAttempt(
                    false,
                    "Could not interact with the Bluetooth tile."
                )
                return@postDelayed
            }

            handler.postDelayed({

                val updated = rootInActiveWindow
                    ?.let { findBluetoothTile(it) }
                    ?.let { readBluetoothState(it) }

                if (updated == desired) {
                    finishAttempt(
                        true,
                        "Bluetooth successfully switched ${stateText(desired)}."
                    )
                } else {
                    finishAttempt(
                        false,
                        "Bluetooth state could not be verified. Please check your phone."
                    )
                }

            }, 2000)

        }, 1500)
    }

    private fun finishAttempt(
        success: Boolean,
        message: String
    ) {
        handler.removeCallbacksAndMessages(null)

        sendResultNotification(success, message)

        performGlobalAction(GLOBAL_ACTION_BACK)

        requestInProgress = false
    }

    private fun sendResultNotification(
        success: Boolean,
        message: String
    ) {
        val channelId = "watchguard_bluetooth_results"

        val manager = getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Bluetooth automation results",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Reports WatchGuard Bluetooth automation results"
            }

            manager.createNotificationChannel(channel)
        }

        if (
            Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(
                android.Manifest.permission.POST_NOTIFICATIONS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val title = if (success) {
            "WatchGuard: Bluetooth updated"
        } else {
            "WatchGuard: Bluetooth automation failed"
        }

        val notification = Notification.Builder(
            this,
            channelId
        )
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(
                Notification.BigTextStyle().bigText(message)
            )
            .setAutoCancel(true)
            .build()

        manager.notify(2001, notification)
    }

    private fun stateText(enabled: Boolean): String {
        return if (enabled) "ON" else "OFF"
    }

    private fun findBluetoothTile(
        node: AccessibilityNodeInfo
    ): AccessibilityNodeInfo? {

        val description =
            node.contentDescription?.toString()?.lowercase() ?: ""

        val text = node.text?.toString()?.lowercase() ?: ""

        if (
            (description.contains("bluetooth") ||
             text.contains("bluetooth")) &&
            node.isVisibleToUser
        ) {
            return node
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val result = findBluetoothTile(child)

            if (result != null) return result
        }

        return null
    }

    private fun findClickableParent(
        node: AccessibilityNodeInfo
    ): AccessibilityNodeInfo? {

        var current: AccessibilityNodeInfo? = node
        var levels = 0

        while (current != null && levels < 5) {
            if (current.isClickable && current.isVisibleToUser) {
                return current
            }

            current = current.parent
            levels++
        }

        return null
    }

    private fun readBluetoothState(
        node: AccessibilityNodeInfo
    ): Boolean? {

        val state = node.stateDescription
            ?.toString()
            ?.lowercase()
            ?.trim() ?: ""

        if (
            state == "on" ||
            state == "enabled" ||
            state == "connected" ||
            state.endsWith(", on") ||
            state.endsWith(" is on") ||
            state.endsWith(" enabled")
        ) return true

        if (
            state == "off" ||
            state == "disabled" ||
            state == "disconnected" ||
            state.endsWith(", off") ||
            state.endsWith(" is off") ||
            state.endsWith(" disabled")
        ) return false

        if (node.isCheckable) return node.isChecked

        return null
    }
}
