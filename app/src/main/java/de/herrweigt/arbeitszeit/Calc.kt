package de.herrweigt.arbeitszeit

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

object Calc {
    val ZONE: ZoneId = ZoneId.of("Europe/Berlin")

    fun holidayName(d: Data, date: LocalDate): String? {
        val h = d.holidays.firstOrNull { !date.isBefore(it.from) && !date.isAfter(it.to) }
        if (h != null) return h.name
        if (date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY) return "Wochenende"
        return null
    }

    /** Unterricht, der an diesem Tag bis jetzt gelaufen ist (zukuenftige Stunden zaehlen noch nicht). */
    fun lessonMs(d: Data, date: LocalDate, nowMs: Long): Long {
        val nowZ = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMs), ZONE)
        val today = nowZ.toLocalDate()
        if (date.isAfter(today)) return 0L
        val nowMin = nowZ.hour * 60 + nowZ.minute
        var sum = 0L
        for (l in d.lessons[date].orEmpty()) {
            if (l.key in d.cancelled) continue
            val end = if (date == today) minOf(l.endMin, nowMin) else l.endMin
            val minutes = maxOf(0, end - l.startMin)
            sum += minutes * 60_000L
        }
        return sum
    }

    /** Von Hand gestoppte Zeiten (und die laufende) an diesem Tag. */
    fun workMs(d: Data, date: LocalDate, nowMs: Long): Long {
        val dayStart = date.atStartOfDay(ZONE).toInstant().toEpochMilli()
        val dayEnd = date.plusDays(1).atStartOfDay(ZONE).toInstant().toEpochMilli()
        var sum = 0L
        val all = if (d.runningSince != 0L) d.sessions + Session(d.runningSince, nowMs) else d.sessions
        for (s in all) {
            val from = maxOf(s.start, dayStart)
            val to = minOf(s.end, dayEnd)
            if (to > from) sum += to - from
        }
        return sum
    }

    fun sollMs(d: Data, date: LocalDate): Long {
        if (holidayName(d, date) != null) return 0L
        return (d.sollHours * 60f / 5f).toLong() * 60_000L
    }

    fun day(d: Data, date: LocalDate, nowMs: Long): DaySummary =
        DaySummary(lessonMs(d, date, nowMs), workMs(d, date, nowMs), sollMs(d, date), holidayName(d, date))

    fun week(d: Data, date: LocalDate, nowMs: Long): WeekSummary {
        val today = LocalDate.now(ZONE)
        val monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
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
