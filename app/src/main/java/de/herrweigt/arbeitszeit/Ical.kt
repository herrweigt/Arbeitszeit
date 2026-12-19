package de.herrweigt.arbeitszeit

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Minimaler iCal-Leser fuer den WebUntis-Export (nur VEVENT-Bloecke mit Uhrzeit). */
object Ical {
    private val DT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

    fun parse(text: String): List<Lesson> {
        val lines = text
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace("\n ", "")
            .replace("\n\t", "")
            .split("\n")

        val out = ArrayList<Lesson>()
        var inEvent = false
        var start: ZonedDateTime? = null
        var end: ZonedDateTime? = null
        var summary = ""
        var location = ""
        var cancelled = false

        for (raw in lines) {
            val line = raw.trimEnd()
            if (line == "BEGIN:VEVENT") {
                inEvent = true
                start = null
                end = null
                summary = ""
                location = ""
                cancelled = false
            } else if (line == "END:VEVENT") {
                val s = start
                val e = end
                if (inEvent && !cancelled && s != null && e != null &&
                    e.isAfter(s) && s.toLocalDate() == e.toLocalDate()
                ) {
                    out.add(
                        Lesson(
                            date = s.toLocalDate(),
                            startMin = s.hour * 60 + s.minute,
                            endMin = e.hour * 60 + e.minute,
                            title = summary.ifBlank { "Unterricht" },
                            room = location,
                        )
                    )
                }
                inEvent = false
            } else if (inEvent) {
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val name = line.substring(0, idx)
                    val value = line.substring(idx + 1)
                    when (name.substringBefore(';').uppercase()) {
                        "DTSTART" -> start = parseDt(name, value)
                        "DTEND" -> end = parseDt(name, value)
                        "SUMMARY" -> summary = unescape(value)
                        "LOCATION" -> location = unescape(value)
                        "STATUS" -> if (value.trim().uppercase() == "CANCELLED") cancelled = true
                    }
                }
            }
        }
        return out
    }

    /** Liefert null fuer ganztaegige Termine (nur Datum). */
    private fun parseDt(prop: String, value: String): ZonedDateTime? {
        return try {
            val v = value.trim()
            if (v.length == 8) return null
            val zone: ZoneId = if (v.endsWith("Z")) {
                ZoneOffset.UTC
            } else {
                val tz = Regex("TZID=([^;:]+)").find(prop)?.groupValues?.get(1)
                try {
                    ZoneId.of(tz ?: "Europe/Berlin")
                } catch (e: Exception) {
                    Calc.ZONE
                }
            }
            LocalDateTime.parse(v.removeSuffix("Z"), DT).atZone(zone).withZoneSameInstant(Calc.ZONE)
        } catch (e: Exception) {
            null
        }
    }

    private fun unescape(s: String): String =
        s.replace("\\n", " ").replace("\\N", " ").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\").trim()
}
