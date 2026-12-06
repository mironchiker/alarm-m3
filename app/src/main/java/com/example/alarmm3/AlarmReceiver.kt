package com.example.alarmm3

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AlarmService.EXTRA_ID, -1)
        val label = intent.getStringExtra(AlarmService.EXTRA_LABEL) ?: "Будильник"
        val snooze = intent.getBooleanExtra(EXTRA_SNOOZE, false)

        if (!snooze) {
            val alarms = AlarmStore.load(context)
            val alarm = alarms.find { it.id == id }
            if (alarm == null || !alarm.enabled) return
            if (alarm.oneShot) {
                // Одноразовый таймер: выключаем, больше не повторяем
                AlarmStore.save(context, alarms.map { if (it.id == id) it.copy(enabled = false) else it })
            } else {
                // Повтор: ставим следующий звонок (на завтра или на ближайший подходящий день)
                AlarmScheduler.schedule(context, alarm)
            }
        }

        val svc = Intent(context, AlarmService::class.java)
            .putExtra(AlarmService.EXTRA_ID, id)
            .putExtra(AlarmService.EXTRA_LABEL, label)
        ContextCompat.startForegroundService(context, svc)
    }

    companion object {
        const val EXTRA_SNOOZE = "snooze"
    }
}
