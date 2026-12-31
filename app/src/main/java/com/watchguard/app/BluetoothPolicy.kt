package com.watchguard.app

import android.annotation.SuppressLint
import android.app.*
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import java.text.SimpleDateFormat
import java.util.*

@SuppressLint("MissingPermission")
object BluetoothPolicy {
    const val ACTION_OTP_TIMEOUT = "com.watchguard.app.OTP_TIMEOUT"
    const val OTP_ID = 3001
    const val CHANNEL = "watchguard_otp"
    private const val TEN_MIN = 600_000L

    private fun prefs(c: Context) = c.getSharedPreferences("watchguard_settings", Context.MODE_PRIVATE)
    private fun now() = System.currentTimeMillis()

    fun startSyncWindow(c: Context) {
        prefs(c).edit().putLong("sync_window_until", now() + TEN_MIN).apply()
        applyPolicy(c)
    }

    fun endSyncWindow(c: Context) {
        prefs(c).edit().putLong("sync_window_until", 0L).apply()
        applyPolicy(c)
    }

    fun startOtp(c: Context, code: String) {
        val p = prefs(c)
        if (!p.getBoolean("bluetooth_automation_enabled", false)) return
        // Ignore re-posts of the same code
        if (code == p.getString("last_otp", null) && now() < p.getLong("last_otp_at", 0) + TEN_MIN) return
        p.edit().putString("last_otp", code).putLong("last_otp_at", now())
            .putString("otp", code).putLong("otp_until", now() + TEN_MIN).apply()

        val alarm = c.getSystemService(AlarmManager::class.java)
        if (android.os.Build.VERSION.SDK_INT < 31 || alarm.canScheduleExactAlarms())
            alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, now() + TEN_MIN, timeout(c))
        else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, now() + TEN_MIN, timeout(c))

        val alreadyOn = c.getSystemService(BluetoothManager::class.java).adapter?.isEnabled == true
        applyPolicy(c)
        if (alreadyOn) postOtp(c) // otherwise posted when the watch connects
    }

    fun postOtp(c: Context) {
        val p = prefs(c)
        val code = p.getString("otp", null) ?: return
        if (p.getLong("otp_until", 0) < now()) return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "OTP for watch", NotificationManager.IMPORTANCE_HIGH))
        nm.notify(OTP_ID, Notification.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("OTP $code").setContentText(code).setAutoCancel(true).build())
        log(c, "OTP sent to watch")
    }

    fun endOtp(c: Context) {
        prefs(c).edit().remove("otp").remove("otp_until").apply()
        c.getSystemService(AlarmManager::class.java).cancel(timeout(c))
        c.getSystemService(NotificationManager::class.java).cancel(OTP_ID)
        applyPolicy(c)
    }

    fun applyPolicy(c: Context) {
        val p = prefs(c)
        val want = p.getBoolean("bluetooth_automation_enabled", false) &&
            (p.getLong("sync_window_until", 0) > now() || p.getLong("otp_until", 0) > now() ||
                p.getLong("missed_until", 0) > now())
        try {
            val bt = c.getSystemService(BluetoothManager::class.java).adapter ?: return
            if (want && !bt.isEnabled) {
                val ok = bt.enable()
                if (ok) p.edit().putBoolean("turned_on_by_us", true).apply()
                log(c, "Bluetooth ON requested, accepted=$ok")
            } else if (!want && p.getBoolean("turned_on_by_us", false)) {
                if (earbudsConnected(c)) log(c, "Left Bluetooth on: earbuds connected")
                else {
                    val ok = bt.disable()
                    if (ok || !bt.isEnabled) p.edit().putBoolean("turned_on_by_us", false).apply()
                    log(c, "Bluetooth OFF requested, accepted=$ok")
                }
            }
        } catch (e: SecurityException) {
            log(c, "Allow the Nearby devices permission")
        }
    }

    fun log(c: Context, message: String) {
        val time = SimpleDateFormat("dd MMM HH:mm", Locale.US).format(Date())
        val all = "$time  $message\n" + prefs(c).getString("log", "")
        prefs(c).edit().putString("log", all.lines().take(8).joinToString("\n")).apply()
    }

    private fun earbudsConnected(c: Context) =
        c.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            (it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET) &&
                !it.productName.contains("watch", true)
        }

    private fun timeout(c: Context) = PendingIntent.getBroadcast(
        c, 102, Intent(c, BluetoothScheduleReceiver::class.java).setAction(ACTION_OTP_TIMEOUT),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}
