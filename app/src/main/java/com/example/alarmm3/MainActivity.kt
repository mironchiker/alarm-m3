package com.example.alarmm3

import android.Manifest
import android.app.Activity
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings as SystemSettings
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
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        setContent { AlarmApp() }
    }
}

private val WEEK = listOf(2 to "Пн", 3 to "Вт", 4 to "Ср", 5 to "Чт", 6 to "Пт", 7 to "Сб", 1 to "Вс")
private val WORKDAYS = setOf(2, 3, 4, 5, 6)
private val WEEKEND = setOf(1, 7)

private fun sortedAlarms(list: List<Alarm>) = list.sortedBy { it.hour * 60 + it.minute }

private fun timeText(h: Int, m: Int) = String.format(Locale.getDefault(), "%02d:%02d", h, m)

private fun daysText(a: Alarm): String = when {
    a.oneShot -> "Одноразовый таймер"
    a.days.isEmpty() || a.days.size == 7 -> "Каждый день"
    a.days == WORKDAYS -> "По будням"
    a.days == WEEKEND -> "По выходным"
    else -> WEEK.filter { it.first in a.days }.joinToString(" ") { it.second }
}

private fun newAlarm(existing: List<Alarm>): Alarm {
    val c = Calendar.getInstance()
    val id = (existing.maxOfOrNull { it.id } ?: 0) + 1
    return Alarm(id = id, hour = c.get(Calendar.HOUR_OF_DAY), minute = c.get(Calendar.MINUTE))
}

/** Сдвиг времени на [minutes], с переходом через полночь. */
private fun shiftTime(a: Alarm, minutes: Int): Alarm {
    val total = Math.floorMod(a.hour * 60 + a.minute + minutes, 1440)
    return a.copy(hour = total / 60, minute = total % 60)
}

fun canDrawOverlays(ctx: Context): Boolean = SystemSettings.canDrawOverlays(ctx)

/** Есть ли у приложения исключение из оптимизации батареи. */
fun isBatteryUnrestricted(ctx: Context): Boolean =
    ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)

/** Системный диалог «Разрешить работать без ограничений батареи». */
fun batteryRequestIntent(ctx: Context): Intent =
    Intent(SystemSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))

