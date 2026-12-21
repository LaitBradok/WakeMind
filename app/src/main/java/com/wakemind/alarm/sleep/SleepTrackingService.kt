package com.wakemind.alarm.sleep

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.wakemind.alarm.MainActivity
import com.wakemind.alarm.R
import com.wakemind.alarm.WakeMindApp
import com.wakemind.alarm.data.AppPreferences

class SleepTrackingService : Service() {

    private lateinit var tracker: SleepTracker
    private val handler = Handler(Looper.getMainLooper())
    private var receiverRegistered = false

    private val timeoutRunnable = Runnable {
        tracker.onScreenTimeout()
    }

    private val screenReceiver = object : BroadcastReceiver() {

        override fun onReceive(context: Context, intent: Intent) {

            when (intent.action) {

                Intent.ACTION_SCREEN_OFF -> {
                    handler.removeCallbacks(timeoutRunnable)
                    tracker.onScreenOff()
                }

                Intent.ACTION_SCREEN_ON -> {
                    tracker.onScreenOn()
                    handler.removeCallbacks(timeoutRunnable)
                    handler.postDelayed(
                        timeoutRunnable,
                        SleepTracker.SHORT_SCREEN_CHECK + 1000L
                    )
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()

        tracker = SleepTracker(this)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }

        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        receiverRegistered = true

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager

        if (pm.isInteractive) {
            tracker.onScreenOn()
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        startForegroundCompat()

        if (!AppPreferences(this).trackerEnabled) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        return START_STICKY
    }

    private fun buildNotification(): Notification {

        val pending = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(
            this,
            WakeMindApp.CHANNEL_TRACKING
        )
            .setSmallIcon(R.drawable.ic_sleep)
            .setContentTitle(getString(R.string.tracker_active))
            .setContentText(getString(R.string.tracker_description))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pending)
            .build()
    }

    private fun startForegroundCompat() {

        val notification = buildNotification()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {

        handler.removeCallbacks(timeoutRunnable)

        if (receiverRegistered) {
            try {
                unregisterReceiver(screenReceiver)
            } catch (e: Exception) {
            }
            receiverRegistered = false
        }

        super.onDestroy()
    }

    companion object {

        const val NOTIFICATION_ID = 3001

        fun start(context: Context) {
            val app = context.applicationContext
            ContextCompat.startForegroundService(
                app,
                Intent(app, SleepTrackingService::class.java)
            )
        }

        fun stop(context: Context) {
            val app = context.applicationContext
            app.stopService(
                Intent(app, SleepTrackingService::class.java)
            )
        }
    }
}
