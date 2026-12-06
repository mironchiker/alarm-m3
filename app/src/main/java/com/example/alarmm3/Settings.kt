package com.example.alarmm3

import android.content.Context
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

data class AppSettings(
    val soundId: String = "chime",
    val customUri: String? = null,
    val volume: Float = 0.8f,
    val fadeSec: Int = 10,
    val vibrate: Boolean = true,
    /** id темы из [Themes.options] */
    val themeId: String = "dynamic",
    /** system | light | dark */
    val darkMode: String = "system",
    /** Отложить по умолчанию, минут */
    val snoozeMin: Int = 5,
    /** Через сколько минут звонок выключится сам */
    val autoStopMin: Int = 5,
    /** true: полный экран поверх всего (нужно разрешение). false: только уведомление, если пользуешься телефоном */
    val alwaysOverlay: Boolean = true,
    /** Режим разработчика открывается 5 нажатиями на версию */
    val devUnlocked: Boolean = false,
    /** Отладочная информация о показе будильника */
    val testMode: Boolean = false
)

object AppSettingsStore {
    private const val PREFS = "settings"

    fun load(ctx: Context): AppSettings {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val d = AppSettings()
        return AppSettings(
            soundId = p.getString("soundId", d.soundId) ?: d.soundId,
            customUri = p.getString("customUri", null),
            volume = p.getFloat("volume", d.volume),
            fadeSec = p.getInt("fadeSec", d.fadeSec),
            vibrate = p.getBoolean("vibrate", d.vibrate),
            themeId = p.getString("themeId", d.themeId) ?: d.themeId,
            darkMode = p.getString("darkMode", d.darkMode) ?: d.darkMode,
            snoozeMin = p.getInt("snoozeMin", d.snoozeMin),
            autoStopMin = p.getInt("autoStopMin", d.autoStopMin),
            alwaysOverlay = p.getBoolean("alwaysOverlay", d.alwaysOverlay),
            devUnlocked = p.getBoolean("devUnlocked", d.devUnlocked),
            testMode = p.getBoolean("testMode", d.testMode)
        )
    }

    fun save(ctx: Context, s: AppSettings) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("soundId", s.soundId)
            .putString("customUri", s.customUri)
            .putFloat("volume", s.volume)
            .putInt("fadeSec", s.fadeSec)
            .putBoolean("vibrate", s.vibrate)
            .putString("themeId", s.themeId)
            .putString("darkMode", s.darkMode)
            .putInt("snoozeMin", s.snoozeMin)
            .putInt("autoStopMin", s.autoStopMin)
            .putBoolean("alwaysOverlay", s.alwaysOverlay)
            .putBoolean("devUnlocked", s.devUnlocked)
            .putBoolean("testMode", s.testMode)
            .apply()
    }
}

data class ThemeOption(val id: String, val title: String, val seed: Color?)

object Themes {
    val options = listOf(
        ThemeOption("dynamic", "Системная (Material You)", null),
        ThemeOption("ocean", "Океан", Color(0xFF1565C0)),
        ThemeOption("forest", "Лес", Color(0xFF2E7D32)),
        ThemeOption("sunset", "Закат", Color(0xFFE64A19)),
        ThemeOption("lavender", "Лаванда", Color(0xFF6A4FB3)),
        ThemeOption("rose", "Роза", Color(0xFFC2185B)),
        ThemeOption("mono", "Монохром", Color(0xFF455A64))
    )

    fun scheme(ctx: Context, themeId: String, dark: Boolean): ColorScheme {
        val seed = options.firstOrNull { it.id == themeId }?.seed
        if (seed == null) {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
            } else {
                custom(Color(0xFF1565C0), dark)
            }
        }
        return custom(seed, dark)
    }

    /** Смешивает цвет [a] с [b]; t — доля цвета a. */
    private fun mix(a: Color, b: Color, t: Float) = Color(
        red = b.red + (a.red - b.red) * t,
        green = b.green + (a.green - b.green) * t,
        blue = b.blue + (a.blue - b.blue) * t
    )

    private fun custom(seed: Color, dark: Boolean): ColorScheme {
        val white = Color.White
        val black = Color.Black
        return if (dark) {
            val bg = Color(0xFF121212)
            darkColorScheme(
                primary = mix(seed, white, 0.35f),
                onPrimary = black,
                primaryContainer = mix(seed, bg, 0.35f),
                onPrimaryContainer = mix(seed, white, 0.85f),
                secondaryContainer = mix(seed, bg, 0.25f),
                onSecondaryContainer = mix(seed, white, 0.8f)
            )
        } else {
            lightColorScheme(
                primary = seed,
                onPrimary = white,
                primaryContainer = mix(seed, white, 0.18f),
                onPrimaryContainer = mix(seed, black, 0.55f),
                secondaryContainer = mix(seed, white, 0.10f),
                onSecondaryContainer = mix(seed, black, 0.5f)
            )
        }
    }
}

