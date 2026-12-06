package com.example.alarmm3

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

data class Alarm(
    val id: Int,
    val hour: Int,
    val minute: Int,
    val label: String = "Будильник",
    val enabled: Boolean = true
)

object AlarmStore {
    private const val PREFS = "alarms"
    private const val KEY = "list"

    fun load(ctx: Context): List<Alarm> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return emptyList()
        val arr = JSONArray(raw)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Alarm(
                id = o.getInt("id"),
                hour = o.getInt("hour"),
                minute = o.getInt("minute"),
                label = o.getString("label"),
                enabled = o.getBoolean("enabled")
            )
        }
    }

    fun save(ctx: Context, alarms: List<Alarm>) {
        val arr = JSONArray()
        alarms.forEach { a ->
            arr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("hour", a.hour)
                    .put("minute", a.minute)
                    .put("label", a.label)
                    .put("enabled", a.enabled)
            )
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).apply()
    }
}

object AlarmScheduler {
    private const val SNOOZE_BASE = 1_000_000

    private fun alarmManager(ctx: Context) =
        ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun showIntent(ctx: Context, id: Int): PendingIntent =
        PendingIntent.getActivity(
            ctx, id,
            Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    fun schedule(ctx: Context, a: Alarm) {
        alarmManager(ctx).setAlarmClock(
            AlarmManager.AlarmClockInfo(nextTrigger(a.hour, a.minute), showIntent(ctx, a.id)),
            firePendingIntent(ctx, a)
        )
    }

    fun cancel(ctx: Context, a: Alarm) {
        alarmManager(ctx).cancel(firePendingIntent(ctx, a))
    }

    /** Повторно позвонить через [minutes] минут. */
    fun snooze(ctx: Context, id: Int, label: String, minutes: Int = 5) {
        val intent = Intent(ctx, AlarmReceiver::class.java)
            .putExtra(AlarmService.EXTRA_ID, id)
            .putExtra(AlarmService.EXTRA_LABEL, label)
            .putExtra(AlarmReceiver.EXTRA_SNOOZE, true)
        val pi = PendingIntent.getBroadcast(
            ctx, SNOOZE_BASE + id, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val trigger = System.currentTimeMillis() + minutes * 60_000L
        alarmManager(ctx).setAlarmClock(
            AlarmManager.AlarmClockInfo(trigger, showIntent(ctx, id)),
            pi
        )
    }

    private fun firePendingIntent(ctx: Context, a: Alarm): PendingIntent {
        val intent = Intent(ctx, AlarmReceiver::class.java)
            .putExtra(AlarmService.EXTRA_ID, a.id)
            .putExtra(AlarmService.EXTRA_LABEL, a.label)
        return PendingIntent.getBroadcast(
            ctx, a.id, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    /** Ближайшее время: сегодня, если ещё не прошло, иначе завтра. */
    fun nextTrigger(hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }
}
