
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
    private lateinit var resultText: TextView

    companion object {
        private const val NOTIFICATION_PERMISSION_REQUEST = 1001
    }

    private val prefs by lazy {
        getSharedPreferences(
            "watchguard_settings",
            MODE_PRIVATE
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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

        resultText = TextView(this).apply {
            textSize = 15f
            setPadding(0, dp(8), 0, dp(16))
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
                if (isLockedOut()) {
                    resultText.text =
                        "Automation is locked after a previous failure. " +
                        "Disable automation and reset the lockout first."
                    return@setOnClickListener
                }

                BluetoothScheduleReceiver.setEnabled(
                    this@MainActivity,
                    true
                )

                refreshStatus()
            }
        }

        val disableButton = Button(this).apply {
            text = "Disable Bluetooth automation"
            setOnClickListener {
                BluetoothScheduleReceiver.setEnabled(
                    this@MainActivity,
                    false
                )

                refreshStatus()
            }
        }

        val emergencyStopButton = Button(this).apply {
            text = "EMERGENCY STOP"
            setOnClickListener {
                BluetoothScheduleReceiver.setEnabled(
                    this@MainActivity,
                    false
                )

                resultText.text =
                    "Automation disabled. Scheduled alarms and pending " +
                    "requests have been cleared. Check Bluetooth manually."

                refreshStatus()
            }
        }

        val resetButton = Button(this).apply {
            text = "Reset automation failure lockout"
            setOnClickListener {
                if (BluetoothScheduleReceiver.isEnabled(
                        this@MainActivity
                    )
                ) {
                    resultText.text =
                        "Disable automation before resetting the lockout."
                    return@setOnClickListener
                }

                WatchGuardAccessibilityService
                    .resetFailureLockout(this@MainActivity)

                resultText.text =
                    "Failure lockout reset. Automation remains disabled."

                refreshStatus()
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
        layout.addView(automationText)
        layout.addView(resultText)
        layout.addView(notificationButton)
        layout.addView(accessibilityButton)
        layout.addView(exactAlarmButton)
        layout.addView(enableButton)
        layout.addView(disableButton)
        layout.addView(emergencyStopButton)
        layout.addView(resetButton)
        layout.addView(refreshButton)
        layout.addView(bluetoothButton)

        setContentView(layout)
        layout.requestApplyInsets()

        requestNotificationPermission()
        refreshStatus()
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

        if (::statusText.isInitialized) {
            refreshStatus()
        }
    }

    private fun isLockedOut(): Boolean {
        return prefs.getBoolean(
            "bluetooth_failure_lockout",
            false
        )
    }

    private fun refreshStatus() {
        val count =
            WatchGuardNotificationListener.activeNotificationCount

        val otpCount =
            WatchGuardNotificationListener.possibleOtpCount

        val enabled =
            BluetoothScheduleReceiver.isEnabled(this)

        val lockedOut = isLockedOut()

        val lastResult =
            prefs.getString(
                "bluetooth_last_result",
                "No automation attempts recorded."
            )

        statusText.text =
            "Active notifications: $count\n" +
            "Possible OTP notifications: $otpCount\n" +
            "Notification monitoring: " +
            if (WatchGuardNotificationListener.isConnected)
                "Connected" else "Not connected"

        automationText.text =
            "Bluetooth automation: " +
            if (enabled) "Enabled" else "Disabled"

        resultText.text =
            "Failure lockout: " +
            if (lockedOut) "ACTIVE" else "Inactive" +
            "\n\nLast automation result:\n$lastResult"
    }
}