data class SoundOption(val id: String, val title: String)

object Sounds {
    val options = listOf(
        SoundOption("chime", "Колокольчики"),
        SoundOption("dawn", "Рассвет"),
        SoundOption("marimba", "Капли"),
        SoundOption("system", "Системный будильник"),
        SoundOption("custom", "Свой файл…")
    )

    fun prepare(ctx: Context, mp: MediaPlayer, s: AppSettings) {
        when (s.soundId) {
            "system" -> mp.setDataSource(ctx, defaultAlarm())
            "custom" -> {
                val ok = runCatching {
                    mp.setDataSource(ctx, Uri.parse(s.customUri ?: error("no uri")))
                }.isSuccess
                if (!ok) mp.setDataSource(ctx, defaultAlarm())
            }
            else -> mp.setDataSource(toneFile(ctx, s.soundId).absolutePath)
        }
    }

    private fun defaultAlarm(): Uri =
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)

    private const val SR = 22050
    private const val LOOP_SEC = 8

    private class Pattern(
        val steps: List<List<Double>>,
        val stepSec: Double,
        val attack: Double,
        val decay: Double,
        val harmonic: Double
    )

    private fun pattern(id: String): Pattern = when (id) {
        "dawn" -> Pattern(
            steps = listOf(
                listOf(261.63, 329.63, 392.00),
                listOf(220.00, 261.63, 329.63),
                listOf(174.61, 220.00, 261.63),
                listOf(196.00, 246.94, 293.66)
            ),
            stepSec = 2.0, attack = 0.7, decay = 0.6, harmonic = 0.2
        )
        "marimba" -> Pattern(
            steps = listOf(
                listOf(523.25), emptyList(), listOf(659.25), emptyList(),
                listOf(783.99), emptyList(), listOf(1046.5), emptyList(),
                listOf(783.99), emptyList(), listOf(659.25), emptyList(),
                listOf(523.25), emptyList(), listOf(783.99), emptyList()
            ),
            stepSec = 0.5, attack = 0.005, decay = 9.0, harmonic = 0.15
        )
        else -> Pattern(
            steps = listOf(
                listOf(659.25), listOf(783.99), listOf(880.00), listOf(1046.5),
                emptyList(), listOf(880.00), listOf(783.99), emptyList(),
                listOf(659.25), emptyList(), listOf(783.99), listOf(880.00),
                listOf(1046.5), emptyList(), listOf(880.00), emptyList()
            ),
            stepSec = 0.5, attack = 0.005, decay = 4.0, harmonic = 0.3
        )
    }

    private fun toneFile(ctx: Context, id: String): File {
        val f = File(ctx.cacheDir, "tone_$id.wav")
        if (!f.exists()) f.writeBytes(synthWav(pattern(id)))
        return f
    }

    /** Синтезирует мягкую мелодию, зациклённую на 8 секунд, в формате WAV. */
    private fun synthWav(p: Pattern): ByteArray {
        val total = SR * LOOP_SEC
        val buf = DoubleArray(total)
        var peak = 1e-9
        for (i in 0 until total) {
            val t = i.toDouble() / SR
            val idx = min((t / p.stepSec).toInt(), p.steps.size - 1)
            val local = t - idx * p.stepSec
            val attackEnv = (local / p.attack).coerceAtMost(1.0)
            val fadeOut = ((p.stepSec - local) / 0.08).coerceIn(0.0, 1.0)
            val env = attackEnv * exp(-p.decay * local) * fadeOut
            var s = 0.0
            for (f in p.steps[idx]) {
                s += sin(2 * PI * f * t) + p.harmonic * sin(4 * PI * f * t)
            }
            buf[i] = s * env
            peak = max(peak, abs(buf[i]))
        }

        val dataSize = total * 2
        val bb = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()).putInt(36 + dataSize).put("WAVE".toByteArray())
        bb.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(SR).putInt(SR * 2).putShort(2).putShort(16)
        bb.put("data".toByteArray()).putInt(dataSize)
        for (v in buf) {
            bb.putShort((v / peak * 0.8 * Short.MAX_VALUE).toInt().toShort())
        }
        return bb.array()
    }
}
