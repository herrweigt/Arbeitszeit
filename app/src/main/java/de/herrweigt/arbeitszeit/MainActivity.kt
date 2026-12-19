package de.herrweigt.arbeitszeit

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Scheduler.ensure(this)
        setContent { Root() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Root() {
    val ctx = LocalContext.current
    val repo = remember { Repo(ctx) }
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var date by remember { mutableStateOf(LocalDate.now(Calc.ZONE)) }
    var inSettings by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var geoStatus by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var themeMode by remember { mutableIntStateOf(repo.themeMode) }
    var dynamic by remember { mutableStateOf(repo.dynamicColor) }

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

    AppTheme(themeMode, dynamic) {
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
        } else if (inSettings) {
            BackHandler { inSettings = false }
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = { Text("Einstellungen") },
                        navigationIcon = {
                            IconButton(onClick = { inSettings = false }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    )
                },
            ) { pad ->
                Box(Modifier.padding(pad)) {
                    SettingsScreen(
                        repo = repo,
                        status = status,
                        busy = busy,
                        geoStatus = geoStatus,
                        themeMode = themeMode,
                        onTheme = {
                            themeMode = it
                            repo.themeMode = it
                        },
                        dynamic = dynamic,
                        onDynamic = {
                            dynamic = it
                            repo.dynamicColor = it
                        },
                        onSync = { sync() },
                        onGeoStatus = { geoStatus = it },
                        onPickMap = { picking = true },
                    )
                }
            }
        } else {
            MainScreen(
                data = data,
                date = date,
                now = now,
                syncing = busy,
                onDate = { date = it },
                onToggle = {
                    repo.toggle(System.currentTimeMillis())
                    changed()
                },
                onSync = { sync() },
                onSettings = { inSettings = true },
                onAddSession = { s ->
                    repo.addSession(s)
                    changed()
                },
                onDeleteSession = { start ->
                    repo.deleteSession(start)
                    changed()
                },
                onSessionCat = { start, cat ->
                    repo.updateSession(start, cat)
                    changed()
                },
                onRunningCat = { cat ->
                    repo.runningCat = cat
                    changed()
                },
                onToggleLesson = { l ->
                    repo.toggleLesson(l)
                    changed()
                },
            )
        }
    }
}
