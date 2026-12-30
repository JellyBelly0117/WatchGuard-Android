package com.watchguard.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.app.AlarmManager
import android.app.PendingIntent
import android.os.Build
import java.util.Calendar

class BluetoothScheduleReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_SYNC_ON =
            "com.watchguard.app.SYNC_ON"

        const val ACTION_SYNC_OFF =
            "com.watchguard.app.SYNC_OFF"

        private val syncHours = listOf(0, 4, 8, 12, 16, 20)

        fun scheduleNext(context: Context) {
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

            schedule(context, ACTION_SYNC_ON, next.timeInMillis)
        }

        fun schedule(
            context: Context,
            action: String,
            time: Long
        ) {
            val intent = Intent(context, BluetoothScheduleReceiver::class.java)
                .setAction(action)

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

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarm.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    time,
                    pending
                )
            } else {
                alarm.set(
                    AlarmManager.RTC_WAKEUP,
                    time,
                    pending
                )
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {

            ACTION_SYNC_ON -> {
                WatchGuardAccessibilityService.instance
                    ?.requestBluetoothState(true)

                schedule(
                    context,
                    ACTION_SYNC_OFF,
                    System.currentTimeMillis() + 10 * 60 * 1000
                )

                scheduleNext(context)
            }

            ACTION_SYNC_OFF -> {
                if (
                    WatchGuardNotificationListener.possibleOtpCount == 0
                ) {
                    WatchGuardAccessibilityService.instance
                        ?.requestBluetoothState(false)
                }
            }

            Intent.ACTION_BOOT_COMPLETED -> {
                scheduleNext(context)
            }
        }
    }
}
