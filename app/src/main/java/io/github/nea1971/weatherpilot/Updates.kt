package io.github.nea1971.weatherpilot

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/** Das Widget selbst. Zeichnet aus dem Zwischenspeicher und sorgt für regelmäßige Abrufe. */
class WeatherWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        WidgetRenderer.updateAll(ctx)
        UpdateScheduler.schedule(ctx, replace = false)
        UpdateScheduler.refreshIfStale(ctx)
        WidgetTicker.start(ctx)
    }

    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, options: Bundle) {
        WidgetRenderer.updateAll(ctx)
    }

    override fun onEnabled(ctx: Context) {
        UpdateScheduler.schedule(ctx, replace = false)
        WidgetTicker.start(ctx)
    }

    override fun onDisabled(ctx: Context) {
        UpdateScheduler.cancel(ctx)
        WidgetTicker.stop(ctx)
    }
}

/** Lädt die Wetterdaten im Hintergrund und aktualisiert das Widget. */
class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val result = refreshWeather()
        // Einmal täglich nach einer neuen App-Version sehen (abschaltbar), Hinweis erscheint im Widget
        if (UpdateChecker.autoCheck(applicationContext)) WidgetRenderer.updateAll(applicationContext)
        return result
    }

    private suspend fun refreshWeather(): Result {
        val ctx = applicationContext
        val s = Settings.load(ctx)
        // Modus "Im Hintergrund": zuerst den Standort aktualisieren, dann das Wetter laden
        val locate = s.locMode == Settings.LOC_BACKGROUND && LocationHelper.hasBackgroundPermission(ctx)
        return try {
            WeatherUpdater.run(ctx, locate, fresh = false)
            WidgetRenderer.updateAll(ctx)
            Result.success()
        } catch (e: CancellationException) {
            throw e // abgebrochen: nichts ändern
        } catch (e: Exception) {
            WeatherCache.setFailed(ctx, true)
            WidgetRenderer.updateAll(ctx)
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }
}

object UpdateScheduler {
    private const val PERIODIC = "weather_periodic"
    private const val NOW = "weather_now"

    /** Regelmäßigen Abruf einplanen. replace = true übernimmt geänderte Intervall-/WLAN-Einstellungen. */
    fun schedule(ctx: Context, replace: Boolean) {
        val s = Settings.load(ctx)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (s.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()
        val req = PeriodicWorkRequestBuilder<UpdateWorker>(s.intervalMin.toLong().coerceAtLeast(15), TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
            PERIODIC,
            if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
            req,
        )
    }

    /** Sofort abrufen (z. B. nach Ortswechsel oder per Knopf). Ignoriert „nur WLAN“. */
    fun runNow(ctx: Context) {
        WeatherCache.setFailed(ctx, false)
        WidgetRenderer.updateAll(ctx)
        val builder = OneTimeWorkRequestBuilder<UpdateWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        val req = builder.build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, req)
    }

    /**
     * Nur abrufen, wenn das Wetter fehlt, zu einem anderen Ort gehört oder deutlich älter als das
     * Intervall ist – und der letzte Versuch mehr als 10 Minuten her ist.
     */
    fun refreshIfStale(ctx: Context) {
        val s = Settings.load(ctx)
        if (!s.hasLocation) return
        val now = System.currentTimeMillis()
        val age = now - WeatherCache.fetchedAt(ctx)
        val sinceAttempt = now - WeatherCache.lastAttempt(ctx)
        val missing = WeatherCache.json(ctx) == null || WeatherCache.place(ctx)?.let { !s.isCurrent(it) } == true
        val stale = age > (s.intervalMin + 15) * 60_000L
        if ((missing || stale) && sinceAttempt > 10 * 60_000L) {
            val req = OneTimeWorkRequestBuilder<UpdateWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(if (s.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, req)
        }
    }

    fun cancel(ctx: Context) {
        WorkManager.getInstance(ctx).cancelUniqueWork(PERIODIC)
        WorkManager.getInstance(ctx).cancelUniqueWork(NOW)
    }
}

/**
 * Zeichnet das Widget neu, wenn sich der nächste Wecker ändert, und alle ~15 Minuten,
 * damit die Restzeit bis zum Wecker herunterzählt. Holt dabei fehlendes oder veraltetes Wetter
 * nach. Weckt das Gerät nicht auf.
 */
class WidgetRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == ACTION_RETRY) {
            UpdateScheduler.runNow(ctx)
            return
        }
        WidgetRenderer.updateAll(ctx)
        UpdateScheduler.refreshIfStale(ctx)
    }

    companion object {
        /** Antippen im Widget: Wetter erneut laden. */
        const val ACTION_RETRY = "io.github.nea1971.weatherpilot.RETRY"
    }
}

object WidgetTicker {
    private const val ACTION_TICK = "io.github.nea1971.weatherpilot.TICK"

    private fun pending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 10,
        Intent(ctx, WidgetRefreshReceiver::class.java).setAction(ACTION_TICK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun start(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.setInexactRepeating(
            AlarmManager.RTC,
            System.currentTimeMillis() + AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            pending(ctx),
        )
    }

    fun stop(ctx: Context) {
        ctx.getSystemService(AlarmManager::class.java)?.cancel(pending(ctx))
    }
}
