package com.watchguard.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(24))
        }

        // Account for the Android status bar and safe area.
        layout.setOnApplyWindowInsetsListener { view, insets ->
            view.setPadding(
                dp(20),
                dp(16) + insets.systemWindowInsetTop,
                dp(20),
                dp(24) + insets.systemWindowInsetBottom
            )
            insets
        }

        val heading = TextView(this).apply {
            text = "WatchGuard"
            textSize = 28f
        }

        statusText = TextView(this).apply {
            textSize = 16f
            text = "Notification monitoring is not yet connected."
            setPadding(0, dp(24), 0, dp(24))
        }

        val enableButton = Button(this).apply {
            text = "Enable notification access"
            setOnClickListener {
                startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                )
            }
        }

        val refreshButton = Button(this).apply {
            text = "Refresh status"
            setOnClickListener {
                refreshStatus()
            }
        }

        val bluetoothButton = Button(this).apply {
            text = "Open Bluetooth settings"
            setOnClickListener {
                startActivity(
                    Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                )
            }
        }

        layout.addView(heading)
        layout.addView(statusText)
        layout.addView(enableButton)
        layout.addView(refreshButton)
        layout.addView(bluetoothButton)

        setContentView(layout)
        layout.requestApplyInsets()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        val count = WatchGuardNotificationListener.activeNotificationCount
        val otpCount = WatchGuardNotificationListener.possibleOtpCount

        statusText.text =
            "Active notifications: $count\n" +
            "Possible OTP notifications: $otpCount\n\n" +
            "Notification monitoring status: " +
            if (WatchGuardNotificationListener.isConnected)
                "Connected" else "Not connected"
    }
}
