package de.herrweigt.arbeitszeit

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.location.Geocoder
import android.location.Location
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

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

/**
 * Stundenvorhersage fuer den aktuellen Standort, ersatzweise den Arbeitsort.
 * Quelle ist die DWD-Punktvorhersage ueber Bright Sky; faellt sie aus, das DWD-Modell ICON ueber Open-Meteo.
 * Uebertragen wird nur ein auf etwa 5 km gerundeter Ort.
 */
object Weather {
    /** Ab dieser Entfernung zum Arbeitsort werden beide Orte geladen und umschaltbar. */
    private const val AWAY_M = 15_000f

    suspend fun refreshIfStale(ctx: Context) = withContext(Dispatchers.IO) {
        val repo = Repo(ctx)
        val now = System.currentTimeMillis()
        if (now - repo.weatherAt < 3_600_000L) return@withContext
        val work = (repo.workLat ?: 48.0667) to (repo.workLon ?: 11.7333)
        val here = if (repo.weatherHere) currentPlace(ctx) else null
        val first = fetch(ctx, here ?: work, now) ?: return@withContext // Alte Vorhersage bleibt stehen
        val list = JSONArray().put(first)
        if (here != null && distance(here, work) > AWAY_M) fetch(ctx, work, now)?.let { list.put(it) }
        repo.saveWeather(list.toString(), now)
    }

    private fun distance(a: Pair<Double, Double>, b: Pair<Double, Double>): Float {
        val r = FloatArray(1)
        Location.distanceBetween(a.first, a.second, b.first, b.second, r)
        return r[0]
    }

    private fun fetch(ctx: Context, at: Pair<Double, Double>, now: Long): JSONObject? {
        val lat = grid(at.first)
        val lon = grid(at.second)
        val hours = attempt { brightSky(lat, lon, now) } ?: attempt { openMeteo(lat, lon) } ?: return null
        val arr = JSONArray()
        for (h in hours) arr.put(JSONArray().put(h.at).put(h.temp).put(h.rain).put(h.prob ?: -1))
        return JSONObject().put("place", placeName(ctx, at.first, at.second)).put("hours", arr)
    }

