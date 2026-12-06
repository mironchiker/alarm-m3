package com.example.alarmm3

import android.Manifest
import android.app.Activity
import android.app.TimePickerDialog
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AlarmTheme { AlarmScreen() } }
    }
}

@Composable
fun AlarmTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmScreen() {
    val ctx = LocalContext.current
    var alarms by remember {
        mutableStateOf(AlarmStore.load(ctx).sortedBy { it.hour * 60 + it.minute })
    }
    var showSound by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(AppSettingsStore.load(ctx)) }

    fun commit(list: List<Alarm>) {
        alarms = list.sortedBy { it.hour * 60 + it.minute }
        AlarmStore.save(ctx, alarms)
    }

    val notifPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Будильник", fontWeight = FontWeight.SemiBold) },
                actions = {
                    TextButton(onClick = { showSound = true }) { Text("Звук") }
                },
                scrollBehavior = scrollBehavior
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                val now = Calendar.getInstance()
                TimePickerDialog(
                    ctx,
                    { _, h, m ->
                        val newId = (alarms.maxOfOrNull { it.id } ?: 0) + 1
                        val alarm = Alarm(id = newId, hour = h, minute = m)
                        commit(alarms + alarm)
                        AlarmScheduler.schedule(ctx, alarm)
                    },
                    now.get(Calendar.HOUR_OF_DAY),
                    now.get(Calendar.MINUTE),
                    true
                ).show()
            }) {
                Icon(Icons.Filled.Add, contentDescription = "Добавить будильник")
            }
        }
    ) { padding ->
        if (alarms.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Нет будильников.\nНажмите +, чтобы добавить.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    top = padding.calculateTopPadding() + 8.dp,
                    bottom = padding.calculateBottomPadding() + 96.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(alarms, key = { it.id }) { alarm ->
                    AlarmCard(
                        alarm = alarm,
                        onToggle = { on ->
                            val updated = alarm.copy(enabled = on)
                            commit(alarms.map { if (it.id == alarm.id) updated else it })
                            if (on) AlarmScheduler.schedule(ctx, updated)
                            else AlarmScheduler.cancel(ctx, alarm)
                        },
                        onDelete = {
                            AlarmScheduler.cancel(ctx, alarm)
                            commit(alarms.filter { it.id != alarm.id })
                        }
                    )
                }
            }
        }
    }

    if (showSound) {
        SoundSettingsSheet(
            initial = settings,
            onChange = {
                settings = it
                AppSettingsStore.save(ctx, it)
            },
            onDismiss = { showSound = false }
        )
    }
}

@Composable
fun AlarmCard(alarm: Alarm, onToggle: (Boolean) -> Unit, onDelete: () -> Unit) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 16.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = String.format(Locale.getDefault(), "%02d:%02d", alarm.hour, alarm.minute),
                    style = MaterialTheme.typography.displayMedium,
                    color = if (alarm.enabled) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = alarm.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = alarm.enabled, onCheckedChange = onToggle)
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Удалить")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundSettingsSheet(
    initial: AppSettings,
    onChange: (AppSettings) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    var s by remember { mutableStateOf(initial) }
    fun update(new: AppSettings) {
        s = new
        onChange(new)
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        @Suppress("DEPRECATION")
        val uri = res.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        if (res.resultCode == Activity.RESULT_OK && uri != null) {
            update(s.copy(soundId = "custom", customUri = uri.toString()))
        }
    }

    fun openPicker() {
        picker.launch(
            Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Мелодия будильника")
                putExtra(
                    RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                    s.customUri?.let { Uri.parse(it) }
                )
            }
        )
    }

    val fadeLabel = if (s.fadeSec == 0) "выкл" else "${s.fadeSec} с"

    ModalBottomSheet(onDismissRequest = {
        AlarmPlayer.stop()
        onDismiss()
    }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            Text("Звук будильника", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))

            Sounds.options.forEach { opt ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (opt.id == "custom") openPicker() else update(s.copy(soundId = opt.id))
                        }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = s.soundId == opt.id, onClick = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (opt.id == "custom" && s.customUri != null) "Свой файл (выбран)" else opt.title,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                "Громкость: ${(s.volume * 100).toInt()}%",
                style = MaterialTheme.typography.labelLarge
            )
            Slider(
                value = s.volume,
                onValueChange = { update(s.copy(volume = it)) },
                valueRange = 0.1f..1f
            )

            Spacer(Modifier.height(8.dp))
            Text(
                "Плавное нарастание: $fadeLabel",
                style = MaterialTheme.typography.labelLarge
            )
            Slider(
                value = s.fadeSec.toFloat(),
                onValueChange = { update(s.copy(fadeSec = it.roundToInt())) },
                valueRange = 0f..60f,
                steps = 11
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Вибрация",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge
                )
                Switch(checked = s.vibrate, onCheckedChange = { update(s.copy(vibrate = it)) })
            }

            Spacer(Modifier.height(12.dp))
            FilledTonalButton(
                onClick = { AlarmPlayer.preview(ctx, s) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Прослушать (5 сек)") }
        }
    }
}
