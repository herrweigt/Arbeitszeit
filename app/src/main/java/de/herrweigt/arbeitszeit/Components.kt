package de.herrweigt.arbeitszeit

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

val DAY_NAMES = arrayOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So")

@Composable
fun SoftCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

/** Kleine, gut sichtbare Wochensumme: gruen innerhalb des Wochensolls, rot darueber. */
@Composable
fun WeekChip(week: WeekSummary) {
    val color = if (week.ist > week.soll) overColor() else okColor()
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.15f)) {
        Text(
            "Woche ${Calc.fmt(week.ist)} / ${Calc.fmt(week.soll)} h",
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun CategoryChips(selected: String, onSelect: (String) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (c in Cats.choices) {
            FilterChip(
                selected = Cats.label(selected) == c,
                onClick = { onSelect(c) },
                label = { Text(c) },
                leadingIcon = { Box(Modifier.size(10.dp).background(Cats.color(c), CircleShape)) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddDialog(data: Data, date: LocalDate, onDismiss: () -> Unit, onAdd: (Session) -> Unit) {
    // Fuer heute: die letzte Stunde bis jetzt (auf 5 Minuten gerundet), sonst 17 bis 18 Uhr.
    val defaults = remember(date) {
        val z = java.time.ZonedDateTime.now(Calc.ZONE)
        val end = (z.hour * 60 + z.minute) / 5 * 5
        if (date == z.toLocalDate() && end >= 60) end - 60 to end else 17 * 60 to 18 * 60
    }
    var from by remember { mutableIntStateOf(defaults.first) }
    var to by remember { mutableIntStateOf(defaults.second) }
    /** Summe der angetippten Schnellknoepfe, 0 = keiner. */
    var quick by remember { mutableIntStateOf(0) }
    var cat by remember { mutableStateOf(Cats.SONSTIGES) }
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Zeit nachtragen") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(date.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", Locale.GERMAN)))
                Text("Dauer schnell addieren", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((minutes, name) in listOf(15 to "+15 min", 30 to "+30 min", 45 to "+45 min", 60 to "+1 h")) {
                        FilledTonalButton(
                            onClick = {
                                quick = minOf(quick + minutes, 12 * 60)
                                val slot = QuickTime.slot(data, date, System.currentTimeMillis(), defaults.second, quick)
                                from = slot.first
                                to = slot.second
                                error = ""
                            },
                        ) { Text(name) }
                    }
                    if (quick > 0) {
                        TextButton(
                            onClick = {
                                quick = 0
                                from = defaults.first
                                to = defaults.second
                            },
                        ) { Text("Zurücksetzen") }
                    }
                }
                Text(
                    "Dauer " + Calc.fmt((to - from).coerceAtLeast(0) * 60_000L) + " h",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeField("Von", from, Modifier.weight(1f)) {
                        // Dauer beibehalten, wenn der Beginn verschoben wird
                        val length = (to - from).coerceAtLeast(15)
                        quick = 0
                        from = it
                        to = minOf(it + length, 23 * 60 + 59)
                        error = ""
                    }
                    TimeField("Bis", to, Modifier.weight(1f)) {
                        quick = 0
                        to = it
                        error = ""
                    }
                }
                val doubled = QuickTime.overlap(data, date, System.currentTimeMillis(), from, to)
                if (doubled > 0) {
                    Text(
                        Calc.fmt(doubled * 60_000L) + " h davon sind schon als Unterricht, Anwesenheit oder andere " +
                            "Zeit erfasst und zählen nicht doppelt.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text("Kategorie", style = MaterialTheme.typography.labelLarge)
                CategoryChips(cat) { cat = it }
                if (error.isNotBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (to <= from) {
                        error = "Das Ende muss nach dem Beginn liegen."
                    } else {
                        onAdd(Session(Calc.atMin(date, from), Calc.atMin(date, to), cat))
                    }
                },
            ) { Text("Hinzufügen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
fun SessionCatDialog(current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kategorie wählen") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                CategoryChips(current) { onPick(it) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

/** Balken pro Tag. Gruen = innerhalb des Tagessolls, Rot = Soll ueberschritten. Der Strich ist das Tagessoll. */
@Composable
fun WeekChart(data: Data, monday: LocalDate, selected: LocalDate, now: Long, onSelect: (LocalDate) -> Unit) {
    val today = LocalDate.now(Calc.ZONE)
    val days = (0 until 7).map { monday.plusDays(it.toLong()) }
    val sums = days.map { Calc.day(data, it, now) }
    val maxMs = maxOf(sums.maxOf { maxOf(it.total, it.sollMs) }, 8L * 3_600_000L)
    val chartH = 130f
    val neutral = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val okC = okColor()
    val overC = overColor()

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((i, d) in days.withIndex()) {
            val s = sums[i]
            val over = s.total > s.sollMs
            val color = when {
                s.total == 0L -> neutral
                over -> overC
                else -> okC
            }
            val frac = (s.total.toFloat() / maxMs).coerceIn(0f, 1f)
            val sollFrac = (s.sollMs.toFloat() / maxMs).coerceIn(0f, 1f)
            val isSel = d == selected
            Column(
                modifier = Modifier
                    .weight(1f)
                    .background(
                        if (isSel) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        RoundedCornerShape(14.dp),
                    )
                    .clickable { onSelect(d) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(chartH.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.6f)
                            .fillMaxHeight(frac)
                            .background(color, RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)),
                    )
                    if (sollFrac > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .align(Alignment.BottomCenter)
                                .offset(y = (0f - chartH * sollFrac).dp)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)),
                        )
                    }
                }
                Text(
                    "${DAY_NAMES[i]} ${d.dayOfMonth}.",
                    fontSize = 12.sp,
                    fontWeight = if (d == today) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                )
                Text(Calc.fmt(s.total), fontSize = 12.sp, maxLines = 1)
                if (over) {
                    Text("+" + Calc.fmt(s.total - s.sollMs), fontSize = 10.sp, color = overC, maxLines = 1)
                } else {
                    Text(" ", fontSize = 10.sp)
                }
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    Text(
        "Grün: im Soll · Rot: darüber · Strich: Tagessoll",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Stundenplan Mo-Fr. Antippen schaltet, ob eine Stunde als Arbeitszeit zaehlt. */
@Composable
fun WeekGrid(
    data: Data,
    monday: LocalDate,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    onToggle: (Lesson) -> Unit,
) {
    val days = (0 until 5).map { monday.plusDays(it.toLong()) }
    val all = days.flatMap { data.lessons[it].orEmpty() }
    val minStart = if (all.isEmpty()) 8 * 60 else (all.minOf { it.startMin } / 60) * 60
    val maxEnd = if (all.isEmpty()) 16 * 60 else ((all.maxOf { it.endMin } + 59) / 60) * 60
    val ppm = 0.8f
    val totalH = ((maxEnd - minStart) * ppm).dp

    Row(Modifier.fillMaxWidth()) {
        Spacer(Modifier.width(28.dp))
        for ((i, d) in days.withIndex()) {
            Text(
                "${DAY_NAMES[i]} ${d.dayOfMonth}.",
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelect(d) }
                    .padding(vertical = 4.dp),
                textAlign = TextAlign.Center,
                fontSize = 12.sp,
                fontWeight = if (d == selected) FontWeight.Bold else FontWeight.Normal,
                color = if (d == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
    Row(Modifier.fillMaxWidth()) {
        Box(Modifier.width(28.dp).height(totalH)) {
            var h = minStart
            while (h <= maxEnd) {
                Text(
                    "${h / 60}",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.offset(y = ((h - minStart) * ppm).dp),
                )
                h += 60
            }
        }
        for (d in days) {
            DayColumn(
                modifier = Modifier.weight(1f),
                data = data,
                date = d,
                selected = d == selected,
                minStart = minStart,
                ppm = ppm,
                totalH = totalH,
                onToggle = onToggle,
            )
        }
    }
}

@Composable
private fun DayColumn(
    modifier: Modifier,
    data: Data,
    date: LocalDate,
    selected: Boolean,
    minStart: Int,
    ppm: Float,
    totalH: Dp,
    onToggle: (Lesson) -> Unit,
) {
    val lessons = data.lessons[date].orEmpty().sortedBy { it.startMin }
    // Ueberlappende Termine (z. B. Praesenz und Vertretung) nebeneinander statt uebereinander
    val laneEnd = ArrayList<Int>()
    val lane = IntArray(lessons.size)
    for ((i, l) in lessons.withIndex()) {
        var k = laneEnd.indexOfFirst { it <= l.startMin }
        if (k < 0) {
            laneEnd.add(l.endMin)
            k = laneEnd.size - 1
        } else {
            laneEnd[k] = l.endMin
        }
        lane[i] = k
    }
    val n = maxOf(1, laneEnd.size)
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val outline = MaterialTheme.colorScheme.outline
    val onVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val tint = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else Color.Transparent
    val shape = RoundedCornerShape(6.dp)

    BoxWithConstraints(
        modifier = modifier
            .height(totalH)
            .padding(horizontal = 1.dp)
            .background(tint, shape),
    ) {
        val laneW = maxWidth / n
        for ((i, l) in lessons.withIndex()) {
            val counted = data.counts(l)
            Box(
                modifier = Modifier
                    .offset(x = laneW * lane[i], y = ((l.startMin - minStart) * ppm).dp)
                    .width(laneW)
                    .height(((l.endMin - l.startMin) * ppm).dp)
                    .padding(1.dp)
                    .then(
                        if (counted) Modifier.background(primary, shape) else Modifier.border(1.dp, outline, shape),
                    )
                    .clickable { onToggle(l) }
                    .padding(3.dp),
            ) {
                Text(
                    l.title,
                    fontSize = 10.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = if (counted) onPrimary else onVariant,
                )
            }
        }
    }
}
