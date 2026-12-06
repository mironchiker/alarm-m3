package com.example.alarmm3

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Calendar
import java.util.Locale

/** Полноэкранный экран звонка: показывается поверх блокировки и других приложений. */
class AlarmRingActivity : ComponentActivity() {

    private var alarmId = -1
    private var label = "Будильник"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        alarmId = intent.getIntExtra(AlarmService.EXTRA_ID, -1)
        label = intent.getStringExtra(AlarmService.EXTRA_LABEL) ?: label

        setContent {
            AlarmTheme {
                RingScreen(
                    label = label,
                    onSnooze = { send(AlarmService.ACTION_SNOOZE) },
                    onStop = { send(AlarmService.ACTION_STOP) }
                )
            }
        }
    }

    private fun send(action: String) {
        startService(
            Intent(this, AlarmService::class.java)
                .setAction(action)
                .putExtra(AlarmService.EXTRA_ID, alarmId)
                .putExtra(AlarmService.EXTRA_LABEL, label)
        )
        finish()
    }
}

@Composable
fun RingScreen(label: String, onSnooze: () -> Unit, onStop: () -> Unit) {
    val now = remember {
        val c = Calendar.getInstance()
        String.format(Locale.getDefault(), "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
    }
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.primaryContainer) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 64.dp)
            ) {
                Text(
                    text = now,
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                OutlinedButton(
                    onClick = onSnooze,
                    modifier = Modifier.weight(1f).height(64.dp)
                ) { Text("Отложить 5 мин") }
                Button(
                    onClick = onStop,
                    modifier = Modifier.weight(1f).height(64.dp)
                ) { Text("Стоп") }
            }
        }
    }
}
