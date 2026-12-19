package de.herrweigt.arbeitszeit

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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

/** Kleine, gut sichtbare Wochensumme: gruen innerhalb des Wochensolls, rot darueber. */
@Composable
fun WeekChip(week: WeekSummary) {
    val color = if (week.ist > week.soll) AppColors.red else AppColors.green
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

/** Sieben Tage der Woche zum schnellen Umschalten. */
@Composable
fun DayStrip(monday: LocalDate, selected: LocalDate, today: LocalDate, onSelect: (LocalDate) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "‹",
            modifier = Modifier
                .clickable { onSelect(selected.minusDays(7)) }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            fontSize = 26.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        for (i in 0 until 7) {
            val d = monday.plusDays(i.toLong())
            val sel = d == selected
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 2.dp)
                    .background(
                        if (sel) MaterialTheme.colorScheme.primary else Color.Transparent,
                        RoundedCornerShape(16.dp),
                    )
                    .clickable { onSelect(d) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    DAY_NAMES[i],
                    fontSize = 12.sp,
                    color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "${d.dayOfMonth}",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                )
                Box(
                    Modifier
                        .size(5.dp)
                        .background(
                            if (d == today) {
                                if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
                            } else {
                                Color.Transparent
                            },
                            CircleShape,
                        ),
                )
            }
        }
        Text(
            "›",
            modifier = Modifier
                .clickable { onSelect(selected.plusDays(7)) }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            fontSize = 26.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Grosse Tageskarte. Blau/Tuerkis solange das Soll nicht ueberschritten ist, sonst Rot/Orange. */
@Composable
fun HeroCard(
    day: DaySummary,
    title: String,
    isToday: Boolean,
    running: Boolean,
    runningSince: Long,
    now: Long,
    onToggle: () -> Unit,
) {
    val over = day.total > day.sollMs
    val brush = if (over) {
        Brush.linearGradient(listOf(AppColors.red, AppColors.orange))
    } else {
        Brush.linearGradient(listOf(AppColors.blue, AppColors.teal))
    }
    val frac = when {
        day.sollMs > 0L -> (day.total.toFloat() / day.sollMs).coerceIn(0f, 1f)
        day.total > 0L -> 1f
        else -> 0f
    }
    val white = Color.White
    val free = day.freeName

    Box(
        Modifier
            .fillMaxWidth()
            .background(brush, RoundedCornerShape(28.dp))
            .padding(20.dp),
    ) {
        Column {
            Text(title, color = white.copy(alpha = 0.85f), fontSize = 14.sp)
            Text(Calc.fmt(day.total) + " h", color = white, fontSize = 52.sp, fontWeight = FontWeight.Bold)
            Text(
                "Soll ${Calc.fmt(day.sollMs)} h" +
                    (if (free != null) " · $free" else "") +
                    (if (over) " · ${Calc.fmt(day.total - day.sollMs)} darüber" else ""),
                color = white.copy(alpha = 0.9f),
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .background(white.copy(alpha = 0.28f), RoundedCornerShape(4.dp)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(frac)
                        .fillMaxHeight()
                        .background(white, RoundedCornerShape(4.dp)),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Unterricht ${Calc.fmt(day.lessonMs)} · Sonstiges ${Calc.fmt(day.workMs)}",
                color = white.copy(alpha = 0.9f),
                fontSize = 13.sp,
            )
            if (isToday) {
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onToggle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = white,
                        contentColor = if (running) Color(0xFFC62828) else Color(0xFF1F4FD8),
                    ),
                ) {
                    Text(
                        if (running) "Ende · läuft ${Calc.fmtSec(now - runningSince)}" else "Arbeitszeit starten",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

private fun parseHm(s: String): Int? {
    val m = Regex("^(\\d{1,2})[:.](\\d{2})$").find(s.trim()) ?: return null
    val h = m.groupValues[1].toInt()
    val mi = m.groupValues[2].toInt()
    return if (h in 0..23 && mi in 0..59) h * 60 + mi else null
}

@Composable
fun AddDialog(date: LocalDate, onDismiss: () -> Unit, onAdd: (Session) -> Unit) {
    var from by remember { mutableStateOf("14:00") }
    var to by remember { mutableStateOf("15:00") }
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Zeit nachtragen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(date.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", Locale.GERMAN)))
                OutlinedTextField(
                    value = from,
                    onValueChange = { from = it },
                    label = { Text("Von (HH:mm)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = to,
                    onValueChange = { to = it },
                    label = { Text("Bis (HH:mm)") },
                    singleLine = true,
                )
                if (error.isNotBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val a = parseHm(from)
                    val b = parseHm(to)
                    if (a == null || b == null) {
                        error = "Bitte Uhrzeiten als HH:mm eingeben."
                    } else if (b <= a) {
                        error = "Das Ende muss nach dem Beginn liegen."
                    } else {
                        onAdd(Session(Calc.atMin(date, a), Calc.atMin(date, b)))
                    }
                },
            ) { Text("Hinzufügen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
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

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((i, d) in days.withIndex()) {
            val s = sums[i]
            val over = s.total > s.sollMs
            val color = when {
                s.total == 0L -> neutral
                over -> AppColors.red
                else -> AppColors.green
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
                    Text("+" + Calc.fmt(s.total - s.sollMs), fontSize = 10.sp, color = AppColors.red, maxLines = 1)
                } else {
                    Text(" ", fontSize = 10.sp)
                }
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    Text(
        "Grün: innerhalb des Tagessolls · Rot: Soll überschritten · Strich: Tagessoll",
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
