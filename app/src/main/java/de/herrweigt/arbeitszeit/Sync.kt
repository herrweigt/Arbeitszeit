package de.herrweigt.arbeitszeit

import android.content.Context
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

class SyncReport(val text: String, val ok: Boolean)

object Sync {
    /**
     * Holt Stundenplan (iCal) und bayerische Ferien/Feiertage.
     * Fehlermeldungen enthalten bewusst nie die Adresse, weil sie den Token enthaelt.
     */
    suspend fun run(context: Context): SyncReport = withContext(Dispatchers.IO) {
        val repo = Repo(context)
        val parts = ArrayList<String>()
        var ok = false

        val url = repo.icalUrl
        if (url.isBlank()) {
            parts.add("Kein iCal-Link hinterlegt")
        } else {
            try {
                val lessons = Ical.parse(httpGet(url, null))
                if (lessons.isEmpty()) {
                    parts.add("Stundenplan: keine Termine gefunden")
                } else {
                    repo.mergeLessons(lessons)
                    parts.add("${lessons.size} Stunden geladen")
                    ok = true
                }
            } catch (e: Exception) {
                parts.add("Stundenplan: Abruf fehlgeschlagen (${e.javaClass.simpleName})")
            }
        }

        try {
            val today = LocalDate.now(Calc.ZONE)
            val from = today.minusDays(200)
            val to = today.plusDays(400)
            val all = ArrayList<Holiday>()
            for (kind in listOf("SchoolHolidays", "PublicHolidays")) {
                val api = "https://openholidaysapi.org/$kind?countryIsoCode=DE&subdivisionCode=DE-BY" +
                    "&languageIsoCode=DE&validFrom=$from&validTo=$to"
                val arr = JSONArray(httpGet(api, "application/json"))
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val names = o.optJSONArray("name")
                    val name = if (names != null && names.length() > 0) {
                        names.getJSONObject(0).optString("text", "Frei")
                    } else {
                        "Frei"
                    }
                    all.add(Holiday(LocalDate.parse(o.getString("startDate")), LocalDate.parse(o.getString("endDate")), name))
                }
            }
            repo.putHolidays(all)
            parts.add("${all.size} Ferien-/Feiertage geladen")
            ok = true
        } catch (e: Exception) {
            parts.add("Ferien: Abruf fehlgeschlagen (${e.javaClass.simpleName})")
        }

        if (ok) repo.lastSync = System.currentTimeMillis()
        TimeWidget().updateAll(context)
        SyncReport(parts.joinToString(" · "), ok)
    }

    private fun httpGet(url: String, accept: String?): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        c.instanceFollowRedirects = true
        if (accept != null) c.setRequestProperty("Accept", accept)
        try {
            val code = c.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
