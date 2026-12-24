package de.herrweigt.arbeitszeit

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    repo: Repo,
    status: String,
    busy: Boolean,
    geoStatus: String,
    themeMode: Int,
    onTheme: (Int) -> Unit,
    dynamic: Boolean,
    onDynamic: (Boolean) -> Unit,
    onSync: () -> Unit,
    onGeoStatus: (String) -> Unit,
    onPickMap: () -> Unit,
) {
    val ctx = LocalContext.current
    var url by remember { mutableStateOf(repo.icalUrl) }
    var soll by remember { mutableStateOf(repo.sollHours.toString()) }
    var radius by remember { mutableStateOf(repo.workRadius.toInt().toString()) }
    var auto by remember { mutableStateOf(repo.autoTrack) }
    var perm by remember { mutableIntStateOf(0) }

    fun save() {
        repo.icalUrl = url
        repo.sollHours = (soll.replace(',', '.').toFloatOrNull() ?: 40f).coerceIn(1f, 80f)
        repo.workRadius = (radius.toFloatOrNull() ?: 150f).coerceIn(50f, 1000f)
    }

    // Eingaben gehen nicht verloren, wenn man den Tab wechselt.
    DisposableEffect(Unit) {
        onDispose { save() }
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

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { perm++ }
    val askNotif = {
        if (android.os.Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    var testMsg by remember { mutableStateOf("") }

    val permOk = perm >= 0 && Geo.hasFine(ctx) && Geo.hasBackground(ctx)
    val hasWork = repo.workLat != null && repo.workLon != null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SoftCard {
            Text("Stundenplan", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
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
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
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
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    save()
                    onSync()
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Speichern und aktualisieren") }
            if (status.isNotBlank()) {
                Text(status, style = MaterialTheme.typography.bodySmall)
            }
        }

        SoftCard {
            Text("Arbeitsort", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                "Mit festgelegtem Arbeitsort und eingeschalteter Automatik startet die Zeiterfassung beim Ankommen " +
                    "und endet beim Verlassen. Unterricht und Anwesenheit werden nie doppelt gezählt.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Standortzugriff: " + (if (permOk) "erteilt (immer)" else "fehlt oder nicht „Immer zulassen“") +
                    "\nArbeitsort: " + (if (hasWork) "gespeichert" else "nicht festgelegt"),
            )
            Spacer(Modifier.height(8.dp))
            if (!permOk) {
                OutlinedButton(
                    onClick = {
                        fineLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Standortzugriff erlauben") }
            }
            Button(
                onClick = {
                    save()
                    onPickMap()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Auf Karte wählen oder Adresse suchen") }
            OutlinedButton(
                onClick = {
                    save()
                    onGeoStatus("Ermittle Standort …")
                    Geo.saveCurrent(ctx) { msg ->
                        onGeoStatus(msg)
                        perm++
                    }
                },
                enabled = Geo.hasFine(ctx),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Aktuellen Standort verwenden") }
            Spacer(Modifier.height(4.dp))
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
                        Geo.register(ctx) { msg -> onGeoStatus(msg) }
                    },
                )
            }
            if (hasWork) {
                TextButton(
                    onClick = {
                        repo.clearWork()
                        repo.autoTrack = false
                        auto = false
                        Geo.register(ctx) { msg -> onGeoStatus(msg) }
                        perm++
                    },
                ) { Text("Arbeitsort entfernen") }
            }
            if (geoStatus.isNotBlank()) {
                Text(geoStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            Text(
                "Tipp: Radius großzügig wählen (150 bis 250 m). Der Energiesparmodus kann das Erkennen verzögern. " +
                    "Die Karte stammt von OpenStreetMap, bei der Adresssuche wird nur der Suchtext übertragen.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SoftCard {
            Text("Erinnerungen", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                "Optional. Die App meldet sich nur, wenn wirklich etwas zu tun ist. Die Meldungen kommen nicht " +
                    "minutengenau, der Energiesparmodus kann sie um bis zu etwa 15 Minuten verschieben.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            ReminderRow(repo, Reminders.K_RUNNING, "Läuft noch",
                "Wenn die Erfassung nach dieser Uhrzeit noch läuft, mit Knopf zum Beenden.", askNotif)
            ReminderRow(repo, Reminders.K_ADD, "Nachtragen",
                "An Schultagen, wenn noch keine sonstige Zeit erfasst ist.", askNotif)
            ReminderRow(repo, Reminders.K_WEEK, "Wochenabschluss",
                "Freitags mit Saldo und Tagen ohne Zeit.", askNotif)
            TextButton(
                onClick = {
                    testMsg = if (Reminders.test(ctx)) "Testmeldung gesendet." else
                        "Benachrichtigungen sind nicht erlaubt. Bitte in den Android-Einstellungen für die App aktivieren."
                },
            ) { Text("Testmeldung senden") }
            if (testMsg.isNotBlank()) {
                Text(testMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }

        DayWidgetCard(repo)

        SoftCard {
            Text("Darstellung", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((mode, name) in listOf(1 to "Hell", 2 to "Dunkel", 0 to "System")) {
                    if (themeMode == mode) {
                        Button(onClick = { onTheme(mode) }, modifier = Modifier.weight(1f)) { Text(name) }
                    } else {
                        OutlinedButton(onClick = { onTheme(mode) }, modifier = Modifier.weight(1f)) { Text(name) }
                    }
                }
            }
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Systemfarben (Material You)", Modifier.weight(1f))
                    Switch(checked = dynamic, onCheckedChange = onDynamic)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun DayWidgetCard(repo: Repo) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var calendar by remember { mutableStateOf(DayCalendar.allowed(ctx)) }
    var end by remember { mutableIntStateOf(repo.dayMorningEnd) }
    var here by remember { mutableStateOf(repo.weatherHere) }
    var lead by remember { mutableIntStateOf(repo.dayLead) }
    fun refresh() {
        scope.launch { Widgets.updateAll(ctx) }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        calendar = it
        refresh()
    }
    SoftCard {
        Text("Widget „Mein Tag“", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        if (calendar) {
            Text("Kalenderzugriff: erteilt")
        } else {
            Button(
                onClick = { launcher.launch(Manifest.permission.READ_CALENDAR) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Kalenderzugriff erlauben") }
        }
        TimeField("Morgenansicht bis", end) {
            repo.dayMorningEnd = it
            end = repo.dayMorningEnd
            refresh()
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "An Wochenenden, in den Ferien und an Feiertagen mindestens bis 10 Uhr.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Wetter am aktuellen Standort", Modifier.weight(1f))
            Switch(
                checked = here,
                onCheckedChange = {
                    here = it
                    repo.weatherHere = it
                    Scheduler.now(ctx)
                },
            )
        }
        Spacer(Modifier.height(8.dp))
        Text("Termine vorher anzeigen (Minuten)")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (m in listOf(15, 30, 60)) {
                val pick = {
                    lead = m
                    repo.dayLead = m
                    refresh()
                }
                if (lead == m) {
                    Button(onClick = pick, modifier = Modifier.weight(1f)) { Text("$m") }
                } else {
                    OutlinedButton(onClick = pick, modifier = Modifier.weight(1f)) { Text("$m") }
                }
            }
        }
        Text(
            "Für das Wetter wird dein Standort auf etwa 5 km gerundet übertragen, für den Ortsnamen auf etwa 1 km an den Ortsdienst des Handys. " +
                "Bist du mehr als 15 km vom Arbeitsort entfernt, kannst du im Widget zwischen beiden Orten umschalten. Ohne Standortzugriff „Immer“ gilt der " +
                "Arbeitsort, sonst Putzbrunn. Daten: Deutscher Wetterdienst über Bright Sky, ersatzweise " +
                "Open-Meteo.com (CC BY 4.0). Termine bleiben auf dem Gerät.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ReminderRow(repo: Repo, key: String, title: String, hint: String, onEnabled: () -> Unit) {
    var on by remember { mutableStateOf(repo.remOn(key)) }
    var time by remember { mutableIntStateOf(repo.remTime(key, Reminders.defaults.getValue(key))) }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = on,
                onCheckedChange = {
                    on = it
                    repo.setRemOn(key, it)
                    if (it) onEnabled()
                },
            )
        }
        if (on) {
            TimeField("Uhrzeit", time) {
                time = it
                repo.setRemTime(key, it)
            }
        }
    }
}
