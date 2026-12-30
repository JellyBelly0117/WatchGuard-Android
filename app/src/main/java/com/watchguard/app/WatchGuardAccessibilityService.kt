package com.watchguard.app

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.os.Handler
import android.os.Looper

class WatchGuardAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: WatchGuardAccessibilityService? = null

        @Volatile
        var requestedBluetoothState: Boolean? = null
    }

    private val handler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        processRequest()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun requestBluetoothState(enabled: Boolean) {
        requestedBluetoothState = enabled
        processRequest()
    }

    private fun processRequest() {
        val desired = requestedBluetoothState ?: return

        if (instance !== this) return

        requestedBluetoothState = null

        performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)

        handler.postDelayed({
            val root = rootInActiveWindow ?: return@postDelayed

            val tile = findBluetoothTile(root)
                ?: return@postDelayed

            val current = readBluetoothState(tile)
                ?: return@postDelayed

            // Never toggle unless the current state is known.
            if (current != desired && tile.isClickable) {
                tile.performAction(
                    AccessibilityNodeInfo.ACTION_CLICK
                )
            }
        }, 1200)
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
            ?.lowercase()
            ?: ""

        if (state.contains("on") || state.contains("connected")) {
            return true
        }

        if (state.contains("off") || state.contains("disconnected")) {
            return false
        }

        if (node.isCheckable) {
            return node.isChecked
        }

        return null
    }
}
