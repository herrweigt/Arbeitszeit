package de.herrweigt.arbeitszeit

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

object Calc {
    val ZONE: ZoneId = ZoneId.of("Europe/Berlin")

    /** Epoch-Millisekunden fuer "Minuten seit Mitternacht" an einem Datum. */
    fun atMin(date: LocalDate, min: Int): Long =
        date.atStartOfDay().plusMinutes(min.toLong()).atZone(ZONE).toInstant().toEpochMilli()

    fun dayStart(date: LocalDate): Long = date.atStartOfDay(ZONE).toInstant().toEpochMilli()

    fun monday(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun holidayName(d: Data, date: LocalDate): String? {
        val h = d.holidays.firstOrNull { !date.isBefore(it.from) && !date.isAfter(it.to) }
        if (h != null) return h.name
        if (date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY) return "Wochenende"
        return null
    }

    fun sollMs(d: Data, date: LocalDate): Long {
        if (holidayName(d, date) != null) return 0L
        return (d.sollHours * 60f / 5f).toLong() * 60_000L
    }

    /** Laenge der Vereinigung mehrerer Zeitintervalle. Ueberlappungen zaehlen nur einmal. */
    private fun union(iv: List<LongArray>): Long {
        if (iv.isEmpty()) return 0L
        val s = iv.sortedBy { it[0] }
        var total = 0L
        var curS = s[0][0]
        var curE = s[0][1]
        for (i in 1 until s.size) {
            val a = s[i]
            if (a[0] <= curE) {
                if (a[1] > curE) curE = a[1]
            } else {
                total += curE - curS
                curS = a[0]
                curE = a[1]
            }
        }
        return total + (curE - curS)
    }

    /**
     * Tagesbilanz. Unterricht (nur ausgewaehlte Stunden, nur bis jetzt) und sonstige Zeiten
     * werden als Intervalle vereinigt, damit z. B. eine Anwesenheit per Standort den Unterricht nicht doppelt zaehlt.
     */
    fun day(d: Data, date: LocalDate, nowMs: Long): DaySummary {
        val today = Instant.ofEpochMilli(nowMs).atZone(ZONE).toLocalDate()
        val ds = dayStart(date)
        val de = dayStart(date.plusDays(1))

        val lessonIv = ArrayList<LongArray>()
        if (!date.isAfter(today)) {
            for (l in d.lessons[date].orEmpty()) {
                if (!d.counts(l)) continue
                val s = atMin(date, l.startMin)
                val e = minOf(atMin(date, l.endMin), nowMs)
                if (e > s) lessonIv.add(longArrayOf(s, e))
            }
        }

        val allIv = ArrayList<LongArray>(lessonIv)
        val sess = if (d.runningSince != 0L) d.sessions + Session(d.runningSince, nowMs) else d.sessions
        for (x in sess) {
            val s = maxOf(x.start, ds)
            val e = minOf(x.end, de, nowMs)
            if (e > s) allIv.add(longArrayOf(s, e))
        }

        val lessonMs = union(lessonIv)
        val totalMs = union(allIv)
        return DaySummary(lessonMs, totalMs - lessonMs, sollMs(d, date), holidayName(d, date))
    }

    fun week(d: Data, date: LocalDate, nowMs: Long): WeekSummary {
        val today = LocalDate.now(ZONE)
        val monday = monday(date)
        var ist = 0L
        var soll = 0L
        var sollToDate = 0L
        for (i in 0 until 7) {
            val oneDay = monday.plusDays(i.toLong())
            val s = day(d, oneDay, nowMs)
            ist += s.total
            soll += s.sollMs
            if (!oneDay.isAfter(today)) sollToDate += s.sollMs
        }
        return WeekSummary(ist, soll, sollToDate)
    }

    fun fmt(ms: Long): String {
        val m = ms / 60_000L
        return "%d:%02d".format(m / 60, m % 60)
    }

    fun fmtSigned(ms: Long): String = (if (ms < 0) "-" else "+") + fmt(kotlin.math.abs(ms))

    fun fmtSec(ms: Long): String {
        val s = maxOf(0L, ms) / 1000L
        return "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60)
    }
}
