package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class WeeklyStockReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        val appContext = context?.applicationContext ?: return
        val action = intent?.action ?: return

        when (action) {
            WeeklyStockReminderManager.ACTION_WEEKLY_STOCK_REMINDER -> {
                if (WeeklyStockReminderManager.isReminderEnabled(appContext)) {
                    WeeklyStockReminderManager.showWeeklyStockCheckNotification(appContext)
                    WeeklyStockReminderManager.scheduleNextWeeklyReminder(appContext)
                } else {
                    WeeklyStockReminderManager.cancelWeeklyReminder(appContext)
                }
            }

            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            -> {
                WeeklyStockReminderManager.ensureScheduledIfEnabled(appContext)
            }
        }
    }
}
