package de.herrweigt.arbeitszeit

import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.util.TypedValue
import android.widget.RemoteViews
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.format.DateTimeFormatter

/**
 * Tages-Widget. Der Hintergrund ist immer durchsichtig, nur Bereiche mit Inhalt bekommen eine Flaeche:
 * - Arbeitszeit (morgens unter dem Wetter): Start/Ende-Knopf, an Arbeitstagen mit Uebersicht
 * - morgens: Uhr, Wetterverlauf, Stundenplan, alle Termine
 * - tagsueber: Uhr, Termine kurz vor Beginn, laufende und kommende Stunden
 * - abends und nachts: nur die Uhr (und Termine kurz vor Beginn)
 * Flach gezogen (etwa zwei Zeilen) wird daraus eine Kompaktansicht ohne Flaechen, aehnlich wie Googles "At a Glance".
 */
class DayWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { DayRoot(context) }
    }
}

private val INK = ColorProvider(Color(0xFFFFFFFF))
private val SOFT = ColorProvider(Color(0xFFD5E0EA))
private val SUBST = ColorProvider(Color(0xFFFFD166))
private val CARD = ColorProvider(Color(0xB3101820))
private val HM = DateTimeFormatter.ofPattern("HH:mm")

/** Eine Textzeile: Uhrzeit, Titel, Farbe, Ziel beim Antippen. */
private class Line(val time: String, val text: String, val color: ColorProvider, val tap: Action)

