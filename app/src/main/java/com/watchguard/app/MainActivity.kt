
package com.watchguard.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Build
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private lateinit var automationText: TextView

    companion object {
        private const val NOTIFICATION_PERMISSION_REQUEST = 1001
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestNotificationPermission()

        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(24))
        }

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
            setPadding(0, dp(20), 0, dp(12))
        }

        automationText = TextView(this).apply {
            textSize = 18f
            setPadding(0, dp(12), 0, dp(12))
        }

        val notificationButton = Button(this).apply {
            text = "Enable notification access"
            setOnClickListener {
                startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                )
            }
        }

        val accessibilityButton = Button(this).apply {
            text = "Open Accessibility settings"
            setOnClickListener {
                startActivity(
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                )
            }
        }

        val exactAlarmButton = Button(this).apply {
            text = "Open exact alarm permission settings"
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val intent = Intent(
                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM
                    )
                    intent.data = android.net.Uri.parse(
                        "package:$packageName"
                    )
                    startActivity(intent)
                }
            }
        }

        val enableButton = Button(this).apply {
            text = "Enable Bluetooth automation"
            setOnClickListener {
                BluetoothScheduleReceiver.setEnabled(
                    this@MainActivity, true
                )
                refreshStatus()
            }
        }

        val disableButton = Button(this).apply {
            text = "Disable Bluetooth automation"
            setOnClickListener {
                BluetoothScheduleReceiver.setEnabled(
                    this@MainActivity, false
                )
                refreshStatus()
            }
        }

        val refreshButton = Button(this).apply {
            text = "Refresh status"
            setOnClickListener { refreshStatus() }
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
        layout.addView(automationText)
        layout.addView(notificationButton)
        layout.addView(accessibilityButton)
        layout.addView(exactAlarmButton)
        layout.addView(enableButton)
        layout.addView(disableButton)
        layout.addView(refreshButton)
        layout.addView(bluetoothButton)

        setContentView(layout)
        layout.requestApplyInsets()
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33) {

            if (
                checkSelfPermission(
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    NOTIFICATION_PERMISSION_REQUEST
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        val count =
            WatchGuardNotificationListener.activeNotificationCount

        val otpCount =
            WatchGuardNotificationListener.possibleOtpCount

        val enabled =
            BluetoothScheduleReceiver.isEnabled(this)

        statusText.text =
            "Active notifications: $count\n" +
            "Possible OTP notifications: $otpCount\n" +
            "Notification monitoring: " +
            if (WatchGuardNotificationListener.isConnected)
                "Connected" else "Not connected"

        automationText.text =
            "Bluetooth automation: " +
            if (enabled) "Enabled" else "Disabled"
    }
}
