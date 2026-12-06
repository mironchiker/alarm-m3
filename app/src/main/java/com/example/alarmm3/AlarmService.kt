package com.example.alarmm3

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings as SystemSettings
import android.widget.Toast
import androidx.core.app.NotificationCompat

/**
 * Foreground-сервис: держит звонок живым, даже если приложение закрыто.
 *  - Разрешение «поверх других приложений» + режим «Всегда поверх»: экран звонка открывается сразу поверх всего.
 *  - Экран заблокирован или выключен: полноэкранное уведомление.
 *  - Иначе: только уведомление (heads-up) со звуком.
 */
class AlarmService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val autoStop = Runnable { stopRinging() }
    private var alarmId = -1
    private var label = "Будильник"

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Звонок будильника", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null) // звук проигрывает AlarmPlayer
                enableVibration(false)
            }
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getIntExtra(EXTRA_ID, -1) ?: -1
        val lbl = intent?.getStringExtra(EXTRA_LABEL) ?: label
        val s = AppSettingsStore.load(this)
        when (intent?.action) {
            ACTION_STOP -> stopRinging()
            ACTION_SNOOZE -> {
                val minutes = intent.getIntExtra(EXTRA_MINUTES, s.snoozeMin)
                AlarmScheduler.snooze(this, id, lbl, minutes)
                stopRinging()
            }
            else -> {
                alarmId = id
                label = lbl
                val overlayOk = SystemSettings.canDrawOverlays(this)
                val locked = isLockedOrScreenOff()
                val showScreen = overlayOk && s.alwaysOverlay

                startAsForeground(buildNotification(fullScreen = showScreen || locked, snoozeMin = s.snoozeMin))
                if (showScreen) startActivity(ringIntent())
                AlarmPlayer.start(this, s)

                handler.removeCallbacks(autoStop)
                handler.postDelayed(autoStop, s.autoStopMin * 60_000L)

                if (s.testMode) {
                    Toast.makeText(
                        this,
                        "TEST: поверх=$overlayOk, экран заблокирован=$locked, режим=${if (s.alwaysOverlay) "всегда поверх" else "только уведомление"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
        return START_NOT_STICKY
    }

    /** true, если экран выключен или заблокирован. */
    private fun isLockedOrScreenOff(): Boolean {
        val pm = getSystemService(PowerManager::class.java)
        val km = getSystemService(KeyguardManager::class.java)
        return !pm.isInteractive || km.isKeyguardLocked
    }

    private fun ringIntent(): Intent =
        Intent(this, AlarmRingActivity::class.java)
            .putExtra(EXTRA_ID, alarmId)
            .putExtra(EXTRA_LABEL, label)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun stopRinging() {
        handler.removeCallbacks(autoStop)
        AlarmPlayer.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startAsForeground(n: Notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun buildNotification(fullScreen: Boolean, snoozeMin: Int): Notification {
        val openScreen = PendingIntent.getActivity(
            this, 0, ringIntent(),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val snooze = PendingIntent.getService(
            this, 1,
            Intent(this, AlarmService::class.java)
                .setAction(ACTION_SNOOZE)
                .putExtra(EXTRA_ID, alarmId)
                .putExtra(EXTRA_LABEL, label)
                .putExtra(EXTRA_MINUTES, snoozeMin),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 2,
            Intent(this, AlarmService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(label)
            .setContentText(if (fullScreen) "Будильник звонит" else "Будильник · нажмите, чтобы открыть")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setContentIntent(openScreen)
            .addAction(0, "Отложить $snoozeMin мин", snooze)
            .addAction(0, "Стоп", stop)
        if (fullScreen) builder.setFullScreenIntent(openScreen, true)
        return builder.build()
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoStop)
        AlarmPlayer.stop()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.example.alarmm3.STOP"
        const val ACTION_SNOOZE = "com.example.alarmm3.SNOOZE"
        const val EXTRA_ID = "id"
        const val EXTRA_LABEL = "label"
        const val EXTRA_MINUTES = "minutes"
        const val CHANNEL_ID = "alarm_ring"
        const val NOTIF_ID = 1001
    }
}
