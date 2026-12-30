
package com.watchguard.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

object BluetoothUserPrompt {

    private const val PREFS = "watchguard_settings"
    private const val CHANNEL_ID = "watchguard_bluetooth_prompts"
    private const val NOTIFICATION_ID = 2101
    private const val LAST_PROMPTED_STATE = "last_prompted_bluetooth_state"

    fun showPrompt(
        context: Context,
        bluetoothShouldBeOn: Boolean
    ) {
        val appContext = context.applicationContext

        val prefs = appContext.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        )

        // Avoid repeating the same prompt.
        if (prefs.contains(LAST_PROMPTED_STATE)) {
            val previousState = prefs.getBoolean(
                LAST_PROMPTED_STATE,
                false
            )

            if (previousState == bluetoothShouldBeOn) {
                return
            }
        } else if (!bluetoothShouldBeOn) {
            // Don't show an unnecessary OFF prompt on first activation.
            prefs.edit()
                .putBoolean(LAST_PROMPTED_STATE, false)
                .apply()
            return
        }

        if (
            Build.VERSION.SDK_INT >= 33 &&
            appContext.checkSelfPermission(
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val manager = appContext.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Bluetooth reminders",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }

        val settingsIntent = Intent(
            Settings.ACTION_BLUETOOTH_SETTINGS
        )

        val pendingIntent = PendingIntent.getActivity(
            appContext,
            2102,
            settingsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (bluetoothShouldBeOn) {
            "WatchGuard: Bluetooth needed"
        } else {
            "WatchGuard: Bluetooth can be turned off"
        }

        val message = if (bluetoothShouldBeOn) {
            "Your sync window or an active OTP requires Bluetooth. " +
                "Open Bluetooth settings and switch it ON."
        } else {
            "No active sync window or OTP requires Bluetooth. " +
                "Open Bluetooth settings and switch it OFF if appropriate."
        }

        val notification = Notification.Builder(
            appContext,
            CHANNEL_ID
        )
            .setSmallIcon(
                android.R.drawable.stat_sys_data_bluetooth
            )
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(
                Notification.BigTextStyle().bigText(message)
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        try {
            manager.notify(NOTIFICATION_ID, notification)

            prefs.edit()
                .putBoolean(
                    LAST_PROMPTED_STATE,
                    bluetoothShouldBeOn
                )
                .apply()

        } catch (_: SecurityException) {
            // Notification permission or system policy blocked the prompt.
        }
    }

    fun resetPromptState(context: Context) {
        val appContext = context.applicationContext

        appContext.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        ).edit()
            .remove(LAST_PROMPTED_STATE)
            .apply()

        val manager = appContext.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager

        manager.cancel(NOTIFICATION_ID)
    }
}
