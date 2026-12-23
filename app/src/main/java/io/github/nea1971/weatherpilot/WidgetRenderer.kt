package io.github.nea1971.weatherpilot

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.net.Uri
import android.provider.AlarmClock
import android.text.SpannableString
import android.text.Spanned
import android.text.format.DateFormat
import android.text.style.RelativeSizeSpan
import android.content.res.Configuration
import android.os.Build
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/** Baut die Widget-Ansicht aus Einstellungen und zwischengespeicherten Wetterdaten. */
object WidgetRenderer {

    private val SLOT_ICON = intArrayOf(R.id.s0_icon, R.id.s1_icon, R.id.s2_icon, R.id.s3_icon)
    private val SLOT_LABEL = intArrayOf(R.id.s0_label, R.id.s1_label, R.id.s2_label, R.id.s3_label)
    private val SLOT_VALUE = intArrayOf(R.id.s0_value, R.id.s1_value, R.id.s2_value, R.id.s3_value)

    private val H_ICON = intArrayOf(
        R.id.h0_icon, R.id.h1_icon, R.id.h2_icon, R.id.h3_icon,
        R.id.h4_icon, R.id.h5_icon, R.id.h6_icon, R.id.h7_icon,
    )
    private val H_TIME = intArrayOf(
        R.id.h0_time, R.id.h1_time, R.id.h2_time, R.id.h3_time,
        R.id.h4_time, R.id.h5_time, R.id.h6_time, R.id.h7_time,
    )
    private val H_TEMP = intArrayOf(
        R.id.h0_temp, R.id.h1_temp, R.id.h2_temp, R.id.h3_temp,
        R.id.h4_temp, R.id.h5_temp, R.id.h6_temp, R.id.h7_temp,
    )

    private val H_BOX = intArrayOf(
        R.id.h0_box, R.id.h1_box, R.id.h2_box, R.id.h3_box,
        R.id.h4_box, R.id.h5_box, R.id.h6_box, R.id.h7_box,
    )

    private val D_ICON = intArrayOf(R.id.d0_icon, R.id.d1_icon, R.id.d2_icon, R.id.d3_icon)
    private val D_LABEL = intArrayOf(R.id.d0_label, R.id.d1_label, R.id.d2_label, R.id.d3_label)
    private val D_TEMP = intArrayOf(R.id.d0_temp, R.id.d1_temp, R.id.d2_temp, R.id.d3_temp)

    fun updateAll(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val ids = mgr.getAppWidgetIds(ComponentName(ctx, WeatherWidgetProvider::class.java))
        if (ids.isEmpty()) return
        for (id in ids) {
            val (w, h) = sizeDp(ctx, mgr, id)
            mgr.updateAppWidget(id, build(ctx, w, h))
        }
    }

