package de.herrweigt.arbeitszeit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import java.util.Locale

private fun hhmm(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(Calc.ZONE).format(DateTimeFormatter.ofPattern("HH:mm"))

/** Eine Ansicht fuer alles: Woche, ausgewaehlter Tag, Stundenplan und Kategorien. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    data: Data,
    date: LocalDate,
    now: Long,
    syncing: Boolean,
    onDate: (LocalDate) -> Unit,
    onToggle: () -> Unit,
    onSync: () -> Unit,
    onSettings: () -> Unit,
    onAddSession: (Session) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onSessionCat: (Long, String) -> Unit,
    onRunningCat: (String) -> Unit,
    onToggleLesson: (Lesson) -> Unit,
) {
    val today = LocalDate.now(Calc.ZONE)
    val isToday = date == today
    val monday = Calc.monday(date)
    val week = Calc.week(data, date, now)
    val day = Calc.day(data, date, now)
    val running = data.runningSince != 0L
    val okC = okColor()
    val overC = overColor()
    val over = day.total > day.sollMs

    var showAdd by remember { mutableStateOf(false) }
    var editStart by remember { mutableStateOf<Long?>(null) }

    val kw = date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
    val range = monday.format(DateTimeFormatter.ofPattern("d.M.")) + " – " +
        monday.plusDays(6).format(DateTimeFormatter.ofPattern("d.M."))
    val heading = date.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN))

    val dayStart = Calc.dayStart(date)
    val dayEnd = Calc.dayStart(date.plusDays(1))
    val sessions = data.sessions.filter { it.end > dayStart && it.start < dayEnd }.sortedBy { it.start }
    val weekCats = Calc.weekCategories(data, date, now).entries.sortedByDescending { it.value }
    val maxCat = weekCats.maxOfOrNull { it.value } ?: 1L

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Arbeitszeit") },
                actions = {
                    IconButton(onClick = onSync, enabled = !syncing) {
                        Icon(Icons.Default.Refresh, contentDescription = "Stundenplan aktualisieren")
                    }
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Einstellungen")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onToggle,
                containerColor = if (running) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                contentColor = if (running) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                icon = {
                    if (running) {
                        Box(Modifier.size(14.dp).background(LocalContentColor.current, RoundedCornerShape(3.dp)))
                    } else {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                    }
                },
                text = { Text(if (running) "Ende  " + Calc.fmtSec(now - data.runningSince) else "Start") },
            )
        },
    ) { pad ->
        Column(
            modifier = Modifier
                .padding(pad)
                .pointerInput(date) {
                    var total = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { total = 0f },
                        onDragEnd = {
                            if (total > 120f) onDate(date.minusDays(1)) else if (total < -120f) onDate(date.plusDays(1))
                        },
                        onHorizontalDrag = { _, dx -> total += dx },
                    )
                }
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Wochenauswahl
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onDate(date.minusDays(7)) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Vorherige Woche")
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("KW $kw", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(range, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { onDate(date.plusDays(7)) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Nächste Woche")
                }
            }
            if (monday != Calc.monday(today)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    AssistChip(onClick = { onDate(today) }, label = { Text("Zur aktuellen Woche") })
                }
            }

            // Wochenbalken
            SoftCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Arbeitszeit pro Tag",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    WeekChip(week)
                }
                Spacer(Modifier.height(8.dp))
                WeekChart(data, monday, date, now, onDate)
                HorizontalDivider(Modifier.padding(vertical = 10.dp))
                Text(
                    "Saldo bis heute " + Calc.fmtSigned(week.ist - week.sollToDate) + " h",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            // Ausgewaehlter Tag
            SoftCard {
                Text(heading, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(Calc.fmt(day.total), fontSize = 44.sp, fontWeight = FontWeight.Bold)
                    Text(
                        " h",
                        Modifier.padding(bottom = 8.dp),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val frac = when {
                    day.sollMs > 0L -> (day.total.toFloat() / day.sollMs).coerceIn(0f, 1f)
                    day.total > 0L -> 1f
                    else -> 0f
                }
                LinearProgressIndicator(
                    progress = frac,
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                    color = if (over) overC else okC,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        "Soll ${Calc.fmt(day.sollMs)} h" + (day.freeName?.let { " · $it" } ?: ""),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (over) {
                        Text(
                            "+" + Calc.fmt(day.total - day.sollMs) + " h",
                            color = overC,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Text(
                    "Unterricht ${Calc.fmt(day.lessonMs)} · Sonstiges ${Calc.fmt(day.workMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (running && isToday) {
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    Text(
                        "Läuft seit ${hhmm(data.runningSince)} – Kategorie",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Spacer(Modifier.height(6.dp))
                    CategoryChips(data.runningCat, onRunningCat)
                }

                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Sonstige Zeiten",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    TextButton(onClick = { showAdd = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Nachtragen")
                    }
                }
                if (sessions.isEmpty()) {
                    Text(
                        "Noch nichts erfasst. Mit „Nachtragen“ kannst du auch vergangene Tage ergänzen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                for (s in sessions) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { editStart = s.start }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(10.dp).background(Cats.color(s.cat), CircleShape))
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(Cats.label(s.cat), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "${hhmm(s.start)}–${hhmm(s.end)} · ${Calc.fmt(s.end - s.start)} h",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { onDeleteSession(s.start) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Löschen")
                        }
                    }
                }
            }

            // Stundenplan der Woche
            SoftCard {
                Text("Stundenplan", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                WeekGrid(data, monday, date, onSelect = onDate, onToggle = onToggleLesson)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Gefüllt = zählt als Arbeitszeit, Umriss = zählt nicht. Präsenz zählt standardmäßig nicht. " +
                        "Stunde antippen zum Umschalten.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Wochenzeit nach Kategorien
            if (weekCats.isNotEmpty()) {
                SoftCard {
                    Text("Diese Woche nach Kategorie", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    for ((name, ms) in weekCats) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text(Calc.fmt(ms) + " h", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End)
                            }
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = (ms.toFloat() / maxCat).coerceIn(0f, 1f),
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = Cats.color(name),
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        )
                        }
                    }
                }
            }
            Spacer(Modifier.height(88.dp))
        }
    }

    if (showAdd) {
        AddDialog(
            data = data,
            date = date,
            onDismiss = { showAdd = false },
            onAdd = {
                onAddSession(it)
                showAdd = false
            },
        )
    }
    val editing = editStart
    if (editing != null) {
        SessionCatDialog(
            current = sessions.firstOrNull { it.start == editing }?.cat ?: "",
            onDismiss = { editStart = null },
            onPick = {
                onSessionCat(editing, it)
                editStart = null
            },
        )
    }
}
