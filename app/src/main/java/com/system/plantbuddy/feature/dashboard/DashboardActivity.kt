package com.system.plantbuddy.feature.dashboard

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.system.plantbuddy.R
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.feature.addplant.AddPlantActivity
import com.system.plantbuddy.notification.WateringScheduler
import com.system.plantbuddy.ui.applyEdgeToEdgePadding
import com.system.plantbuddy.ui.applyImeBottomPadding
import com.system.plantbuddy.ui.configureEdgeToEdge
import com.system.plantbuddy.ui.hideKeyboard

class DashboardActivity : AppCompatActivity(), DashboardContract.View {

    private lateinit var presenter: DashboardContract.Presenter
    private lateinit var rvPlants: RecyclerView
    private lateinit var adapter: PlantAdapter
    private lateinit var tvEmptyState: TextView
    private lateinit var etSearch: EditText
    private var isOpeningAddPlant = false

    private val handler = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            adapter.notifyTick()
            handler.postDelayed(this, TICK_INTERVAL_MS)
        }
    }

    private val requestNotificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* Handled by OS */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureEdgeToEdge(isDarkBackground = false)
        setContentView(R.layout.activity_dashboard)

        WateringScheduler.ensureNotificationChannel(this)
        presenter = DashboardPresenter(
            view = this,
            scheduler = WateringScheduler(applicationContext),
        )

        findViewById<View>(R.id.dashboardRoot).applyEdgeToEdgePadding(includeIme = false)

        rvPlants = findViewById(R.id.rvPlants)
        tvEmptyState = findViewById(R.id.tvEmptyState)
        etSearch = findViewById(R.id.etSearch)
        val btnAddPlant = findViewById<Button>(R.id.btnAddPlant)

        rvPlants.applyImeBottomPadding()
        adapter = PlantAdapter(presenter)
        rvPlants.layoutManager = LinearLayoutManager(this)
        rvPlants.adapter = adapter

        btnAddPlant.setOnClickListener {
            if (!isOpeningAddPlant) {
                isOpeningAddPlant = true
                startActivity(Intent(this, AddPlantActivity::class.java))
            }
        }

        etSearch.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    presenter.searchPlants(s?.toString().orEmpty())
                }
                override fun afterTextChanged(s: Editable?) = Unit
            },
        )

        etSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard(etSearch)
                etSearch.clearFocus()
                true
            } else {
                false
            }
        }

        requestNotificationPermissionIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        isOpeningAddPlant = false
        presenter.loadPlants()
        handler.removeCallbacks(refreshRunnable)
        handler.postDelayed(refreshRunnable, TICK_INTERVAL_MS)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refreshRunnable)
    }

    private fun requestNotificationPermissionIfNeeded() {
        val shouldRequest = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) &&
            (
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                )
        if (shouldRequest) {
            requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun showPlants(plants: List<Plant>) {
        tvEmptyState.visibility = View.GONE
        rvPlants.visibility = View.VISIBLE
        adapter.updateData(plants)
    }

    override fun showEmptyState(isSearchActive: Boolean) {
        tvEmptyState.setText(
            if (isSearchActive) R.string.empty_search_plants else R.string.empty_plants,
        )
        tvEmptyState.visibility = View.VISIBLE
        rvPlants.visibility = View.GONE
        adapter.updateData(emptyList())
    }

    companion object {
        private const val TICK_INTERVAL_MS = 1000L
    }
}
