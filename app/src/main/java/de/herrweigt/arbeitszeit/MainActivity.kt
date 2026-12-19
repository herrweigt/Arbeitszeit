package de.herrweigt.arbeitszeit

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Scheduler.ensure(this)
        setContent { Root() }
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
    var tab by remember { mutableIntStateOf(0) }
    var picking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var geoStatus by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var themeMode by remember { mutableIntStateOf(repo.themeMode) }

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

    val data = remember(version, now / 1000) { repo.load() }

    AppTheme(themeMode) {
        if (picking) {
            MapPickerScreen(
                initLat = repo.workLat ?: 48.0667,
                initLon = repo.workLon ?: 11.7333,
                onPick = { lat, lon ->
                    repo.setWork(lat, lon)
                    picking = false
                    if (Geo.hasFine(ctx) && Geo.hasBackground(ctx)) {
                        repo.autoTrack = true
                        Geo.register(ctx) { msg -> geoStatus = "Arbeitsort gespeichert. $msg" }
                    } else {
                        geoStatus = "Arbeitsort gespeichert. Für die Automatik bitte Standortzugriff „Immer“ erlauben " +
                            "und den Schalter einschalten."
                    }
                    version++
                },
                onCancel = { picking = false },
            )
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        val items = listOf("Tag" to "⏱", "Woche" to "📅", "Einstellungen" to "⚙")
                        items.forEachIndexed { i, item ->
                            NavigationBarItem(
                                selected = tab == i,
                                onClick = { tab = i },
                                icon = { Text(item.second, fontSize = 20.sp) },
                                label = { Text(item.first) },
                            )
                        }
                    }
                },
            ) { pad ->
                Box(Modifier.fillMaxSize().padding(pad)) {
                    when (tab) {
                        0 -> DayScreen(
                            data = data,
                            date = date,
                            now = now,
                            onDate = { date = it },
                            onToggle = {
                                repo.toggle(System.currentTimeMillis())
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
                        )
                        1 -> WeekScreen(
                            data = data,
                            date = date,
                            now = now,
                            onDate = { date = it },
                            onToggleLesson = { l ->
                                repo.toggleLesson(l)
                                changed()
                            },
                        )
                        else -> SettingsScreen(
                            repo = repo,
                            status = status,
                            busy = busy,
                            geoStatus = geoStatus,
                            themeMode = themeMode,
                            onTheme = {
                                themeMode = it
                                repo.themeMode = it
                            },
                            onSync = { sync() },
                            onGeoStatus = { geoStatus = it },
                            onPickMap = { picking = true },
                        )
                    }
                }
            }
        }
    }
}
