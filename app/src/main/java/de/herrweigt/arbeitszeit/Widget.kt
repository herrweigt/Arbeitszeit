package de.herrweigt.arbeitszeit

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.currentState
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter

const val STYLE_NORMAL = 0
const val STYLE_TRANSPARENT = 1
const val STYLE_TILE = 2

/**
 * Das Widget passt sich seiner Groesse an:
 * - sehr klein (1x1): nur eine Start/Stopp-Flaeche
 * - flach: Tagessumme links, Start/Stopp rechts
 * - gross: Summe, Aufteilung und Start/Stopp untereinander
 */
open class TimeWidget(private val style: Int = STYLE_NORMAL) : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { WidgetRoot(context, style) }
    }
}

internal val TICK = longPreferencesKey("tick")

/** Liest die Daten bei jeder Zusammensetzung neu; der Zaehler im Widget-Status loest die Aktualisierung aus. */
@Composable
private fun WidgetRoot(context: Context, style: Int) {
    currentState<Preferences>()[TICK]
    val data = Repo(context).load()
    val nowMs = System.currentTimeMillis()
    val day = Calc.day(data, LocalDate.now(Calc.ZONE), nowMs)
    val clock = Instant.ofEpochMilli(nowMs).atZone(Calc.ZONE).format(DateTimeFormatter.ofPattern("HH:mm"))
    val since = if (data.runningSince != 0L) {
        Instant.ofEpochMilli(data.runningSince).atZone(Calc.ZONE).format(DateTimeFormatter.ofPattern("HH:mm"))
    } else {
        null
    }
    WidgetContent(day, since, clock, style)
}

class TimeWidgetTransparent : TimeWidget(STYLE_TRANSPARENT)

class TimeWidgetTile : TimeWidget(STYLE_TILE)

object Widgets {
    suspend fun updateAll(context: Context) {
        val mgr = GlanceAppWidgetManager(context)
        for (w in listOf<GlanceAppWidget>(TimeWidget(), TimeWidgetTransparent(), TimeWidgetTile(), DayWidget())) {
            for (id in mgr.getGlanceIds(w.javaClass)) {
                updateAppWidgetState(context, id) { it[TICK] = System.nanoTime() }
                w.update(context, id)
            }
        }
        DayTick.schedule(context)
    }
}

@Composable
private fun WidgetContent(day: DaySummary, since: String?, clock: String, style: Int) {
    val size = LocalSize.current
    val running = since != null
    val ink = ColorProvider(Color(0xFFFFFFFF))
    val soft = ColorProvider(Color(0xFFD5E0EA))
    val button = ColorProvider(if (running) Color(0xFFC0392B) else Color(0xFF2E9E8F))
    val toggle = actionRunCallback<ToggleAction>()

    val tiny = style == STYLE_TILE || size.width < 120.dp
    val flat = size.height < 110.dp

    if (tiny) {
        // 1x1: die ganze Flaeche ist der Start/Stopp-Knopf
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(button)
                .cornerRadius(20.dp)
                .clickable(toggle),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (running) "■" else "▶",
                    style = TextStyle(color = ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                )
                Text(
                    text = if (running) "Ende" else "Start",
                    style = TextStyle(color = ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                    maxLines = 1,
                )
            }
        }
        return
    }

    val background = ColorProvider(if (style == STYLE_TRANSPARENT) Color(0x40101820) else Color(0xFF1B2733))
    val root = GlanceModifier.fillMaxSize().background(background).cornerRadius(20.dp)

    if (flat) {
        Row(
            modifier = root.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = Calc.fmt(day.total) + " h",
                    style = TextStyle(color = ink, fontSize = 22.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Text(
                    text = if (running) "läuft seit $since" else "Heute",
                    style = TextStyle(color = soft, fontSize = 11.sp),
                    maxLines = 1,
                )
            }
            Box(
                modifier = GlanceModifier
                    .width(84.dp)
                    .height(40.dp)
                    .background(button)
                    .cornerRadius(20.dp)
                    .clickable(toggle),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (running) "Ende" else "Start",
                    style = TextStyle(color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
        }
        return
    }

    Column(
        modifier = root.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Heute · Stand $clock",
            style = TextStyle(color = soft, fontSize = 12.sp),
            maxLines = 1,
        )
        Text(
            text = Calc.fmt(day.total) + " h",
            style = TextStyle(color = ink, fontSize = 30.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Text(
            text = "Unterricht ${Calc.fmt(day.lessonMs)} · Sonstiges ${Calc.fmt(day.workMs)}",
            style = TextStyle(color = soft, fontSize = 12.sp),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.height(10.dp))
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(44.dp)
                .background(button)
                .cornerRadius(22.dp)
                .clickable(toggle),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (running) "Ende · seit $since" else "Arbeitszeit starten",
                style = TextStyle(color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        }
    }
}

class ToggleAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Repo(context).toggle(System.currentTimeMillis())
        Widgets.updateAll(context)
    }
}

abstract class BaseWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Scheduler.ensure(context)
    }
}

class TimeWidgetReceiver : BaseWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TimeWidget()
}

class TimeWidgetTransparentReceiver : BaseWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TimeWidgetTransparent()
}

class TimeWidgetTileReceiver : BaseWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TimeWidgetTile()
}
