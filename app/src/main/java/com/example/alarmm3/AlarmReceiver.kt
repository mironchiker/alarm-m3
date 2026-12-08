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
        RingLog.add(context, "сигнал id=$id ${if (snooze) "(отложенный)" else ""} ${RingLog.deviceState(context)}")

        if (snooze) {
            // Отложенный звонок сработал: убираем его из списка отложенных
            SnoozeStore.remove(context, id)
        } else {
            val alarms = AlarmStore.load(context)
            val alarm = alarms.find { it.id == id }
            if (alarm == null || !alarm.enabled) {
                RingLog.add(context, "будильник id=$id не найден или выключен, звонка нет")
                return
            }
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
        try {
            ContextCompat.startForegroundService(context, svc)
        } catch (e: Exception) {
            RingLog.add(context, "не удалось запустить сервис: ${e.javaClass.simpleName} ${e.message}")
        }
    }

    companion object {
        const val EXTRA_SNOOZE = "snooze"
    }
}
