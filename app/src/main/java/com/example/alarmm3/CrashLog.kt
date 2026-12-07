package com.example.alarmm3

import android.content.Context
import java.io.PrintWriter
import java.io.StringWriter

/** Сохраняет текст последней ошибки, чтобы показать его при следующем запуске или сразу. */
object CrashLog {
    private const val PREFS = "crash"
    private const val KEY = "last"

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Ловит необработанные исключения и сохраняет их перед закрытием приложения. */
    fun install(ctx: Context) {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            save(ctx, e)
            prev?.uncaughtException(t, e)
        }
    }

    fun save(ctx: Context, e: Throwable) {
        val sw = StringWriter()
        e.printStackTrace(PrintWriter(sw))
        prefs(ctx).edit().putString(KEY, sw.toString()).commit()
    }

    /** Возвращает сохранённую ошибку, не удаляя её. */
    fun peek(ctx: Context): String? = prefs(ctx).getString(KEY, null)

    /** Возвращает сохранённую ошибку и удаляет её из хранилища. */
    fun takeLast(ctx: Context): String? {
        val p = prefs(ctx)
        val v = p.getString(KEY, null) ?: return null
        p.edit().remove(KEY).apply()
        return v
    }
}
