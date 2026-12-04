package com.takazch.schedulewidget

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ScheduleApp(
                onSyncWidget = {
                    ScheduleWidgetProvider.updateAllWidgets(this)
                }
            )
        }
    }
}

private data class DayOption(
    val day: DayOfWeek,
    val shortLabel: String,
    val fullLabel: String
)

private val schoolDays = listOf(
    DayOption(DayOfWeek.MONDAY, "ПН", "Понедельник"),
    DayOption(DayOfWeek.TUESDAY, "ВТ", "Вторник"),
    DayOption(DayOfWeek.WEDNESDAY, "СР", "Среда"),
    DayOption(DayOfWeek.THURSDAY, "ЧТ", "Четверг"),
    DayOption(DayOfWeek.FRIDAY, "ПТ", "Пятница"),
    DayOption(DayOfWeek.SATURDAY, "СБ", "Суббота")
)

private val presetAccents = listOf(
    "#E11D48",
    "#2563EB",
    "#16A34A",
    "#D97706",
    "#9333EA"
)

private fun parseComposeColor(hex: String, fallback: Color): Color {
    return try {
        val normalized = if (hex.startsWith("#")) hex else "#$hex"
        Color(android.graphics.Color.parseColor(normalized))
    } catch (_: Exception) {
        fallback
    }
}

