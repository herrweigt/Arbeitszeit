package de.herrweigt.arbeitszeit

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Lokale Speicherung in privaten SharedPreferences. Nichts verlaesst das Geraet ausser dem Abruf des iCal-Links. */
class Repo(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("az", Context.MODE_PRIVATE)

    var icalUrl: String
        get() = p.getString("url", "") ?: ""
        set(v) {
            p.edit().putString("url", v.trim()).apply()
        }

    var sollHours: Float
        get() = p.getFloat("soll", 40f)
        set(v) {
            p.edit().putFloat("soll", v).apply()
        }

    var lastSync: Long
        get() = p.getLong("lastSync", 0L)
        set(v) {
            p.edit().putLong("lastSync", v).apply()
        }

    var runningSince: Long
        get() = p.getLong("running", 0L)
        set(v) {
            p.edit().putLong("running", v).apply()
        }

    var dynamicColor: Boolean
        get() = p.getBoolean("dynamic", false)
        set(v) {
            p.edit().putBoolean("dynamic", v).apply()
        }

    var runningCat: String
        get() = p.getString("runningCat", "") ?: ""
        set(v) {
            p.edit().putString("runningCat", v).apply()
        }

    /** 0 = System, 1 = hell, 2 = dunkel */
    var themeMode: Int
        get() = p.getInt("theme_mode", 1)
        set(v) {
            p.edit().putInt("theme_mode", v).apply()
        }

    // --- Arbeitsort (Geofence) ---

    var autoTrack: Boolean
        get() = p.getBoolean("autoTrack", false)
        set(v) {
            p.edit().putBoolean("autoTrack", v).apply()
        }

    var workRadius: Float
        get() = p.getFloat("workRadius", 150f)
        set(v) {
            p.edit().putFloat("workRadius", v).apply()
        }

    val workLat: Double? get() = p.getString("workLat", null)?.toDoubleOrNull()
    val workLon: Double? get() = p.getString("workLon", null)?.toDoubleOrNull()

    fun setWork(lat: Double, lon: Double) {
        p.edit().putString("workLat", lat.toString()).putString("workLon", lon.toString()).apply()
    }

    fun clearWork() {
        p.edit().remove("workLat").remove("workLon").apply()
    }

    var geoRegisteredAt: Long
        get() = p.getLong("geoAt", 0L)
        set(v) {
            p.edit().putLong("geoAt", v).apply()
        }

    var geoBootCount: Int
        get() = p.getInt("geoBoot", -1)
        set(v) {
            p.edit().putInt("geoBoot", v).apply()
        }

    // --- Tages-Widget ---

    val weatherJson: String get() = p.getString("weather3", "") ?: ""
    val weatherAt: Long get() = p.getLong("weather3At", 0L)

    fun saveWeather(json: String, at: Long) {
        p.edit().putString("weather3", json).putLong("weather3At", at).remove("weather2").remove("weather2At").apply()
    }

    /** Tag, an dem im Widget auf den Arbeitsort umgeschaltet wurde. Am naechsten Tag gilt wieder der Standort. */
    var weatherAltDay: String
        get() = p.getString("weatherAltDay", "") ?: ""
        set(v) {
            p.edit().putString("weatherAltDay", v).apply()
        }

    /** true: Wetter am aktuellen Standort, false: am Arbeitsort. Ein Wechsel laedt neu. */
    var weatherHere: Boolean
        get() = p.getBoolean("weatherHere", true)
        set(v) {
            p.edit().putBoolean("weatherHere", v).putLong("weather3At", 0L).apply()
        }

    /** Ende der Morgenansicht in Minuten seit Mitternacht. */
    var dayMorningEnd: Int
        get() = p.getInt("dayMorningEnd", DayPlan.DEFAULT_MORNING_END)
        set(v) {
            p.edit().putInt("dayMorningEnd", v.coerceIn(DayPlan.MORNING_START + 30, DayPlan.QUIET_START - 60)).apply()
        }

    /** So viele Minuten vor Beginn erscheint ein Termin. */
    var dayLead: Int
        get() = p.getInt("dayLead", DayPlan.DEFAULT_LEAD)
        set(v) {
            p.edit().putInt("dayLead", v).apply()
        }

    // --- Daten ---

    fun load(): Data {
        val lessons = HashMap<LocalDate, List<Lesson>>()
        val o = JSONObject(p.getString("lessons", "{}") ?: "{}")
        for (k in o.keys()) {
            val date = LocalDate.parse(k)
            val a = o.getJSONArray(k)
            val list = ArrayList<Lesson>()
            for (i in 0 until a.length()) {
                val r = a.getJSONArray(i)
                list.add(Lesson(date, r.getInt(0), r.getInt(1), r.getString(2), r.getString(3)))
            }
            lessons[date] = list
        }
        return Data(
            lessons = lessons,
            sessions = sessions(),
            off = p.getStringSet("off", emptySet())?.toSet() ?: emptySet(),
            on = p.getStringSet("on", emptySet())?.toSet() ?: emptySet(),
            holidays = holidays(),
            runningSince = runningSince,
            sollHours = sollHours,
            runningCat = runningCat,
        )
    }

    /** Ersetzt die Stunden aller Tage, die im Feed vorkommen. Aeltere Tage bleiben erhalten (Verlauf). */
    fun mergeLessons(lessons: List<Lesson>) {
        val o = JSONObject(p.getString("lessons", "{}") ?: "{}")
        for ((date, list) in lessons.groupBy { it.date }) {
            val arr = JSONArray()
            for (l in list.sortedBy { it.startMin }) {
                arr.put(JSONArray().put(l.startMin).put(l.endMin).put(l.title).put(l.room))
            }
            o.put(date.toString(), arr)
        }
        p.edit().putString("lessons", o.toString()).apply()
    }

    /** Kehrt den Zaehlstatus einer einzelnen Stunde um. Standard: alles ausser Praesenz zaehlt. */
    fun toggleLesson(l: Lesson) {
        val on = (p.getStringSet("on", emptySet()) ?: emptySet()).toMutableSet()
        val off = (p.getStringSet("off", emptySet()) ?: emptySet()).toMutableSet()
        val default = !l.isPresence
        val current = when {
            l.key in on -> true
            l.key in off -> false
            else -> default
        }
        val target = !current
        on.remove(l.key)
        off.remove(l.key)
        if (target != default) {
            if (target) on.add(l.key) else off.add(l.key)
        }
        p.edit().putStringSet("on", on).putStringSet("off", off).apply()
    }

    fun sessions(): List<Session> {
        val a = JSONArray(p.getString("sessions", "[]") ?: "[]")
        val out = ArrayList<Session>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            out.add(Session(o.getLong("s"), o.getLong("e"), o.optString("c", "")))
        }
        return out
    }

    private fun saveSessions(list: List<Session>) {
        val a = JSONArray()
        for (s in list) a.put(JSONObject().put("s", s.start).put("e", s.end).put("c", s.cat))
        p.edit().putString("sessions", a.toString()).apply()
    }

    fun addSession(s: Session) {
        saveSessions(sessions() + s)
    }

    fun deleteSession(start: Long) {
        saveSessions(sessions().filter { it.start != start })
    }

    fun updateSession(start: Long, cat: String) {
        saveSessions(sessions().map { if (it.start == start) it.copy(cat = cat) else it })
    }

    /** Zeitpunkt eines manuellen Stopps. Solange man den Arbeitsort nicht verlassen hat, startet die Automatik nicht neu. */
    var manualStopAt: Long
        get() = p.getLong("manualStopAt", 0L)
        set(v) {
            p.edit().putLong("manualStopAt", v).apply()
        }

    fun remOn(k: String): Boolean = p.getBoolean("rem_on_$k", false)
    fun setRemOn(k: String, v: Boolean) {
        p.edit().putBoolean("rem_on_$k", v).apply()
    }
    fun remTime(k: String, def: Int): Int = p.getInt("rem_t_$k", def)
    fun setRemTime(k: String, v: Int) {
        p.edit().putInt("rem_t_$k", v).apply()
    }
    fun remLast(k: String): String = p.getString("rem_last_$k", "") ?: ""
    fun setRemLast(k: String, v: String) {
        p.edit().putString("rem_last_$k", v).apply()
    }

    fun start(now: Long, cat: String = "") {
        if (runningSince == 0L) {
            runningCat = cat
            runningSince = now
        }
    }

    fun stop(now: Long) {
        val start = runningSince
        if (start == 0L) return
        runningSince = 0L
        if (now - start >= 60_000L) addSession(Session(start, now, runningCat))
        runningCat = ""
    }

    /** Startet oder stoppt die Zeiterfassung. Gibt true zurueck, wenn sie danach laeuft. */
    fun toggle(now: Long): Boolean {
        return if (runningSince == 0L) {
            manualStopAt = 0L
            start(now)
            true
        } else {
            manualStopAt = now
            stop(now)
            false
        }
    }

    private fun holidays(): List<Holiday> {
        val a = JSONArray(p.getString("holidays", "[]") ?: "[]")
        val out = ArrayList<Holiday>()
        for (i in 0 until a.length()) {
            val r = a.getJSONArray(i)
            out.add(Holiday(LocalDate.parse(r.getString(0)), LocalDate.parse(r.getString(1)), r.getString(2)))
        }
        return out
    }

    fun putHolidays(list: List<Holiday>) {
        val a = JSONArray()
        for (h in list) a.put(JSONArray().put(h.from.toString()).put(h.to.toString()).put(h.name))
        p.edit().putString("holidays", a.toString()).apply()
    }
}
