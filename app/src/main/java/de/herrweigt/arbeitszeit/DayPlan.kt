package de.herrweigt.arbeitszeit

import java.time.Instant
import java.time.LocalDate
import kotlin.math.roundToInt

/** Ein Kalendertermin. Ganztaegige Termine beginnen um 0 Uhr Ortszeit. */
data class DayEvent(val id: Long, val title: String, val start: Long, val end: Long, val allDay: Boolean)

/** Wetter einer Stunde: Temperatur zum Zeitpunkt, Menge und Wahrscheinlichkeit (Prozent) fuer die Stunde davor. */
data class HourWeather(val at: Long, val temp: Double, val rain: Double, val prob: Int? = null)

/** Vorhersage fuer einen Ort. */
class PlaceWeather(val name: String, val hours: List<HourWeather>)

/** Hoechste Niederschlagswahrscheinlichkeit in einem Zeitraum. */
data class ProbBlock(val from: Long, val to: Long, val percent: Int)

/** Eine Zeile im Stundenplan des Tages-Widgets. */
data class PlanRow(val lesson: Lesson, val substitution: Boolean)

enum class DayPhase { MORNING, DAY, QUIET }

/** Arbeitszeit im Tages-Widget: gar nicht, nur der Knopf oder Knopf mit Uebersicht. */
enum class WorkView { NONE, BUTTON, OVERVIEW }

/** Entscheidet, was das Tages-Widget wann zeigt. Bewusst ohne Android-Abhaengigkeiten. */
object DayPlan {
    const val MORNING_START = 5 * 60
    const val QUIET_START = 20 * 60
    const val DEFAULT_MORNING_END = 8 * 60
    const val FREE_MORNING_END = 10 * 60
    const val DEFAULT_LEAD = 30

    /** So lange bleibt ein Termin nach seinem Beginn noch sichtbar. */
    private const val GRACE_MS = 10 * 60_000L

    fun date(now: Long): LocalDate = Instant.ofEpochMilli(now).atZone(Calc.ZONE).toLocalDate()

    /** An Wochenenden, Ferien- und Feiertagen bleibt die Morgenansicht mindestens bis 10 Uhr. */
    fun morningEnd(d: Data, date: LocalDate, setting: Int): Int =
        if (Calc.holidayName(d, date) != null) maxOf(setting, FREE_MORNING_END) else setting

    fun phase(now: Long, morningEnd: Int): DayPhase {
        val z = Instant.ofEpochMilli(now).atZone(Calc.ZONE)
        val min = z.hour * 60 + z.minute
        return when {
            min in MORNING_START until morningEnd -> DayPhase.MORNING
            min in MORNING_START until QUIET_START -> DayPhase.DAY
            else -> DayPhase.QUIET
        }
    }

    /** Morgens alle heutigen Termine, sonst nur solche, die gleich beginnen. */
    fun events(all: List<DayEvent>, now: Long, phase: DayPhase, leadMin: Int): List<DayEvent> {
        val sorted = all.sortedWith(compareBy({ !it.allDay }, { it.start }))
        if (phase == DayPhase.MORNING) {
            val dayEnd = Calc.dayStart(date(now).plusDays(1))
            return sorted.filter { it.end > now && it.start < dayEnd }
        }
        return sorted.filter { !it.allDay && now >= it.start - leadMin * 60_000L && now < hideAt(it) }
    }

    private fun hideAt(e: DayEvent): Long = maxOf(e.start + 60_000L, minOf(e.end, e.start + GRACE_MS))

    /** Liegt eine andere Stunde auf einer Praesenz, ist sie eine Vertretung und ersetzt diese in der Anzeige. */
    fun lessons(all: List<Lesson>): List<PlanRow> {
        fun overlap(a: Lesson, b: Lesson) = a.startMin < b.endMin && b.startMin < a.endMin
        val presence = all.filter { it.isPresence }
        val real = all.filter { !it.isPresence }
        return all.sortedBy { it.startMin }
            .filter { l -> !l.isPresence || real.none { overlap(it, l) } }
            .map { l -> PlanRow(l, !l.isPresence && presence.any { overlap(it, l) }) }
    }

    /**
     * Die Uebersicht erscheint nur an Arbeitstagen, der Knopf auch in den Ferien (z. B. fuer Korrekturen).
     * Laeuft die Zeit, bleibt der Knopf zu jeder Uhrzeit stehen, damit man sie beenden kann.
     */
    fun work(phase: DayPhase, workday: Boolean, running: Boolean): WorkView = when {
        phase == DayPhase.QUIET && !running -> WorkView.NONE
        workday -> WorkView.OVERVIEW
        else -> WorkView.BUTTON
    }

