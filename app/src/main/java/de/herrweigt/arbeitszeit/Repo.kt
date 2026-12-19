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
            cancelled = p.getStringSet("cancelled", emptySet())?.toSet() ?: emptySet(),
            holidays = holidays(),
            runningSince = runningSince,
            sollHours = sollHours,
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

    fun sessions(): List<Session> {
        val a = JSONArray(p.getString("sessions", "[]") ?: "[]")
        val out = ArrayList<Session>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            out.add(Session(o.getLong("s"), o.getLong("e")))
        }
        return out
    }

    private fun saveSessions(list: List<Session>) {
        val a = JSONArray()
        for (s in list) a.put(JSONObject().put("s", s.start).put("e", s.end))
        p.edit().putString("sessions", a.toString()).apply()
    }

    fun deleteSession(start: Long) {
        saveSessions(sessions().filter { it.start != start })
    }

    /** Startet oder stoppt die Zeiterfassung. Gibt true zurueck, wenn sie danach laeuft. */
    fun toggle(now: Long): Boolean {
        val start = runningSince
        if (start == 0L) {
            runningSince = now
            return true
        }
        runningSince = 0L
        if (now - start >= 60_000L) {
            saveSessions(sessions() + Session(start, now))
        }
        return false
    }

    fun toggleCancelled(key: String) {
        val set = (p.getStringSet("cancelled", emptySet()) ?: emptySet()).toMutableSet()
        if (!set.add(key)) set.remove(key)
        p.edit().putStringSet("cancelled", set).apply()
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
