package de.herrweigt.arbeitszeit

import java.time.LocalDate

/** Rechenhilfen fuer die Schnelleingabe. Alle Werte in Minuten seit Mitternacht. */
object QuickTime {
    private fun minutes(date: LocalDate, ms: Long): Int =
        ((ms - Calc.dayStart(date)) / 60_000L).toInt().coerceIn(0, 24 * 60)

    /** Gezaehlte Stunden und erfasste Zeiten eines Tages. */
    private fun intervals(data: Data, date: LocalDate, nowMs: Long, withPresence: Boolean): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        for (l in data.lessons[date].orEmpty()) {
            if (data.counts(l)) out.add(l.startMin to l.endMin)
        }
        val sessions = if (data.runningSince != 0L) {
            data.sessions + Session(data.runningSince, nowMs, data.runningCat)
        } else {
            data.sessions
        }
        val ds = Calc.dayStart(date)
        val de = Calc.dayStart(date.plusDays(1))
        for (s in sessions) {
            if (s.end <= ds || s.start >= de) continue
            if (!withPresence && Cats.label(s.cat) == Cats.ANWESENHEIT) continue
            out.add(minutes(date, maxOf(s.start, ds)) to minutes(date, minOf(s.end, de)))
        }
        return out.filter { it.second > it.first }
    }

    /**
     * Spaeteste freie Luecke der Laenge [len], die bis [anchor] endet. Unterricht und gezielt erfasste
     * Zeiten werden uebersprungen. Passt nichts, endet der Eintrag bei [anchor].
     */
    fun slot(data: Data, date: LocalDate, nowMs: Long, anchor: Int, len: Int): Pair<Int, Int> {
        val blocked = intervals(data, date, nowMs, withPresence = false)
        var end = anchor
        while (end - len >= 0) {
            val hit = blocked.filter { it.first < end && it.second > end - len }.minByOrNull { it.first }
                ?: return (end - len) to end
            end = hit.first
        }
        val from = (anchor - len).coerceAtLeast(0)
        return from to (from + len).coerceAtMost(23 * 60 + 59)
    }

    /** Wie viele Minuten von [from]..[to] schon gezaehlt sind (Unterricht, Anwesenheit, andere Zeiten). */
    fun overlap(data: Data, date: LocalDate, nowMs: Long, from: Int, to: Int): Int {
        var cursor = from
        var covered = 0
        for ((a, b) in intervals(data, date, nowMs, withPresence = true).sortedBy { it.first }) {
            val s = maxOf(a, cursor)
            val e = minOf(b, to)
            if (e > s) {
                covered += e - s
                cursor = e
            }
        }
        return covered
    }
}