    /** Tatsächliche Größe des Widgets in dp, wie sie der Launcher meldet (0 = unbekannt). */
    private fun sizeDp(ctx: Context, mgr: AppWidgetManager, id: Int): Pair<Float, Float> {
        val o = mgr.getAppWidgetOptions(id) ?: return 0f to 0f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            val sizes = o.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
            val first = sizes?.firstOrNull()
            if (first != null && first.width > 0f && first.height > 0f) return first.width to first.height
        }
        val minW = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val maxW = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        val minH = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        val maxH = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        val landscape = ctx.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        return if (landscape) maxW.toFloat() to minH.toFloat() else minW.toFloat() to maxH.toFloat()
    }

    /** Anzahl der Zeitpunkte in der Stundenleiste (inkl. "Jetzt") je nach Breite. */
    private fun hourCount(w: Float): Int = when {
        w <= 0f || w >= 300f -> 8
        w >= 230f -> 6
        else -> 4
    }

    /** Bereiche von unten nach oben ausblenden, wenn das Widget niedriger ist. */
    private fun applyHeight(v: RemoteViews, h: Float) {
        val known = h > 0f
        val slots = !known || h >= 200f
        val hourly = !known || h >= 260f
        val daily = !known || h >= 325f
        val footer = !known || h >= 340f
        fun vis(b: Boolean) = if (b) View.VISIBLE else View.GONE
        v.setViewVisibility(R.id.div_slots, vis(slots))
        v.setViewVisibility(R.id.row_slots, vis(slots))
        v.setViewVisibility(R.id.div_hourly, vis(hourly))
        v.setViewVisibility(R.id.row_hourly, vis(hourly))
        v.setViewVisibility(R.id.div_daily, vis(daily))
        v.setViewVisibility(R.id.row_daily, vis(daily))
        v.setViewVisibility(R.id.footer, vis(footer))
    }

    fun build(ctx: Context, widthDp: Float = 0f, heightDp: Float = 0f): RemoteViews {
        val s = Settings.load(ctx)
        val v = RemoteViews(ctx.packageName, R.layout.widget_weather)

        // Hintergrund-Transparenz
        val alpha = ((100 - s.transparency.coerceIn(0, 100)) * 255 / 100)
        v.setInt(R.id.bg, "setImageAlpha", alpha)

        val settingsIntent = PendingIntent.getActivity(
            ctx, 1,
            Intent(ctx, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        v.setOnClickPendingIntent(R.id.settings, settingsIntent)

        if (!s.hasLocation) {
            showMessage(v, ctx.getString(R.string.widget_no_location))
            v.setOnClickPendingIntent(R.id.root, settingsIntent)
            return v
        }

        val retry = PendingIntent.getBroadcast(
            ctx, 5,
            Intent(ctx, WidgetRefreshReceiver::class.java).setAction(WidgetRefreshReceiver.ACTION_RETRY),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val failed = WeatherCache.failed(ctx)
        val w = WeatherCache.load(ctx)
        if (w == null) {
            showMessage(v, ctx.getString(if (failed) R.string.widget_failed else R.string.widget_loading, s.placeLabel))
            v.setOnClickPendingIntent(R.id.root, retry)
            return v
        }
        // Angezeigt wird immer der Ort, zu dem das Wetter gehört (ein neuer Ort erst mit seinem Wetter)
        val shown = WeatherCache.place(ctx) ?: s.currentAsRecent()

        v.setViewVisibility(R.id.msg, View.GONE)
        v.setViewVisibility(R.id.content, View.VISIBLE)
        applyHeight(v, heightDp)

        // Antippen öffnet yr.no für den Ort
        val url = String.format(Locale.US, "https://www.yr.no/en/forecast/daily-table/%.3f,%.3f", shown.lat, shown.lon)
        val browser = PendingIntent.getActivity(
            ctx, 2,
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        v.setOnClickPendingIntent(R.id.root, browser)

        val c = w.current
        val today = w.daily.firstOrNull()

        // Zeile 1: Temperatur, Symbol, Zustand
        v.setTextViewText(R.id.temp, withSmallUnit(Fmt.temp(c.temp, s), Fmt.tempUnitLabel(s).removePrefix("°"), 0.45f))
        v.setImageViewResource(R.id.cond_icon, Fmt.icon(c.code, c.isDay))
        v.setTextViewText(R.id.cond, ctx.getString(Fmt.text(c.code)))

        // Zeile 2: gefühlt, Min/Max
        v.setTextViewText(R.id.feels, ctx.getString(R.string.feels_like, Fmt.temp(c.feels, s)))
        v.setTextViewText(
            R.id.minmax,
            ctx.getString(
                R.string.min_max,
                Fmt.temp(today?.tMin ?: Double.NaN, s),
                Fmt.temp(today?.tMax ?: Double.NaN, s),
            ),
        )

        // Zeile 3: Uhr (Ortszeit), Datum, Ort
        val tz = shown.timezone.ifBlank { w.timezone }
        if (tz.isNotBlank()) {
            v.setString(R.id.clock, "setTimeZone", tz)
            v.setString(R.id.date, "setTimeZone", tz)
        }
        val clockFormat = if (s.use24h) "HH:mm" else "h:mm"
        v.setCharSequence(R.id.clock, "setFormat24Hour", clockFormat)
        v.setCharSequence(R.id.clock, "setFormat12Hour", clockFormat)
        val dateFormat = ctx.getString(R.string.date_format)
        v.setCharSequence(R.id.date, "setFormat24Hour", dateFormat)
        v.setCharSequence(R.id.date, "setFormat12Hour", dateFormat)
        v.setTextViewText(R.id.place, shown.label)

        // Antippen der Uhr öffnet die Uhr-App (Wecker)
        val clockApp = PendingIntent.getActivity(
            ctx, 3,
            clockIntent(ctx).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        v.setOnClickPendingIntent(R.id.clock_box, clockApp)

        // Nächster Wecker: Restzeit in Stunden
        val alarmText = nextAlarmText(ctx)
        if (alarmText == null) {
            v.setViewVisibility(R.id.alarm_box, View.GONE)
        } else {
            v.setViewVisibility(R.id.alarm_box, View.VISIBLE)
            v.setTextViewText(R.id.alarm_text, alarmText)
        }

        // Zeile 4: vier Werte und Windkompass
        s.slots.forEachIndexed { i, p ->
            if (i > 3) return@forEachIndexed
            val (value, unit) = Fmt.param(p, w, s)
            v.setImageViewResource(SLOT_ICON[i], p.iconRes)
            v.setTextViewText(SLOT_LABEL[i], ctx.getString(p.shortRes))
            v.setTextViewText(SLOT_VALUE[i], if (unit.isBlank()) value else withSmallUnit(value, " $unit", 0.65f))
        }
        v.setImageViewBitmap(
            R.id.compass,
            compass(ctx, c.windDir, Fmt.windValue(c.windSpeed, s), Fmt.windUnitLabel(s)),
        )

        // Zeile 5: Stundenleiste
        val count = hourCount(widthDp)
        val hours = pickHours(w, s, tz).take(count - 1)
        for (i in 0 until 8) {
            v.setViewVisibility(H_BOX[i], if (i < count) View.VISIBLE else View.GONE)
            if (i >= count) continue
            if (i == 0) {
                v.setImageViewResource(H_ICON[0], Fmt.icon(c.code, c.isDay))
                v.setTextViewText(H_TIME[0], ctx.getString(R.string.now))
                v.setTextViewText(H_TEMP[0], Fmt.temp(c.temp, s))
                continue
            }
            val h = hours.getOrNull(i - 1)
            if (h == null) {
                v.setViewVisibility(H_ICON[i], View.INVISIBLE)
                v.setTextViewText(H_TIME[i], "")
                v.setTextViewText(H_TEMP[i], "")
            } else {
                v.setViewVisibility(H_ICON[i], View.VISIBLE)
                v.setImageViewResource(H_ICON[i], Fmt.icon(h.code, h.isDay))
                v.setTextViewText(H_TIME[i], Fmt.hourLabel(h.time, s))
                v.setTextViewText(H_TEMP[i], Fmt.temp(h.temp, s))
            }
        }

        // Zeile 6: Tagesvorschau (heute + 3 Tage)
        val todayDate = localNow(tz).toLocalDate()
        val days = w.daily.filter { !it.date.isBefore(todayDate) }.take(4)
        for (i in 0 until 4) {
            val d = days.getOrNull(i)
            if (d == null) {
                v.setViewVisibility(D_ICON[i], View.INVISIBLE)
                v.setTextViewText(D_LABEL[i], "")
                v.setTextViewText(D_TEMP[i], "")
                continue
            }
            v.setViewVisibility(D_ICON[i], View.VISIBLE)
            v.setImageViewResource(D_ICON[i], Fmt.icon(d.code, true))
            val label = if (d.date == todayDate) ctx.getString(R.string.today)
            else d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).removeSuffix(".")
            v.setTextViewText(D_LABEL[i], label)
            v.setTextViewText(D_TEMP[i], "${Fmt.temp(d.tMin, s)} | ${Fmt.temp(d.tMax, s)}")
        }

        // Fußzeile: Stand der Daten
        val fetched = WeatherCache.fetchedAt(ctx)
        val stamp = if (fetched > 0) DateFormat.getTimeFormat(ctx).format(Date(fetched)) else "--"
        val pendingPlace = !s.isCurrent(shown)
        v.setTextViewText(
            R.id.updated,
            when {
                failed -> ctx.getString(R.string.updated_failed, stamp)
                pendingPlace -> ctx.getString(R.string.widget_loading, s.locName)
                else -> ctx.getString(R.string.updated_at, stamp)
            },
        )
        v.setOnClickPendingIntent(R.id.updated, if (failed || pendingPlace) retry else browser)

        // Hinweis auf eine neue App-Version, Antippen öffnet den Update-Dialog
        val upd = UpdateChecker.available(ctx)
        if (upd == null) {
            v.setViewVisibility(R.id.update_hint, View.GONE)
        } else {
            v.setViewVisibility(R.id.update_hint, View.VISIBLE)
            v.setTextViewText(R.id.update_hint, ctx.getString(R.string.upd_hint, upd.version))
            v.setOnClickPendingIntent(
                R.id.update_hint,
                PendingIntent.getActivity(
                    ctx, 4,
                    Intent(ctx, SettingsActivity::class.java)
                        .setAction(UpdateChecker.ACTION_SHOW)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        }

        return v
    }

    /** "<1h", "7h" oder "24h+" – oder null, wenn kein Wecker gestellt ist. */
    private fun nextAlarmText(ctx: Context): String? {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return null
        val next = am.nextAlarmClock ?: return null
        // Nur Wecker der Uhr-App – Kalender-Erinnerungen u. ä. melden sich ebenfalls als "Wecker"
        val creator = next.showIntent?.creatorPackage
        if (creator != null && creator !in clockPackages(ctx)) return null
        val diff = next.triggerTime - System.currentTimeMillis()
        if (diff < 0) return null
        val hours = (diff / 3_600_000L).toInt()
        return when {
            hours < 1 -> ctx.getString(R.string.alarm_less_1h)
            hours >= 24 -> ctx.getString(R.string.alarm_over_24h)
            else -> ctx.getString(R.string.alarm_hours, hours)
        }
    }

    /** Bekannte Uhr-Apps (Paketnamen), zusätzlich zu allen, die "Wecker anzeigen" verstehen. */
    private val KNOWN_CLOCKS = listOf(
        "com.android.deskclock",           // AOSP, Xiaomi/HyperOS
        "com.google.android.deskclock",    // Google Uhr
        "com.sec.android.app.clockpackage", // Samsung
        "com.oneplus.deskclock",
        "com.coloros.alarmclock",
    )

    private fun clockPackages(ctx: Context): Set<String> {
        val pm = ctx.packageManager
        val viaIntent = runCatching {
            pm.queryIntentActivities(Intent(AlarmClock.ACTION_SHOW_ALARMS), 0)
                .map { it.activityInfo.packageName }
        }.getOrDefault(emptyList())
        val installed = KNOWN_CLOCKS.filter { pkg ->
            runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
        }
        return (viaIntent + installed).toSet()
    }

    /** "Wecker anzeigen" der Uhr-App, ersatzweise die Uhr-App direkt über ihren Paketnamen. */
    private fun clockIntent(ctx: Context): Intent {
        val pm = ctx.packageManager
        val show = Intent(AlarmClock.ACTION_SHOW_ALARMS)
        if (show.resolveActivity(pm) != null) return show
        for (pkg in KNOWN_CLOCKS) {
            pm.getLaunchIntentForPackage(pkg)?.let { return it }
        }
        return show
    }

    private fun showMessage(v: RemoteViews, text: String) {
        v.setViewVisibility(R.id.content, View.GONE)
        v.setViewVisibility(R.id.msg, View.VISIBLE)
        v.setTextViewText(R.id.msg, text)
    }

    private fun localNow(tz: String): LocalDateTime {
        val zone = runCatching { ZoneId.of(tz) }.getOrDefault(ZoneId.systemDefault())
        return LocalDateTime.now(zone)
    }

    /** Die nächsten 7 Zeitpunkte nach der aktuellen Stunde im gewählten Abstand. */
    private fun pickHours(w: Weather, s: Settings, tz: String): List<Hour> {
        val now = localNow(tz)
        val step = if (s.hourlyStep == 3) 3 else 1
        return w.hourly
            .filter { it.time.isAfter(now) && it.time.hour % step == 0 }
            .take(7)
    }

    private fun withSmallUnit(value: String, unit: String, scale: Float): CharSequence {
        val sp = SpannableString(value + unit)
        sp.setSpan(RelativeSizeSpan(scale), value.length, sp.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return sp
    }

    /** Zeichnet den Windkompass: Ring, Himmelsrichtungen, roter Pfeil (Herkunft des Windes), Geschwindigkeit. */
    private fun compass(ctx: Context, dir: Double, speed: String, unit: String): Bitmap {
        val size = 200
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val cx = size / 2f
        val cy = size / 2f
        val r = size * 0.42f

        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = size * 0.035f
            color = Color.argb(200, 200, 200, 200)
        }
        cv.drawCircle(cx, cy, r, ring)

        val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = size * 0.012f
            color = Color.argb(160, 255, 255, 255)
        }
        for (deg in 0 until 360 step 30) {
            val a = Math.toRadians(deg.toDouble())
            val x1 = cx + (r * 0.80f) * sin(a).toFloat()
            val y1 = cy - (r * 0.80f) * cos(a).toFloat()
            val x2 = cx + (r * 0.88f) * sin(a).toFloat()
            val y2 = cy - (r * 0.88f) * cos(a).toFloat()
            if (deg % 90 != 0) cv.drawLine(x1, y1, x2, y2, tick)
        }

        val letters = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(220, 255, 255, 255)
            textSize = size * 0.11f
            textAlign = Paint.Align.CENTER
        }
        val lr = r * 0.72f
        val dy = letters.textSize * 0.35f
        cv.drawText(ctx.getString(R.string.dir_n), cx, cy - lr + dy, letters)
        cv.drawText(ctx.getString(R.string.dir_s), cx, cy + lr + dy, letters)
        cv.drawText(ctx.getString(R.string.dir_e), cx + lr, cy + dy, letters)
        cv.drawText(ctx.getString(R.string.dir_w), cx - lr, cy + dy, letters)

        if (!dir.isNaN()) {
            val a = Math.toRadians(dir)
            val tipR = r * 1.02f
            val half = Math.toRadians(11.0)
            // Pfeil zeigt zur Mitte: Spitze innen, Basis außen
            val arrow = Path().apply {
                moveTo(cx + (r * 0.66f) * sin(a).toFloat(), cy - (r * 0.66f) * cos(a).toFloat())
                lineTo(cx + tipR * sin(a - half).toFloat(), cy - tipR * cos(a - half).toFloat())
                lineTo(cx + tipR * sin(a + half).toFloat(), cy - tipR * cos(a + half).toFloat())
                close()
            }
            val red = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(230, 40, 30) }
            cv.drawPath(arrow, red)
        }

        val big = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = size * 0.24f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        cv.drawText(speed, cx, cy + size * 0.02f, big)
        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(230, 255, 255, 255)
            textSize = size * 0.11f
            textAlign = Paint.Align.CENTER
        }
        cv.drawText(unit, cx, cy + size * 0.15f, small)
        return bmp
    }
}
