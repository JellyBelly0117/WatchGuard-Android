package com.watchguard.app

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Calendar

class MainActivity : Activity() {

    private val bg = Color.parseColor("#121330")
    private val card = Color.parseColor("#1C1E4A")
    private val navy = Color.parseColor("#2B2D6E")
    private val coral = Color.parseColor("#FF6B5A")
    private val soft = Color.parseColor("#A9ABD6")
    private val mint = Color.parseColor("#7FE3B5")

    private var inSettings = false
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            show()
            handler.postDelayed(this, 30_000)
        }
    }

    private val prefs by lazy { getSharedPreferences("watchguard_settings", MODE_PRIVATE) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun label(value: String, size: Float, color: Int = Color.WHITE) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
    }

    private fun LinearLayout.put(view: View, top: Int = 0, height: Int = -2) = addView(
        view,
        LinearLayout.LayoutParams(-1, height).apply { topMargin = dp(top) }
    )

    private fun row(title: String, action: () -> Unit) = label("$title  ›", 16f).apply {
        gravity = Gravity.CENTER_VERTICAL
        minHeight = dp(56)
        setPadding(dp(20), dp(12), dp(20), dp(12))
        background = shape(card, 16)
        setOnClickListener { action() }
    }

    /** Ring showing how long is left until the next 4-hour sync. */
    private inner class Dial(context: Context, private val on: Boolean) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = minOf(cx, cy) - dp(12)
            val box = RectF(cx - r, cy - r, cx + r, cy + r)

            val now = Calendar.getInstance()
            val gone = (now.get(Calendar.HOUR_OF_DAY) % 4) * 60 + now.get(Calendar.MINUTE)
            val left = 240 - gone
            val nextHour = (now.get(Calendar.HOUR_OF_DAY) / 4 * 4 + 4) % 24

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(12).toFloat()
            paint.strokeCap = Paint.Cap.ROUND
            paint.color = navy
            canvas.drawArc(box, 0f, 360f, false, paint)
            if (on) {
                paint.color = coral
                canvas.drawArc(box, -90f, 360f * left / 240, false, paint)
            }

            paint.style = Paint.Style.FILL
            paint.textAlign = Paint.Align.CENTER
            fun line(value: String, size: Int, color: Int, y: Int) {
                paint.textSize = dp(size).toFloat()
                paint.color = color
                canvas.drawText(value, cx, cy + dp(y), paint)
            }
            if (on) {
                line("Next sync in", 14, soft, -28)
                line(if (left >= 60) "${left / 60}h ${left % 60}m" else "${left}m", 40, Color.WHITE, 16)
                line("at %02d:00".format(nextHour), 14, soft, 46)
            } else {
                line("Nudge is off", 24, Color.WHITE, 8)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(BluetoothPolicy.CHANNEL, "OTP for watch", NotificationManager.IMPORTANCE_HIGH)
        )
        if (Build.VERSION.SDK_INT >= 31) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1001)
        }
    }

    override fun onResume() {
        super.onResume()
        tick.run()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tick)
    }

    @Deprecated("Back closes settings first")
    override fun onBackPressed() {
        if (inSettings) {
            inSettings = false
            show()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    private fun show() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(32))
        }
        if (inSettings) settingsScreen(page) else homeScreen(page)
        setContentView(ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
            addView(page)
        })
    }

    private fun homeScreen(page: LinearLayout) {
        val on = BluetoothScheduleReceiver.isEnabled(this)
        val connected = WatchGuardNotificationListener.isConnected

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(label("Nudge", 28f), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(label("⚙", 26f).apply {
            gravity = Gravity.CENTER
            contentDescription = "Settings"
            setOnClickListener {
                inSettings = true
                show()
            }
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        page.put(header)

        if (on) page.put(label(
            if (connected) "● Connected" else "● Notifications not connected",
            14f, if (connected) mint else coral
        ), 4)

        page.put(Dial(this, on), 16, dp(264))

        page.put(label(if (on) "Stop everything" else "Start Nudge", 16f, bg).apply {
            gravity = Gravity.CENTER
            background = shape(coral, 28)
            setOnClickListener { if (on) stopAll() else startAll() }
        }, 16, dp(56))
        page.put(label(
            if (on) "Stops reading notifications and controlling Bluetooth"
            else "Not reading notifications or controlling Bluetooth",
            13f, soft
        ).apply { gravity = Gravity.CENTER }, 8)

        page.put(label("Recent activity", 18f), 32)
        val log = prefs.getString("log", "").orEmpty().trim()
        if (log.isEmpty()) page.put(label("Nothing yet.", 14f, soft), 12)
        else log.lines().forEach {
            val parts = it.split("  ", limit = 2)
            val message = parts.last().replace(" requested, accepted=true", "")
            page.put(label(message, 15f), 14)
            if (parts.size == 2) page.put(label(parts[0], 12f, soft), 2)
        }
    }

    private fun settingsScreen(page: LinearLayout) {
        page.put(label("‹  Settings", 24f).apply {
            minHeight = dp(48)
            setOnClickListener {
                inSettings = false
                show()
            }
        })
        page.put(row("Notification access") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }, 20)
        page.put(row("Bluetooth") {
            startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        }, 8)
        if (Build.VERSION.SDK_INT >= 31) page.put(row("On-time timers") {
            startActivity(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))
            )
        }, 8)
    }

    private fun startAll() {
        if (!getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
            android.widget.Toast.makeText(this, "Allow notifications for Nudge first", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        prefs.edit().putBoolean("killed", false).apply()
        BluetoothScheduleReceiver.setEnabled(this, true)
        NotificationListenerService.requestRebind(ComponentName(this, WatchGuardNotificationListener::class.java))
        BluetoothPolicy.log(this, "Nudge started")
        show()
        handler.postDelayed({ show() }, 1500)
    }

    /** Kill switch: no notification reading, no timers, no Bluetooth control. */
    private fun stopAll() {
        prefs.edit().putBoolean("killed", true).apply()
        BluetoothScheduleReceiver.setEnabled(this, false)
        MissedAlert.seen(this)
        WatchGuardNotificationListener.instance?.requestUnbind()
        BluetoothPolicy.log(this, "Nudge stopped")
        show()
    }
}
