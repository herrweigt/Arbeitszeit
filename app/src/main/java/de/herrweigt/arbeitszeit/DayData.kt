package de.herrweigt.arbeitszeit

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/** Termine aus dem Kalender des Geraets. Sie werden nur gelesen und nirgends gespeichert. */
object DayCalendar {
    fun allowed(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Termine von heute und morgen aus allen sichtbaren Kalendern, ohne abgelehnte. */
    fun load(ctx: Context, now: Long): List<DayEvent> {
        if (!allowed(ctx)) return emptyList()
        val today = DayPlan.date(now)
        val from = Calc.dayStart(today)
        val to = Calc.dayStart(today.plusDays(2))
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from)
            ContentUris.appendId(it, to)
        }.build()
        val cols = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.SELF_ATTENDEE_STATUS,
        )
        val out = ArrayList<DayEvent>()
        try {
            ctx.contentResolver.query(uri, cols, CalendarContract.Instances.VISIBLE + "=1", null, null)?.use { c ->
                while (c.moveToNext()) {
                    if (c.getInt(5) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                    val allDay = c.getInt(4) == 1
                    var start = c.getLong(2)
                    var end = c.getLong(3)
                    if (allDay) {
                        // Ganztaegige Termine stehen in UTC
                        start = Calc.dayStart(Instant.ofEpochMilli(start).atZone(ZoneOffset.UTC).toLocalDate())
                        end = Calc.dayStart(Instant.ofEpochMilli(end).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    val title = c.getString(1)?.takeIf { it.isNotBlank() } ?: "Ohne Titel"
                    out.add(DayEvent(c.getLong(0), title, start, end, allDay))
                }
            }
        } catch (e: Exception) {
            return emptyList()
        }
        return out
    }
}

/** Stundenwerte des DWD-Modells ICON ueber Open-Meteo. Uebertragen wird nur der gerundete Arbeitsort. */
object Weather {
    suspend fun refreshIfStale(ctx: Context) = withContext(Dispatchers.IO) {
        val repo = Repo(ctx)
        if (System.currentTimeMillis() - repo.weatherAt < 3_600_000L) return@withContext
        val lat = String.format(Locale.US, "%.2f", repo.workLat ?: 48.0667)
        val lon = String.format(Locale.US, "%.2f", repo.workLon ?: 11.7333)
        val url = "https://api.open-meteo.com/v1/dwd-icon?latitude=$lat&longitude=$lon" +
            "&hourly=temperature_2m,precipitation&timezone=GMT&forecast_days=3"
        try {
            val text = Sync.httpGet(url, "application/json")
            if (parse(text).isEmpty()) return@withContext
            repo.weatherJson = text
            repo.weatherAt = System.currentTimeMillis()
        } catch (e: Exception) {
            // Alte Vorhersage bleibt stehen; sie enthaelt drei Tage.
        }
    }

    fun load(ctx: Context): List<HourWeather> = try {
        parse(Repo(ctx).weatherJson)
    } catch (e: Exception) {
        emptyList()
    }

    private fun parse(text: String): List<HourWeather> {
        if (text.isBlank()) return emptyList()
        val h = JSONObject(text).getJSONObject("hourly")
        val time = h.getJSONArray("time")
        val temp = h.getJSONArray("temperature_2m")
        val rain = h.getJSONArray("precipitation")
        val out = ArrayList<HourWeather>()
        for (i in 0 until time.length()) {
            if (temp.isNull(i)) continue
            val at = LocalDateTime.parse(time.getString(i)).toInstant(ZoneOffset.UTC).toEpochMilli()
            out.add(HourWeather(at, temp.getDouble(i), if (rain.isNull(i)) 0.0 else rain.getDouble(i)))
        }
        return out
    }
}

/** Zeichnet den Tagesverlauf: Temperatur als Linie, Niederschlag als Balken. */
object WeatherChart {
    fun draw(hours: List<HourWeather>, widthDp: Float, heightDp: Float, density: Float): Bitmap {
        val d = density.coerceAtMost(2.5f)
        val w = (widthDp * d).roundToInt().coerceIn(1, 1600)
        val h = (heightDp * d).roundToInt().coerceIn(1, 600)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        val left = 14 * d
        val right = w - 14 * d
        val top = 16 * d
        val bottom = h - 15 * d
        val first = hours.first().at
        val span = max(1L, hours.last().at - first).toFloat()
        fun x(at: Long) = left + (right - left) * ((at - first) / span)

        // Niederschlag: volle Hoehe ab 4 mm in einer Stunde
        val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF5FA8F5.toInt() }
        for (p in hours.drop(1)) {
            if (p.rain < 0.1) continue
            val bh = max(3 * d, (bottom - top) * (p.rain / 4.0).coerceAtMost(1.0).toFloat())
            c.drawRoundRect(x(p.at - 3_600_000L) + d, bottom - bh, x(p.at) - d, bottom, 2 * d, 2 * d, bar)
        }
        val base = Paint().apply { color = 0x66FFFFFF; strokeWidth = d }
        c.drawLine(left, bottom, right, bottom, base)

        // Mindestspanne von 6 Grad, damit kleine Schwankungen nicht dramatisch aussehen
        val lo = hours.minOf { it.temp }
        val hi = hours.maxOf { it.temp }
        val pad = max(0.0, (6.0 - (hi - lo)) / 2)
        val yLo = bottom - 8 * d
        fun y(t: Double) = yLo - (yLo - top) * ((t - lo + pad) / (hi - lo + 2 * pad)).toFloat()

        val path = Path()
        hours.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(p.at), y(p.temp)) else path.lineTo(x(p.at), y(p.temp)) }
        c.drawPath(
            path,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFC46B.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 2.5f * d
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            },
        )

        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textSize = 11 * d
            textAlign = Paint.Align.CENTER
        }
        for (p in hours) {
            val hour = Instant.ofEpochMilli(p.at).atZone(Calc.ZONE).hour
            if (hour % 3 != 0) continue
            c.drawText("${p.temp.roundToInt()}°", x(p.at), y(p.temp) - 5 * d, label)
            c.drawText("$hour", x(p.at), h - 3 * d, label)
        }
        return bmp
    }
}
