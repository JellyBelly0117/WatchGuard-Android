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
        processRequest()
    }

    override fun onInterrupt() {
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    private fun processRequest() {
        val desiredState = requestedBluetoothState ?: return

        requestedBluetoothState = null

        performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)

        handler.postDelayed({
            val root = rootInActiveWindow ?: return@postDelayed

            val candidates = findBluetoothNodes(root)

            val bluetoothNode = candidates.firstOrNull {
                it.isClickable && it.isVisibleToUser
            }

            if (bluetoothNode != null) {
                bluetoothNode.performAction(
                    AccessibilityNodeInfo.ACTION_CLICK
                )
            }
        }, 1000)
    }

    private fun findBluetoothNodes(
        node: AccessibilityNodeInfo
    ): List<AccessibilityNodeInfo> {

        val results = mutableListOf<AccessibilityNodeInfo>()

        val text = buildString {
            append(node.text ?: "")
            append(" ")
            append(node.contentDescription ?: "")
        }.lowercase()

        if (text.contains("bluetooth") || text.contains("bt")) {
            results.add(node)
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            results.addAll(findBluetoothNodes(child))
        }

        return results
    }
}