    /** Tagsueber nur noch die laufende und die kommenden Stunden. Nach der letzten Stunde ist der Plan leer. */
    fun remaining(rows: List<PlanRow>, now: Long): List<PlanRow> =
        rows.filter { Calc.atMin(it.lesson.date, it.lesson.endMin) > now }

    /** Naechster Zeitpunkt, zu dem sich die Anzeige aendert. */
    fun nextChange(all: List<DayEvent>, lessons: List<Lesson>, now: Long, morningEnd: (LocalDate) -> Int, leadMin: Int): Long {
        val today = date(now)
        val times = ArrayList<Long>()
        for (l in lessons) times.add(Calc.atMin(l.date, l.endMin))
        for (d in listOf(today, today.plusDays(1))) {
            for (m in listOf(MORNING_START, morningEnd(d), QUIET_START)) times.add(Calc.atMin(d, m))
        }
        for (e in all) if (!e.allDay) {
            times.add(e.start - leadMin * 60_000L)
            times.add(hideAt(e))
        }
        return times.filter { it > now }.min()
    }

    /** Stunden von jetzt (volle Stunde) bis 21 Uhr. */
    fun weatherToday(all: List<HourWeather>, now: Long): List<HourWeather> {
        val end = Calc.atMin(date(now), 21 * 60)
        return all.filter { it.at > now - 3_600_000L && it.at <= end }.sortedBy { it.at }
    }

    /** Je drei Stunden (6-9, 9-12 ...) die hoechste Wahrscheinlichkeit. Leer, wenn keine Werte vorliegen. */
    fun probBlocks(hours: List<HourWeather>): List<ProbBlock> {
        val h = 3_600_000L
        return hours.drop(1).filter { it.prob != null }
            .groupBy { Instant.ofEpochMilli(it.at - h).atZone(Calc.ZONE).hour / 3 }
            .values.map { g -> ProbBlock(g.first().at - h, g.last().at, g.maxOf { it.prob ?: 0 }) }
    }

    /** Kurzfassung, z. B. "3 bis 8 °C · 4 mm Niederschlag ab 14 Uhr, bis 80 % wahrscheinlich". Hoechstens zwei Zeilen. */
    fun weatherText(hours: List<HourWeather>): String {
        if (hours.isEmpty()) return ""
        val lo = hours.minOf { it.temp }.roundToInt()
        val hi = hours.maxOf { it.temp }.roundToInt()
        val range = if (lo == hi) "$lo °C" else "$lo bis $hi °C"
        val wet = hours.drop(1).filter { it.rain >= 0.1 }
        val p = hours.drop(1).maxOfOrNull { it.prob ?: 0 } ?: 0
        if (wet.isEmpty()) {
            return if (p >= 30) "$range · meist trocken, Niederschlagsrisiko bis $p %" else "$range · trocken"
        }
        return "$range · ${rainText(hours)}" + if (p > 0) ", bis $p % wahrscheinlich" else ""
    }

    /** Menge und Beginn, z. B. "4 mm Niederschlag ab 14 Uhr", oder null, wenn es trocken bleibt. */
    fun rainText(hours: List<HourWeather>): String? {
        val wet = hours.drop(1).filter { it.rain >= 0.1 }
        if (wet.isEmpty()) return null
        val sum = wet.sumOf { it.rain }
        val amount = if (sum < 1.0) "unter 1 mm" else "${sum.roundToInt()} mm"
        // Der Wert gilt fuer die Stunde davor, also beginnt der Niederschlag eine Stunde frueher.
        val from = wet.first().at - 3_600_000L
        val since = if (from <= hours.first().at) "ab jetzt" else "ab ${Instant.ofEpochMilli(from).atZone(Calc.ZONE).hour} Uhr"
        return "$amount Niederschlag $since"
    }

    /** Fuer die Kompaktansicht: Temperatur jetzt und hoechste Wahrscheinlichkeit der naechsten drei Stunden. */
    fun weatherNow(all: List<HourWeather>, now: Long): String {
        val t = all.filter { it.at <= now && it.at > now - 2 * 3_600_000L }.maxByOrNull { it.at } ?: return ""
        val p = all.filter { it.at > now && it.at <= now + 3 * 3_600_000L }.mapNotNull { it.prob }.maxOrNull()
        return "${t.temp.roundToInt()}°" + if (p != null) " · ☂ $p %" else ""
    }
}
