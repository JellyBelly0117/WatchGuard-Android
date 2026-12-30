
package com.watchguard.app

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.pm.PackageManager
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

        fun requestBluetoothState(context: Context, enabled: Boolean) {
            val prefs = context.getSharedPreferences(
                PREFS,
                Context.MODE_PRIVATE
            )

            if (!prefs.getBoolean(ENABLED, false)) {
                prefs.edit().remove(PENDING).apply()
                return
            }

            if (prefs.getBoolean(LOCKED_OUT, false)) return

            prefs.edit()
                .putBoolean(PENDING, enabled)
                .apply()

            instance?.handler?.post {
                instance?.processPendingRequest()
            }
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

        fun stopActiveOperation(context: Context) {
            context.getSharedPreferences(
                PREFS,
                Context.MODE_PRIVATE
            ).edit()
                .remove(PENDING)
                .apply()

            instance?.handler?.post {
                instance?.cancelCurrentOperation()
            }
        }
    }

    internal val handler = Handler(Looper.getMainLooper())

    private var requestInProgress = false
    private var quickSettingsOpened = false
    private var operationId = 0

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this

        // Do not automatically resume an old operation.
        getSharedPreferences(PREFS, MODE_PRIVATE)
            .edit()
            .remove(PENDING)
            .apply()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Accessibility events must never initiate Bluetooth operations.
    }

    override fun onInterrupt() {
        cancelCurrentOperation()
    }

    override fun onDestroy() {
        cancelCurrentOperation()

        if (instance === this) {
            instance = null
        }

        super.onDestroy()
    }

    fun cancelCurrentOperation() {
        operationId++
        handler.removeCallbacksAndMessages(null)

        closeQuickSettingsIfOwned()

        quickSettingsOpened = false
        requestInProgress = false
    }

    private fun isOperationAllowed(id: Int): Boolean {
        if (id != operationId) return false
        if (!requestInProgress) return false

        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)

        return prefs.getBoolean(ENABLED, false) &&
            !prefs.getBoolean(LOCKED_OUT, false)
    }

    fun processPendingRequest() {
        if (instance !== this) return
        if (requestInProgress) return

        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)

        if (!prefs.getBoolean(ENABLED, false)) {
            prefs.edit().remove(PENDING).apply()
            return
        }

        if (prefs.getBoolean(LOCKED_OUT, false)) return
        if (!prefs.contains(PENDING)) return

        val desired = prefs.getBoolean(PENDING, false)

        prefs.edit().remove(PENDING).apply()

        val now = System.currentTimeMillis()
        val lastAttempt = prefs.getLong(LAST_ATTEMPT, 0L)

        if (now - lastAttempt < COOLDOWN_MS) {
            saveResult("Request skipped: cooldown is active.")
            return
        }

        val currentState = readBluetoothState()

        if (currentState == null) {
            failBeforeOperation(
                "Bluetooth state unavailable. Check Bluetooth permission."
            )
            return
        }

        if (currentState == desired) {
            saveResult(
                "No change needed. Bluetooth is already ${stateText(desired)}."
            )
            return
        }

        prefs.edit()
            .putLong(LAST_ATTEMPT, now)
            .apply()

        operationId++
        val thisOperation = operationId

        requestInProgress = true
        quickSettingsOpened = false

        if (!performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)) {
            finishAttempt(
                thisOperation,
                false,
                "Could not open Quick Settings."
            )
            return
        }

        quickSettingsOpened = true

        handler.postDelayed({

            if (!isOperationAllowed(thisOperation)) return@postDelayed

            val root = rootInActiveWindow
            val tile = root?.let { findBluetoothTile(it) }

            if (tile == null) {
                finishAttempt(
                    thisOperation,
                    false,
                    "Bluetooth tile could not be located."
                )
                return@postDelayed
            }

            val tileState = readBluetoothState(tile)

            if (tileState == null) {
                finishAttempt(
                    thisOperation,
                    false,
                    "Bluetooth tile state could not be identified."
                )
                return@postDelayed
            }

            if (tileState == desired) {
                finishAttempt(
                    thisOperation,
                    true,
                    "Bluetooth is already ${stateText(desired)}."
                )
                return@postDelayed
            }

            val clickableNode = findClickableParent(tile)

            if (clickableNode == null) {
                finishAttempt(
                    thisOperation,
                    false,
                    "Bluetooth tile is not clickable."
                )
                return@postDelayed
            }

            if (!isOperationAllowed(thisOperation)) {
                return@postDelayed
            }

            if (!clickableNode.performAction(
                    AccessibilityNodeInfo.ACTION_CLICK
                )
            ) {
                finishAttempt(
                    thisOperation,
                    false,
                    "Bluetooth tile interaction failed."
                )
                return@postDelayed
            }

            handler.postDelayed({

                if (!isOperationAllowed(thisOperation)) {
                    return@postDelayed
                }

                val updatedState = readBluetoothState()

                if (updatedState == desired) {
                    finishAttempt(
                        thisOperation,
                        true,
                        "Bluetooth successfully switched ${stateText(desired)}."
                    )
                } else {
                    finishAttempt(
                        thisOperation,
                        false,
                        "Bluetooth change could not be verified."
                    )
                }

            }, 2000)

        }, 1500)
    }

    private fun failBeforeOperation(message: String) {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)

        prefs.edit()
            .putString(LAST_RESULT, message)
            .putBoolean(LOCKED_OUT, true)
            .apply()

        sendResultNotification(false, message)
    }

    private fun finishAttempt(
        id: Int,
        success: Boolean,
        message: String
    ) {
        if (id != operationId || !requestInProgress) return

        handler.removeCallbacksAndMessages(null)

        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)

        val automationEnabled =
            prefs.getBoolean(ENABLED, false)

        val wasLockedOut =
            prefs.getBoolean(LOCKED_OUT, false)

        prefs.edit()
            .putString(LAST_RESULT, message)
            .putBoolean(
                LOCKED_OUT,
                wasLockedOut || (!success && automationEnabled)
            )
            .apply()

        sendResultNotification(success, message)

        closeQuickSettingsIfOwned()

        quickSettingsOpened = false
        requestInProgress = false
    }

    private fun closeQuickSettingsIfOwned() {
        if (!quickSettingsOpened) return

        val packageName = rootInActiveWindow
            ?.packageName
            ?.toString()

        // Only press Back when the visible window is System UI.
        if (packageName == "com.android.systemui") {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
    }

    private fun saveResult(message: String) {
        getSharedPreferences(PREFS, MODE_PRIVATE)
            .edit()
            .putString(LAST_RESULT, message)
            .apply()
    }

    private fun readBluetoothState(): Boolean? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (
                checkSelfPermission(
                    Manifest.permission.BLUETOOTH_CONNECT
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return null
            }
        }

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
            manager.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    "Bluetooth automation results",
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }

        if (
            Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val title = if (success) {
            "WatchGuard: Bluetooth updated"
        } else {
            "WatchGuard: Automation stopped"
        }

        val notification = Notification.Builder(this, channelId)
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

    private fun stateText(enabled: Boolean) =
        if (enabled) "ON" else "OFF"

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
