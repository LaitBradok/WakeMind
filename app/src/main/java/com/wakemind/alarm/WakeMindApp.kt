package com.wakemind.alarm

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager

class WakeMindApp : Application() {

    override fun onCreate() {
        super.onCreate()
        createChannels()
    }

    private fun createChannels() {
        val manager = getSystemService(NotificationManager::class.java)

        val alarmChannel = NotificationChannel(
            CHANNEL_ALARM,
            getString(R.string.channel_alarm),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Срабатывание будильника"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val trackingChannel = NotificationChannel(
            CHANNEL_TRACKING,
            getString(R.string.channel_tracking),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Автоматический трекер сна работает в фоне"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }

        manager.createNotificationChannel(alarmChannel)
        manager.createNotificationChannel(trackingChannel)
    }

    companion object {
        const val CHANNEL_ALARM = "wakemind_alarm"
        const val CHANNEL_TRACKING = "wakemind_tracking"
    }
}
