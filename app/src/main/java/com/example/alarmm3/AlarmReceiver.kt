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

        val alarm = AlarmStore.load(context).find { it.id == id }
        // Ставим следующий звонок на завтра (слот системного будильника освобождается)
        if (alarm != null && alarm.enabled) AlarmScheduler.schedule(context, alarm)
        if (!snooze && alarm?.enabled != true) return

        val svc = Intent(context, AlarmService::class.java)
            .putExtra(AlarmService.EXTRA_ID, id)
            .putExtra(AlarmService.EXTRA_LABEL, label)
        ContextCompat.startForegroundService(context, svc)
    }

    companion object {
        const val EXTRA_SNOOZE = "snooze"
    }
}
