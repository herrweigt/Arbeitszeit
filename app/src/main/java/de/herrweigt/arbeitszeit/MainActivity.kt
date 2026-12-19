package de.herrweigt.arbeitszeit

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import java.util.Locale

private val DAY_NAMES = arrayOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So")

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

    fun changed() {
        version++
        scope.launch { Widgets.updateAll(ctx) }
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
                changed()
            },
            onToggleLesson = { l ->
                repo.toggleLesson(l)
                changed()
            },
            onAddSession = { s ->
                repo.addSession(s)
                changed()
            },
            onDeleteSession = { start ->
                repo.deleteSession(start)
                changed()
            },
            onSync = { sync() },
            onSettings = { settings = true },
        )
    }
}

private fun hhmm(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(Calc.ZONE).format(DateTimeFormatter.ofPattern("HH:mm"))

private fun parseHm(s: String): Int? {
    val m = Regex("^(\\d{1,2})[:.](\\d{2})$").find(s.trim()) ?: return null
    val h = m.groupValues[1].toInt()
    val mi = m.groupValues[2].toInt()
    return if (h in 0..23 && mi in 0..59) h * 60 + mi else null
}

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
    onToggleLesson: (Lesson) -> Unit,
    onAddSession: (Session) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onSync: () -> Unit,
    onSettings: () -> Unit,
) {
    val today = LocalDate.now(Calc.ZONE)
    val isToday = date == today
    val day = Calc.day(data, date, now)
    val week = Calc.week(data, date, now)
    val monday = Calc.monday(date)
    val running = data.runningSince != 0L
    val label = date.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", Locale.GERMAN))
    val kw = date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
    val range = monday.format(DateTimeFormatter.ofPattern("d.M.")) + "–" +
        monday.plusDays(6).format(DateTimeFormatter.ofPattern("d.M."))
    var showAdd by remember { mutableStateOf(false) }

    val dayStart = Calc.dayStart(date)
    val dayEnd = Calc.dayStart(date.plusDays(1))
    val sessions = data.sessions.filter { it.end > dayStart && it.start < dayEnd }.sortedBy { it.start }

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

        // Wochennavigation
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onDate(date.minusDays(7)) }) { Text("◀") }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("KW $kw", fontWeight = FontWeight.Bold)
                Text(range, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { onDate(date.plusDays(7)) }) { Text("▶") }
        }
        if (!isToday) {
            TextButton(onClick = { onDate(today) }) { Text("Zu heute springen") }
        }

        WeekChart(data, monday, date, now) { onDate(it) }

        Text(
            "Woche: ${Calc.fmt(week.ist)} h von ${Calc.fmt(week.soll)} h · Saldo bis heute " +
                Calc.fmtSigned(week.ist - week.sollToDate) + " h",
            style = MaterialTheme.typography.bodyMedium,
        )

        HorizontalDivider()

        // Tagesdetails
        Text(label, style = MaterialTheme.typography.titleMedium)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(Calc.fmt(day.total) + " h", fontSize = 36.sp, fontWeight = FontWeight.Bold)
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
                    if (running) "Ende · läuft ${Calc.fmtSec(now - data.runningSince)}" else "Arbeitszeit starten",
                    fontSize = 18.sp,
                )
            }
        }
        OutlinedButton(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Zeit für diesen Tag nachtragen")
        }

        if (sessions.isNotEmpty() || (running && isToday)) {
            Text("Sonstige Arbeitszeit", style = MaterialTheme.typography.titleSmall)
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

        // Stundenplan der Woche
        Text("Stundenplan", style = MaterialTheme.typography.titleSmall)
        WeekGrid(data, monday, date, onSelect = { onDate(it) }, onToggle = onToggleLesson)
        Text(
            "Gefüllt = zählt als Arbeitszeit, Umriss = zählt nicht. Präsenz zählt standardmäßig nicht. " +
                "Zum Umschalten eine Stunde antippen.",
            style = MaterialTheme.typography.bodySmall,
        )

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

/** Balken pro Tag. Gruen = Soll erreicht, Rot = darunter, Gelb = heute noch offen. Der Strich ist das Tagessoll. */
@Composable
fun WeekChart(data: Data, monday: LocalDate, selected: LocalDate, now: Long, onSelect: (LocalDate) -> Unit) {
    val today = LocalDate.now(Calc.ZONE)
    val days = (0 until 7).map { monday.plusDays(it.toLong()) }
    val sums = days.map { Calc.day(data, it, now) }
    val maxMs = maxOf(sums.maxOf { maxOf(it.total, it.sollMs) }, 8L * 3_600_000L)
    val chartH = 130f
    val green = Color(0xFF3FA66B)
    val red = Color(0xFFD9534F)
    val amber = Color(0xFFE0A030)
    val neutral = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((i, d) in days.withIndex()) {
            val s = sums[i]
            val future = d.isAfter(today)
            val color = when {
                future || (s.sollMs == 0L && s.total == 0L) -> neutral
                s.total >= s.sollMs -> green
                d == today -> amber
                else -> red
            }
            val frac = (s.total.toFloat() / maxMs).coerceIn(0f, 1f)
            val sollFrac = (s.sollMs.toFloat() / maxMs).coerceIn(0f, 1f)
            val isSel = d == selected
            Column(
                modifier = Modifier
                    .weight(1f)
                    .background(
                        if (isSel) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                        RoundedCornerShape(8.dp),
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
                            .background(color, RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)),
                    )
                    if (sollFrac > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .align(Alignment.BottomCenter)
                                .offset(y = (0f - chartH * sollFrac).dp)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)),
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
                if (!future && s.sollMs > 0L) {
                    Text(Calc.fmtSigned(s.total - s.sollMs), fontSize = 10.sp, color = color, maxLines = 1)
                } else {
                    Text(" ", fontSize = 10.sp)
                }
            }
        }
    }
    Text(
        "Grün: Soll erreicht · Rot: darunter · Gelb: heute noch offen · Strich: Tagessoll",
        style = MaterialTheme.typography.bodySmall,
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
    val tint = if (selected) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f) else Color.Transparent
    val shape = RoundedCornerShape(4.dp)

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
                    .padding(2.dp),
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

