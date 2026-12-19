package de.herrweigt.arbeitszeit

import java.time.LocalDate

/** Eine Unterrichtsstunde (bzw. ein Block) aus dem Stundenplan. */
data class Lesson(
    val date: LocalDate,
    val startMin: Int,
    val endMin: Int,
    val title: String,
    val room: String,
) {
    /** Eindeutig auch dann, wenn Praesenz und Vertretung im selben Zeitfenster liegen. */
    val key: String get() = "$date|$startMin|$title|$room"

    /** Praesenz (Kuerzel "Praes") zaehlt standardmaessig nicht als Arbeitszeit. */
    val isPresence: Boolean get() = title.trim().startsWith("Präs", ignoreCase = true)
}

/** Eine abgeschlossene Arbeitszeit ausserhalb des Unterrichts (Epoch-Millisekunden). */
data class Session(val start: Long, val end: Long, val cat: String = "")

/** Ferien oder Feiertag (von/bis inklusive). */
data class Holiday(val from: LocalDate, val to: LocalDate, val name: String)

/** Alles, was die Berechnung braucht, in einem Rutsch geladen. */
class Data(
    val lessons: Map<LocalDate, List<Lesson>>,
    val sessions: List<Session>,
    /** Stunden, die der Nutzer ausdruecklich abgewaehlt hat. */
    val off: Set<String>,
    /** Stunden, die der Nutzer ausdruecklich angewaehlt hat (z. B. eine Praesenz). */
    val on: Set<String>,
    val holidays: List<Holiday>,
    val runningSince: Long,
    val sollHours: Float,
    /** Kategorie der gerade laufenden Zeit. */
    val runningCat: String = "",
) {
    fun counts(l: Lesson): Boolean = when {
        l.key in on -> true
        l.key in off -> false
        else -> !l.isPresence
    }
}

class DaySummary(
    val lessonMs: Long,
    val workMs: Long,
    val sollMs: Long,
    val freeName: String?,
) {
    val total: Long get() = lessonMs + workMs
}

class WeekSummary(
    val ist: Long,
    val soll: Long,
    val sollToDate: Long,
)
