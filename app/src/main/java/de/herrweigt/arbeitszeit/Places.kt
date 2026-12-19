package de.herrweigt.arbeitszeit

import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Adresssuche ueber OpenStreetMap Nominatim. Es wird nur der eingegebene Suchtext uebertragen. */
object Places {
    /** Liefert Breite und Laenge der besten Treffer-Adresse oder null. */
    fun search(query: String): Pair<Double, Double>? {
        if (query.isBlank()) return null
        return try {
            val url = "https://nominatim.openstreetmap.org/search?format=json&limit=1&q=" +
                URLEncoder.encode(query.trim(), "UTF-8")
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 15_000
            c.readTimeout = 20_000
            c.setRequestProperty("User-Agent", "Arbeitszeit/1.2 (Android)")
            try {
                if (c.responseCode !in 200..299) return null
                val text = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val arr = JSONArray(text)
                if (arr.length() == 0) return null
                val o = arr.getJSONObject(0)
                Pair(o.getString("lat").toDouble(), o.getString("lon").toDouble())
            } finally {
                c.disconnect()
            }
        } catch (e: Exception) {
            null
        }
    }
}
