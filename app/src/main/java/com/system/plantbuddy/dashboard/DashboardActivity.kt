package com.system.plantbuddy.dashboard

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.system.plantbuddy.R
import com.system.plantbuddy.addplant.AddPlantActivity
import com.system.plantbuddy.model.Plant

class DashboardActivity : AppCompatActivity(), DashboardContract.View {

    private lateinit var presenter: DashboardPresenter
    private lateinit var rvPlants: RecyclerView
    private lateinit var adapter: PlantAdapter
    private lateinit var tvEmptyState: TextView
    private lateinit var etSearch: EditText
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            if (::adapter.isInitialized) {
                adapter.notifyDataSetChanged()
                checkForNotifications()
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dashboard)

        createNotificationChannel()
        presenter = DashboardPresenter(this, this)

        rvPlants = findViewById(R.id.rvPlants)
        tvEmptyState = findViewById(R.id.tvEmptyState)
        etSearch = findViewById(R.id.etSearch)
        val btnAddPlant = findViewById<Button>(R.id.btnAddPlant)

        rvPlants.layoutManager = LinearLayoutManager(this)

        btnAddPlant.setOnClickListener {
            val intent = Intent(this, AddPlantActivity::class.java)
            startActivity(intent)
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                presenter.searchPlants(s.toString())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    override fun onResume() {
        super.onResume()
        presenter.loadPlants()
        handler.post(refreshRunnable)
        checkNotificationPermission()
    }

    private fun checkNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            if (androidx.core.content.ContextCompat.checkSelfPermission(
                    this,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                androidx.core.app.ActivityCompat.requestPermissions(
                    this,
                    arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                    101
                )
            }
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refreshRunnable)
    }

    private fun createNotificationChannel() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val name = "Plant Care"
            val descriptionText = "Notifications for plant watering"
            val importance = android.app.NotificationManager.IMPORTANCE_HIGH
            val channel = android.app.NotificationChannel("PLANT_CARE_CHANNEL", name, importance).apply {
                description = descriptionText
            }
            val notificationManager: android.app.NotificationManager =
                getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun checkForNotifications() {
        // No-op or keep for immediate check if desired, 
        // but AlarmManager handles background notifications now.
    }

    private fun sendNotification(plant: com.system.plantbuddy.model.Plant) {
        // Delegated to WateringReceiver via AlarmManager
    }

    override fun showPlants(plants: List<Plant>) {
        tvEmptyState.visibility = View.GONE
        rvPlants.visibility = View.VISIBLE

        if (!::adapter.isInitialized) {
            adapter = PlantAdapter(plants, presenter)
            rvPlants.adapter = adapter
        } else {
            adapter.updateData(plants)
        }
    }

    override fun showEmptyState() {
        tvEmptyState.visibility = View.VISIBLE
        rvPlants.visibility = View.GONE
    }

    override fun requestExactAlarmPermission() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            val intent = Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = android.net.Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        }
    }
}