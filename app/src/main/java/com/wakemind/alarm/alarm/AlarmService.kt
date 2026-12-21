package com.wakemind.alarm.alarm

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.wakemind.alarm.AlarmActivity
import com.wakemind.alarm.R
import com.wakemind.alarm.WakeMindApp
import com.wakemind.alarm.data.AppPreferences
import com.wakemind.alarm.sleep.SleepTracker

class AlarmService : Service() {

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioManager: AudioManager? = null
    private var previousVolume = -1
    private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        val prefs = AppPreferences(this)

        val shouldStop = intent?.action == ACTION_STOP ||
            (intent == null && !prefs.alarmRinging)

        if (shouldStop) {
            startForegroundCompat()
            stopAlarm()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        prefs.alarmRinging = true
        startForegroundCompat()

        if (!running) {
            running = true
            acquireWakeLock()
            SleepTracker(this).onAlarmStarted()
            startSound()
            startVibration()
            launchAlarmScreen()
        }

        return START_STICKY
    }

    private fun alarmScreenIntent(): Intent {
        return Intent(this, AlarmActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        )
    }

    private fun buildNotification(): Notification {

        val pending = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            alarmScreenIntent(),
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(
            this,
            WakeMindApp.CHANNEL_ALARM
        )
            .setSmallIcon(R.drawable.ic_sleep)
            .setContentTitle(getString(R.string.alarm_ringing))
            .setContentText("Нажмите, чтобы отключить будильник")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(pending)
            .setFullScreenIntent(pending, true)
            .build()
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun launchAlarmScreen() {
        try {
            startActivity(alarmScreenIntent())
        } catch (e: Exception) {
            // Если система запретила — откроется через fullScreenIntent
        }
    }

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "WakeMind:alarm"
            ).apply {
                acquire(60L * 60 * 1000)
            }
        } catch (e: Exception) {
            wakeLock = null
        }
    }

    private fun startSound() {

        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager = am

        try {
            previousVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(
                AudioManager.STREAM_ALARM,
                am.getStreamMaxVolume(AudioManager.STREAM_ALARM),
                0
            )
        } catch (e: Exception) {
            previousVolume = -1
        }

        val candidates = listOfNotNull(
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        )

        for (uri in candidates) {
            val created = createPlayer(uri)
            if (created != null) {
                player = created
                break
            }
        }
    }

    private fun createPlayer(uri: Uri): MediaPlayer? {

        val mediaPlayer = MediaPlayer()

        return try {
            mediaPlayer.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mediaPlayer.setDataSource(this, uri)
            mediaPlayer.isLooping = true
            mediaPlayer.setVolume(1f, 1f)
            mediaPlayer.prepare()
            mediaPlayer.start()
            mediaPlayer
        } catch (e: Exception) {
            try {
                mediaPlayer.release()
            } catch (ignored: Exception) {
            }
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun startVibration() {
        try {
            val v: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = getSystemService(
                    Context.VIBRATOR_MANAGER_SERVICE
                ) as VibratorManager
                manager.defaultVibrator
            } else {
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }

            vibrator = v

            if (!v.hasVibrator()) return

            val effect = VibrationEffect.createWaveform(
                longArrayOf(0, 700, 500),
                0
            )

            v.vibrate(
                effect,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
        } catch (e: Exception) {
            // вибрация необязательна
        }
    }

    private fun stopAlarm() {

        try {
            player?.stop()
        } catch (e: Exception) {
        }

        try {
            player?.release()
        } catch (e: Exception) {
        }

        player = null

        try {
            vibrator?.cancel()
        } catch (e: Exception) {
        }

        vibrator = null

        try {
            if (previousVolume >= 0) {
                audioManager?.setStreamVolume(
                    AudioManager.STREAM_ALARM,
                    previousVolume,
                    0
                )
            }
        } catch (e: Exception) {
        }

        previousVolume = -1

        try {
            val lock = wakeLock
            if (lock != null && lock.isHeld) {
                lock.release()
            }
        } catch (e: Exception) {
        }

        wakeLock = null
        running = false
    }

    override fun onDestroy() {
        stopAlarm()
        super.onDestroy()
    }

    companion object {

        const val ACTION_START = "com.wakemind.alarm.service.START"
        const val ACTION_STOP = "com.wakemind.alarm.service.STOP"
        const val NOTIFICATION_ID = 2001

        fun stop(context: Context) {
            val app = context.applicationContext
            AppPreferences(app).alarmRinging = false
            app.stopService(Intent(app, AlarmService::class.java))
        }
    }
}
