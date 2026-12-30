
package com.watchguard.app

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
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

        private const val LOCKED_OUT = "bluetooth_failure_lockout"
        private const val LAST_ATTEMPT = "bluetooth_last_attempt"
        private const val LAST_RESULT = "bluetooth_last_result"

        private const val COOLDOWN_MS = 60_000L

        fun requestBluetoothState(
            context: Context,
            enabled: Boolean
        ) {
            val prefs = context.getSharedPreferences(
                PREFS,
                Context.MODE_PRIVATE
            )

            if (!prefs.getBoolean(ENABLED, false)) {
                prefs.edit().remove(PENDING).apply()
                return
            }

            if (prefs.getBoolean(LOCKED_OUT, false)) {
                return
            }

            val pending = prefs.contains(PENDING)
            val pendingState = prefs.getBoolean(PENDING, false)

            // Ignore duplicate requests.
            if (pending && pendingState == enabled) return

            prefs.edit()
                .putBoolean(PENDING, enabled)
                .apply()

            instance?.processPendingRequest()
        }

        fun resetFailureLockout(context: Context) {
            context.getSharedPreferences(
                PREFS,
                Context.MODE_PRIVATE
            ).edit()
                .putBoolean(LOCKED_OUT, false)
                .remove(PENDING)
                .putLong(LAST_ATTEMPT, 0L)
                .apply()
        }
    }

    private val handler = Handler(Looper.getMainLooper())

    private var requestInProgress = false
    private var quickSettingsOpened = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        processPendingRequest()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally do not trigger Bluetooth actions from UI events.
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)

        requestInProgress = false
        quickSettingsOpened = false

        if (instance === this) {
            instance = null
        }

        super.onDestroy()
    }

    fun processPendingRequest() {
        if (instance !== this) return
        if (requestInProgress) return

        val prefs = getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        )

        if (!prefs.getBoolean(ENABLED, false)) {
            prefs.edit().remove(PENDING).apply()
            return
        }

        if (prefs.getBoolean(LOCKED_OUT, false)) return
        if (!prefs.contains(PENDING)) return

        val desired = prefs.getBoolean(PENDING, false)

        // Consume the request before doing anything.
        prefs.edit().remove(PENDING).apply()

        val now = System.currentTimeMillis()
        val lastAttempt = prefs.getLong(LAST_ATTEMPT, 0L)

        // Never repeatedly interact with Quick Settings.
        if (now - lastAttempt < COOLDOWN_MS) {
            saveResult("Request skipped: cooldown is active.")
            return
        }

        // Check the actual Bluetooth state first.
        val currentState = readBluetoothState()

        if (currentState != null && currentState == desired) {
            saveResult(
                "No change needed. Bluetooth is already ${stateText(desired)}."
            )
            return
        }

        prefs.edit()
            .putLong(LAST_ATTEMPT, now)
            .apply()

        requestInProgress = true
        quickSettingsOpened = false

        val opened = performGlobalAction(
            GLOBAL_ACTION_QUICK_SETTINGS
        )

        if (!opened) {
            finishAttempt(
                false,
                "Could not open Quick Settings."
            )
            return
        }

        quickSettingsOpened = true

        handler.postDelayed({

            if (!requestInProgress) return@postDelayed

            val root = rootInActiveWindow
            val tile = root?.let { findBluetoothTile(it) }

            if (tile == null) {
                finishAttempt(
                    false,
                    "Bluetooth tile could not be located. Automation locked."
                )
                return@postDelayed
            }

            val current = readBluetoothState(tile)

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
                    "Bluetooth tile is not clickable. Automation locked."
                )
                return@postDelayed
            }

            val clicked = clickableNode.performAction(
                AccessibilityNodeInfo.ACTION_CLICK
            )

            if (!clicked) {
                finishAttempt(
                    false,
                    "Bluetooth tile interaction failed. Automation locked."
                )
                return@postDelayed
            }

            handler.postDelayed({

                if (!requestInProgress) return@postDelayed

                val updatedState = readBluetoothState()

                if (updatedState == desired) {
                    finishAttempt(
                        true,
                        "Bluetooth successfully switched ${stateText(desired)}."
                    )
                } else {
                    finishAttempt(
                        false,
                        "Bluetooth change could not be verified. Automation locked."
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

        val prefs = getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        )

        if (!success) {
            prefs.edit()
                .putBoolean(LOCKED_OUT, true)
                .putString(LAST_RESULT, message)
                .apply()
        } else {
            prefs.edit()
                .putString(LAST_RESULT, message)
                .apply()
        }

        sendResultNotification(success, message)

        // Only close Quick Settings if we opened it.
        if (quickSettingsOpened) {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }

        quickSettingsOpened = false
        requestInProgress = false
    }

    private fun saveResult(message: String) {
        getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        ).edit()
            .putString(LAST_RESULT, message)
            .apply()
    }

    private fun readBluetoothState(): Boolean? {
        return try {
            BluetoothAdapter.getDefaultAdapter()?.isEnabled
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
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
            )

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
            "WatchGuard: Automation stopped"
        }

        val notification = Notification.Builder(
            this,
            channelId
        )
            .setSmallIcon(
                android.R.drawable.stat_sys_data_bluetooth
            )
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

        val text =
            node.text?.toString()?.lowercase() ?: ""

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
            if (
                current.isClickable &&
                current.isVisibleToUser
            ) {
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
