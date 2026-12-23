package io.github.nea1971.weatherpilot

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume

/** Ungefährer Standort (WLAN/Mobilfunk) und Ortsname über OpenStreetMap (Nominatim). */
object LocationHelper {

    /** Ab dieser Entfernung (Meter) wird der Ort gewechselt und der Ortsname neu abgefragt. */
    private const val MIN_DISTANCE_M = 3000f

    /** So alt darf ein bereits bekannter Standort höchstens sein. */
    private const val KNOWN_MAX_AGE_MS = 10 * 60_000L

    fun hasLocationPermission(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun hasBackgroundPermission(ctx: Context): Boolean =
        hasLocationPermission(ctx) &&
            ctx.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    /**
     * Ungefährer Standort. Ohne [fresh] reicht ein bekannter, der höchstens 10 Minuten alt ist;
     * sonst wird neu gesucht (höchstens 10 bzw. 20 Sekunden), ersatzweise gilt der letzte bekannte.
     */
    suspend fun locate(ctx: Context, fresh: Boolean): Location? {
        if (!hasLocationPermission(ctx)) return null
        val known = lastKnownLocation(ctx)
        if (!fresh && known != null) {
            val ageMs = (SystemClock.elapsedRealtimeNanos() - known.elapsedRealtimeNanos) / 1_000_000L
            if (ageMs in 0..KNOWN_MAX_AGE_MS) return known
        }
        return currentLocation(ctx, if (fresh) 20_000L else 10_000L) ?: known
    }

    /** Liegt [loc] mehr als 3 km vom eingestellten Ort entfernt? */
    fun isFar(s: Settings, loc: Location): Boolean {
        val d = FloatArray(1)
        Location.distanceBetween(s.lat, s.lon, loc.latitude, loc.longitude, d)
        return d[0] >= MIN_DISTANCE_M
    }

    /** Ersatzname, solange kein Ortsname bekannt ist. */
    fun coordinateName(lat: Double, lon: Double): String =
        String.format(Locale.getDefault(), "%.3f, %.3f", lat, lon)

    private fun provider(lm: LocationManager): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            lm.hasProvider(LocationManager.FUSED_PROVIDER) &&
            lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)
        ) return LocationManager.FUSED_PROVIDER
        if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) return LocationManager.NETWORK_PROVIDER
        if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) return LocationManager.GPS_PROVIDER
        return null
    }

    /** Frischer Standort, höchstens [timeoutMs] warten. Erst ab Android 11, sonst null. */
    @SuppressLint("MissingPermission")
    private suspend fun currentLocation(ctx: Context, timeoutMs: Long): Location? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        val prov = provider(lm) ?: return null
        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<Location?> { cont ->
                val cancel = CancellationSignal()
                cont.invokeOnCancellation { cancel.cancel() }
                try {
                    lm.getCurrentLocation(prov, cancel, ctx.mainExecutor) { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                } catch (e: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun lastKnownLocation(ctx: Context): Location? {
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        return runCatching {
            lm.getProviders(true)
                .mapNotNull { lm.getLastKnownLocation(it) }
                .maxByOrNull { it.elapsedRealtimeNanos }
        }.getOrNull()
    }

    /** Ortsname (Stadt/Gemeinde) und Zusatz (Region, Land) über Nominatim. Nicht im Haupt-Thread. */
    fun reverse(lat: Double, lon: Double, lang: String): Pair<String, String>? {
        val url = String.format(
            Locale.US,
            "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=%.4f&lon=%.4f&zoom=10&accept-language=%s",
            lat, lon, lang,
        )
        val con = URL(url).openConnection() as HttpURLConnection
        try {
            con.connectTimeout = 10_000
            con.readTimeout = 10_000
            con.setRequestProperty(
                "User-Agent",
                "WeatherPilot/${BuildConfig.VERSION_NAME} (+https://github.com/NEA1971/WeatherPilot)",
            )
            if (con.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${con.responseCode}")
            val json = JSONObject(con.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
            val a = json.optJSONObject("address") ?: return null
            val name = listOf("city", "town", "village", "municipality", "county")
                .map { a.optString(it, "") }
                .firstOrNull { it.isNotBlank() }
                ?: json.optString("name", "").ifBlank { return null }
            val detail = listOf(a.optString("state", ""), a.optString("country", ""))
                .filter { it.isNotBlank() && it != name }
                .joinToString(", ")
            return name to detail
        } finally {
            con.disconnect()
        }
    }
}
