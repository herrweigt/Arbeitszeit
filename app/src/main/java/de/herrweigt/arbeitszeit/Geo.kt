package de.herrweigt.arbeitszeit

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.updateAll
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Arbeitsort per Geofence: Betreten startet, Verlassen stoppt die Zeiterfassung. */
object Geo {
    fun hasFine(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun hasBackground(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 29 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun pending(ctx: Context): PendingIntent {
        val intent = Intent(ctx, GeofenceReceiver::class.java)
        return PendingIntent.getBroadcast(
            ctx,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }

    private fun bootCount(ctx: Context): Int =
        Settings.Global.getInt(ctx.contentResolver, Settings.Global.BOOT_COUNT, 0)

    /** Aktuellen Standort einmalig als Arbeitsort speichern und das Geofence anlegen. */
    @SuppressLint("MissingPermission")
    fun saveCurrent(ctx: Context, onResult: (String) -> Unit) {
        val app = ctx.applicationContext
        if (!hasFine(app)) {
            onResult("Standort-Berechtigung fehlt")
            return
        }
        LocationServices.getFusedLocationProviderClient(app)
            .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token)
            .addOnSuccessListener { loc ->
                if (loc == null) {
                    onResult("Kein Standort verfügbar. Bitte draußen noch einmal versuchen.")
                } else {
                    Repo(app).setWork(loc.latitude, loc.longitude)
                    val acc = loc.accuracy.toInt()
                    register(app) { msg -> onResult("Arbeitsort gespeichert (Genauigkeit ca. $acc m). $msg") }
                }
            }
            .addOnFailureListener { onResult("Standort fehlgeschlagen (${it.javaClass.simpleName})") }
    }

    /** Legt das Geofence neu an, oder entfernt es, wenn die Automatik aus ist. */
    @SuppressLint("MissingPermission")
    fun register(ctx: Context, onResult: (String) -> Unit = {}) {
        val app = ctx.applicationContext
        val repo = Repo(app)
        val client = LocationServices.getGeofencingClient(app)
        val lat = repo.workLat
        val lon = repo.workLon

        if (!repo.autoTrack || lat == null || lon == null) {
            client.removeGeofences(pending(app))
            onResult(if (lat == null || lon == null) "Kein Arbeitsort festgelegt." else "Automatik ist aus.")
            return
        }
        if (!hasFine(app) || !hasBackground(app)) {
            onResult("Für die Automatik braucht die App Standortzugriff „Immer zulassen“.")
            return
        }

        val fence = Geofence.Builder()
            .setRequestId("arbeitsort")
            .setCircularRegion(lat, lon, repo.workRadius)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
            .build()
        val request = GeofencingRequest.Builder()
            .setInitialTrigger(0)
            .addGeofence(fence)
            .build()

        client.addGeofences(request, pending(app))
            .addOnSuccessListener {
                repo.geoRegisteredAt = System.currentTimeMillis()
                repo.geoBootCount = bootCount(app)
                onResult("Automatik aktiv.")
            }
            .addOnFailureListener { onResult("Geofence fehlgeschlagen (${it.javaClass.simpleName})") }
    }

    /** Vom Hintergrund-Job aufgerufen: nach Neustart oder alle 24 Stunden das Geofence erneuern. */
    fun ensure(ctx: Context) {
        val app = ctx.applicationContext
        val repo = Repo(app)
        if (!repo.autoTrack || repo.workLat == null) return
        val stale = System.currentTimeMillis() - repo.geoRegisteredAt > 24 * 3_600_000L
        if (stale || repo.geoBootCount != bootCount(app)) register(app)
    }
}

class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return
        val repo = Repo(context)
        val now = System.currentTimeMillis()
        when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> {
                // Nach einem manuellen Stopp (z. B. per Widget) nicht sofort neu starten
                val stopped = repo.manualStopAt != 0L && now - repo.manualStopAt < 12 * 3_600_000L
                if (!stopped) repo.start(now, Cats.ANWESENHEIT)
            }
            Geofence.GEOFENCE_TRANSITION_EXIT -> {
                repo.manualStopAt = 0L
                repo.stop(now)
            }
        }
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                Widgets.updateAll(context.applicationContext)
            } finally {
                result.finish()
            }
        }
    }
}
