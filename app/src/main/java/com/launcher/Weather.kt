package com.launcher

import android.Manifest
import android.app.AlertDialog
import android.graphics.Color
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.widget.EditText
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The column beside the clock: area, temperature, chance of rain.
 * Engine ported from the Taqs app (Open-Meteo + device location), with an
 * IP-based fallback for TVs that have no location provider. UI thread only,
 * apart from the fetch thread.
 */
internal class Weather(private val activity: LauncherActivity) {

    private class Place(val lat: Double, val lon: Double, val name: String)
    private class Report(val day: String, val area: String, val temp: Int, val rain: Int)

    private var report: Report? = load()
    private var running = false
    private var busy = false
    private var again = false
    private var fetched = false
    private var quickTries = 0
    private var cancelLocating: (() -> Unit)? = null

    private val tick = Runnable { refresh() }

    fun start() {
        running = true
        activity.weatherView.isFocusable = true
        activity.weatherView.setOnClickListener { choosePlace() }
        activity.weatherView.setOnFocusChangeListener { view, focused ->
            view.setBackgroundColor(if (focused) 0x55FFFFFF else Color.TRANSPARENT)
        }
        render()
        askPermissionOnce()
        refresh()
    }

    fun stop() {
        running = false
        activity.uiHandler.removeCallbacks(tick)
        cancelLocating?.invoke()
    }

    /** Manual area, for devices whose own or IP-based location is wrong. */
    private fun choosePlace() {
        val input = EditText(activity)
        input.setSingleLine()
        input.hint = "اسم المنطقة أو 30.05,31.23"
        input.setText(activity.prefs.getString(KEY_QUERY, ""))
        AlertDialog.Builder(activity)
            .setTitle("منطقة الطقس")
            .setView(input)
            .setPositiveButton("حفظ") { _, _ -> setPlace(input.text.toString().trim()) }
            .setNeutralButton("تلقائي") { _, _ -> setPlace("") }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun setPlace(query: String) {
        activity.prefs.edit().putString(KEY_QUERY, query).remove(KEY_DAY).apply()
        report = null
        refresh()
    }

    @Suppress("DEPRECATION")
    private fun byQuery(query: String): Place {
        val parts = query.split(',', '،').map { it.trim().toDoubleOrNull() }
        if (parts.size == 2) {
            val lat = parts[0]
            val lon = parts[1]
            if (lat != null && lon != null) {
                val location = Location("manual")
                location.latitude = lat
                location.longitude = lon
                return named(location)
            }
        }
        val found = try {
            Geocoder(activity, Locale.getDefault()).getFromLocationName(query, 1)?.firstOrNull()
        } catch (_: Exception) {
            null
        }
        if (found != null) return Place(found.latitude, found.longitude, query)
        val first = get(
            "https://geocoding-api.open-meteo.com/v1/search?count=1&language=ar&name=" +
                URLEncoder.encode(query, "UTF-8")
        ).getJSONArray("results").getJSONObject(0)
        return Place(first.getDouble("latitude"), first.getDouble("longitude"), first.getString("name"))
    }

    fun refresh() {
        if (!running) return
        activity.uiHandler.removeCallbacks(tick)
        render()
        if (busy) {
            again = true
            return
        }
        busy = true
        val query = activity.prefs.getString(KEY_QUERY, "").orEmpty()
        if (query.isEmpty()) locate { load(query, it) } else load(query, null)
    }

    private fun load(query: String, location: Location?) {
        Thread {
            val fresh = try {
                fetch(
                    when {
                        query.isNotEmpty() -> byQuery(query)
                        location != null -> named(location)
                        else -> byIp()
                    }
                )
            } catch (_: Exception) {
                null
            }
            activity.uiHandler.post {
                busy = false
                if (activity.destroyed) return@post
                // A result for the previous area is dropped; `again` fetches the new one.
                if (fresh != null && query == activity.prefs.getString(KEY_QUERY, "").orEmpty()) {
                    fetched = true
                    report = fresh
                    save(fresh)
                    render()
                }
                if (running) {
                    activity.uiHandler.removeCallbacks(tick)
                    // Right after a cold start the network may not be up yet: retry fast.
                    val delay = when {
                        again -> 0L
                        fresh != null -> REFRESH_MS
                        !fetched && quickTries++ < QUICK_TRIES -> QUICK_RETRY_MS
                        else -> RETRY_MS
                    }
                    again = false
                    activity.uiHandler.postDelayed(tick, delay)
                }
            }
        }.start()
    }

    private fun allowed() = activity.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

    private fun askPermissionOnce() {
        val fine = activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (fine || activity.prefs.getBoolean(KEY_ASKED, false)) return
        activity.prefs.edit().putBoolean(KEY_ASKED, true).apply()
        activity.requestPermissions(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            REQUEST
        )
    }

    /** Same as Taqs: GPS and network together, keeping the most accurate fix. */
    @Suppress("MissingPermission")
    private fun locate(done: (Location?) -> Unit) {
        val manager = activity.getSystemService(LocationManager::class.java)
        if (!allowed() || manager == null) {
            done(null)
            return
        }
        var best: Location? = null
        var finished = false
        lateinit var listener: LocationListener
        lateinit var timeout: Runnable
        fun close() {
            finished = true
            cancelLocating = null
            activity.uiHandler.removeCallbacks(timeout)
            manager.removeUpdates(listener)
        }
        listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (finished) return
                val current = best
                if (current == null || location.accuracy < current.accuracy) best = location
                if (location.accuracy <= GOOD_METERS) {
                    close()
                    done(best)
                }
            }
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        val providers = manager.getProviders(true).filter { it != LocationManager.PASSIVE_PROVIDER }
        timeout = Runnable {
            if (!finished) {
                if (best == null) {
                    for (provider in providers) {
                        try {
                            manager.getLastKnownLocation(provider)?.let { best = it }
                        } catch (_: SecurityException) {
                        }
                    }
                }
                close()
                done(best)
            }
        }
        cancelLocating = {
            close()
            busy = false
        }
        for (provider in providers) {
            try {
                manager.requestLocationUpdates(provider, 500L, 0f, listener)
            } catch (_: Exception) {
            }
        }
        activity.uiHandler.postDelayed(timeout, if (providers.isEmpty()) 0L else LOCATE_MS)
    }

