package com.example.rainalert

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import org.json.JSONObject
import java.net.URL

class RainWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("rain", Context.MODE_PRIVATE)
        if (!prefs.contains("lat")) return Result.success()
        val lat = prefs.getFloat("lat", 0f); val lon = prefs.getFloat("lon", 0f)
        return try {
            val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&hourly=precipitation_probability,precipitation&forecast_hours=3&timezone=auto"
            val h = JSONObject(URL(url).readText()).getJSONObject("hourly")
            val prob = h.getJSONArray("precipitation_probability")
            val mm = h.getJSONArray("precipitation")
            var maxProb = 0; var maxMm = 0.0
            for (i in 0 until prob.length()) {
                maxProb = maxOf(maxProb, prob.optInt(i)); maxMm = maxOf(maxMm, mm.optDouble(i, 0.0))
            }
            val recently = System.currentTimeMillis() - prefs.getLong("last", 0) < 3 * 3600_000
            if ((maxProb >= 60 || maxMm >= 0.3) && !recently) {
                notify("☔ Rain expected soon", "Up to $maxProb% chance of rain in the next 3 hours (${"%.1f".format(maxMm)} mm). Take an umbrella!")
                prefs.edit().putLong("last", System.currentTimeMillis()).apply()
            }
            Result.success()
        } catch (e: Exception) { Result.retry() }
    }

    private fun notify(title: String, text: String) {
        val c = applicationContext
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("rain", "Rain alerts", NotificationManager.IMPORTANCE_HIGH))
        if (c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33) return
        val n = NotificationCompat.Builder(c, "rain").setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).build()
        NotificationManagerCompat.from(c).notify(1, n)
    }
}
