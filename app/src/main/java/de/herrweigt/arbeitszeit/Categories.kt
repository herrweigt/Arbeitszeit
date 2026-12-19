package de.herrweigt.arbeitszeit

import androidx.compose.ui.graphics.Color

/** Typische Lehrertaetigkeiten ausserhalb des Unterrichts. */
object Cats {
    const val UNTERRICHT = "Unterricht"
    const val ANWESENHEIT = "Anwesenheit"
    const val SONSTIGES = "Sonstiges"

    val choices = listOf(
        "Vorbereitung", "Korrektur", "Mails/Nachrichten", "Besprechung", "Konferenz",
        "Schülergespräche", "Elterngespräche", "Aufsicht",
        "Klassenleitung", "Verwaltung", "Sammlung", "Fortbildung", "Exkursion",
        "Digitales", ANWESENHEIT, SONSTIGES,
    )

    private val colors = mapOf(
        UNTERRICHT to Color(0xFF3B6EF5),
        "Vorbereitung" to Color(0xFF8E5CF7),
        "Korrektur" to Color(0xFFF08A3C),
        "Konferenz" to Color(0xFF12B5A6),
        "Mails/Nachrichten" to Color(0xFF4A90D9),
        "Besprechung" to Color(0xFF26A69A),
        "Schülergespräche" to Color(0xFFEF6C9A),
        "Elterngespräche" to Color(0xFFE0508B),
        "Aufsicht" to Color(0xFF7C8DA6),
        "Klassenleitung" to Color(0xFFD4A017),
        "Verwaltung" to Color(0xFF6D7A8C),
        "Sammlung" to Color(0xFF8D6E63),
        "Fortbildung" to Color(0xFF3FA7D6),
        "Exkursion" to Color(0xFF5C9E31),
        "Digitales" to Color(0xFF5B5FC7),
        ANWESENHEIT to Color(0xFF9AA5B1),
        SONSTIGES to Color(0xFF78909C),
    )

    fun label(cat: String): String = cat.ifBlank { SONSTIGES }
    fun color(cat: String): Color = colors[label(cat)] ?: colors.getValue(SONSTIGES)
}
