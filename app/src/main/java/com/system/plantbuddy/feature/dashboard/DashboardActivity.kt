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
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.system.plantbuddy.R
import com.system.plantbuddy.data.RepositoryProvider
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.feature.addplant.AddPlantActivity
import com.system.plantbuddy.feature.auth.login.LoginActivity
import com.system.plantbuddy.feature.plantdetail.PlantDetailActivity
import com.system.plantbuddy.notification.WateringScheduler
import com.system.plantbuddy.ui.PlantImageLoader
import com.system.plantbuddy.ui.applyEdgeToEdgePadding
import com.system.plantbuddy.ui.applyImeBottomPadding
import com.system.plantbuddy.ui.configureEdgeToEdge
import com.system.plantbuddy.ui.hideKeyboard

class DashboardActivity : AppCompatActivity(), DashboardContract.View {

    private lateinit var presenter: DashboardContract.Presenter
    private lateinit var rvPlants: RecyclerView
    private lateinit var adapter: PlantAdapter
    private lateinit var llEmptyState: View
    private lateinit var tvEmptyState: TextView
    private lateinit var etSearch: EditText
    private lateinit var btnClearSearch: View
    private var isNavigatingAway = false
    private var pendingThumbnailRefresh = false
    private var isLoggingOut = false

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
            scope = lifecycleScope,
            plantRepository = RepositoryProvider.plantRepository(),
            authRepository = RepositoryProvider.authRepository(),
            photoStorage = RepositoryProvider.plantPhotoStorage(),
        )

        findViewById<View>(R.id.dashboardRoot).applyEdgeToEdgePadding(includeIme = false)

        rvPlants = findViewById(R.id.rvPlants)
        llEmptyState = findViewById(R.id.llEmptyState)
        tvEmptyState = findViewById(R.id.tvEmptyState)
        etSearch = findViewById(R.id.etSearch)
        btnClearSearch = findViewById(R.id.btnClearSearch)
        val btnAddPlant = findViewById<Button>(R.id.btnAddPlant)
        val btnLogout = findViewById<Button>(R.id.btnLogout)

        rvPlants.applyImeBottomPadding()
        adapter = PlantAdapter(presenter = presenter) { plant ->
            openPlantDetail(plant.id)
        }
        rvPlants.layoutManager = LinearLayoutManager(this)
        rvPlants.adapter = adapter

        btnAddPlant.setOnClickListener {
            if (!isNavigatingAway) {
                isNavigatingAway = true
                pendingThumbnailRefresh = true
                startActivity(Intent(this, AddPlantActivity::class.java))
            }
        }

        btnLogout.setOnClickListener {
            if (!isLoggingOut) {
                isLoggingOut = true
                presenter.logout()
            }
        }

        btnClearSearch.setOnClickListener {
            etSearch.text?.clear()
            etSearch.clearFocus()
            hideKeyboard(etSearch)
        }

        etSearch.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val query = s?.toString().orEmpty()
                    btnClearSearch.visibility = if (query.isEmpty()) View.GONE else View.VISIBLE
                    presenter.searchPlants(query)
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
        handleNotificationIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(incomingIntent: Intent?) {
        if (incomingIntent?.getBooleanExtra(EXTRA_FROM_NOTIFICATION, false) == true) {
            incomingIntent.removeExtra(EXTRA_FROM_NOTIFICATION)
            presenter.verifySessionIfNeeded()
        }
    }

    override fun onResume() {
        super.onResume()
        isNavigatingAway = false
        presenter.loadPlants()
        handler.removeCallbacks(refreshRunnable)
        handler.postDelayed(refreshRunnable, TICK_INTERVAL_MS)
    }

    private fun openPlantDetail(plantId: String) {
        if (isNavigatingAway) return
        isNavigatingAway = true
        pendingThumbnailRefresh = true
        startActivity(PlantDetailActivity.createIntent(this, plantId))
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
        llEmptyState.visibility = View.GONE
        rvPlants.visibility = View.VISIBLE
        adapter.updateData(plants)
        if (pendingThumbnailRefresh) {
            pendingThumbnailRefresh = false
            adapter.refreshThumbnails()
        }
    }

    override fun showEmptyState(isSearchActive: Boolean) {
        pendingThumbnailRefresh = false
        tvEmptyState.setText(
            if (isSearchActive) R.string.empty_search_plants else R.string.empty_plants,
        )
        llEmptyState.visibility = View.VISIBLE
        rvPlants.visibility = View.GONE
        adapter.updateData(emptyList())
    }

    override fun showError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun navigateToLogin() {
        if (isFinishing) return
        PlantImageLoader.clearCache()
        val intent = Intent(this, LoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    companion object {
        const val EXTRA_FROM_NOTIFICATION = "extra_from_notification"
        private const val TICK_INTERVAL_MS = 1000L
    }
}
