package com.example.alarmm3

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Отложенный будильник: когда должен снова зазвонить. */
data class Snoozed(val id: Int, val label: String, val fireAt: Long)

object SnoozeStore {
    private const val PREFS = "snoozes"
    private const val KEY = "list"

    fun load(ctx: Context): List<Snoozed> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return emptyList()
        val arr = JSONArray(raw)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Snoozed(
                id = o.getInt("id"),
                label = o.optString("label", "Будильник"),
                fireAt = o.getLong("fireAt")
            )
        }
    }

    fun save(ctx: Context, list: List<Snoozed>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("label", s.label)
                    .put("fireAt", s.fireAt)
            )
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).commit()
    }

    /** Один отложенный звонок на каждый будильник: новый заменяет старый. */
    fun add(ctx: Context, s: Snoozed) = save(ctx, load(ctx).filter { it.id != s.id } + s)

    fun remove(ctx: Context, id: Int) = save(ctx, load(ctx).filter { it.id != id })
}
