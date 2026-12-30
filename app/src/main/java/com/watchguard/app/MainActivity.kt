package com.watchguard.app

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 48)
        }
        fun line(value: String, size: Float = 18f) {
            layout.addView(TextView(this).apply {
                text = value
                textSize = size
                setPadding(0, 0, 0, 24)
            })
        }
        line("WatchGuard", 30f)
        line("Connect prototype · build 0.1")
        line("This is a starter shell only.")
        line("Bluetooth scheduling, OTP notification tracking, sleep detection and Finance integrations are not yet implemented.")
        line("Android restricts ordinary apps from silently enabling or disabling Bluetooth on modern Android versions.")
        setContentView(layout)
    }
}
