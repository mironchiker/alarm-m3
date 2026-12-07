package com.example.alarmm3

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator

/** Воспроизведение звука будильника с плавным нарастанием громкости и вибрацией. */
object AlarmPlayer {
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var rampRunnable: Runnable? = null
    private val previewStop = Runnable { stop() }

    fun start(ctx: Context, s: AppSettings, withVibration: Boolean = true) {
        stop()
        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            mp.isLooping = true
            Sounds.prepare(ctx, mp, s)
            mp.prepare()
        } catch (e: Exception) {
            RingLog.add(ctx, "звук НЕ запустился (${s.soundId}): ${e.javaClass.simpleName} ${e.message}")
            mp.release()
            return
        }
        player = mp
        rampVolume(mp, s.volume, s.fadeSec)
        mp.start()
        RingLog.add(ctx, "звук запущен: ${s.soundId}, громкость ${(s.volume * 100).toInt()}%, нарастание ${s.fadeSec} с")
        if (withVibration && s.vibrate) startVibration(ctx)
    }

    fun preview(ctx: Context, s: AppSettings) {
        start(ctx, s, withVibration = false)
        handler.postDelayed(previewStop, 5_000L)
    }

    fun stop() {
        handler.removeCallbacks(previewStop)
        rampRunnable?.let { handler.removeCallbacks(it) }
        rampRunnable = null
        player?.let {
            runCatching { it.stop() }
            it.release()
        }
        player = null
        vibrator?.cancel()
        vibrator = null
    }

    private fun rampVolume(mp: MediaPlayer, target: Float, fadeSec: Int) {
        if (fadeSec <= 0) {
            mp.setVolume(target, target)
            return
        }
        val steps = fadeSec * 5
        var i = 0
        val r = object : Runnable {
            override fun run() {
                i++
                val v = target * (i.toFloat() / steps).coerceAtMost(1f)
                runCatching { mp.setVolume(v, v) }
                if (i < steps) handler.postDelayed(this, 200L)
            }
        }
        rampRunnable = r
        mp.setVolume(0f, 0f)
        handler.postDelayed(r, 200L)
    }

    private fun startVibration(ctx: Context) {
        val v = ctx.getSystemService(Vibrator::class.java) ?: return
        vibrator = v
        v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 700), 0))
    }
}