private fun buildScheme(isDark: Boolean, accentHex: String): ColorScheme {
    val accent = parseComposeColor(accentHex, Color(0xFFE11D48))
    return if (isDark) {
        darkColorScheme(
            primary = accent,
            onPrimary = Color.White,
            background = Color(0xFF111115),
            surface = Color(0xFF1A1A20)
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = Color.White,
            background = Color(0xFFF6F6F9),
            surface = Color.White
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleApp(onSyncWidget: () -> Unit) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val loadedSchedule = remember { ScheduleRepository.loadSchedule(context) }
    val loadedSettings = remember { ScheduleRepository.loadSettings(context) }

    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedDayIndex by remember { mutableIntStateOf(0) }

    val scheduleState = remember {
        mutableStateMapOf<DayOfWeek, List<String>>().apply {
            for (opt in schoolDays) {
                put(opt.day, loadedSchedule[opt.day]?.toMutableList() ?: MutableList(7) { "-" })
            }
        }
    }

    var isDarkTheme by remember { mutableStateOf(loadedSettings.isDarkTheme) }
    var accentHex by remember { mutableStateOf(loadedSettings.accentHex) }
    var autoSyncCalendar by remember { mutableStateOf(loadedSettings.autoSyncCalendar) }
    var calendarId by remember { mutableStateOf(loadedSettings.calendarId) }

    var bgHex by remember { mutableStateOf(loadedSettings.colors.bgHex) }
    var statusHex by remember { mutableStateOf(loadedSettings.colors.statusHex) }
    var titleHex by remember { mutableStateOf(loadedSettings.colors.titleHex) }
    var timerHex by remember { mutableStateOf(loadedSettings.colors.timerHex) }
    var nextHex by remember { mutableStateOf(loadedSettings.colors.nextHex) }

    fun applyMapToState(map: Map<DayOfWeek, List<String>>) {
        for (opt in schoolDays) {
            val dayLessons = map[opt.day].orEmpty()
            scheduleState[opt.day] = MutableList(7) { idx ->
                dayLessons.getOrElse(idx) { "-" }.ifBlank { "-" }
            }
        }
    }

    fun persistAll(message: String, overrideAutoSync: Boolean = autoSyncCalendar) {
        val cleanMap = scheduleState.mapValues { entry ->
            List(7) { idx -> entry.value.getOrElse(idx) { "-" }.ifBlank { "-" } }
        }
        ScheduleRepository.saveSchedule(context, cleanMap)
        ScheduleRepository.saveSettings(
            context,
            AppSettings(
                isDarkTheme = isDarkTheme,
                accentHex = accentHex,
                colors = WidgetColors(
                    bgHex = bgHex.trim(),
                    statusHex = statusHex.trim(),
                    titleHex = titleHex.trim(),
                    timerHex = timerHex.trim(),
                    nextHex = nextHex.trim()
                ),
                autoSyncCalendar = overrideAutoSync,
                calendarId = calendarId
            )
        )
        onSyncWidget()
        scope.launch {
            snackbarHostState.showSnackbar(message)
        }
    }

    fun syncFromCalendarNow() {
        val synced = ScheduleRepository.syncScheduleFromCalendar(context, calendarId)
        applyMapToState(synced)
        persistAll("Синхронизировано с календарём", overrideAutoSync = autoSyncCalendar)
    }

    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            autoSyncCalendar = true
            val synced = ScheduleRepository.syncScheduleFromCalendar(context, calendarId)
            applyMapToState(synced)
            persistAll("Автосинхронизация с календарём включена", overrideAutoSync = true)
        } else {
            autoSyncCalendar = false
            persistAll("Доступ к календарю не выдан", overrideAutoSync = false)
        }
    }

    MaterialTheme(colorScheme = buildScheme(isDarkTheme, accentHex)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = if (selectedTab == 0) "Расписание • 10Г" else "Оформление и виджет",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                if (autoSyncCalendar && ScheduleRepository.hasCalendarPermission(context)) {
                                    syncFromCalendarNow()
                                } else {
                                    persistAll("Виджет обновлён")
                                }
                            }
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Обновить виджет")
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                        label = { Text("Уроки") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.Palette, contentDescription = null) },
                        label = { Text("Темы и цвета") }
                    )
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            if (selectedTab == 0) {
                val activeDay = schoolDays[selectedDayIndex]
                val currentDayLessons = scheduleState[activeDay.day] ?: List(7) { "-" }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(innerPadding)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        schoolDays.forEachIndexed { index, option ->
                            FilterChip(
                                selected = index == selectedDayIndex,
                                onClick = { selectedDayIndex = index },
                                label = { Text(option.shortLabel, fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = activeDay.fullLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedButton(
                            onClick = {
                                val templateList = ScheduleRepository.schoolTemplate10G[activeDay.day]
                                    ?: List(7) { "-" }
                                scheduleState[activeDay.day] = templateList.toMutableList()
                            }
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Шаблон 10Г")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(ScheduleRepository.defaultBells) { idx, bell ->
                            val lessonValue = currentDayLessons.getOrElse(idx) { "-" }
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surface
                                ),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "Урок ${bell.lessonNumber} • ${bell.start}-${bell.end}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    OutlinedTextField(
                                        value = lessonValue,
                                        onValueChange = { updatedText ->
                                            val updatedList = currentDayLessons.toMutableList()
                                            updatedList[idx] = updatedText
                                            scheduleState[activeDay.day] = updatedList
                                        },
                                        singleLine = true,
                                        placeholder = { Text("Название предмета или -") },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Button(
                        onClick = { persistAll("Расписание сохранено и отправлено в виджет") },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Сохранить расписание", fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(innerPadding)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = "Календарь и синхронизация",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Автосинхронизация с календарём")
                                    Switch(
                                        checked = autoSyncCalendar,
                                        onCheckedChange = { enabled ->
                                            if (enabled) {
                                                if (ScheduleRepository.hasCalendarPermission(context)) {
                                                    autoSyncCalendar = true
                                                    syncFromCalendarNow()
                                                } else {
                                                    calendarPermissionLauncher.launch(
                                                        Manifest.permission.READ_CALENDAR
                                                    )
                                                }
                                            } else {
                                                autoSyncCalendar = false
                                                persistAll("Автосинхронизация выключена", overrideAutoSync = false)
                                            }
                                        }
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = {
                                        if (ScheduleRepository.hasCalendarPermission(context)) {
                                            syncFromCalendarNow()
                                        } else {
                                            calendarPermissionLauncher.launch(
                                                Manifest.permission.READ_CALENDAR
                                            )
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Sync, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Синхронизировать сейчас")
                                }
                            }
                        }
                    }

                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = "Тема приложения",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Тёмная тема")
                                    Switch(
                                        checked = isDarkTheme,
                                        onCheckedChange = { isDarkTheme = it }
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("Акцентный цвет", style = MaterialTheme.typography.labelLarge)
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    presetAccents.forEach { hex ->
                                        val c = parseComposeColor(hex, Color.Red)
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(c)
                                                .clickable { accentHex = hex }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Цвета виджета (HEX)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                ColorHexField("Фон виджета", bgHex) { bgHex = it }
                                ColorHexField("Цвет статуса (Урок / Перемена)", statusHex) { statusHex = it }
                                ColorHexField("Цвет названия урока", titleHex) { titleHex = it }
                                ColorHexField("Цвет таймера", timerHex) { timerHex = it }
                                ColorHexField("Цвет строки «Далее»", nextHex) { nextHex = it }
                            }
                        }
                    }

                    item {
                        Button(
                            onClick = { persistAll("Настройки темы и цветов применены") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Применить к приложению и виджету", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorHexField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    val previewColor = parseComposeColor(value, Color.Gray)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(previewColor)
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
    }
}
