package io.github.nea1971.weatherpilot

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale

/**
 * Der einzige Weg, auf dem Ort und Wetter aktualisiert werden (Hintergrund und App).
 * Es läuft immer nur eine Aktualisierung. Gespeichert wird erst ganz am Ende und in einem Schritt:
 * Bei einem Fehler oder Abbruch bleiben der alte Ort und das alte Wetter unverändert stehen.
 */
object WeatherUpdater {
    private val mutex = Mutex()

    /**
     * [locate] = zuerst den Standort bestimmen, [fresh] = dabei keinen bekannten Standort verwenden.
     * Wirft eine Ausnahme, wenn das Wetter nicht geladen werden konnte.
     */
    suspend fun run(ctx: Context, locate: Boolean, fresh: Boolean) = mutex.withLock {
        val start = Settings.load(ctx)
        var place = start.currentAsRecent()
        if (locate) {
            val loc = LocationHelper.locate(ctx, fresh)
            if (loc != null && (!start.hasLocation || LocationHelper.isFar(start, loc))) {
                place = RecentPlace(
                    name = LocationHelper.coordinateName(loc.latitude, loc.longitude),
                    detail = "",
                    lat = loc.latitude,
                    lon = loc.longitude,
                    timezone = "", // kommt aus den Wetterdaten (timezone=auto)
                )
            }
        }
        if (place.lat.isNaN() || place.lon.isNaN()) return@withLock

        WeatherCache.markAttempt(ctx)
        // Wetter und – falls bisher nur Koordinaten dastehen – der Ortsname gleichzeitig
        val (json, name) = coroutineScope {
            val name = async(Dispatchers.IO) {
                if (!place.nameMissing) null
                else runCatching {
                    LocationHelper.reverse(place.lat, place.lon, Locale.getDefault().language)
                }.getOrNull()
            }
            val json = async(Dispatchers.IO) { OpenMeteo.fetchForecast(place.lat, place.lon) }
            json.await() to name.await()
        }
        if (name != null) place = place.copy(name = name.first, detail = name.second)

        // Wurde inzwischen von Hand ein anderer Ort gewählt, ist dieses Ergebnis überholt
        val now = Settings.load(ctx)
        val samePlace = now.lat.compareTo(start.lat) == 0 && now.lon.compareTo(start.lon) == 0
        if (!samePlace || (locate && now.locMode == Settings.LOC_OFF)) return@withLock

        WeatherCache.commit(ctx, json, place, now.recent)
    }
}