@Composable
fun SettingsScreen(
    repo: Repo,
    status: String,
    busy: Boolean,
    onSync: () -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    var url by remember { mutableStateOf(repo.icalUrl) }
    var soll by remember { mutableStateOf(repo.sollHours.toString()) }
    var radius by remember { mutableStateOf(repo.workRadius.toInt().toString()) }
    var auto by remember { mutableStateOf(repo.autoTrack) }
    var geoStatus by remember { mutableStateOf("") }
    var perm by remember { mutableIntStateOf(0) }

    fun save() {
        repo.icalUrl = url
        repo.sollHours = (soll.replace(',', '.').toFloatOrNull() ?: 40f).coerceIn(1f, 80f)
        repo.workRadius = (radius.toFloatOrNull() ?: 150f).coerceIn(50f, 1000f)
    }

    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        perm++
    }
    val fineLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        perm++
        if (Geo.hasFine(ctx) && !Geo.hasBackground(ctx)) {
            bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }

    BackHandler {
        save()
        onBack()
    }

    val permTick = perm
    val permOk = permTick >= 0 && Geo.hasFine(ctx) && Geo.hasBackground(ctx)
    val hasWork = repo.workLat != null && repo.workLon != null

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
            onClick = {
                save()
                onSync()
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Speichern und aktualisieren") }
        if (status.isNotBlank()) Text(status)

        HorizontalDivider()

        Text("Arbeitsort", style = MaterialTheme.typography.titleMedium)
        Text(
            "Ist ein Arbeitsort festgelegt und die Automatik an, startet die Zeiterfassung beim Ankommen " +
                "und endet beim Verlassen. Unterricht und Anwesenheit werden nie doppelt gezählt.",
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            "Standortzugriff: " + (if (permOk) "erteilt (immer)" else "fehlt oder nicht „Immer zulassen“") +
                " · Arbeitsort: " + (if (hasWork) "gespeichert" else "nicht festgelegt"),
        )
        if (!permOk) {
            OutlinedButton(
                onClick = {
                    fineLauncher.launch(
                        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Standortzugriff erlauben") }
        }
        OutlinedButton(
            onClick = {
                save()
                geoStatus = "Ermittle Standort …"
                Geo.saveCurrent(ctx) { msg ->
                    geoStatus = msg
                    perm++
                }
            },
            enabled = Geo.hasFine(ctx),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Aktuellen Standort als Arbeitsort speichern") }
        OutlinedTextField(
            value = radius,
            onValueChange = { radius = it },
            label = { Text("Radius in Metern") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Automatisch starten und beenden", Modifier.weight(1f))
            Switch(
                checked = auto,
                onCheckedChange = {
                    auto = it
                    repo.autoTrack = it
                    save()
                    Geo.register(ctx) { msg -> geoStatus = msg }
                },
            )
        }
        if (hasWork) {
            TextButton(
                onClick = {
                    repo.clearWork()
                    repo.autoTrack = false
                    auto = false
                    Geo.register(ctx) { msg -> geoStatus = msg }
                    perm++
                },
            ) { Text("Arbeitsort entfernen") }
        }
        if (geoStatus.isNotBlank()) Text(geoStatus)
        Text(
            "Tipp: Den Arbeitsort am besten draußen oder am Fenster speichern und den Radius großzügig wählen " +
                "(150 bis 250 m). Der Energiesparmodus kann das Erkennen verzögern.",
            style = MaterialTheme.typography.bodySmall,
        )

        TextButton(
            onClick = {
                save()
                onBack()
            },
        ) { Text("Zurück") }
    }
}
