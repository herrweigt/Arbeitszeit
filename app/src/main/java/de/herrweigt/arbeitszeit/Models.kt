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
    val key: String get() = "$date|$startMin"
}

/** Eine abgeschlossene, von Hand gestoppte Arbeitszeit (Epoch-Millisekunden). */
data class Session(val start: Long, val end: Long)

/** Ferien oder Feiertag (von/bis inklusive). */
data class Holiday(val from: LocalDate, val to: LocalDate, val name: String)

/** Alles, was die Berechnung braucht, in einem Rutsch geladen. */
class Data(
    val lessons: Map<LocalDate, List<Lesson>>,
    val sessions: List<Session>,
    val cancelled: Set<String>,
    val holidays: List<Holiday>,
    val runningSince: Long,
    val sollHours: Float,
)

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
