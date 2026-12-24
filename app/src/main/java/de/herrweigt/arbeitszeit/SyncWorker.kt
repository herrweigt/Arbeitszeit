package de.herrweigt.arbeitszeit

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Alle 15 Minuten: Widget auffrischen, Geofence pruefen, bei Bedarf (alle 6 Stunden) Stundenplan und Ferien neu laden. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = Repo(applicationContext)
        try {
            Geo.ensure(applicationContext)
        } catch (e: Exception) {
            // Standortdienste nicht verfuegbar: Rest der Arbeit trotzdem erledigen.
        }
        try {
            Reminders.check(applicationContext)
        } catch (e: Exception) {
            // Erinnerungen duerfen den Abgleich nie verhindern.
        }
        val now = System.currentTimeMillis()
        val day = DayTick.placed(applicationContext)
        if (day) Weather.refreshIfStale(applicationContext)
        // Mit Tages-Widget den Plan morgens stuendlich laden, damit Vertretungen auftauchen.
        val end = DayPlan.morningEnd(repo.load(), DayPlan.date(now), repo.dayMorningEnd)
        val morning = day && DayPlan.phase(now, end) == DayPhase.MORNING
        val stale = now - repo.lastSync > (if (morning) 1 else 6) * 3_600_000L
        if (stale && repo.icalUrl.isNotBlank()) {
            Sync.run(applicationContext)
        } else {
            Widgets.updateAll(applicationContext)
        }
        return Result.success()
    }
}

object Scheduler {
    fun ensure(context: Context) {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork("sync", ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Einmal sofort abgleichen, sobald Netz da ist. */
    fun now(context: Context) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork("sync_now", ExistingWorkPolicy.KEEP, request)
    }
}
