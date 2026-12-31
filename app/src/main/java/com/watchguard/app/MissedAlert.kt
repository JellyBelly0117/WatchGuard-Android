package com.watchguard.app

import android.annotation.SuppressLint
import android.app.*
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification

object MissedAlert {
    const val ACTION_CHECK = "com.watchguard.app.MISSED_CHECK"
    const val ACTION_END = "com.watchguard.app.MISSED_END"
    const val ID = 3002
    private const val MIN = 60_000L

    private val apps = mapOf(
        "com.whatsapp" to "WhatsApp", "com.whatsapp.w4b" to "WhatsApp Business",
        "com.instagram.android" to "Instagram",
        "com.google.android.apps.messaging" to "SMS", "com.android.mms" to "SMS"
    )
    private val dialers = setOf("com.google.android.dialer", "com.android.server.telecom", "com.android.phone", "com.android.incallui", "com.android.contacts")

    private fun prefs(c: Context) = c.getSharedPreferences("watchguard_settings", Context.MODE_PRIVATE)
    private fun now() = System.currentTimeMillis()

    fun inUse(c: Context) = c.getSystemService(PowerManager::class.java).isInteractive &&
        !c.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun label(sbn: StatusBarNotification): String? {
        val n = sbn.notification
        if (sbn.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        if (n.category == "missed_call" || (sbn.packageName in dialers && n.category != Notification.CATEGORY_CALL)) return "Calls"
        return apps[sbn.packageName]
    }

    fun onPosted(c: Context, sbn: StatusBarNotification, text: String) {
        val p = prefs(c)
        if (!p.getBoolean("bluetooth_automation_enabled", false) || inUse(c) || label(sbn) == null) return
        if (WatchGuardNotificationListener.findOtp(text) != null) return // OTP flow handles it
        p.edit().putStringSet("missed_keys", p.getStringSet("missed_keys", emptySet()).orEmpty() + sbn.key).apply()
        val test = text.contains("watchtest", true)
        val due = now() + if (test) 2 * MIN else 10 * MIN
        val pending = p.getLong("missed_due", 0)
        if (pending > now() && pending <= due) return // keep the earlier timer
        p.edit().putLong("missed_due", due).putInt("missed_tries", 0).apply()
        alarm(c, ACTION_CHECK, due)
        BluetoothPolicy.log(c, "Missed timer set for " + if (test) "2 min" else "10 min")
    }

    fun check(c: Context) {
        if (!prefs(c).getBoolean("bluetooth_automation_enabled", false) || inUse(c)) return
        val active = try { WatchGuardNotificationListener.instance?.activeNotifications } catch (e: Exception) { null } ?: return
        if (prefs(c).getLong("otp_until", 0) > now()) { // an OTP is in progress: go after it
            val later = now() + 2 * MIN
            prefs(c).edit().putLong("missed_due", later).apply()
            alarm(c, ACTION_CHECK, later)
            return
        }
        val summary = active.filter { !isOtp(it) || it.key in prefs(c).getStringSet("missed_keys", emptySet()).orEmpty() }.mapNotNull { label(it) }.groupingBy { it }.eachCount()
            .entries.joinToString(", ") { "${it.key} (${it.value})" }
        if (summary.isEmpty()) {
            BluetoothPolicy.log(c, "Missed check: nothing left to report")
            return
        }
        val on = c.getSystemService(BluetoothManager::class.java).adapter?.isEnabled == true
        prefs(c).edit().putString("missed_text", summary).putBoolean("missed_sent", false)
            .putLong("missed_until", now() + 3 * MIN).apply()
        alarm(c, ACTION_END, now() + 3 * MIN)
        BluetoothPolicy.applyPolicy(c)
        // Send only once the watch is connected. If that cannot be read, keep the old behaviour.
        if (watchConnected(c) == null && on) post(c) else waitForWatch(c, 11)
    }

    private fun isOtp(sbn: StatusBarNotification): Boolean {
        val e = sbn.notification.extras
        val text = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT)
            .joinToString(" ") { e.getCharSequence(it)?.toString() ?: "" }
        return WatchGuardNotificationListener.findOtp(text) != null
    }

    @SuppressLint("MissingPermission")
    private fun watchConnected(c: Context): Boolean? = try {
        c.getSystemService(BluetoothManager::class.java).adapter?.bondedDevices
            ?.filter { it.name?.contains("watch", true) == true }
            ?.any { it.javaClass.getMethod("isConnected").invoke(it) as Boolean }
    } catch (e: Exception) { null }

    /** Checks every 15 seconds, in case the "watch connected" event is missed. */
    private fun waitForWatch(c: Context, left: Int) {
        Handler(Looper.getMainLooper()).postDelayed({
            val p = prefs(c)
            if (p.getLong("missed_until", 0) < now() || p.getBoolean("missed_sent", false)) return@postDelayed
            if (watchConnected(c) == true) post(c) else if (left > 0) waitForWatch(c, left - 1)
        }, 15_000)
    }

    fun post(c: Context) {
        val p = prefs(c)
        if (p.getLong("missed_until", 0) < now() || p.getBoolean("missed_sent", false)) return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(BluetoothPolicy.CHANNEL, "OTP for watch", NotificationManager.IMPORTANCE_HIGH))
        nm.notify(ID, Notification.Builder(c, BluetoothPolicy.CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("You missed").setContentText(p.getString("missed_text", ""))
            .setAutoCancel(true).build())
        p.edit().putBoolean("missed_sent", true).apply()
        BluetoothPolicy.log(c, "Missed summary sent")
    }

    /** Three minutes are up: switch off, and retry later if the watch never connected. */
    fun windowEnd(c: Context) {
        val p = prefs(c)
        val sent = p.getBoolean("missed_sent", false)
        finish(c)
        val tries = p.getInt("missed_tries", 0)
        // Retry until unlocked. A newer message may have set its own timer: keep that one.
        if (!sent && p.getLong("missed_due", 0) <= now()) {
            val mins = if (tries < 10) 5 else 30
            val due = now() + mins * MIN
            p.edit().putLong("missed_due", due).putInt("missed_tries", tries + 1).apply()
            alarm(c, ACTION_CHECK, due)
            BluetoothPolicy.log(c, "Watch not connected, retrying in $mins min")
        }
    }

    fun finish(c: Context) {
        prefs(c).edit().putLong("missed_until", 0).apply()
        BluetoothPolicy.applyPolicy(c)
    }

    /** Phone unlocked: nothing is missed any more. */
    fun seen(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java)
        am.cancel(intent(c, ACTION_CHECK))
        am.cancel(intent(c, ACTION_END))
        prefs(c).edit().putLong("missed_due", 0).remove("missed_keys").apply()
        c.getSystemService(NotificationManager::class.java).cancel(ID)
        finish(c)
    }

    private fun intent(c: Context, action: String) = PendingIntent.getBroadcast(
        c, if (action == ACTION_CHECK) 103 else 104,
        Intent(c, BluetoothScheduleReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun alarm(c: Context, action: String, at: Long) {
        val am = c.getSystemService(AlarmManager::class.java)
        if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms())
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(c, action))
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(c, action))
    }
}