/** Открывает экран выдачи разрешения «Поверх других приложений» для этого приложения. */
fun openOverlaySettings(ctx: Context) {
    val uri = Uri.parse("package:${ctx.packageName}")
    try {
        ctx.startActivity(
            Intent(SystemSettings.ACTION_MANAGE_OVERLAY_PERMISSION, uri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: ActivityNotFoundException) {
        ctx.startActivity(
            Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

fun startRinging(ctx: Context, id: Int, label: String) {
    ContextCompat.startForegroundService(
        ctx,
        Intent(ctx, AlarmService::class.java)
            .putExtra(AlarmService.EXTRA_ID, id)
            .putExtra(AlarmService.EXTRA_LABEL, label)
    )
}

fun deleteAllAlarms(ctx: Context) {
    AlarmStore.load(ctx).forEach { AlarmScheduler.cancel(ctx, it) }
    AlarmStore.save(ctx, emptyList())
    SnoozeStore.save(ctx, emptyList())
}

@Composable
fun AlarmTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.darkMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    MaterialTheme(colorScheme = Themes.scheme(context, settings.themeId, dark), content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmApp() {
    val ctx = LocalContext.current
    var settings by remember { mutableStateOf(AppSettingsStore.load(ctx)) }
    var overlayOk by remember { mutableStateOf(canDrawOverlays(ctx)) }
    var batteryOk by remember { mutableStateOf(isBatteryUnrestricted(ctx)) }
    var onSettings by remember { mutableStateOf(false) }
    var showSound by remember { mutableStateOf(false) }
    var showOverlayDialog by remember { mutableStateOf(false) }

    val batteryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { batteryOk = isBatteryUnrestricted(ctx) }

    fun changeSettings(new: AppSettings) {
        settings = new
        AppSettingsStore.save(ctx, new)
    }

    // Проверяем разрешения при каждом возврате в приложение
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                overlayOk = canDrawOverlays(ctx)
                batteryOk = isBatteryUnrestricted(ctx)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        if (!overlayOk) showOverlayDialog = true
    }

    // Системный запрос «работать без ограничений батареи» — один раз, после первого запуска
    LaunchedEffect(Unit) {
        val flags = ctx.getSharedPreferences("flags", Context.MODE_PRIVATE)
        if (!isBatteryUnrestricted(ctx) && !flags.getBoolean("batteryAsked", false)) {
            delay(1500) // чтобы не наложить на другие диалоги
            flags.edit().putBoolean("batteryAsked", true).apply()
            try {
                batteryLauncher.launch(batteryRequestIntent(ctx))
            } catch (e: ActivityNotFoundException) {
                RingLog.add(ctx, "запрос батареи недоступен: ${e.message}")
            }
        }
    }

    AlarmTheme(settings) {
        if (onSettings) {
            SettingsScreen(
                settings = settings,
                overlayOk = overlayOk,
                onChange = { changeSettings(it) },
                onBack = { onSettings = false },
                onOpenOverlay = { openOverlaySettings(ctx) },
                onOpenSound = { showSound = true },
                onTestRing = { startRinging(ctx, 0, "Тест") },
                onResetSettings = { changeSettings(AppSettings(devUnlocked = true)) },
                onDeleteAlarms = { deleteAllAlarms(ctx) }
            )
        } else {
            AlarmScreen(
                settings = settings,
                overlayOk = overlayOk,
                onOpenSettings = { onSettings = true },
                onOpenSound = { showSound = true },
                onOpenOverlay = { openOverlaySettings(ctx) }
            )
        }

        if (showSound) {
            SoundSettingsSheet(
                initial = settings,
                onChange = { changeSettings(it) },
                onDismiss = { showSound = false }
            )
        }

        if (showOverlayDialog) {
            AlertDialog(
                onDismissRequest = { showOverlayDialog = false },
                title = { Text("Показывать будильник поверх всего") },
                text = {
                    Text(
                        "Разрешите показ поверх других приложений, чтобы будильник появлялся " +
                            "даже на заблокированном экране и во время работы в других приложениях."
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        showOverlayDialog = false
                        openOverlaySettings(ctx)
                    }) { Text("Разрешить") }
                },
                dismissButton = {
                    TextButton(onClick = { showOverlayDialog = false }) { Text("Позже") }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AlarmScreen(
    settings: AppSettings,
    overlayOk: Boolean,
    onOpenSettings: () -> Unit,
    onOpenSound: () -> Unit,
    onOpenOverlay: () -> Unit
) {
    val ctx = LocalContext.current
    var alarms by remember { mutableStateOf(sortedAlarms(AlarmStore.load(ctx))) }
    var snoozed by remember { mutableStateOf(SnoozeStore.load(ctx)) }
    var showSnoozed by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Alarm?>(null) }
    var crash by remember { mutableStateOf(CrashLog.takeLast(ctx)) }

    // При возврате в приложение перечитываем списки (одноразовые таймеры и отложенные могли измениться)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                alarms = sortedAlarms(AlarmStore.load(ctx))
                snoozed = SnoozeStore.load(ctx)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    /** Любая ошибка не роняет приложение, а показывается в диалоге. */
    fun safe(block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            CrashLog.save(ctx, e)
            crash = CrashLog.takeLast(ctx)
        }
    }

    fun saveAlarm(updated: Alarm, previous: Alarm?) = safe {
        if (previous != null) AlarmScheduler.cancel(ctx, previous)
        alarms = sortedAlarms(alarms.filter { it.id != updated.id } + updated)
        AlarmStore.save(ctx, alarms)
        if (updated.enabled) AlarmScheduler.schedule(ctx, updated)
    }

    fun deleteAlarm(a: Alarm) = safe {
        AlarmScheduler.cancel(ctx, a)
        alarms = alarms.filter { it.id != a.id }
        AlarmStore.save(ctx, alarms)
    }

    fun quickTimer(minutes: Int) {
        val c = Calendar.getInstance().apply { add(Calendar.MINUTE, minutes) }
        val id = (alarms.maxOfOrNull { it.id } ?: 0) + 1
        saveAlarm(
            Alarm(
                id = id,
                hour = c.get(Calendar.HOUR_OF_DAY),
                minute = c.get(Calendar.MINUTE),
                label = "Таймер $minutes мин",
                oneShot = true
            ),
            null
        )
    }

    fun testRing(a: Alarm) = safe { startRinging(ctx, a.id, a.label) }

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
            Column {
                if (!overlayOk) OverlayBanner(onClick = onOpenOverlay)
                LargeTopAppBar(
                    title = { Text("Будильник", fontWeight = FontWeight.SemiBold) },
                    actions = {
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Меню")
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Звук") },
                                    onClick = {
                                        menuOpen = false
                                        onOpenSound()
                                    }
                                )
                                // Кнопка проверки звука — только в режиме Test mode
                                if (settings.testMode) {
                                    DropdownMenuItem(
                                        text = { Text("Тест") },
                                        onClick = {
                                            menuOpen = false
                                            safe { AlarmPlayer.preview(ctx, settings) }
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Настройки") },
                                    onClick = {
                                        menuOpen = false
                                        onOpenSettings()
                                    }
                                )
                            }
                        }
                    },
                    scrollBehavior = scrollBehavior
                )
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editing = newAlarm(alarms) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Новый") }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Быстрый таймер",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            snoozed = SnoozeStore.load(ctx)
                            showSnoozed = true
                        }) {
                            Icon(Icons.Filled.ArrowDropDown, contentDescription = "Отложенные будильники")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 30).forEach { min ->
                            AssistChip(onClick = { quickTimer(min) }, label = { Text("$min мин") })
                        }
                    }
                }
            }

            if (alarms.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Пока нет будильников", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Создайте первый, чтобы не проспать.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = { editing = newAlarm(alarms) }) { Text("Создать будильник") }
                    }
                }
            } else {
                items(alarms, key = { it.id }) { alarm ->
                    AlarmCard(
                        alarm = alarm,
                        onToggle = { on -> saveAlarm(alarm.copy(enabled = on), alarm) },
                        onEdit = { editing = alarm },
                        onTest = { testRing(alarm) },
                        onDelete = { deleteAlarm(alarm) }
                    )
                }
            }
        }
    }

    if (showSnoozed) {
        SnoozedSheet(
            items = snoozed.filter { it.fireAt > System.currentTimeMillis() },
            onRingNow = { s ->
                safe {
                    AlarmScheduler.cancelSnooze(ctx, s.id, s.label)
                    startRinging(ctx, s.id, s.label)
                    snoozed = SnoozeStore.load(ctx)
                }
            },
            onCancel = { s ->
                safe {
                    AlarmScheduler.cancelSnooze(ctx, s.id, s.label)
                    snoozed = SnoozeStore.load(ctx)
                }
            },
            onDismiss = { showSnoozed = false }
        )
    }

    editing?.let { draft ->
        AlarmEditorSheet(
            alarm = draft,
            isNew = alarms.none { it.id == draft.id },
            onSave = { saved ->
                val previous = alarms.firstOrNull { it.id == saved.id }
                editing = null
                saveAlarm(saved, previous)
            },
            onDelete = {
                editing = null
                deleteAlarm(draft)
            },
            onDismiss = { editing = null }
        )
    }

    crash?.let { text ->
        val clipboard = LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { crash = null },
            title = { Text("Произошла ошибка") },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    Text(text, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { clipboard.setText(AnnotatedString(text)) }) { Text("Скопировать") }
            },
            dismissButton = {
                TextButton(onClick = { crash = null }) { Text("Закрыть") }
            }
        )
    }
}

