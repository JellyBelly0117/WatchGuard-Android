
package com.watchguard.app

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.os.Handler
import android.os.Looper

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
        if (instance === this) instance = null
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

        // Consume the request before opening Quick Settings.
        // An unsuccessful attempt will not be retried automatically.
        prefs.edit().remove(PENDING).apply()

        requestInProgress = true

        performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)

        handler.postDelayed({
            try {
                val root = rootInActiveWindow
                val tile = root?.let { findBluetoothTile(it) }
                val current = tile?.let { readBluetoothState(it) }

                if (current != null && current != desired) {
                    val clickableNode = findClickableParent(tile!!)

                    clickableNode?.performAction(
                        AccessibilityNodeInfo.ACTION_CLICK
                    )
                }
            } finally {
                handler.postDelayed({
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    requestInProgress = false
                }, 1500)
            }
        }, 1500)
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
