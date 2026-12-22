package com.system.plantbuddy.feature.dashboard

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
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
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.system.plantbuddy.R
import com.system.plantbuddy.data.RepositoryProvider
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.domain.PlantTimelineSummary
import com.system.plantbuddy.feature.addplant.AddPlantActivity
import com.system.plantbuddy.feature.auth.login.LoginActivity
import com.system.plantbuddy.feature.plantdetail.PlantDetailActivity
import com.system.plantbuddy.notification.PhotoReminderScheduler
import com.system.plantbuddy.notification.WateringScheduler
import com.system.plantbuddy.ui.PhotoCheckInSheetController
import com.system.plantbuddy.ui.PlantImageLoader
import com.system.plantbuddy.ui.applyEdgeToEdgePadding
import com.system.plantbuddy.ui.applyImeBottomPadding
import com.system.plantbuddy.ui.configureEdgeToEdge
import com.system.plantbuddy.ui.hideKeyboard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DashboardActivity : AppCompatActivity(), DashboardContract.View {

    private enum class DashboardTab {
        PLANTS,
        TIMELINES,
    }

    private lateinit var presenter: DashboardContract.Presenter
    private lateinit var photoCheckInController: PhotoCheckInSheetController
    private lateinit var tvHeader: TextView
    private lateinit var tvHeaderSubtitle: TextView
    private lateinit var tabMyPlants: View
    private lateinit var tabTimelines: View
    private lateinit var ivTabPlantsIcon: ImageView
    private lateinit var tvTabPlantsLabel: TextView
    private lateinit var ivTabTimelinesIcon: ImageView
    private lateinit var tvTabTimelinesLabel: TextView
    private lateinit var tvTimelinesDueBadge: TextView
    private lateinit var rvPlants: RecyclerView
    private lateinit var rvTimelines: RecyclerView
    private lateinit var plantAdapter: PlantAdapter
    private lateinit var timelineAdapter: TimelineCollectionAdapter
    private lateinit var llEmptyState: View
    private lateinit var ivEmptyIcon: ImageView
    private lateinit var tvEmptyState: TextView
    private lateinit var etSearch: EditText
    private lateinit var btnClearSearch: View

    private var activeTab: DashboardTab = DashboardTab.PLANTS
    private var latestPlantsCount: Int = 0
    private var latestTimelinesCount: Int = 0
    private var latestEmptyWasSearch: Boolean = false
    private var isEmptyShowing: Boolean = false
    private var latestThirstyCount: Int = 0
    private var latestPhotoDueCount: Int = 0
    private var latestTotalPlants: Int = 0
    private var isNavigatingAway = false
    private var pendingThumbnailRefresh = false
    private var isLoggingOut = false

    private val handler = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            plantAdapter.notifyTick()
            handler.postDelayed(this, TICK_INTERVAL_MS)
        }
    }

    private val requestNotificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* Handled by OS */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RepositoryProvider.init(applicationContext)
        configureEdgeToEdge(isDarkBackground = false)
        setContentView(R.layout.activity_dashboard)

        WateringScheduler.ensureNotificationChannel(this)
        PhotoReminderScheduler.ensureNotificationChannel(this)
        photoCheckInController = PhotoCheckInSheetController(this)

        presenter = DashboardPresenter(
            view = this,
            scheduler = WateringScheduler(applicationContext),
            scope = lifecycleScope,
            plantRepository = RepositoryProvider.plantRepository(),
            authRepository = RepositoryProvider.authRepository(),
            photoStorage = RepositoryProvider.plantPhotoStorage(),
            journalRepository = RepositoryProvider.plantJournalRepository(),
            photoReminderScheduler = PhotoReminderScheduler(applicationContext),
        )

        findViewById<View>(R.id.dashboardRoot).applyEdgeToEdgePadding(includeIme = false)

        tvHeader = findViewById(R.id.tvHeader)
        tvHeaderSubtitle = findViewById(R.id.tvHeaderSubtitle)
        tabMyPlants = findViewById(R.id.tabMyPlants)
        tabTimelines = findViewById(R.id.tabTimelines)
        ivTabPlantsIcon = findViewById(R.id.ivTabPlantsIcon)
        tvTabPlantsLabel = findViewById(R.id.tvTabPlantsLabel)
        ivTabTimelinesIcon = findViewById(R.id.ivTabTimelinesIcon)
        tvTabTimelinesLabel = findViewById(R.id.tvTabTimelinesLabel)
        tvTimelinesDueBadge = findViewById(R.id.tvTimelinesDueBadge)
        rvPlants = findViewById(R.id.rvPlants)
        rvTimelines = findViewById(R.id.rvTimelines)
        llEmptyState = findViewById(R.id.llEmptyState)
        ivEmptyIcon = findViewById(R.id.ivEmptyIcon)
        tvEmptyState = findViewById(R.id.tvEmptyState)
        etSearch = findViewById(R.id.etSearch)
        btnClearSearch = findViewById(R.id.btnClearSearch)
        val btnAddPlant = findViewById<Button>(R.id.btnAddPlant)
        val btnLogout = findViewById<Button>(R.id.btnLogout)

        rvPlants.applyImeBottomPadding()
        rvTimelines.applyImeBottomPadding()

        plantAdapter = PlantAdapter(
            presenter = presenter,
            onPhotoCheckInClick = { plant -> openCheckInSheet(plant) },
            onPlantClick = { plant -> openPlantDetail(plant.id) },
        )
        rvPlants.layoutManager = LinearLayoutManager(this)
        rvPlants.adapter = plantAdapter

        timelineAdapter = TimelineCollectionAdapter(
            onCheckInClick = { plant -> openCheckInSheet(plant) },
            onOpenDetailClick = { plant -> openPlantDetail(plant.id) },
        )
        rvTimelines.layoutManager = LinearLayoutManager(this)
        rvTimelines.adapter = timelineAdapter

        activeTab = savedInstanceState?.getString(KEY_ACTIVE_TAB)?.let { saved ->
            DashboardTab.entries.firstOrNull { it.name == saved }
        } ?: DashboardTab.PLANTS

        tabMyPlants.setOnClickListener { selectTab(DashboardTab.PLANTS) }
        tabTimelines.setOnClickListener { selectTab(DashboardTab.TIMELINES) }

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

        renderTabChrome()
        requestNotificationPermissionIfNeeded()
        handleNotificationIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_ACTIVE_TAB, activeTab.name)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(incomingIntent: Intent?) {
        if (incomingIntent == null) return
        if (incomingIntent.getBooleanExtra(EXTRA_OPEN_TIMELINES, false)) {
            incomingIntent.removeExtra(EXTRA_OPEN_TIMELINES)
            selectTab(DashboardTab.TIMELINES)
        }
        val targetPlantId = incomingIntent.getStringExtra(EXTRA_TARGET_PLANT_ID)
        if (!targetPlantId.isNullOrBlank()) {
            incomingIntent.removeExtra(EXTRA_TARGET_PLANT_ID)
        }
        if (incomingIntent.getBooleanExtra(EXTRA_FROM_NOTIFICATION, false)) {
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

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refreshRunnable)
    }

    private fun selectTab(tab: DashboardTab) {
        if (activeTab == tab) return
        activeTab = tab
        renderTabChrome()
        updateActiveListVisibility()
    }

    private fun renderTabChrome() {
        val isPlants = activeTab == DashboardTab.PLANTS
        val darkInk = ContextCompat.getColor(this, R.color.dark_forest)
        val mutedInk = ContextCompat.getColor(this, R.color.text_muted)
        val emerald = ContextCompat.getColor(this, R.color.brand_green)

        tabMyPlants.setBackgroundResource(if (isPlants) R.drawable.bg_linen_tab_active else 0)
        tvTabPlantsLabel.setTextColor(if (isPlants) darkInk else mutedInk)
        ImageViewCompat.setImageTintList(
            ivTabPlantsIcon,
            ColorStateList.valueOf(if (isPlants) emerald else mutedInk),
        )

        tabTimelines.setBackgroundResource(if (!isPlants) R.drawable.bg_linen_tab_active else 0)
        tvTabTimelinesLabel.setTextColor(if (!isPlants) darkInk else mutedInk)
        ImageViewCompat.setImageTintList(
            ivTabTimelinesIcon,
            ColorStateList.valueOf(if (!isPlants) emerald else mutedInk),
        )

        tvHeader.setText(if (isPlants) R.string.dashboard_title else R.string.tab_timelines)
        renderHeaderSubtitle()
    }

    private fun renderHeaderSubtitle() {
        tvHeaderSubtitle.text = if (activeTab == DashboardTab.TIMELINES) {
            getString(R.string.timelines_subtitle_default)
        } else {
            when {
                latestTotalPlants == 0 -> getString(R.string.dashboard_subtitle_default)
                (latestThirstyCount > 0) && (latestPhotoDueCount > 0) ->
                    getString(R.string.dashboard_subtitle_counts, latestThirstyCount, latestPhotoDueCount)
                latestThirstyCount > 0 ->
                    getString(R.string.dashboard_subtitle_water_only, latestThirstyCount)
                latestPhotoDueCount > 0 ->
                    getString(R.string.dashboard_subtitle_photo_only, latestPhotoDueCount)
                else -> getString(R.string.dashboard_subtitle_calm)
            }
        }
    }

    private fun updateActiveListVisibility() {
        val isPlants = activeTab == DashboardTab.PLANTS
        if (isEmptyShowing || (isPlants && latestPlantsCount == 0) || (!isPlants && latestTimelinesCount == 0)) {
            rvPlants.visibility = View.GONE
            rvTimelines.visibility = View.GONE
            llEmptyState.visibility = View.VISIBLE
            ivEmptyIcon.setImageResource(
                if (isPlants) R.drawable.ic_plant_placeholder else R.drawable.ic_sprout,
            )
            tvEmptyState.setText(
                when {
                    isPlants && latestEmptyWasSearch -> R.string.empty_search_plants
                    isPlants -> R.string.empty_plants
                    latestEmptyWasSearch -> R.string.empty_search_timelines
                    else -> R.string.empty_timelines
                },
            )
        } else {
            llEmptyState.visibility = View.GONE
            rvPlants.visibility = if (isPlants) View.VISIBLE else View.GONE
            rvTimelines.visibility = if (!isPlants) View.VISIBLE else View.GONE
        }
    }

    private fun openCheckInSheet(plant: Plant) {
        photoCheckInController.show(
            plantName = plant.name,
            photoIntervalDays = plant.photoIntervalDays,
        ) { localUri, caption, onFinished ->
            presenter.recordPhotoCheckIn(
                plantId = plant.id,
                localUri = localUri,
                caption = caption,
                photoBytesProvider = { uri ->
                    withContext(Dispatchers.IO) {
                        PlantImageLoader.compressForUpload(applicationContext, uri)
                    }
                },
                onFinished = onFinished,
            )
        }
    }

    private fun openPlantDetail(plantId: String) {
        if (isNavigatingAway) return
        isNavigatingAway = true
        pendingThumbnailRefresh = true
        startActivity(PlantDetailActivity.createIntent(this, plantId))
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
        isEmptyShowing = false
        latestPlantsCount = plants.size
        plantAdapter.updateData(plants)
        if (pendingThumbnailRefresh) {
            pendingThumbnailRefresh = false
            plantAdapter.refreshThumbnails()
        }
        updateActiveListVisibility()
    }

    override fun showTimelines(summaries: List<PlantTimelineSummary>, dueCount: Int) {
        latestTimelinesCount = summaries.size
        latestPhotoDueCount = dueCount
        timelineAdapter.updateData(summaries)
        if (dueCount > 0) {
            tvTimelinesDueBadge.visibility = View.VISIBLE
            tvTimelinesDueBadge.text = dueCount.toString()
        } else {
            tvTimelinesDueBadge.visibility = View.GONE
        }
        renderHeaderSubtitle()
        updateActiveListVisibility()
    }

    override fun showHeaderStats(thirstyCount: Int, photoDueCount: Int, totalPlants: Int) {
        latestThirstyCount = thirstyCount
        latestPhotoDueCount = photoDueCount
        latestTotalPlants = totalPlants
        renderHeaderSubtitle()
    }

    override fun onCheckInSaved(plantName: String) {
        Toast.makeText(
            this,
            getString(R.string.msg_checkin_saved, plantName),
            Toast.LENGTH_SHORT,
        ).show()
    }

    override fun showEmptyState(isSearchActive: Boolean) {
        pendingThumbnailRefresh = false
        isEmptyShowing = true
        latestEmptyWasSearch = isSearchActive
        latestPlantsCount = 0
        latestTimelinesCount = 0
        plantAdapter.updateData(emptyList())
        timelineAdapter.updateData(emptyList())
        updateActiveListVisibility()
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
        const val EXTRA_OPEN_TIMELINES = "extra_open_timelines"
        const val EXTRA_TARGET_PLANT_ID = "extra_target_plant_id"
        private const val KEY_ACTIVE_TAB = "key_active_tab"
        private const val TICK_INTERVAL_MS = 1000L
    }
}
