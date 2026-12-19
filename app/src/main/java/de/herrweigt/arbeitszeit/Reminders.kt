package de.herrweigt.arbeitszeit

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant

/** Optionale, bedingte Erinnerungen. Geprueft wird vom 15-Minuten-Worker, daher nicht minutengenau. */
object Reminders {
    const val CHANNEL = "reminders"
    const val ID_RUNNING = 101
    const val ID_ADD = 102
    const val ID_WEEK = 103

    const val K_RUNNING = "running"
    const val K_ADD = "add"
    const val K_WEEK = "week"

    val defaults = mapOf(K_RUNNING to 18 * 60, K_ADD to 16 * 60 + 30, K_WEEK to 15 * 60 + 30)

    fun parseMin(s: String): Int? {
        val m = Regex("^(\\d{1,2})[:.](\\d{2})$").find(s.trim()) ?: return null
        val h = m.groupValues[1].toInt()
        val mi = m.groupValues[2].toInt()
        return if (h in 0..23 && mi in 0..59) h * 60 + mi else null
    }

    fun fmtMin(min: Int): String = "%02d:%02d".format(min / 60, min % 60)

    private fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Erinnerungen", NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
    }

    private fun openApp(ctx: Context): PendingIntent =
        PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun post(ctx: Context, id: Int, title: String, text: String, stopAction: Boolean = false) {
        ensureChannel(ctx)
        val b = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
        if (stopAction) {
            val stop = PendingIntent.getBroadcast(
                ctx, 1, Intent(ctx, StopReceiver::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            b.addAction(0, "Jetzt beenden", stop)
        }
        try {
            NotificationManagerCompat.from(ctx).notify(id, b.build())
        } catch (e: SecurityException) {
            // Keine Berechtigung fuer Benachrichtigungen.
        }
    }

    /** Sendet eine Testbenachrichtigung, um Berechtigung und Anzeige zu pruefen. */
    fun test(ctx: Context): Boolean {
        if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return false
        post(ctx, 199, "Erinnerungen funktionieren", "So melden sich die Erinnerungen der Arbeitszeit-App.")
        return true
    }

    fun check(ctx: Context) {
        val repo = Repo(ctx)
        if (!repo.remOn(K_RUNNING) && !repo.remOn(K_ADD) && !repo.remOn(K_WEEK)) return
        if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return

        val now = System.currentTimeMillis()
        val z = Instant.ofEpochMilli(now).atZone(Calc.ZONE)
        val today = z.toLocalDate()
        val minNow = z.hour * 60 + z.minute
        val iso = today.toString()
        val data = repo.load()

        fun time(k: String) = repo.remTime(k, defaults.getValue(k))
        fun due(k: String) = repo.remOn(k) && repo.remLast(k) != iso && minNow >= time(k)
        // Spaetestens 4 Stunden nach der gewaehlten Zeit; danach ist die Erinnerung nicht mehr sinnvoll.
        fun inWindow(k: String) = minNow <= time(k) + 240

        // 1) Erfassung laeuft noch, obwohl sie zur gewaehlten Zeit schon lief
        if (due(K_RUNNING) && data.runningSince != 0L && data.runningSince < Calc.atMin(today, time(K_RUNNING))) {
            val since = Instant.ofEpochMilli(data.runningSince).atZone(Calc.ZONE)
            val sinceText = if (since.toLocalDate() == today) "seit %02d:%02d".format(since.hour, since.minute)
            else "seit %d.%d. %02d:%02d".format(since.dayOfMonth, since.monthValue, since.hour, since.minute)
            post(ctx, ID_RUNNING, "Arbeitszeit läuft noch", "Die Erfassung läuft $sinceText. Vergessen zu beenden?", stopAction = true)
            repo.setRemLast(K_RUNNING, iso)
        }

        // 2) Schultag ohne sonstige Zeit
        if (due(K_ADD) && inWindow(K_ADD) && data.runningSince == 0L && Calc.sollMs(data, today) > 0L) {
            val ds = Calc.dayStart(today)
            val de = Calc.dayStart(today.plusDays(1))
            val hasOther = data.sessions.any { it.end > ds && it.start < de && Cats.label(it.cat) != Cats.ANWESENHEIT }
            if (!hasOther) {
                post(ctx, ID_ADD, "Zeit nachtragen?", "Heute ist noch keine sonstige Arbeitszeit erfasst, etwa Vorbereitung, Korrektur oder Mails.")
                repo.setRemLast(K_ADD, iso)
            }
        }

        // 3) Wochenabschluss am Freitag
        if (due(K_WEEK) && inWindow(K_WEEK) && today.dayOfWeek == DayOfWeek.FRIDAY) {
            val week = Calc.week(data, today, now)
            val monday = Calc.monday(today)
            val empty = (0 until 5).map { monday.plusDays(it.toLong()) }.filter {
                !it.isAfter(today) && Calc.sollMs(data, it) > 0L && Calc.day(data, it, now).total == 0L
            }
            var text = "Diese Woche ${Calc.fmt(week.ist)} von ${Calc.fmt(week.soll)} h, Saldo ${Calc.fmtSigned(week.ist - week.sollToDate)} h."
            if (empty.isNotEmpty()) {
                text += " Ohne Zeit: " + empty.joinToString(", ") { "${DAY_NAMES[it.dayOfWeek.value - 1]} ${it.dayOfMonth}.${it.monthValue}." }
            }
            post(ctx, ID_WEEK, "Wochenabschluss", text)
            repo.setRemLast(K_WEEK, iso)
        }
    }
}

/** Knopf "Jetzt beenden" in der Erinnerung. */
class StopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repo = Repo(context)
        val now = System.currentTimeMillis()
        repo.manualStopAt = now
        repo.stop(now)
        NotificationManagerCompat.from(context).cancel(Reminders.ID_RUNNING)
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
