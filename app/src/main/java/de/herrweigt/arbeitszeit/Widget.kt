package de.herrweigt.arbeitszeit

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import java.time.Instant
import java.time.format.DateTimeFormatter

class TimeWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = Repo(context).load()
        val nowMs = System.currentTimeMillis()
        val today = java.time.LocalDate.now(Calc.ZONE)
        val day = Calc.day(data, today, nowMs)
        val clock = Instant.ofEpochMilli(nowMs).atZone(Calc.ZONE).format(DateTimeFormatter.ofPattern("HH:mm"))
        val since = if (data.runningSince != 0L) {
            Instant.ofEpochMilli(data.runningSince).atZone(Calc.ZONE).format(DateTimeFormatter.ofPattern("HH:mm"))
        } else {
            null
        }
        provideContent { WidgetContent(day, since, clock) }
    }
}

@Composable
private fun WidgetContent(day: DaySummary, since: String?, clock: String) {
    val ink = ColorProvider(Color(0xFFFFFFFF))
    val soft = ColorProvider(Color(0xFFA9BACB))
    val running = since != null

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(Color(0xFF1B2733)))
            .cornerRadius(20.dp)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Heute · Stand $clock",
            style = TextStyle(color = soft, fontSize = 12.sp),
        )
        Text(
            text = Calc.fmt(day.total) + " h",
            style = TextStyle(color = ink, fontSize = 30.sp, fontWeight = FontWeight.Bold),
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
                .background(ColorProvider(if (running) Color(0xFFC0392B) else Color(0xFF2E9E8F)))
                .cornerRadius(22.dp)
                .clickable(actionRunCallback<ToggleAction>()),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (running) "Stopp · seit $since" else "Arbeitszeit starten",
                style = TextStyle(color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        }
    }
}

class ToggleAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Repo(context).toggle(System.currentTimeMillis())
        TimeWidget().updateAll(context)
    }
}

class TimeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TimeWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Scheduler.ensure(context)
    }
}
