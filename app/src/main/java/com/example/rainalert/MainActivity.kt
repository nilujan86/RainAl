package com.example.rainalert

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.work.*
import org.json.JSONObject
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {
    private lateinit var status: TextView
    private lateinit var forecast: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply { text = "☔ Rain Alert\n\nTap Start to get rain alerts for your area."; textSize = 18f; gravity = Gravity.CENTER }
        forecast = TextView(this).apply { textSize = 15f; typeface = Typeface.MONOSPACE; setPadding(0, 32, 0, 0) }
        val start = Button(this).apply { text = "Start rain alerts"; setOnClickListener { begin() } }
        val test = Button(this).apply {
            text = "Check now"
            setOnClickListener {
                saveLocation()
                WorkManager.getInstance(this@MainActivity).enqueue(OneTimeWorkRequestBuilder<RainWorker>().build())
                status.text = "Checking… you'll get a notification if rain is coming."
                refreshForecast()
            }
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48)
            addView(status); addView(start); addView(test); addView(forecast)
        }
        setContentView(ScrollView(this).apply { addView(box) })
        refreshForecast()
    }

    private fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun begin() {
        val perms = mutableListOf(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
        if (perms.any { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }) {
            ActivityCompat.requestPermissions(this, perms.toTypedArray(), 1)
        } else schedule()
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(code, p, r)
        if (hasLocationPermission()) schedule()
        else status.text = "Location permission is needed to alert you for your area."
    }

    private fun schedule() {
        val req = PeriodicWorkRequestBuilder<RainWorker>(30, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("rain", ExistingPeriodicWorkPolicy.UPDATE, req)
        status.text = "✅ Rain alerts are on. Checking every 30 minutes.\nOpen the app now and then to refresh your location."
        refreshForecast()
    }

    @SuppressLint("MissingPermission")
    private fun saveLocation(): Boolean {
        if (!hasLocationPermission()) return false
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val loc: Location = lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time } ?: return false
        getSharedPreferences("rain", MODE_PRIVATE).edit()
            .putFloat("lat", loc.latitude.toFloat()).putFloat("lon", loc.longitude.toFloat()).apply()
        return true
    }

    private fun refreshForecast() {
        if (!hasLocationPermission()) { forecast.text = "Tap Start rain alerts and allow Location to see the forecast."; return }
        if (saveLocation()) { loadForecast(); return }
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val provider = when {
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> null
        }
        if (provider == null) { forecast.text = "Turn on Location in your phone settings, then reopen the app."; return }
        forecast.text = "Getting your location…"
        @SuppressLint("MissingPermission")
        fun ask() = LocationManagerCompat.getCurrentLocation(lm, provider, null as android.os.CancellationSignal?, ContextCompat.getMainExecutor(this)) { loc: Location? ->
            if (loc != null) {
                getSharedPreferences("rain", MODE_PRIVATE).edit()
                    .putFloat("lat", loc.latitude.toFloat()).putFloat("lon", loc.longitude.toFloat()).apply()
                loadForecast()
            } else forecast.text = "Couldn't get your location. Go outside or near a window, then reopen the app."
        }
        ask()
    }

    private fun icon(code: Int) = when (code) {
        0 -> "☀️"; 1, 2 -> "🌤️"; 3 -> "☁️"; 45, 48 -> "🌫️"
        in 51..57 -> "🌦️"; in 61..67, in 80..82 -> "🌧️"
        in 71..77, 85, 86 -> "❄️"; in 95..99 -> "⛈️"; else -> "🌡️"
    }

    private fun loadForecast() {
        val p = getSharedPreferences("rain", MODE_PRIVATE)
        if (!p.contains("lat")) { forecast.text = "Location not found yet."; return }
        val lat = p.getFloat("lat", 0f); val lon = p.getFloat("lon", 0f)
        forecast.text = "Loading 14-day forecast…"
        Thread {
            val text = try {
                val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,precipitation_sum" +
                    "&forecast_days=14&timezone=auto"
                val d = JSONObject(URL(url).readText()).getJSONObject("daily")
                val days = d.getJSONArray("time"); val code = d.getJSONArray("weather_code")
                val hi = d.getJSONArray("temperature_2m_max"); val lo = d.getJSONArray("temperature_2m_min")
                val pr = d.getJSONArray("precipitation_probability_max"); val mm = d.getJSONArray("precipitation_sum")
                val inF = SimpleDateFormat("yyyy-MM-dd", Locale.US); val outF = SimpleDateFormat("EEE d MMM", Locale.getDefault())
                val sb = StringBuilder("📅 14-day forecast\n\n")
                for (i in 0 until days.length()) {
                    val date = outF.format(inF.parse(days.getString(i))!!)
                    sb.append("%-10s %s %2.0f°/%2.0f°  ☔%3d%% %.1fmm\n".format(
                        date, icon(code.optInt(i)), hi.optDouble(i), lo.optDouble(i), pr.optInt(i), mm.optDouble(i)))
                }
                sb.toString()
            } catch (e: Exception) { "Couldn't load the forecast. Check your internet connection." }
            runOnUiThread { forecast.text = text }
        }.start()
    }
}
