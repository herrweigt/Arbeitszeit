package de.herrweigt.arbeitszeit

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Scheduler.ensure(this)
        setContent {
            AppTheme { Root() }
        }
    }
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = if (Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    } else {
        if (dark) darkColorScheme() else lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            content()
        }
    }
}

@Composable
fun Root() {
    val ctx = LocalContext.current
    val repo = remember { Repo(ctx) }
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var date by remember { mutableStateOf(LocalDate.now(Calc.ZONE)) }
    var settings by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    fun sync() {
        if (busy) return
        busy = true
        status = "Aktualisiere …"
        scope.launch {
            val r = Sync.run(ctx)
            status = r.text
            busy = false
            version++
        }
    }

    LaunchedEffect(Unit) {
        if (repo.icalUrl.isNotBlank() && System.currentTimeMillis() - repo.lastSync > 3_600_000L) sync()
    }

    BackHandler(enabled = settings) { settings = false }

    val data = remember(version, now / 1000) { repo.load() }

    if (settings) {
        SettingsScreen(
            repo = repo,
            status = status,
            busy = busy,
            onSync = { sync() },
            onBack = {
                settings = false
                version++
            },
        )
    } else {
        MainScreen(
            data = data,
            date = date,
            now = now,
            status = status,
            busy = busy,
            lastSync = repo.lastSync,
            onDate = { date = it },
            onToggle = {
                repo.toggle(System.currentTimeMillis())
                version++
                scope.launch { TimeWidget().updateAll(ctx) }
            },
            onCancelToggle = { key ->
                repo.toggleCancelled(key)
                version++
                scope.launch { TimeWidget().updateAll(ctx) }
            },
            onDeleteSession = { start ->
                repo.deleteSession(start)
                version++
                scope.launch { TimeWidget().updateAll(ctx) }
            },
            onSync = { sync() },
            onSettings = { settings = true },
        )
    }
}

private fun hhmm(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(Calc.ZONE).format(DateTimeFormatter.ofPattern("HH:mm"))

private fun minToText(min: Int): String = "%02d:%02d".format(min / 60, min % 60)

@Composable
fun MainScreen(
    data: Data,
    date: LocalDate,
    now: Long,
    status: String,
    busy: Boolean,
    lastSync: Long,
    onDate: (LocalDate) -> Unit,
    onToggle: () -> Unit,
    onCancelToggle: (String) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onSync: () -> Unit,
    onSettings: () -> Unit,
) {
    val today = LocalDate.now(Calc.ZONE)
    val isToday = date == today
    val day = Calc.day(data, date, now)
    val week = Calc.week(data, date, now)
    val running = data.runningSince != 0L
    val label = date.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", Locale.GERMAN))

    val dayStart = date.atStartOfDay(Calc.ZONE).toInstant().toEpochMilli()
    val dayEnd = date.plusDays(1).atStartOfDay(Calc.ZONE).toInstant().toEpochMilli()
    val sessions = data.sessions.filter { it.end > dayStart && it.start < dayEnd }.sortedBy { it.start }
    val lessons = data.lessons[date].orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Arbeitszeit", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            TextButton(onClick = onSettings) { Text("Einstellungen") }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onDate(date.minusDays(1)) }) { Text("◀") }
            Text(label, Modifier.weight(1f), textAlign = TextAlign.Center)
            TextButton(onClick = { onDate(date.plusDays(1)) }) { Text("▶") }
        }
        if (!isToday) {
            TextButton(onClick = { onDate(today) }) { Text("Zu heute springen") }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(if (isToday) "Heute" else "Dieser Tag", style = MaterialTheme.typography.labelLarge)
                Text(Calc.fmt(day.total) + " h", fontSize = 40.sp, fontWeight = FontWeight.Bold)
                Text("Unterricht ${Calc.fmt(day.lessonMs)} · Sonstiges ${Calc.fmt(day.workMs)}")
                val free = day.freeName
                Text("Soll ${Calc.fmt(day.sollMs)}" + (if (free != null) " · $free" else ""))
            }
        }

        if (isToday) {
            Button(
                onClick = onToggle,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                colors = if (running) {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) {
                Text(
                    if (running) "Stopp · läuft ${Calc.fmtSec(now - data.runningSince)}" else "Arbeitszeit starten",
                    fontSize = 18.sp,
                )
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Woche", style = MaterialTheme.typography.labelLarge)
                Text("Ist ${Calc.fmt(week.ist)} h von Soll ${Calc.fmt(week.soll)} h")
                Text("Saldo bis heute: ${Calc.fmtSigned(week.ist - week.sollToDate)} h")
            }
        }

        Text("Unterricht (Haken = zählt als Arbeitszeit)", style = MaterialTheme.typography.titleSmall)
        if (lessons.isEmpty()) {
            Text(if (day.freeName != null) "Keine Stunden · ${day.freeName}" else "Keine Stunden im Plan")
        }
        for (l in lessons) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = l.key !in data.cancelled, onCheckedChange = { onCancelToggle(l.key) })
                Text(
                    "${minToText(l.startMin)}–${minToText(l.endMin)} · ${l.title}" +
                        (if (l.room.isNotBlank()) " · ${l.room}" else ""),
                )
            }
        }

        HorizontalDivider()
        Text("Sonstige Arbeitszeit", style = MaterialTheme.typography.titleSmall)
        if (sessions.isEmpty() && !(running && isToday)) {
            Text("Noch nichts erfasst")
        }
        for (s in sessions) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${hhmm(s.start)}–${hhmm(s.end)} · ${Calc.fmt(s.end - s.start)} h",
                    Modifier.weight(1f),
                )
                TextButton(onClick = { onDeleteSession(s.start) }) { Text("Löschen") }
            }
        }
        if (running && isToday) {
            Text("Läuft seit ${hhmm(data.runningSince)}")
        }

        HorizontalDivider()
        Button(onClick = onSync, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text("Stundenplan und Ferien aktualisieren")
        }
        if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
        if (lastSync > 0L) {
            val stamp = Instant.ofEpochMilli(lastSync).atZone(Calc.ZONE)
                .format(DateTimeFormatter.ofPattern("dd.MM. HH:mm"))
            Text("Zuletzt aktualisiert: $stamp", style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun SettingsScreen(
    repo: Repo,
    status: String,
    busy: Boolean,
    onSync: () -> Unit,
    onBack: () -> Unit,
) {
    var url by remember { mutableStateOf(repo.icalUrl) }
    var soll by remember { mutableStateOf(repo.sollHours.toString()) }

    fun save() {
        repo.icalUrl = url
        repo.sollHours = (soll.replace(',', '.').toFloatOrNull() ?: 40f).coerceIn(1f, 80f)
    }

    BackHandler { save(); onBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Einstellungen", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("iCal-Link aus WebUntis") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "Der Link enthält einen Zugangstoken. Er bleibt nur auf diesem Gerät und wird ausschließlich " +
                "zum Abruf deines Stundenplans bei WebUntis verwendet.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            value = soll,
            onValueChange = { soll = it },
            label = { Text("Wochensoll in Stunden") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "Das Tagessoll ist ein Fünftel davon. An Wochenenden, Ferien und Feiertagen in Bayern ist es 0.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(
            onClick = { save(); onSync() },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Speichern und aktualisieren") }
        TextButton(onClick = { save(); onBack() }) { Text("Zurück") }
        if (status.isNotBlank()) Text(status)
    }
}
