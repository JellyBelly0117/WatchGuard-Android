
package com.watchguard.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar

class BluetoothScheduleReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_SYNC_ON = "com.watchguard.app.SYNC_ON"
        const val ACTION_SYNC_OFF = "com.watchguard.app.SYNC_OFF"

        private const val PREFS = "watchguard_settings"
        private const val ENABLED = "bluetooth_automation_enabled"
        private const val SYNC_UNTIL = "sync_window_until"

        private val syncHours = listOf(0, 4, 8, 12, 16, 20)

        fun isEnabled(context: Context): Boolean {
            return context.getSharedPreferences(
                PREFS,
                Context.MODE_PRIVATE
            ).getBoolean(ENABLED, false)
        }

        fun setEnabled(context: Context, enabled: Boolean) {
            val settings = context.getSharedPreferences(
                PREFS,
                Context.MODE_PRIVATE
            )

            settings.edit()
                .putBoolean(ENABLED, enabled)
                .apply()

            if (enabled) {
                scheduleNext(context)
                BluetoothPolicy.applyPolicy(context)
            } else {
                cancel(context, ACTION_SYNC_ON)
                cancel(context, ACTION_SYNC_OFF)

                settings.edit()
                    .putLong(SYNC_UNTIL, 0L)
                    .apply()

                BluetoothPolicy.endOtp(context)
            }
        }

        fun scheduleNext(context: Context) {
            if (!isEnabled(context)) return

            val now = Calendar.getInstance()
            val next = Calendar.getInstance()

            next.set(Calendar.MINUTE, 0)
            next.set(Calendar.SECOND, 0)
            next.set(Calendar.MILLISECOND, 0)

            val nextHour = syncHours.firstOrNull {
                it > now.get(Calendar.HOUR_OF_DAY)
            }

            if (nextHour != null) {
                next.set(Calendar.HOUR_OF_DAY, nextHour)
            } else {
                next.add(Calendar.DAY_OF_YEAR, 1)
                next.set(Calendar.HOUR_OF_DAY, 0)
            }

            schedule(
                context,
                ACTION_SYNC_ON,
                next.timeInMillis
            )
        }

        private fun schedule(
            context: Context,
            action: String,
            time: Long
        ) {
            val intent = Intent(
                context,
                BluetoothScheduleReceiver::class.java
            ).setAction(action)

            val pending = PendingIntent.getBroadcast(
                context,
                if (action == ACTION_SYNC_ON) 100 else 101,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
            )

            val alarm = context.getSystemService(
                Context.ALARM_SERVICE
            ) as AlarmManager

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (alarm.canScheduleExactAlarms()) {
                    alarm.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        time,
                        pending
                    )
                } else {
                    alarm.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        time,
                        pending
                    )
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarm.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    time,
                    pending
                )
            } else {
                alarm.setExact(
                    AlarmManager.RTC_WAKEUP,
                    time,
                    pending
                )
            }
        }

        private fun cancel(
            context: Context,
            action: String
        ) {
            val intent = Intent(
                context,
                BluetoothScheduleReceiver::class.java
            ).setAction(action)

            val pending = PendingIntent.getBroadcast(
                context,
                if (action == ACTION_SYNC_ON) 100 else 101,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
            )

            val alarm = context.getSystemService(
                Context.ALARM_SERVICE
            ) as AlarmManager

            alarm.cancel(pending)
            pending.cancel()
        }
    }

    override fun onReceive(
        context: Context,
        intent: Intent
    ) {
        when (intent.action) {

            Intent.ACTION_BOOT_COMPLETED -> {
                if (!isEnabled(context)) return

                val settings = context.getSharedPreferences(
                    PREFS,
                    Context.MODE_PRIVATE
                )

                val syncUntil = settings.getLong(
                    SYNC_UNTIL,
                    0L
                )

                if (syncUntil > System.currentTimeMillis()) {
                    schedule(
                        context,
                        ACTION_SYNC_OFF,
                        syncUntil
                    )
                } else {
                    BluetoothPolicy.endSyncWindow(context)
                }

                scheduleNext(context)
                BluetoothPolicy.applyPolicy(context)
            }

            BluetoothPolicy.ACTION_OTP_TIMEOUT -> BluetoothPolicy.endOtp(context)

            MissedAlert.ACTION_CHECK -> MissedAlert.check(context)

            MissedAlert.ACTION_END -> MissedAlert.windowEnd(context)

            ACTION_SYNC_ON -> {
                if (!isEnabled(context)) return

                BluetoothPolicy.startSyncWindow(context)

                schedule(
                    context,
                    ACTION_SYNC_OFF,
                    System.currentTimeMillis() +
                        10 * 60 * 1000
                )

                scheduleNext(context)
            }

            ACTION_SYNC_OFF -> {
                if (!isEnabled(context)) return

                BluetoothPolicy.endSyncWindow(context)
            }
        }
    }
}
