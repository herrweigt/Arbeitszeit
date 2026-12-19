package de.herrweigt.arbeitszeit

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import java.io.File

private fun setupOsmdroid(c: Context) {
    val cfg = Configuration.getInstance()
    cfg.setUserAgentValue(c.packageName)
    val base = File(c.cacheDir, "osmdroid")
    cfg.setOsmdroidBasePath(base)
    cfg.setOsmdroidTileCache(File(base, "tiles"))
}

/**
 * Karte (OpenStreetMap) zum Festlegen des Arbeitsorts: Karte verschieben, bis der Pin auf dem
 * gewuenschten Ort liegt, oder oben eine Adresse suchen.
 */
@Composable
fun MapPickerScreen(
    initLat: Double,
    initLon: Double,
    onPick: (Double, Double) -> Unit,
    onCancel: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var map by remember { mutableStateOf<MapView?>(null) }
    var query by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }

    BackHandler { onCancel() }
    DisposableEffect(Unit) {
        onDispose { map?.onDetach() }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Adresse suchen") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    val q = query
                    msg = "Suche …"
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { Places.search(q) }
                        if (r == null) {
                            msg = "Adresse nicht gefunden."
                        } else {
                            map?.controller?.setZoom(17.0)
                            map?.controller?.setCenter(GeoPoint(r.first, r.second))
                            msg = ""
                        }
                    }
                },
            ) { Text("Suchen") }
        }
        if (msg.isNotBlank()) {
            Text(msg, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall)
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { c ->
                    setupOsmdroid(c)
                    MapView(c).apply {
                        setTileSource(TileSourceFactory.MAPNIK)
                        setMultiTouchControls(true)
                        controller.setZoom(16.0)
                        controller.setCenter(GeoPoint(initLat, initLon))
                        onResume()
                        map = this
                    }
                },
            )
            // Der Pin steht fest in der Mitte, die Spitze zeigt auf den gewaehlten Punkt.
            Text(
                "📍",
                fontSize = 40.sp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = (-20).dp),
            )
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Abbrechen") }
            Button(
                onClick = {
                    val c = map?.getMapCenter()
                    if (c != null) onPick(c.latitude, c.longitude)
                },
                modifier = Modifier.weight(2f),
            ) { Text("Diesen Ort übernehmen") }
        }
        Text(
            "Kartendaten © OpenStreetMap-Mitwirkende",
            Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
