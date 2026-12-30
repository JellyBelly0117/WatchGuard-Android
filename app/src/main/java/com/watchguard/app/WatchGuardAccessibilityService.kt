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

        fun requestBluetoothState(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(PENDING, enabled)
                .apply()

            instance?.processPendingRequest()
        }
    }

    private val handler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        processPendingRequest()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun processPendingRequest() {
        if (instance !== this) return

        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        if (!prefs.contains(PENDING)) return

        val desired = prefs.getBoolean(PENDING, false)

        performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)

        handler.postDelayed({
            val root = rootInActiveWindow ?: return@postDelayed

            val tile = findBluetoothTile(root)
                ?: return@postDelayed

            val current = readBluetoothState(tile)
                ?: return@postDelayed

            if (current == desired) {
                prefs.edit().remove(PENDING).apply()
                return@postDelayed
            }

            if (tile.isClickable) {
                val clicked = tile.performAction(
                    AccessibilityNodeInfo.ACTION_CLICK
                )

                if (clicked) {
                    handler.postDelayed({
                        // Verify the state before clearing the request.
                        val updated = rootInActiveWindow
                            ?.let { findBluetoothTile(it) }
                            ?.let { readBluetoothState(it) }

                        if (updated == desired) {
                            prefs.edit().remove(PENDING).apply()
                        }
                    }, 1500)
                }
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

    private fun readBluetoothState(
        node: AccessibilityNodeInfo
    ): Boolean? {
        val state = node.stateDescription
            ?.toString()
            ?.lowercase() ?: ""

        if (state == "on" || state == "enabled" || state == "connected") {
            return true
        }

        if (state == "off" || state == "disabled" || state == "disconnected") {
            return false
        }

        if (node.isCheckable) return node.isChecked

        return null
    }
}
