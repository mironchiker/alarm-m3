package com.example.alarmm3

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** После перезагрузки AlarmManager сбрасывает все будильники, восстанавливаем их. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        AlarmStore.load(context).filter { it.enabled }
            .forEach { AlarmScheduler.schedule(context, it) }
    }
}
