package com.example.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import java.util.Calendar
import java.util.TimeZone

object WeeklyStockReminderManager {
    private const val PREFS_NAME = "markhor_reminder_prefs"
    private const val KEY_REMINDER_ENABLED = "monday_9am_enabled"

    const val CHANNEL_ID = "weekly_stock_check_reminder"
    const val CHANNEL_NAME = "Weekly Stock Check Reminder"
    const val NOTIFICATION_ID = 9001
    private const val ALARM_REQUEST_CODE = 9101
    private const val TAP_REQUEST_CODE = 9102

    const val ACTION_WEEKLY_STOCK_REMINDER = "com.example.ACTION_WEEKLY_STOCK_REMINDER"
    const val ACTION_OPEN_STOCK_COUNT = "com.example.ACTION_OPEN_STOCK_COUNT"
    const val EXTRA_START_DESTINATION = "extra_start_destination"
    const val DESTINATION_STOCK_COUNT = "STOCK_COUNT"

    const val NOTIFICATION_TITLE = "Weekly Stock Check Reminder — Markhor ERP"
    const val NOTIFICATION_BODY =
        "Monday 9:00 AM Audit: Please check your Class A priority items, verify warehouse closing balances, and inspect expiring chemical batches."

    private val VIBRATION_PATTERN = longArrayOf(0L, 350L, 180L, 350L)

    fun isReminderEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_REMINDER_ENABLED, true)
    }

    fun setReminderEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_REMINDER_ENABLED, enabled)
            .apply()
        if (enabled) {
            createNotificationChannel(appContext)
            scheduleNextWeeklyReminder(appContext)
        } else {
            cancelWeeklyReminder(appContext)
        }
    }

    fun ensureScheduledIfEnabled(context: Context) {
        val appContext = context.applicationContext
        createNotificationChannel(appContext)
        if (isReminderEnabled(appContext)) {
            scheduleNextWeeklyReminder(appContext)
        } else {
            cancelWeeklyReminder(appContext)
        }
    }

    fun computeNextMondayNineAmMillis(
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Long {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
        val daysUntilMonday = (Calendar.MONDAY - dayOfWeek + 7) % 7
        cal.add(Calendar.DAY_OF_YEAR, daysUntilMonday)
        if (cal.timeInMillis <= nowMillis) {
            cal.add(Calendar.DAY_OF_YEAR, 7)
        }
        return cal.timeInMillis
    }

    fun scheduleNextWeeklyReminder(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val triggerAtMillis = computeNextMondayNineAmMillis()
        val pendingIntent = buildAlarmPendingIntent(appContext)
        alarmManager.cancel(pendingIntent)
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAtMillis,
            pendingIntent,
        )
    }

    fun cancelWeeklyReminder(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        alarmManager.cancel(buildAlarmPendingIntent(appContext))
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context.applicationContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val appContext = context.applicationContext
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val soundUri = resolveReminderSoundUri()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Recurring Monday 9:00 AM stock audit reminder with alert sound and vibration."
            enableVibration(true)
            vibrationPattern = VIBRATION_PATTERN
            enableLights(true)
            setSound(soundUri, audioAttributes)
        }
        manager.createNotificationChannel(channel)
    }

    fun showWeeklyStockCheckNotification(context: Context): Boolean {
        val appContext = context.applicationContext
        createNotificationChannel(appContext)
        if (!hasNotificationPermission(appContext)) return false

        val tapIntent = Intent(appContext, MainActivity::class.java).apply {
            action = ACTION_OPEN_STOCK_COUNT
            putExtra(EXTRA_START_DESTINATION, DESTINATION_STOCK_COUNT)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val tapPendingIntent = PendingIntent.getActivity(
            appContext,
            TAP_REQUEST_CODE,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val soundUri = resolveReminderSoundUri()
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_stock)
            .setContentTitle(NOTIFICATION_TITLE)
            .setContentText(NOTIFICATION_BODY)
            .setStyle(NotificationCompat.BigTextStyle().bigText(NOTIFICATION_BODY))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setSound(soundUri)
            .setVibrate(VIBRATION_PATTERN)
            .setDefaults(NotificationCompat.DEFAULT_LIGHTS or NotificationCompat.DEFAULT_VIBRATE)
            .setContentIntent(tapPendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun resolveReminderSoundUri() =
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

    private fun buildAlarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, WeeklyReminderAlarmReceiver::class.java).apply {
            action = ACTION_WEEKLY_STOCK_REMINDER
            setPackage(context.packageName)
        }
        return PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