/** Список отложенных будильников: можно сразу позвонить или отменить. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SnoozedSheet(
    items: List<Snoozed>,
    onRingNow: (Snoozed) -> Unit,
    onCancel: (Snoozed) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Отложенные будильники", style = MaterialTheme.typography.titleLarge)
            if (items.isEmpty()) {
                Text(
                    "Нет отложенных будильников",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                items.forEach { s ->
                    val c = Calendar.getInstance().apply { timeInMillis = s.fireAt }
                    val minsLeft = ((s.fireAt - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0L)
                    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(s.label, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Позвонит в ${timeText(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))} · через $minsLeft мин",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AssistChip(onClick = { onRingNow(s) }, label = { Text("Звонить сейчас") })
                                AssistChip(onClick = { onCancel(s) }, label = { Text("Отменить") })
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Красная полоса сверху: открывает настройки разрешения «Поверх других приложений». */
@Composable
fun OverlayBanner(onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.error,
        contentColor = MaterialTheme.colorScheme.onError,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                "Будильник не сможет показываться поверх других приложений",
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                "Нажмите, чтобы выдать разрешение «Поверх других приложений»",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AlarmCard(
    alarm: Alarm,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit
) {
    val active = alarm.enabled
    val bg = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(containerColor = bg)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = timeText(alarm.hour, alarm.minute),
                        style = MaterialTheme.typography.displayMedium,
                        color = fg
                    )
                    Text(alarm.label, style = MaterialTheme.typography.titleMedium, color = fg)
                    Text(
                        daysText(alarm),
                        style = MaterialTheme.typography.bodyMedium,
                        color = fg.copy(alpha = 0.8f)
                    )
                }
                Switch(checked = alarm.enabled, onCheckedChange = onToggle)
            }
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = onEdit, label = { Text("Изменить") })
                AssistChip(onClick = onTest, label = { Text("Проверить") })
                AssistChip(onClick = onDelete, label = { Text("Удалить") })
            }
        }
    }
}

