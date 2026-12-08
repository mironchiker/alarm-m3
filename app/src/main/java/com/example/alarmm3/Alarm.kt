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
    val enabled: Boolean = true,
    /** Calendar.DAY_OF_WEEK: 1 = Вс … 7 = Сб. Пустой набор = каждый день. */
    val days: Set<Int> = emptySet(),
    /** Одноразовый: после срабатывания выключается сам (быстрые таймеры). */
    val oneShot: Boolean = false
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
            val daysArr = o.optJSONArray("days")
            val days = if (daysArr == null) emptySet()
                else (0 until daysArr.length()).map { daysArr.getInt(it) }.toSet()
            Alarm(
                id = o.getInt("id"),
                hour = o.getInt("hour"),
                minute = o.getInt("minute"),
                label = o.optString("label", "Будильник"),
                enabled = o.optBoolean("enabled", true),
                days = days,
                oneShot = o.optBoolean("oneShot", false)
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
                    .put("days", JSONArray(a.days.toList()))
                    .put("oneShot", a.oneShot)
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
            AlarmManager.AlarmClockInfo(nextTrigger(a.hour, a.minute, a.days), showIntent(ctx, a.id)),
            firePendingIntent(ctx, a)
        )
    }

    fun cancel(ctx: Context, a: Alarm) {
        alarmManager(ctx).cancel(firePendingIntent(ctx, a))
    }

    /** Повторно позвонить через [minutes] минут. Запоминаем в списке отложенных. */
    fun snooze(ctx: Context, id: Int, label: String, minutes: Int = 5) {
        val trigger = System.currentTimeMillis() + minutes * 60_000L
        SnoozeStore.add(ctx, Snoozed(id, label, trigger))
        alarmManager(ctx).setAlarmClock(
            AlarmManager.AlarmClockInfo(trigger, showIntent(ctx, id)),
            snoozePendingIntent(ctx, id, label)
        )
    }

    /** Отменить отложенный звонок. */
    fun cancelSnooze(ctx: Context, id: Int, label: String) {
        alarmManager(ctx).cancel(snoozePendingIntent(ctx, id, label))
        SnoozeStore.remove(ctx, id)
    }

    private fun snoozePendingIntent(ctx: Context, id: Int, label: String): PendingIntent {
        val intent = Intent(ctx, AlarmReceiver::class.java)
            .putExtra(AlarmService.EXTRA_ID, id)
            .putExtra(AlarmService.EXTRA_LABEL, label)
            .putExtra(AlarmReceiver.EXTRA_SNOOZE, true)
        return PendingIntent.getBroadcast(
            ctx, SNOOZE_BASE + id, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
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

    /** Ближайший подходящий момент: сегодня, если ещё впереди, иначе следующий подходящий день. */
    fun nextTrigger(hour: Int, minute: Int, days: Set<Int>): Long {
        val now = System.currentTimeMillis()
        for (i in 0..7) {
            val cal = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, i)
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            if (cal.timeInMillis > now &&
                (days.isEmpty() || cal.get(Calendar.DAY_OF_WEEK) in days)
            ) {
                return cal.timeInMillis
            }
        }
        return now + 60_000L
    }
}
