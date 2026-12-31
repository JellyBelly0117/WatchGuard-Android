package com.watchguard.app

import android.app.KeyguardManager
import android.app.Notification
import android.bluetooth.BluetoothDevice
import android.content.*
import android.os.*
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlin.math.abs

class WatchGuardNotificationListener : NotificationListenerService() {

    companion object {
        @Volatile var isConnected = false
        @Volatile var instance: WatchGuardNotificationListener? = null
        @Volatile var activeNotificationCount = 0
        @Volatile var possibleOtpCount = 0

        private val keyword = Regex(
            """\b(otp|one[- ]time|verification|verify|(security|login|authentication) code|code is|passcode is|is your [\w ]{0,20}code)\b""",
            RegexOption.IGNORE_CASE
        )
        private val number = Regex("""(?<![\w.,])(\d{3}[ -]\d{3}|\d{4,8})(?!\w|[.,]\d)""")
        private val money = Regex("""(\brs|\binr|₹)\W*$""", RegexOption.IGNORE_CASE)

        fun findOtp(text: String): String? {
            val key = keyword.find(text) ?: return null
            return number.findAll(text)
                .filterNot { money.containsMatchIn(text.substring(0, it.range.first)) }
                .minByOrNull { abs(it.range.first - key.range.first) }
                ?.value?.filter(Char::isDigit)
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var registered = false

    private val watchReceiver = object : BroadcastReceiver() {
        @Suppress("DEPRECATION")
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) {
                MissedAlert.seen(applicationContext)
                // Phone unlocked: the OTP is no longer needed on the watch
                val settings = getSharedPreferences("watchguard_settings", Context.MODE_PRIVATE)
                if (settings.getLong("otp_until", 0) > System.currentTimeMillis()) {
                    BluetoothPolicy.log(applicationContext, "Unlocked: OTP cancelled")
                    BluetoothPolicy.endOtp(applicationContext)
                }
                return
            }
            if (intent.action == BluetoothDevice.ACTION_ACL_DISCONNECTED) {
                // After audio devices (earbuds, speaker, car) disconnect, switch off even if
                // the user turned Bluetooth on. Sync and OTP windows still keep it on.
                @Suppress("DEPRECATION")
                val gone = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                val audio = try {
                    gone?.bluetoothClass?.majorDeviceClass == android.bluetooth.BluetoothClass.Device.Major.AUDIO_VIDEO &&
                        gone.name?.contains("watch", true) != true
                } catch (e: SecurityException) { false }
                handler.postDelayed({
                    val bt = getSystemService(android.bluetooth.BluetoothManager::class.java).adapter
                    if (bt?.isEnabled == true) {
                        val prefs = getSharedPreferences("watchguard_settings", Context.MODE_PRIVATE)
                        if (audio && prefs.getBoolean("bluetooth_automation_enabled", false)) {
                            prefs.edit().putBoolean("turned_on_by_us", true).apply()
                        }
                        BluetoothPolicy.applyPolicy(applicationContext)
                    }
                }, 5000)
                return
            }
            try {
                val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                if (device?.name?.contains("watch", true) == true) {
                    // Give Mi Fitness a moment to reconnect
                    handler.postDelayed({
                        BluetoothPolicy.postOtp(applicationContext)
                        MissedAlert.post(applicationContext)
                    }, 5000)
                }
            } catch (e: SecurityException) {
                BluetoothPolicy.log(context, "Allow the Nearby devices permission")
            }
        }
    }

    private fun killed() = getSharedPreferences("watchguard_settings", Context.MODE_PRIVATE).getBoolean("killed", false)

    override fun onListenerConnected() {
        if (killed()) { requestUnbind(); return }
        isConnected = true
        instance = this
        if (!registered) {
            val filter = IntentFilter(BluetoothDevice.ACTION_ACL_CONNECTED)
            filter.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            filter.addAction(Intent.ACTION_USER_PRESENT)
            registerReceiver(watchReceiver, filter)
            registered = true
        }
        count()
    }

    override fun onListenerDisconnected() {
        isConnected = false
        instance = null
        if (registered) unregisterReceiver(watchReceiver)
        registered = false
        if (!killed()) requestRebind(ComponentName(this, javaClass))
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (killed()) return
        count()
        if (sbn.packageName == packageName) return
        val text = textOf(sbn)
        MissedAlert.onPosted(applicationContext, sbn, text)
        if (text.contains("Sensitive notification content hidden", true)) {
            BluetoothPolicy.log(this, "Android hid a message: run the adb command")
            return
        }
        val code = findOtp(text) ?: return
        val inUse = getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked
        if (!inUse) BluetoothPolicy.startOtp(applicationContext, code)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        count()
        // Dismissed on the watch or phone
        if (sbn.packageName == packageName && sbn.id == MissedAlert.ID) MissedAlert.finish(applicationContext)
        if (sbn.packageName == packageName && sbn.id == BluetoothPolicy.OTP_ID) {
            BluetoothPolicy.endOtp(applicationContext)
        }
    }

    private fun textOf(sbn: StatusBarNotification): String {
        val e = sbn.notification.extras
        return listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT)
            .joinToString(" ") { e.getCharSequence(it)?.toString() ?: "" }
    }

    private fun count() {
        try {
            val all = activeNotifications ?: return
            activeNotificationCount = all.size
            possibleOtpCount = all.count { it.packageName != packageName && findOtp(textOf(it)) != null }
        } catch (e: Exception) {
            BluetoothPolicy.log(this, "Listener error: ${e.javaClass.simpleName}")
        }
    }
}