/** Чип-переключатель, выбранное состояние окрашивается основным цветом темы. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PresetChip(selected: Boolean, label: String, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
        )
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AlarmEditorSheet(
    alarm: Alarm,
    isNew: Boolean,
    onSave: (Alarm) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    var draft by remember { mutableStateOf(alarm) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                if (isNew) "Новый будильник" else "Редактирование",
                style = MaterialTheme.typography.titleLarge
            )

            OutlinedButton(
                onClick = {
                    TimePickerDialog(
                        ctx,
                        { _, h, m -> draft = draft.copy(hour = h, minute = m) },
                        draft.hour,
                        draft.minute,
                        true
                    ).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Время: " + timeText(draft.hour, draft.minute),
                    style = MaterialTheme.typography.headlineSmall
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(-10, -1, 1, 10).forEach { step ->
                    OutlinedButton(
                        onClick = { draft = shiftTime(draft, step) },
                        modifier = Modifier.weight(1f)
                    ) { Text(if (step > 0) "+$step" else "$step") }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(-60, -30, 30, 60).forEach { step ->
                    OutlinedButton(
                        onClick = { draft = shiftTime(draft, step) },
                        modifier = Modifier.weight(1f)
                    ) { Text(if (step > 0) "+${step / 60}ч" else "${step / 60}ч") }
                }
            }
            TextButton(onClick = {
                val c = Calendar.getInstance()
                draft = draft.copy(hour = c.get(Calendar.HOUR_OF_DAY), minute = c.get(Calendar.MINUTE))
            }) { Text("Выставить текущее время") }

            OutlinedTextField(
                value = draft.label,
                onValueChange = { draft = draft.copy(label = it) },
                label = { Text("Название") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text("Повтор", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PresetChip(
                    selected = !draft.oneShot && draft.days.isEmpty(),
                    label = "Каждый день"
                ) { draft = draft.copy(days = emptySet(), oneShot = false) }
                PresetChip(
                    selected = !draft.oneShot && draft.days == WORKDAYS,
                    label = "Будни"
                ) { draft = draft.copy(days = WORKDAYS, oneShot = false) }
                PresetChip(
                    selected = !draft.oneShot && draft.days == WEEKEND,
                    label = "Выходные"
                ) { draft = draft.copy(days = WEEKEND, oneShot = false) }
                PresetChip(
                    selected = draft.oneShot,
                    label = "Один раз"
                ) { draft = draft.copy(oneShot = true) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WEEK.forEach { (day, name) ->
                    FilterChip(
                        selected = day in draft.days,
                        onClick = {
                            draft = draft.copy(
                                days = if (day in draft.days) draft.days - day else draft.days + day,
                                oneShot = false
                            )
                        },
                        label = { Text(name) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!isNew) {
                    TextButton(onClick = onDelete) {
                        Text("Удалить", color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Отмена") }
                Button(onClick = { onSave(draft) }) { Text("Сохранить") }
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