@Composable
private fun DayRoot(context: Context) {
    currentState<Preferences>()[TICK]
    val size = LocalSize.current
    val repo = Repo(context)
    val now = System.currentTimeMillis()
    val data = repo.load()
    val phase = DayPlan.phase(now, DayPlan.morningEnd(data, DayPlan.date(now), repo.dayMorningEnd))
    val events = DayPlan.events(DayCalendar.load(context, now), now, phase, repo.dayLead).map { eventLine(context, it) }

    // Zeilen wachsen mit der Schriftgroesse des Systems
    val scale = context.resources.configuration.fontScale.coerceIn(0.85f, 2f)
    val rowH = 19f * scale
    val work = DayPlan.work(phase, Calc.sollMs(data, DayPlan.date(now)) > 0L, data.runningSince != 0L)
    val workH = when {
        work == WorkView.NONE -> 0f
        work == WorkView.OVERVIEW || data.runningSince != 0L -> maxOf(36f, 34f * scale) + 24f
        else -> 44f
    }
    val below = size.height.value - (clockSp(size.width.value / scale) * 1.2f + 10f) * scale - workH

    val narrow = size.width.value < 300f * scale
    val untis = open(context, "untis")
    val allRows = DayPlan.lessons(data.lessons[DayPlan.date(now)].orEmpty())
    val plan = when (phase) {
        DayPhase.MORNING -> allRows
        DayPhase.DAY -> DayPlan.remaining(allRows, now)
        DayPhase.QUIET -> emptyList()
    }.map { r ->
        val l = r.lesson
        val room = if (l.room.isBlank()) "" else " · ${l.room}"
        Line(
            "%02d:%02d".format(l.startMin / 60, l.startMin % 60),
            (if (r.substitution) "Vertretung: " else "") + l.title + room,
            if (r.substitution) SUBST else INK,
            untis,
        )
    }

    if (size.height.value < COMPACT_BELOW) {
        val lines = ArrayList<Line>()
        if (data.runningSince != 0L) {
            val since = Instant.ofEpochMilli(data.runningSince).atZone(Calc.ZONE).format(HM)
            lines.add(Line("", "läuft seit $since", INK, open(context, "work")))
        }
        // Was gleich beginnt, zuerst; danach die laufende oder naechste Stunde
        val soon = DayPlan.events(DayCalendar.load(context, now), now, DayPhase.DAY, repo.dayLead)
            .map { eventLine(context, it) }
        lines.addAll(soon)
        if (phase != DayPhase.QUIET) {
            val hours = Weather.load(context).firstOrNull()?.hours.orEmpty()
            val left = DayPlan.remaining(allRows, now).size
            val next = plan.takeLast(left)
            next.firstOrNull()?.let { lines.add(it) }
            DayPlan.rainText(DayPlan.weatherToday(hours, now))?.let {
                lines.add(Line("", it, INK, open(context, "weather")))
            }
            lines.addAll(events.filter { e -> soon.none { it.time == e.time && it.text == e.text } })
            lines.addAll(next.drop(1))
        }
        Compact(context, lines, work, data.runningSince != 0L, narrow, size.width.value / scale, size.height.value, scale, now)
        return
    }

    Column(modifier = GlanceModifier.fillMaxSize()) {
        ClockRow(context, size.width.value / scale)
        if (phase != DayPhase.MORNING && work != WorkView.NONE) {
            WorkRow(context, data, now, work, narrow)
            Spacer(GlanceModifier.height(8.dp))
        }
        if (phase == DayPhase.MORNING) {
            val places = Weather.load(context)
            val active = if (places.size > 1 && repo.weatherAltDay == DayPlan.date(now).toString()) 1 else 0
            val hours = DayPlan.weatherToday(places.getOrNull(active)?.hours.orEmpty(), now)
            val names = places.mapIndexed { i, p -> p.name.ifBlank { if (i == 0) "Hier" else "Arbeitsort" } }
            val wide = size.width.value >= 270f
            val both = plan.isNotEmpty() && events.isNotEmpty()
            val rows = when {
                both && !wide -> plan.size + events.size + 2
                else -> maxOf(plan.size, events.size)
            }
            val listWish = if (rows == 0) 0f else 20f + rowH * (rows + 1)
            val listMin = if (rows == 0) 0f else 20f + rowH * 3
            val header = 20f + rowH * 2 + when (names.size) {
                0 -> 0f
                1 -> 16f * scale
                else -> 36f
            }
            // Der Verlauf bekommt mindestens 84 dp, sofern daneben noch zwei Zeilen Liste passen.
            var chart = (below - header - 8f - listWish).coerceIn(84f, 130f)
            if (hours.size < 3 || below - header - 8f - chart < listMin) chart = 0f
            var rest = below

            if (hours.isNotEmpty() && below >= header) {
                WeatherCard(context, names, active, hours, size.width.value - 20f, chart)
                Spacer(GlanceModifier.height(8.dp))
                rest -= header + chart + 8f
            }
            if (work != WorkView.NONE) {
                WorkRow(context, data, now, work, narrow)
                Spacer(GlanceModifier.height(8.dp))
            }
            if (both && wide) {
                val cap = capacity(rest, rowH)
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    ListCard("Stundenplan", plan, cap, untis, GlanceModifier.defaultWeight())
                    Spacer(GlanceModifier.width(8.dp))
                    ListCard("Termine", events, cap, open(context, "calendar"), GlanceModifier.defaultWeight())
                }
            } else {
                val half = if (both) (rest - 8f) / 2 else rest
                if (plan.isNotEmpty()) ListCard("Stundenplan", plan, capacity(half, rowH), untis, GlanceModifier.fillMaxWidth())
                if (both) Spacer(GlanceModifier.height(8.dp))
                if (events.isNotEmpty()) {
                    ListCard("Termine", events, capacity(half, rowH), open(context, "calendar"), GlanceModifier.fillMaxWidth())
                }
            }
        } else {
            var rest = below
            if (events.isNotEmpty()) {
                // Dem Stundenplan bleibt Platz fuer mindestens eine Stunde.
                val reserve = if (plan.isNotEmpty()) 28f + rowH * 2 else 0f
                val cap = capacity(rest - reserve, rowH).coerceAtMost(4)
                ListCard("Gleich", events, cap, open(context, "calendar"), GlanceModifier.fillMaxWidth())
                Spacer(GlanceModifier.height(8.dp))
                rest -= 28f + rowH * (minOf(cap, events.size) + 1)
            }
            if (plan.isNotEmpty() && rest >= 20f + rowH * 2) {
                ListCard("Stundenplan", plan, capacity(rest, rowH), untis, GlanceModifier.fillMaxWidth())
            } else if (plan.isNotEmpty() && rest >= 16f + rowH) {
                // Flaches Widget: nur die laufende oder naechste Stunde, ohne Ueberschrift
                val more = if (plan.size > 1) "  +${plan.size - 1}" else ""
                Box(
                    modifier = GlanceModifier.fillMaxWidth().background(CARD).cornerRadius(16.dp)
                        .clickable(untis).padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    val l = plan.first()
                    Text(
                        "${l.time}  ${l.text}$more",
                        style = TextStyle(color = l.color, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Unter dieser Hoehe (dp) gilt die Kompaktansicht. */
private const val COMPACT_BELOW = 190f

/** Text direkt auf dem Hintergrundbild, mit Schatten statt Flaeche. */
private fun shadowText(context: Context, text: String, color: Int = 0xFFFFFFFF.toInt()): RemoteViews =
    RemoteViews(context.packageName, R.layout.day_line).apply {
        setTextViewText(R.id.day_line, text)
        setTextColor(R.id.day_line, color)
    }

@Composable
private fun Compact(
    context: Context, lines: List<Line>, work: WorkView, running: Boolean, narrow: Boolean,
    widthSp: Float, heightDp: Float, scale: Float, now: Long,
) {
    val fit = ((heightDp - (clockSp(widthSp) * 1.2f + 10f) * scale) / (22f * scale)).toInt().coerceIn(1, 5)
    val weather = DayPlan.weatherNow(Weather.load(context).firstOrNull()?.hours.orEmpty(), now)
    Column(modifier = GlanceModifier.fillMaxSize()) {
        ClockRow(context, widthSp, weather)
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                for (l in lines.take(fit)) {
                    Box(modifier = GlanceModifier.fillMaxWidth().clickable(l.tap)) {
                        val text = if (l.time.isEmpty()) l.text else "${l.time}  ${l.text}"
                        AndroidRemoteViews(
                            shadowText(context, text, if (l.color == SUBST) 0xFFFFD166.toInt() else 0xFFFFFFFF.toInt()),
                        )
                    }
                }
            }
            if (work != WorkView.NONE) WorkButton(running, narrow)
        }
    }
}

/** Zeilen, die unter die Ueberschrift einer Karte passen. Glance erlaubt hoechstens 10 Kinder je Spalte. */
private fun capacity(height: Float, rowH: Float): Int = ((height - 20f) / rowH - 1).toInt().coerceIn(1, 8)

/** Schriftgroesse der Uhr: so gross, dass das Datum daneben noch passt. */
private fun clockSp(widthSp: Float): Float = if (widthSp >= 300f) 56f else 48f

/** Die Uhr laeuft im System (TextClock) und braucht keine Aktualisierung durch die App. */
@Composable
private fun ClockRow(context: Context, widthSp: Float, weather: String = "") {
    // Neben der Uhr muss das Datum in jeder Breite vollstaendig Platz haben.
    val format = when {
        widthSp >= 300f -> "EEE, d. MMMM"
        widthSp >= 222f -> "EEE, d. MMM"
        else -> "d. MMM"
    }
    val date = RemoteViews(context.packageName, R.layout.day_date).apply {
        setCharSequence(R.id.day_date, "setFormat24Hour", format)
        setCharSequence(R.id.day_date, "setFormat12Hour", format)
        setTextViewTextSize(R.id.day_date, TypedValue.COMPLEX_UNIT_SP, if (widthSp >= 300f) 16f else 15f)
    }
    val clock = RemoteViews(context.packageName, R.layout.day_clock).apply {
        setTextViewTextSize(R.id.day_clock, TypedValue.COMPLEX_UNIT_SP, clockSp(widthSp))
    }
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = GlanceModifier.clickable(open(context, "clock"))) {
            AndroidRemoteViews(clock)
        }
        Spacer(GlanceModifier.defaultWeight())
        Column(horizontalAlignment = Alignment.End) {
            Box(modifier = GlanceModifier.clickable(open(context, "calendar"))) {
                AndroidRemoteViews(date)
            }
            if (weather.isNotEmpty()) {
                Box(modifier = GlanceModifier.clickable(open(context, "weather"))) {
                    AndroidRemoteViews(shadowText(context, weather))
                }
            }
        }
    }
}

/** Morgens unter dem Wetter, sonst direkt unter der Uhr. */
@Composable
private fun WorkRow(context: Context, data: Data, now: Long, view: WorkView, narrow: Boolean) {
    val running = data.runningSince != 0L
    val since = if (running) {
        "läuft seit " + Instant.ofEpochMilli(data.runningSince).atZone(Calc.ZONE).format(HM)
    } else {
        null
    }
    if (view == WorkView.BUTTON && since == null) {
        WorkButton(false, narrow)
        return
    }
    val today = DayPlan.date(now)
    val day = Calc.day(data, today, now)
    fun part(ist: Long, soll: Long) =
        if (narrow) "${Calc.fmt(ist)} / ${Calc.fmt(soll)}" else "${Calc.fmt(ist)} von ${Calc.fmt(soll)} h"
    val first = "Heute " + if (day.sollMs > 0L) part(day.total, day.sollMs) else "${Calc.fmt(day.total)} h"
    val second = since ?: Calc.week(data, today, now).let { "Woche " + part(it.ist, it.soll) }
    Row(
        modifier = GlanceModifier.fillMaxWidth().background(CARD).cornerRadius(16.dp)
            .clickable(open(context, "work")).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(first, style = TextStyle(color = INK, fontSize = 14.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            Text(second, style = TextStyle(color = SOFT, fontSize = 12.sp), maxLines = 1)
        }
        Spacer(GlanceModifier.width(8.dp))
        WorkButton(running, narrow)
    }
}

@Composable
private fun WorkButton(running: Boolean, narrow: Boolean) {
    Box(
        modifier = GlanceModifier.width(if (narrow) 74.dp else 84.dp).height(36.dp)
            .background(ColorProvider(if (running) Color(0xFFC0392B) else Color(0xFF23786D)))
            .cornerRadius(18.dp)
            .clickable(actionRunCallback<ToggleAction>()),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (running) "■ Ende" else "▶ Start",
            style = TextStyle(color = INK, fontSize = 14.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
    }
}

@Composable
private fun WeatherCard(context: Context, names: List<String>, active: Int, hours: List<HourWeather>, widthDp: Float, chartDp: Float) {
    Column(
        modifier = GlanceModifier.fillMaxWidth().background(CARD).cornerRadius(16.dp)
            .clickable(open(context, "weather")).padding(10.dp),
    ) {
        val text = DayPlan.weatherText(hours)
        if (names.size > 1) {
            PlaceSwitch(names, active)
            Spacer(GlanceModifier.height(6.dp))
        } else if (names.isNotEmpty()) {
            Text(names[0], style = TextStyle(color = SOFT, fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        }
        Text(text, style = TextStyle(color = INK, fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 2)
        if (chartDp > 0f) {
            val bmp = WeatherChart.draw(hours, widthDp, chartDp, context.resources.displayMetrics.density)
            Image(
                provider = ImageProvider(bmp),
                contentDescription = "Wetterverlauf: $text",
                modifier = GlanceModifier.fillMaxWidth().height(chartDp.dp),
            )
        }
    }
}

/** Zwei Reiter: aktueller Standort und Arbeitsort. Wischen kann ein Widget nicht, das faengt der Startbildschirm ab. */
@Composable
private fun PlaceSwitch(names: List<String>, active: Int) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(30.dp).background(ColorProvider(Color(0x33FFFFFF)))
            .cornerRadius(15.dp).clickable(actionRunCallback<SwitchPlaceAction>()),
    ) {
        names.take(2).forEachIndexed { i, name ->
            val on = i == active
            Box(
                modifier = GlanceModifier.defaultWeight().fillMaxHeight()
                    .background(ColorProvider(if (on) Color(0xFFFFFFFF) else Color(0x00FFFFFF)))
                    .cornerRadius(15.dp).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    name,
                    style = TextStyle(
                        color = ColorProvider(if (on) Color(0xFF101820) else Color(0xFFFFFFFF)),
                        fontSize = 13.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

/** Wechselt zwischen Standort und Arbeitsort, gilt nur fuer heute. */
class SwitchPlaceAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val repo = Repo(context)
        val today = DayPlan.date(System.currentTimeMillis()).toString()
        repo.weatherAltDay = if (repo.weatherAltDay == today) "" else today
        Widgets.updateAll(context)
    }
}

@Composable
private fun ListCard(title: String, lines: List<Line>, cap: Int, tap: Action, modifier: GlanceModifier) {
    // Passt nicht alles, wird die letzte Zeile zum Hinweis auf den Rest.
    val shown = if (lines.size <= cap) lines else lines.take(maxOf(1, cap - 1))
    val hidden = lines.size - shown.size
    Column(modifier = modifier.background(CARD).cornerRadius(16.dp).clickable(tap).padding(10.dp)) {
        val head = if (hidden > 0 && cap == 1) "$title (${lines.size})" else title
        Text(head, style = TextStyle(color = SOFT, fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        for (l in shown) {
            Row(modifier = GlanceModifier.fillMaxWidth().clickable(l.tap)) {
                if (l.time.isNotEmpty()) {
                    Text(l.time, style = TextStyle(color = SOFT, fontSize = 13.sp), maxLines = 1)
                    Spacer(GlanceModifier.width(6.dp))
                }
                Text(
                    l.text,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(color = l.color, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
        }
        if (hidden > 0 && cap > 1) {
            Text("+$hidden weitere", style = TextStyle(color = SOFT, fontSize = 12.sp), maxLines = 1)
        }
    }
}

private fun eventLine(context: Context, e: DayEvent): Line {
    val time = if (e.allDay) "" else Instant.ofEpochMilli(e.start).atZone(Calc.ZONE).format(HM)
    return Line(time, e.title, INK, open(context, "event", "?id=${e.id}&b=${e.start}&e=${e.end}"))
}

/** Jedes Ziel hat eine eigene Adresse, sonst wuerde Android die Klicks zusammenlegen. */
private fun open(context: Context, target: String, query: String = ""): Action = actionStartActivity(
    Intent(context, OpenActivity::class.java)
        .setData(Uri.parse("arbeitszeit://open/$target$query"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
)

/** Unsichtbare Zwischenstation: oeffnet die passende App oder, wenn sie fehlt, deren Webseite. */
class OpenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val data = intent.data
        val now = System.currentTimeMillis()
        val day = Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/$now"))
        val options: List<Intent?> = when (data?.lastPathSegment) {
            "clock" -> listOf(Intent(AlarmClock.ACTION_SHOW_ALARMS))
            "event" -> {
                val id = data.getQueryParameter("id")?.toLongOrNull() ?: 0L
                val view = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id))
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, data.getQueryParameter("b")?.toLongOrNull() ?: now)
                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, data.getQueryParameter("e")?.toLongOrNull() ?: now)
                listOf(view, day)
            }
            "calendar" -> listOf(day)
            "untis" -> listOf(app("com.grupet.web.app"), web("https://webuntis.com"))
            "weather" -> listOf(app("de.dwd.warnapp"), web("https://www.dwd.de"))
            "work" -> listOf(Intent(this, MainActivity::class.java))
            else -> emptyList()
        }
        val opened = options.filterNotNull().any {
            try {
                startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (e: Exception) {
                false
            }
        }
        if (!opened) Toast.makeText(this, "Keine passende App gefunden", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun app(pkg: String): Intent? = packageManager.getLaunchIntentForPackage(pkg)
    private fun web(url: String) = Intent(Intent.ACTION_VIEW, Uri.parse(url))
}

/** Weckt das Widget genau dann, wenn sich seine Anzeige aendert. */
object DayTick {
    fun placed(ctx: Context): Boolean = AppWidgetManager.getInstance(ctx)
        .getAppWidgetIds(ComponentName(ctx, DayWidgetReceiver::class.java)).isNotEmpty()

    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            ctx, 77, Intent(ctx, DayTickReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (!placed(ctx)) {
            am.cancel(pi)
            return
        }
        val repo = Repo(ctx)
        val now = System.currentTimeMillis()
        val data = repo.load()
        val at = DayPlan.nextChange(
            DayCalendar.load(ctx, now), data.lessons[DayPlan.date(now)].orEmpty(), now,
            { DayPlan.morningEnd(data, it, repo.dayMorningEnd) }, repo.dayLead,
        )
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }
}

class DayTickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        // Laedt Wetter und Stundenplan nach, sobald Netz da ist
        Scheduler.now(app)
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                Widgets.updateAll(app)
            } finally {
                result.finish()
            }
        }
    }
}

class DayWidgetReceiver : BaseWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DayWidget()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        DayTick.schedule(context)
        Scheduler.now(context)
    }
}
