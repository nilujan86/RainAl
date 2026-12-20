package com.example.rainalert

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply { text = "☔ Rain Alert\n\nTap Start to get rain alerts for your area."; textSize = 18f; gravity = Gravity.CENTER }
        val start = Button(this).apply { text = "Start rain alerts"; setOnClickListener { begin() } }
        val test = Button(this).apply { text = "Check now"; setOnClickListener { saveLocation(); WorkManager.getInstance(context).enqueue(OneTimeWorkRequestBuilder<RainWorker>().build()); status.text = "Checking… you'll get a notification if rain is coming." } }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48)
            addView(status); addView(start); addView(test)
        })
    }

    private fun begin() {
        val perms = mutableListOf(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
        if (perms.any { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }) {
            ActivityCompat.requestPermissions(this, perms.toTypedArray(), 1)
        } else schedule()
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(code, p, r)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) schedule()
        else status.text = "Location permission is needed to alert you for your area."
    }

    private fun schedule() {
        if (!saveLocation()) { status.text = "Couldn't get your location. Turn on location and try again."; return }
        val req = PeriodicWorkRequestBuilder<RainWorker>(30, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("rain", ExistingPeriodicWorkPolicy.UPDATE, req)
        status.text = "✅ Rain alerts are on. Checking every 30 minutes.\nOpen the app now and then to refresh your location."
    }

    @SuppressLint("MissingPermission")
    private fun saveLocation(): Boolean {
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val loc: Location = lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time } ?: return false
        getSharedPreferences("rain", MODE_PRIVATE).edit()
            .putFloat("lat", loc.latitude.toFloat()).putFloat("lon", loc.longitude.toFloat()).apply()
        return true
    }
}
