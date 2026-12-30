
package com.watchguard.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private lateinit var automationText: TextView
    private lateinit var notificationText: TextView
    private lateinit var resultText: TextView

    companion object {
        private const val PERMISSION_REQUEST = 1001
    }

    private val prefs by lazy {
        getSharedPreferences(
            "watchguard_settings",
            MODE_PRIVATE
        )
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun createText(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) {
                setTypeface(null, Typeface.BOLD)
            }
        }
    }

    private fun createCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(18).toFloat()
            }
            elevation = dp(2).toFloat()
        }
    }

    private fun addButton(
        parent: LinearLayout,
        label: String,
        action: () -> Unit
    ) {
        val button = Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 15f
            setOnClickListener { action() }
        }

        parent.addView(
            button,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(52)
            ).apply {
                topMargin = dp(8)
            }
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.rgb(245, 247, 250)
        window.navigationBarColor = Color.rgb(245, 247, 250)
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(245, 247, 250))
        }

        val scrollView = ScrollView(this)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(28))
        }

        val heading = createText(
            "WatchGuard",
            29f,
            Color.rgb(25, 35, 55),
            true
        )

        val subtitle = createText(
            "Your personal smartwatch companion",
            14f,
            Color.rgb(105, 115, 130)
        )

        content.addView(heading)
        content.addView(subtitle)

        val statusCard = createCard()
        statusCard.addView(
            createText(
                "SYSTEM STATUS",
                12f,
                Color.rgb(100, 115, 140),
                true
            )
        )

        statusText = createText(
            "Loading status...",
            15f,
            Color.rgb(40, 50, 65)
        ).apply {
            setPadding(0, dp(12), 0, 0)
        }

        statusCard.addView(statusText)

        content.addView(
            statusCard,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(24)
            }
        )

        val automationCard = createCard()

        automationCard.addView(
            createText(
                "BLUETOOTH REMINDERS",
                12f,
                Color.rgb(100, 115, 140),
                true
            )
        )

        automationText = createText(
            "Loading...",
            20f,
            Color.rgb(35, 45, 65),
            true
        ).apply {
            setPadding(0, dp(10), 0, dp(4))
        }

        automationCard.addView(automationText)

        automationCard.addView(
            createText(
                "WatchGuard will notify you when Bluetooth " +
                    "should be switched on or off. It will not " +
                    "change Bluetooth automatically.",
                14f,
                Color.rgb(105, 115, 130)
            )
        )

        addButton(automationCard, "Enable reminders") {
            if (!hasNotificationPermission()) {
                resultText.text =
                    "Please grant notification permission first."
                requestRequiredPermissions()
                return@addButton
            }

            BluetoothScheduleReceiver.setEnabled(this, true)
            resultText.text = "Bluetooth reminders enabled."
            refreshStatus()
        }

        addButton(automationCard, "Disable reminders") {
            BluetoothScheduleReceiver.setEnabled(this, false)
            resultText.text = "Bluetooth reminders disabled."
            refreshStatus()
        }

        content.addView(
            automationCard,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(16)
            }
        )

        val monitoringCard = createCard()

        monitoringCard.addView(
            createText(
                "NOTIFICATION MONITORING",
                12f,
                Color.rgb(100, 115, 140),
                true
            )
        )

        notificationText = createText(
            "Loading notification information...",
            15f,
            Color.rgb(40, 50, 65)
        ).apply {
            setPadding(0, dp(12), 0, 0)
        }

        monitoringCard.addView(notificationText)

        addButton(monitoringCard, "Enable notification access") {
            startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            )
        }

        content.addView(
            monitoringCard,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(16)
            }
        )

        val settingsCard = createCard()

        settingsCard.addView(
            createText(
                "SETTINGS",
                12f,
                Color.rgb(100, 115, 140),
                true
            )
        )

        addButton(settingsCard, "Open Bluetooth settings") {
            startActivity(
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            )
        }

        addButton(settingsCard, "Exact alarm permissions") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val intent = Intent(
                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM
                )
                intent.data = android.net.Uri.parse(
                    "package:$packageName"
                )
                startActivity(intent)
            } else {
                resultText.text =
                    "Exact alarm permission is not required on this version."
            }
        }

        addButton(settingsCard, "Refresh status") {
            refreshStatus()
        }

        content.addView(
            settingsCard,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(16)
            }
        )

        val emergencyCard = createCard()

        emergencyCard.addView(
            createText(
                "EMERGENCY STOP",
                12f,
                Color.rgb(190, 55, 55),
                true
            )
        )

        addButton(emergencyCard, "STOP ALL REMINDERS") {
            BluetoothScheduleReceiver.setEnabled(this, false)

            resultText.text =
                "All scheduled WatchGuard reminders have been stopped. " +
                    "Check Bluetooth manually."

            refreshStatus()
        }

        content.addView(
            emergencyCard,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(16)
            }
        )

        val resultCard = createCard()

        resultCard.addView(
            createText(
                "LATEST MESSAGE",
                12f,
                Color.rgb(100, 115, 140),
                true
            )
        )

        resultText = createText(
            "Ready.",
            14f,
            Color.rgb(55, 65, 80)
        ).apply {
            setPadding(0, dp(10), 0, 0)
        }

        resultCard.addView(resultText)

        content.addView(
            resultCard,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(16)
            }
        )

        scrollView.addView(content)
        root.addView(
            scrollView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        setContentView(root)

        requestRequiredPermissions()
        refreshStatus()
    }

    private fun hasNotificationPermission(): Boolean {
        return Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestRequiredPermissions() {
        val permissions = mutableListOf<String>()

        if (
            Build.VERSION.SDK_INT >= 33 &&
            !hasNotificationPermission()
        ) {
            permissions.add(
                Manifest.permission.POST_NOTIFICATIONS
            )
        }

        if (permissions.isNotEmpty()) {
            requestPermissions(
                permissions.toTypedArray(),
                PERMISSION_REQUEST
            )
        }
    }

    override fun onResume() {
        super.onResume()

        if (::statusText.isInitialized) {
            refreshStatus()
        }
    }

    private fun refreshStatus() {
        val count =
            WatchGuardNotificationListener.activeNotificationCount

        val otpCount =
            WatchGuardNotificationListener.possibleOtpCount

        val enabled =
            BluetoothScheduleReceiver.isEnabled(this)

        val connected =
            WatchGuardNotificationListener.isConnected

        statusText.text =
            "Application: Ready\n" +
                "Notification monitoring: " +
                if (connected) "Connected" else "Not connected"

        automationText.text =
            if (enabled) "Reminders enabled" else "Reminders disabled"

        notificationText.text =
            "Active notifications: $count\n" +
                "Possible OTP notifications: $otpCount"

        if (!::resultText.isInitialized) return
    }
}
