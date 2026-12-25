package com.example.rainalert

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Typeface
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
import androidx.work.*
import org.json.JSONObject
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

// Fixed location: Thumpalai, Point Pedro (Jaffna, Sri Lanka). Change these to move the app.
object Place {
    const val NAME = "Thumpalai, Point Pedro"
    const val LAT = 9.81
    const val LON = 80.21
}

class MainActivity : AppCompatActivity() {
    private lateinit var status: TextView
    private lateinit var forecast: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply { text = "☔ Rain Alert\n📍 ${Place.NAME}\n\nTap Start to get rain alerts."; textSize = 18f; gravity = Gravity.CENTER }
        forecast = TextView(this).apply { textSize = 15f; typeface = Typeface.MONOSPACE; setPadding(0, 32, 0, 0) }
        val start = Button(this).apply { text = "Start rain alerts"; setOnClickListener { begin() } }
        val test = Button(this).apply {
            text = "Check now"
            setOnClickListener {
                WorkManager.getInstance(this@MainActivity).enqueue(OneTimeWorkRequestBuilder<RainWorker>().build())
                status.text = "Checking… you'll get a notification if rain is coming."
                loadForecast()
            }
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48)
            addView(status); addView(start); addView(test); addView(forecast)
        }
        setContentView(ScrollView(this).apply { addView(box) })
        loadForecast()
    }

    private fun begin() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        } else schedule()
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(code, p, r)
        schedule()
    }

    private fun schedule() {
        val req = PeriodicWorkRequestBuilder<RainWorker>(30, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("rain", ExistingPeriodicWorkPolicy.UPDATE, req)
        status.text = "✅ Rain alerts are on for\n📍 ${Place.NAME}\nChecking every 30 minutes."
    }

    private fun icon(code: Int) = when (code) {
        0 -> "☀️"; 1, 2 -> "🌤️"; 3 -> "☁️"; 45, 48 -> "🌫️"
        in 51..57 -> "🌦️"; in 61..67, in 80..82 -> "🌧️"
        in 71..77, 85, 86 -> "❄️"; in 95..99 -> "⛈️"; else -> "🌡️"
    }

    private fun loadForecast() {
        forecast.text = "Loading 14-day forecast…"
        Thread {
            val text = try {
                val url = "https://api.open-meteo.com/v1/forecast?latitude=${Place.LAT}&longitude=${Place.LON}" +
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
