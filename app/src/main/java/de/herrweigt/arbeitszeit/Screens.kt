package de.herrweigt.arbeitszeit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import java.util.Locale

private fun hhmm(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(Calc.ZONE).format(DateTimeFormatter.ofPattern("HH:mm"))

/** Tag: grosse Karte mit Start/Ende, Wochenstreifen, sonstige Zeiten und Nachtragen. */
@Composable
fun DayScreen(
    data: Data,
    date: LocalDate,
    now: Long,
    onDate: (LocalDate) -> Unit,
    onToggle: () -> Unit,
    onAddSession: (Session) -> Unit,
    onDeleteSession: (Long) -> Unit,
) {
    val today = LocalDate.now(Calc.ZONE)
    val isToday = date == today
    val day = Calc.day(data, date, now)
    val week = Calc.week(data, date, now)
    val running = data.runningSince != 0L
    var showAdd by remember { mutableStateOf(false) }

    val dayStart = Calc.dayStart(date)
    val dayEnd = Calc.dayStart(date.plusDays(1))
    val sessions = data.sessions.filter { it.end > dayStart && it.start < dayEnd }.sortedBy { it.start }
    val heading = if (isToday) "Heute" else date.format(DateTimeFormatter.ofPattern("EEEE", Locale.GERMAN))
    val sub = date.format(DateTimeFormatter.ofPattern("d. MMMM yyyy", Locale.GERMAN))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Arbeitszeit", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            WeekChip(week)
        }

        DayStrip(Calc.monday(date), date, today, onDate)

        HeroCard(
            day = day,
            title = heading,
            isToday = isToday,
            running = running,
            runningSince = data.runningSince,
            now = now,
            onToggle = onToggle,
        )

        SoftCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Sonstige Arbeitszeit",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                TextButton(onClick = { showAdd = true }) { Text("＋ Nachtragen") }
            }
            if (sessions.isEmpty() && !(running && isToday)) {
                Text(
                    "Noch nichts erfasst. Mit „Nachtragen“ kannst du auch vergangene Tage ergänzen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                Text("Läuft seit ${hhmm(data.runningSince)}", color = MaterialTheme.colorScheme.primary)
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showAdd) {
        AddDialog(
            date = date,
            onDismiss = { showAdd = false },
            onAdd = {
                onAddSession(it)
                showAdd = false
            },
        )
    }
}

/** Woche: Balkendiagramm und anklickbarer Stundenplan. */
@Composable
fun WeekScreen(
    data: Data,
    date: LocalDate,
    now: Long,
    onDate: (LocalDate) -> Unit,
    onToggleLesson: (Lesson) -> Unit,
) {
    val today = LocalDate.now(Calc.ZONE)
    val monday = Calc.monday(date)
    val week = Calc.week(data, date, now)
    val kw = date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
    val range = monday.format(DateTimeFormatter.ofPattern("d.M.")) + " – " +
        monday.plusDays(6).format(DateTimeFormatter.ofPattern("d.M."))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Woche $kw", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(range, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            WeekChip(week)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { onDate(date.minusDays(7)) }) { Text("‹ Vorherige") }
            TextButton(onClick = { onDate(today) }) { Text("Diese Woche") }
            TextButton(onClick = { onDate(date.plusDays(7)) }) { Text("Nächste ›") }
        }

        SoftCard {
            Text("Arbeitszeit pro Tag", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            WeekChart(data, monday, date, now, onDate)
            HorizontalDivider(Modifier.padding(vertical = 10.dp))
            Text(
                "Ist ${Calc.fmt(week.ist)} h · Soll ${Calc.fmt(week.soll)} h · Saldo bis heute " +
                    Calc.fmtSigned(week.ist - week.sollToDate) + " h",
                style = MaterialTheme.typography.bodyMedium,
            )
        }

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
        Spacer(Modifier.height(8.dp))
    }
}
