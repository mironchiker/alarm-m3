package com.example.alarmm3

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as SystemSettings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    overlayOk: Boolean,
    onChange: (AppSettings) -> Unit,
    onBack: () -> Unit,
    onOpenOverlay: () -> Unit,
    onOpenSound: () -> Unit,
    onTestRing: () -> Unit,
    onResetSettings: () -> Unit,
    onDeleteAlarms: () -> Unit
) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    BackHandler(onBack = onBack)

    var versionTaps by remember { mutableStateOf(0) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var journal by remember { mutableStateOf(RingLog.read(ctx)) }
    var report by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Настройки") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Назад") } }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionTitle("Показ будильника")

            if (!overlayOk) {
                Button(
                    onClick = onOpenOverlay,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Разрешить «Поверх других приложений»") }
            }

            SwitchRow(
                title = "Всегда поверх приложений",
                subtitle = "Экран звонка открывается поверх всего, даже когда пользуешься телефоном. Выключено — только уведомление.",
                checked = settings.alwaysOverlay,
                onChecked = { onChange(settings.copy(alwaysOverlay = it)) }
            )

            Text("Отложить по умолчанию", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15).forEach { m ->
                    FilterChip(
                        selected = settings.snoozeMin == m,
                        onClick = { onChange(settings.copy(snoozeMin = m)) },
                        label = { Text("$m мин") }
                    )
                }
            }

            Text("Авто-стоп через", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 3, 5, 10).forEach { m ->
                    FilterChip(
                        selected = settings.autoStopMin == m,
                        onClick = { onChange(settings.copy(autoStopMin = m)) },
                        label = { Text("$m мин") }
                    )
                }
            }

            SectionTitle("Оформление")

            Text("Тёмная тема", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("system" to "Как в системе", "light" to "Светлая", "dark" to "Тёмная").forEach { (id, name) ->
                    FilterChip(
                        selected = settings.darkMode == id,
                        onClick = { onChange(settings.copy(darkMode = id)) },
                        label = { Text(name) }
                    )
                }
            }

            Text("Цветовая тема", style = MaterialTheme.typography.labelLarge)
            Themes.options.forEach { opt ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onChange(settings.copy(themeId = opt.id)) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .background(opt.seed ?: MaterialTheme.colorScheme.outline, CircleShape)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(opt.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    RadioButton(selected = settings.themeId == opt.id, onClick = null)
                }
            }

            SectionTitle("Звук")
            OutlinedButton(onClick = onOpenSound, modifier = Modifier.fillMaxWidth()) {
                Text("Настроить мелодию, громкость и вибрацию")
            }

            SectionTitle("О приложении")
            Text(
                "Будильник · версия 1.1 (2)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable {
                    versionTaps++
                    if (versionTaps >= 5 && !settings.devUnlocked) {
                        onChange(settings.copy(devUnlocked = true))
                        Toast.makeText(ctx, "Режим разработчика открыт", Toast.LENGTH_SHORT).show()
                    }
                }.padding(vertical = 8.dp)
            )

            if (settings.devUnlocked) {
                SectionTitle("Test mode")
                SwitchRow(
                    title = "Test mode",
                    subtitle = "Показывает, как сработал будильник: поверх экрана, заблокирован ли телефон, режим показа.",
                    checked = settings.testMode,
                    onChecked = { onChange(settings.copy(testMode = it)) }
                )
                if (settings.testMode) {
                    Button(onClick = onTestRing, modifier = Modifier.fillMaxWidth()) {
                        Text("Проверить полный экран")
                    }
                }

                SectionTitle("Диагностика")
                Button(
                    onClick = { report = RingLog.fullReport(ctx) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Полный отчёт (для копирования)") }

                Text("Состояние телефона сейчас", style = MaterialTheme.typography.labelLarge)
                Text(
                    RingLog.deviceState(ctx),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace
                )
                Text("Журнал звонков", style = MaterialTheme.typography.labelLarge)
                Text(
                    journal,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = { journal = RingLog.read(ctx) }) { Text("Обновить") }
                    OutlinedButton(onClick = {
                        clipboard.setText(AnnotatedString(RingLog.read(ctx)))
                        Toast.makeText(ctx, "Журнал скопирован", Toast.LENGTH_SHORT).show()
                    }) { Text("Скопировать") }
                    OutlinedButton(onClick = {
                        RingLog.clear(ctx)
                        journal = RingLog.read(ctx)
                    }) { Text("Очистить") }
                }
                OutlinedButton(
                    onClick = { openSystem(ctx, SystemSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, false) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Настройки батареи") }
                OutlinedButton(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= 34) {
                            openSystem(ctx, "android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", true)
                        } else {
                            openSystem(ctx, SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, true)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Полноэкранные уведомления") }

                SectionTitle("Опасная зона")
                OutlinedButton(onClick = { confirmReset = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Сбросить настройки")
                }
                OutlinedButton(
                    onClick = { confirmDelete = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Удалить все будильники") }
            }

            Spacer(Modifier.height(32.dp))
        }
    }

    report?.let { text ->
        AlertDialog(
            onDismissRequest = { report = null },
            title = { Text("Полный отчёт") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(text))
                    Toast.makeText(ctx, "Отчёт скопирован", Toast.LENGTH_SHORT).show()
                }) { Text("Скопировать") }
            },
            dismissButton = { TextButton(onClick = { report = null }) { Text("Закрыть") } }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить все будильники?") },
            text = { Text("Это действие нельзя отменить.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDeleteAlarms()
                }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена") } }
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Сбросить настройки?") },
            text = { Text("Тема, звук и остальные параметры вернутся к значениям по умолчанию. Будильники останутся.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    onResetSettings()
                }) { Text("Сбросить") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Отмена") } }
        )
    }
}

/** Открывает системный экран настроек. [withPackage] — открыть конкретно для этого приложения. */
private fun openSystem(ctx: Context, action: String, withPackage: Boolean) {
    val intent = if (withPackage) {
        Intent(action, Uri.parse("package:${ctx.packageName}"))
    } else {
        Intent(action)
    }
    try {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        ctx.startActivity(
            Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 16.dp)
    )
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}
