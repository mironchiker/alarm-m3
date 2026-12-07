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

/** Экран звонка: показывается поверх блокировки и других приложений. */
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

        readIntent(intent)
        RingLog.add(this, "экран звонка открыт: $label ${RingLog.deviceState(this)}")

        setContent {
            AlarmTheme(AppSettingsStore.load(this)) {
                RingScreen(
                    label = label,
                    onSnooze = { minutes -> send(AlarmService.ACTION_SNOOZE, minutes) },
                    onStop = { send(AlarmService.ACTION_STOP, 0) }
                )
            }
        }
    }

    /** Если экран уже открыт (singleTask), новый будильник обновит название. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
        setIntent(intent)
    }

    private fun readIntent(i: Intent) {
        alarmId = i.getIntExtra(AlarmService.EXTRA_ID, -1)
        label = i.getStringExtra(AlarmService.EXTRA_LABEL) ?: "Будильник"
    }

    private fun send(action: String, minutes: Int) {
        startService(
            Intent(this, AlarmService::class.java)
                .setAction(action)
                .putExtra(AlarmService.EXTRA_ID, alarmId)
                .putExtra(AlarmService.EXTRA_LABEL, label)
                .putExtra(AlarmService.EXTRA_MINUTES, minutes)
        )
        finish()
    }
}

@Composable
fun RingScreen(label: String, onSnooze: (Int) -> Unit, onStop: () -> Unit) {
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
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Отложить",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = { onSnooze(5) },
                        modifier = Modifier.weight(1f).height(60.dp)
                    ) { Text("5 мин") }
                    OutlinedButton(
                        onClick = { onSnooze(10) },
                        modifier = Modifier.weight(1f).height(60.dp)
                    ) { Text("10 мин") }
                    OutlinedButton(
                        onClick = { onSnooze(15) },
                        modifier = Modifier.weight(1f).height(60.dp)
                    ) { Text("15 мин") }
                }
                Button(
                    onClick = onStop,
                    modifier = Modifier.fillMaxWidth().height(72.dp)
                ) { Text("Остановить", style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}
