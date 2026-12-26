package com.speedlimithud.app.domain.engine

import java.util.Calendar
import java.util.Locale

/**
 * Parses OpenStreetMap maxspeed tag values (including km/h, mph, and simple
 * conditional time rules) strictly without guessing unknown strings.
 */
object OsmMaxspeedParser {

    private val NUMERIC_KMH = Regex("""^(\d{1,3})(\s*km/h)?$""", RegexOption.IGNORE_CASE)
    private val NUMERIC_MPH = Regex("""^(\d{1,3})\s*mph$""", RegexOption.IGNORE_CASE)
    private val TIME_RANGE = Regex("""(\d{1,2}):(\d{2})\s*-\s*(\d{1,2}):(\d{2})""")

    fun parseSpeedKmh(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val value = raw.trim()
        // Reject non-numeric semantic values unless handled elsewhere
        if (value.equals("none", true) || value.equals("signals", true) || value.equals("variable", true)) {
            return null
        }

        NUMERIC_KMH.matchEntire(value)?.let { match ->
            val v = match.groupValues[1].toIntOrNull() ?: return null
            return if (v in 5..150) v else null
        }

        NUMERIC_MPH.matchEntire(value)?.let { match ->
            val mph = match.groupValues[1].toIntOrNull() ?: return null
            val kmh = (mph * 1.60934).toInt()
            return if (kmh in 5..150) kmh else null
        }

        return null
    }

    /**
     * Evaluates basic time-based OSM maxspeed:conditional values such as
     * "40 @ (07:00-19:00)" or "50 @ (22:00-05:00)".
     */
    fun parseConditionalSpeedKmh(raw: String?, nowCalendar: Calendar = Calendar.getInstance()): Int? {
        if (raw.isNullOrBlank()) return null
        val rules = raw.split(";")
        val nowMinutes = nowCalendar.get(Calendar.HOUR_OF_DAY) * 60 + nowCalendar.get(Calendar.MINUTE)

        for (rule in rules) {
            val parts = rule.split("@", limit = 2)
            if (parts.size != 2) continue
            val speed = parseSpeedKmh(parts[0]) ?: continue
            val condition = parts[1].lowercase(Locale.ROOT)
            val rangeMatch = TIME_RANGE.find(condition) ?: continue

            val startMin = rangeMatch.groupValues[1].toInt() * 60 + rangeMatch.groupValues[2].toInt()
            val endMin = rangeMatch.groupValues[3].toInt() * 60 + rangeMatch.groupValues[4].toInt()

            val inRange = if (startMin <= endMin) {
                nowMinutes in startMin..endMin
            } else {
                // Overnight range e.g. 22:00-05:00
                nowMinutes >= startMin || nowMinutes <= endMin
            }
            if (inRange) return speed
        }
        return null
    }
}
