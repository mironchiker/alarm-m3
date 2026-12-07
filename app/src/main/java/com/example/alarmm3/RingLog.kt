package com.example.alarmm3

import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as SystemSettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Журнал событий звонка: что произошло и в каком состоянии был телефон. Хранится последние 40 записей. */
object RingLog {
    private const val PREFS = "ringlog"
    private const val KEY = "events"
    private const val MAX = 40
    private val fmt = SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault())

    fun add(ctx: Context, msg: String) {
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = p.getString(KEY, "") ?: ""
        val line = "${fmt.format(Date())}  $msg"
        val lines = (old.lines().filter { it.isNotBlank() } + line).takeLast(MAX)
        p.edit().putString(KEY, lines.joinToString("\n")).commit()
    }

    fun read(ctx: Context): String {
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return p.getString(KEY, null)?.takeIf { it.isNotBlank() } ?: "Журнал пуст"
    }

    fun clear(ctx: Context) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY).commit()
    }

    /**
     * Полный отчёт для копирования: состояние телефона, журнал звонков,
     * последняя ошибка и системный лог этого приложения.
     */
    fun fullReport(ctx: Context): String {
        val sb = StringBuilder()
        sb.appendLine("=== Будильник M3: отчёт ===")
        sb.appendLine(deviceState(ctx))
        sb.appendLine()
        sb.appendLine("=== Журнал звонков ===")
        sb.appendLine(read(ctx))
        sb.appendLine()
        sb.appendLine("=== Последняя ошибка ===")
        sb.appendLine(CrashLog.peek(ctx) ?: "нет")
        sb.appendLine()
        sb.appendLine("=== Системный лог (logcat, это приложение) ===")
        sb.appendLine(logcat())
        return sb.toString()
    }

    /** Системный лог только этого процесса: приложению доступны только свои записи. */
    private fun logcat(): String = runCatching {
        val pid = android.os.Process.myPid()
        val proc = Runtime.getRuntime().exec(
            arrayOf("logcat", "-d", "-t", "400", "-v", "time", "--pid=$pid")
        )
        proc.inputStream.bufferedReader().use { it.readText() }.ifBlank { "пусто" }
    }.getOrElse { "не удалось прочитать logcat: ${it.message}" }

    /** Снимок состояния телефона: экран, блокировка, права, батарея, режим ожидания приложения. */
    fun deviceState(ctx: Context): String {
        val pm = ctx.getSystemService(PowerManager::class.java)
        val km = ctx.getSystemService(android.app.KeyguardManager::class.java)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val overlay = SystemSettings.canDrawOverlays(ctx)
        val fsi = if (Build.VERSION.SDK_INT >= 34) nm.canUseFullScreenIntent() else true
        val unrestricted = pm.isIgnoringBatteryOptimizations(ctx.packageName)
        return "экран_вкл=${pm.isInteractive} заблок=${km.isKeyguardLocked} " +
            "поверх=$overlay полноэкр=$fsi без_батареи=$unrestricted режим_ожидания=${standbyBucket(ctx)} " +
            "android=${Build.VERSION.SDK_INT} устройство=${Build.MANUFACTURER} ${Build.MODEL} " +
            "версия_приложения=1.1(2)"
    }

    private fun standbyBucket(ctx: Context): String {
        if (Build.VERSION.SDK_INT < 28) return "н/д"
        return runCatching {
            val usm = ctx.getSystemService(UsageStatsManager::class.java)
            when (usm.appStandbyBucket) {
                UsageStatsManager.STANDBY_BUCKET_ACTIVE -> "активно"
                UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> "рабочий набор"
                UsageStatsManager.STANDBY_BUCKET_FREQUENT -> "часто"
                UsageStatsManager.STANDBY_BUCKET_RARE -> "редко"
                UsageStatsManager.STANDBY_BUCKET_RESTRICTED -> "ОГРАНИЧЕНО"
                else -> "другое"
            }
        }.getOrDefault("?")
    }
}