    @Suppress("DEPRECATION")
    private fun named(location: Location): Place {
        val name = try {
            Geocoder(activity, Locale("ar"))
                .getFromLocation(location.latitude, location.longitude, 1)
                ?.firstOrNull()
                ?.let { listOfNotNull(it.subLocality, it.locality ?: it.adminArea).joinToString("، ") }
        } catch (_: Exception) {
            null
        }
        return Place(location.latitude, location.longitude, name.orEmpty().ifEmpty { "موقعي الحالي" })
    }

    private fun byIp(): Place {
        val json = get("https://ipwho.is/")
        return Place(json.getDouble("latitude"), json.getDouble("longitude"), json.optString("city"))
    }

    private fun fetch(place: Place): Report {
        val json = get(
            "https://api.open-meteo.com/v1/forecast?latitude=${place.lat}&longitude=${place.lon}" +
                "&current=temperature_2m&daily=precipitation_probability_max&timezone=auto&forecast_days=1"
        )
        return Report(
            today(),
            place.name,
            json.getJSONObject("current").getDouble("temperature_2m").roundToInt(),
            json.getJSONObject("daily").getJSONArray("precipitation_probability_max").getInt(0)
        )
    }

    private fun get(url: String): JSONObject {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    private fun today() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun render() {
        val text = SpannableStringBuilder()
        // Yesterday's numbers are worse than none.
        report?.takeIf { it.day == today() }?.let {
            if (it.area.isNotEmpty()) text.append(it.area.take(MAX_AREA)).append('\n')
            val start = text.length
            text.append("${it.temp}°")
            text.setSpan(RelativeSizeSpan(1.6f), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.append("\n☂ ${it.rain}%")
        }
        if (text.isEmpty()) text.append("📍")
        activity.weatherView.setText(text, TextView.BufferType.SPANNABLE)
    }

    private fun load(): Report? {
        val p = activity.prefs
        val day = p.getString(KEY_DAY, null) ?: return null
        return Report(day, p.getString(KEY_AREA, "").orEmpty(), p.getInt(KEY_TEMP, 0), p.getInt(KEY_RAIN, 0))
    }

    private fun save(r: Report) {
        activity.prefs.edit()
            .putString(KEY_DAY, r.day)
            .putString(KEY_AREA, r.area)
            .putInt(KEY_TEMP, r.temp)
            .putInt(KEY_RAIN, r.rain)
            .apply()
    }

    companion object {
        const val REQUEST = 43
        private const val REFRESH_MS = 10 * 60_000L
        private const val RETRY_MS = 60_000L
        private const val QUICK_RETRY_MS = 5_000L
        private const val QUICK_TRIES = 12
        private const val TIMEOUT_MS = 10_000
        private const val MAX_AREA = 40
        private const val LOCATE_MS = 12_000L
        private const val GOOD_METERS = 30f
        private const val KEY_QUERY = "wx_query"
        private const val KEY_ASKED = "wx_asked_fine"
        private const val KEY_DAY = "wx_day"
        private const val KEY_AREA = "wx_area"
        private const val KEY_TEMP = "wx_temp"
        private const val KEY_RAIN = "wx_rain"
    }
}
