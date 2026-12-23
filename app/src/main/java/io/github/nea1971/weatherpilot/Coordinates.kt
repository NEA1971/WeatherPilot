package io.github.nea1971.weatherpilot

/** Eingegebene Koordinaten. [valid] = Werte liegen im erlaubten Bereich. */
data class Coordinates(val lat: Double, val lon: Double, val valid: Boolean) {

    companion object {
        private const val NUM = """(\d{1,3}(?:[.,]\d+)?)"""

        // Grad, optional Minuten und Sekunden: 49.6 | 49,6° | 49°37.5' | 49°37'41.6"
        private const val VALUE = """([+-]?)\s*$NUM\s*(?:°\s*(?:$NUM\s*'\s*(?:$NUM\s*"\s*)?)?)?"""
        private const val SEP = """(?:\s*[,;/]\s*|\s+)"""

        private val PLAIN = Regex("^$VALUE$SEP$VALUE$")
        private val SUFFIX = Regex("^$VALUE([NSEWO])(?:$SEP|)$VALUE([NSEWO])$")
        private val PREFIX = Regex("^([NSEWO])\\s*$VALUE$SEP([NSEWO])\\s*$VALUE$")

        /** Erkennt Koordinaten in üblichen Schreibweisen; null, wenn der Text keine Koordinaten sind. */
        fun parse(input: String): Coordinates? {
            val t = input.trim().removeSurrounding("(", ")").uppercase()
                .replace(Regex("[\\u2212\\u2013]"), "-")
                .replace('\u00BA', '°')
                .replace(Regex("''|[\\u2033\\u201C\\u201D]"), "\"")
                .replace(Regex("[\\u2032\\u2018\\u2019\\u00B4`]"), "'")
                .trim()

            PLAIN.find(t)?.let { m ->
                val g = m.groupValues
                return build(value(g, 1), value(g, 5))
            }
            SUFFIX.find(t)?.let { m ->
                val g = m.groupValues
                return withDirections(value(g, 1), g[5], value(g, 6), g[10])
            }
            PREFIX.find(t)?.let { m ->
                val g = m.groupValues
                return withDirections(value(g, 2), g[1], value(g, 7), g[6])
            }
            return null
        }

        /** Vorzeichen, Grad, Minuten, Sekunden ab Gruppe [i]; NaN bei Minuten/Sekunden über 60. */
        private fun value(g: List<String>, i: Int): Double {
            fun num(s: String) = s.replace(',', '.').toDoubleOrNull() ?: 0.0
            val min = num(g[i + 2])
            val sec = num(g[i + 3])
            if (min >= 60.0 || sec >= 60.0) return Double.NaN
            val v = num(g[i + 1]) + min / 60.0 + sec / 3600.0
            return if (g[i] == "-") -v else v
        }

        /** Himmelsrichtungen anwenden (O = Ost); die Reihenfolge Länge/Breite ist dann egal. */
        private fun withDirections(a: Double, da: String, b: Double, db: String): Coordinates {
            fun signed(v: Double, d: String) = if (d == "S" || d == "W") -v else v
            val aIsLat = da == "N" || da == "S"
            val bIsLat = db == "N" || db == "S"
            if (aIsLat == bIsLat) return Coordinates(0.0, 0.0, false)
            return if (aIsLat) build(signed(a, da), signed(b, db)) else build(signed(b, db), signed(a, da))
        }

        private fun build(lat: Double, lon: Double) =
            Coordinates(lat, lon, lat in -90.0..90.0 && lon in -180.0..180.0)
    }
}