    /** Zuerst der aktuelle Standort, dahinter der Arbeitsort, falls er weit weg ist. */
    fun load(ctx: Context): List<PlaceWeather> = try {
        val a = JSONArray(Repo(ctx).weatherJson)
        (0 until a.length()).map { n ->
            val o = a.getJSONObject(n)
            val hours = o.getJSONArray("hours")
            PlaceWeather(
                o.optString("place", ""),
                (0 until hours.length()).map { i ->
                    val r = hours.getJSONArray(i)
                    HourWeather(r.getLong(0), r.getDouble(1), r.getDouble(2), r.getInt(3).takeIf { it >= 0 })
                },
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    private fun attempt(block: () -> List<HourWeather>): List<HourWeather>? = try {
        block().takeIf { it.isNotEmpty() }
    } catch (e: Exception) {
        null
    }

    private fun grid(v: Double): Double = Math.round(v * 20) / 20.0
    private fun num(v: Double): String = String.format(Locale.US, "%.2f", v)

    @SuppressLint("MissingPermission")
    private fun currentPlace(ctx: Context): Pair<Double, Double>? {
        if (!Geo.hasFine(ctx)) return null
        val client = LocationServices.getFusedLocationProviderClient(ctx)
        val loc = try {
            Tasks.await(
                client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, CancellationTokenSource().token),
                10, TimeUnit.SECONDS,
            )
        } catch (e: Exception) {
            null
        } ?: try {
            Tasks.await(client.lastLocation, 5, TimeUnit.SECONDS)
        } catch (e: Exception) {
            null
        }
        return loc?.let { it.latitude to it.longitude }
    }

    @Suppress("DEPRECATION")
    private fun placeName(ctx: Context, lat: Double, lon: Double): String = try {
        // Auf etwa 1 km gerundet: grob genug, trifft aber noch die richtige Gemeinde
        val a = Geocoder(ctx, Locale.GERMANY)
            .getFromLocation(Math.round(lat * 100) / 100.0, Math.round(lon * 100) / 100.0, 1)?.firstOrNull()
        a?.locality ?: a?.subAdminArea ?: ""
    } catch (e: Exception) {
        ""
    }

    private fun brightSky(lat: Double, lon: Double, now: Long): List<HourWeather> {
        val start = Instant.ofEpochMilli(now - now % 3_600_000L)
        val url = "https://api.brightsky.dev/weather?lat=${num(lat)}&lon=${num(lon)}" +
            "&date=$start&last_date=${start.plusSeconds(48 * 3600L)}"
        val a = JSONObject(Sync.httpGet(url, "application/json")).getJSONArray("weather")
        val out = ArrayList<HourWeather>()
        val six = HashMap<Long, Int>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            val at = OffsetDateTime.parse(o.getString("timestamp")).toInstant().toEpochMilli()
            if (!o.isNull("precipitation_probability_6h")) six[at] = o.getInt("precipitation_probability_6h")
            if (o.isNull("temperature")) continue
            val prob = if (o.isNull("precipitation_probability")) null else o.getInt("precipitation_probability")
            out.add(HourWeather(at, o.getDouble("temperature"), o.optDouble("precipitation", 0.0).orZero(), prob))
        }
        // Fehlt der Stundenwert, gilt der Wert des umgebenden 6-Stunden-Zeitraums.
        return out.map { h ->
            h.copy(prob = h.prob ?: six.entries.firstOrNull { h.at > it.key - 6 * 3_600_000L && h.at <= it.key }?.value)
        }
    }

    private fun openMeteo(lat: Double, lon: Double): List<HourWeather> {
        val url = "https://api.open-meteo.com/v1/dwd-icon?latitude=${num(lat)}&longitude=${num(lon)}" +
            "&hourly=temperature_2m,precipitation,precipitation_probability&timezone=GMT&forecast_days=3"
        val h = JSONObject(Sync.httpGet(url, "application/json")).getJSONObject("hourly")
        val time = h.getJSONArray("time")
        val temp = h.getJSONArray("temperature_2m")
        val rain = h.getJSONArray("precipitation")
        val prob = h.optJSONArray("precipitation_probability")
        val out = ArrayList<HourWeather>()
        for (i in 0 until time.length()) {
            if (temp.isNull(i)) continue
            val at = LocalDateTime.parse(time.getString(i)).toInstant(ZoneOffset.UTC).toEpochMilli()
            val p = if (prob == null || prob.isNull(i)) null else prob.getInt(i)
            out.add(HourWeather(at, temp.getDouble(i), rain.optDouble(i, 0.0).orZero(), p))
        }
        return out
    }

    private fun Double.orZero(): Double = if (isNaN()) 0.0 else this
}

/** Zeichnet den Tagesverlauf: Temperatur als Linie, Niederschlag als Balken, darunter Uhrzeit und Wahrscheinlichkeit. */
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
        val blocks = DayPlan.probBlocks(hours)
        val hourY = if (blocks.isEmpty()) h - 3 * d else h - 17 * d
        val bottom = hourY - 12 * d
        val first = hours.first().at
        val span = max(1L, hours.last().at - first).toFloat()
        fun x(at: Long) = left + (right - left) * ((at - first) / span)

        // Niederschlag: volle Hoehe ab 10 mm je Stunde. Die Wurzel haelt auch schwachen Regen sichtbar.
        val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF5FA8F5.toInt() }
        for (p in hours.drop(1)) {
            if (p.rain < 0.1) continue
            val bh = max(3 * d, (bottom - top) * sqrt((p.rain / 10.0).coerceAtMost(1.0)).toFloat())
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
            c.drawText("$hour", x(p.at), hourY, label)
        }
        for (b in blocks) {
            if (b.to - b.from < 2 * 3_600_000L) continue
            label.color = if (b.percent >= 50) 0xFF8CC4FF.toInt() else 0xFFB4C0CC.toInt()
            c.drawText("${b.percent}%", (x(b.from) + x(b.to)) / 2, h - 3 * d, label)
        }
        return bmp
    }
}
