package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Non-exported internal alarm receiver dedicated to firing the scheduled
 * Monday 9:00 AM stock audit reminder.
 */
class WeeklyReminderAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        val appContext = context?.applicationContext ?: return
        if (intent?.action != WeeklyStockReminderManager.ACTION_WEEKLY_STOCK_REMINDER) return
        if (WeeklyStockReminderManager.isReminderEnabled(appContext)) {
            WeeklyStockReminderManager.showWeeklyStockCheckNotification(appContext)
            WeeklyStockReminderManager.scheduleNextWeeklyReminder(appContext)
        } else {
            WeeklyStockReminderManager.cancelWeeklyReminder(appContext)
        }
    }
}
