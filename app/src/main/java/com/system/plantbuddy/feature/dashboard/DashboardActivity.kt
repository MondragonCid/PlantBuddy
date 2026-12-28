package com.system.plantbuddy.feature.dashboard

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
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
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.system.plantbuddy.BuildConfig
import com.system.plantbuddy.R
import com.system.plantbuddy.data.AppPreferences
import com.system.plantbuddy.data.RepositoryProvider
import com.system.plantbuddy.data.model.GardenCircle
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.domain.formatter.PlantTimelineSummary
import com.system.plantbuddy.domain.validator.GardenCircleValidator
import com.system.plantbuddy.feature.addplant.AddPlantActivity
import com.system.plantbuddy.feature.auth.login.LoginActivity
import com.system.plantbuddy.feature.circles.GardenCircleActivity
import com.system.plantbuddy.feature.plantdetail.PlantDetailActivity
import com.system.plantbuddy.notification.PhotoReminderScheduler
import com.system.plantbuddy.notification.WateringScheduler
import com.system.plantbuddy.ui.PhotoCheckInSheetController
import com.system.plantbuddy.ui.PlantImageLoader
import com.system.plantbuddy.ui.applyEdgeToEdgePadding
import com.system.plantbuddy.ui.applyImeBottomPadding
import com.system.plantbuddy.ui.configureEdgeToEdge
import com.system.plantbuddy.ui.glass.GlassMotion
import com.system.plantbuddy.ui.hideKeyboard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DashboardActivity : AppCompatActivity(), DashboardContract.View {

    private enum class DashboardTab {
        PLANTS,
        TIMELINES,
        CIRCLES,
    }

    private lateinit var presenter: DashboardContract.Presenter
    private lateinit var photoCheckInController: PhotoCheckInSheetController
    private lateinit var tvHeader: TextView
    private lateinit var tvHeaderSubtitle: TextView
    private lateinit var tabMyPlants: View
    private lateinit var tabTimelines: View
    private lateinit var tabCircles: View
    private lateinit var ivTabPlantsIcon: ImageView
    private lateinit var tvTabPlantsLabel: TextView
    private lateinit var ivTabTimelinesIcon: ImageView
    private lateinit var tvTabTimelinesLabel: TextView
    private lateinit var ivTabCirclesIcon: ImageView
    private lateinit var tvTabCirclesLabel: TextView
    private lateinit var tvTimelinesDueBadge: TextView
    private lateinit var llSearchBar: View
    private lateinit var llCirclesActionRow: View
    private lateinit var btnAddPlant: Button
    private lateinit var rvPlants: RecyclerView
    private lateinit var rvTimelines: RecyclerView
    private lateinit var rvCircles: RecyclerView
    private lateinit var plantAdapter: PlantAdapter
    private lateinit var timelineAdapter: TimelineCollectionAdapter
    private lateinit var circleListAdapter: GardenCircleListAdapter
    private lateinit var llEmptyState: View
    private lateinit var ivEmptyIcon: ImageView
    private lateinit var tvEmptyState: TextView
    private lateinit var etSearch: EditText
    private lateinit var btnClearSearch: View

    private var activeTab: DashboardTab = DashboardTab.PLANTS
    private var latestPlantsCount: Int = 0
    private var latestTimelinesCount: Int = 0
    private var latestCirclesCount: Int = 0
    private var suggestedDisplayName: String = GardenCircleValidator.DEFAULT_DISPLAY_NAME
    private var latestEmptyWasSearch: Boolean = false
    private var isEmptyShowing: Boolean = false
    private var latestThirstyCount: Int = 0
    private var latestPhotoDueCount: Int = 0
    private var latestTotalPlants: Int = 0
    private var isNavigatingAway = false
    private var pendingThumbnailRefresh = false
    private var isLoggingOut = false
    private var activeCircleSheet: BottomSheetDialog? = null
    private var activeSettingsSheet: BottomSheetDialog? = null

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
            circleRepository = RepositoryProvider.gardenCircleRepository(),
        )

        findViewById<View>(R.id.dashboardRoot).applyEdgeToEdgePadding(includeIme = false)

        tvHeader = findViewById(R.id.tvHeader)
        tvHeaderSubtitle = findViewById(R.id.tvHeaderSubtitle)
        tabMyPlants = findViewById(R.id.tabMyPlants)
        tabTimelines = findViewById(R.id.tabTimelines)
        tabCircles = findViewById(R.id.tabCircles)
        ivTabPlantsIcon = findViewById(R.id.ivTabPlantsIcon)
        tvTabPlantsLabel = findViewById(R.id.tvTabPlantsLabel)
        ivTabTimelinesIcon = findViewById(R.id.ivTabTimelinesIcon)
        tvTabTimelinesLabel = findViewById(R.id.tvTabTimelinesLabel)
        ivTabCirclesIcon = findViewById(R.id.ivTabCirclesIcon)
        tvTabCirclesLabel = findViewById(R.id.tvTabCirclesLabel)
        tvTimelinesDueBadge = findViewById(R.id.tvTimelinesDueBadge)
        llSearchBar = findViewById(R.id.llSearchBar)
        llCirclesActionRow = findViewById(R.id.llCirclesActionRow)
        rvPlants = findViewById(R.id.rvPlants)
        rvTimelines = findViewById(R.id.rvTimelines)
        rvCircles = findViewById(R.id.rvCircles)
        llEmptyState = findViewById(R.id.llEmptyState)
        ivEmptyIcon = findViewById(R.id.ivEmptyIcon)
        tvEmptyState = findViewById(R.id.tvEmptyState)
        etSearch = findViewById(R.id.etSearch)
        btnClearSearch = findViewById(R.id.btnClearSearch)
        btnAddPlant = findViewById(R.id.btnAddPlant)
        val btnSettings = findViewById<View>(R.id.btnSettings)

        rvPlants.applyImeBottomPadding()
        rvTimelines.applyImeBottomPadding()
        rvCircles.applyImeBottomPadding()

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

        circleListAdapter = GardenCircleListAdapter { circle ->
            openGardenCircle(circle.id)
        }
        rvCircles.layoutManager = LinearLayoutManager(this)
        rvCircles.adapter = circleListAdapter

        activeTab = savedInstanceState?.getString(KEY_ACTIVE_TAB)?.let { saved ->
            DashboardTab.entries.firstOrNull { it.name == saved }
        } ?: DashboardTab.PLANTS

        tabMyPlants.setOnClickListener { selectTab(DashboardTab.PLANTS) }
        tabTimelines.setOnClickListener { selectTab(DashboardTab.TIMELINES) }
        tabCircles.setOnClickListener { selectTab(DashboardTab.CIRCLES) }

        findViewById<View>(R.id.btnCreateCircle).setOnClickListener { showCreateCircleSheet() }
        findViewById<View>(R.id.btnJoinCircle).setOnClickListener { showJoinCircleSheet() }

        GlassMotion.attachSpringPress(tabMyPlants)
        GlassMotion.attachSpringPress(tabTimelines)
        GlassMotion.attachSpringPress(tabCircles)
        GlassMotion.attachSpringPress(btnAddPlant)
        GlassMotion.attachSpringPress(btnSettings)
        GlassMotion.attachSpringPress(findViewById(R.id.btnCreateCircle))
        GlassMotion.attachSpringPress(findViewById(R.id.btnJoinCircle))

        btnAddPlant.setOnClickListener {
            if (!isNavigatingAway) {
                isNavigatingAway = true
                pendingThumbnailRefresh = true
                startActivity(Intent(this, AddPlantActivity::class.java))
            }
        }

        btnSettings.setOnClickListener {
            showSettingsSheet()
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

        if (savedInstanceState?.getBoolean(KEY_SETTINGS_OPEN, false) == true) {
            window.decorView.post {
                if (!isFinishing && !isDestroyed) {
                    showSettingsSheet()
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_ACTIVE_TAB, activeTab.name)
        outState.putBoolean(KEY_SETTINGS_OPEN, activeSettingsSheet?.isShowing == true)
    }

    override fun onDestroy() {
        activeSettingsSheet?.dismiss()
        activeSettingsSheet = null
        activeCircleSheet?.dismiss()
        activeCircleSheet = null
        super.onDestroy()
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
        val isTimelines = activeTab == DashboardTab.TIMELINES
        val isCircles = activeTab == DashboardTab.CIRCLES
        val darkInk = ContextCompat.getColor(this, R.color.dark_forest)
        val mutedInk = ContextCompat.getColor(this, R.color.text_muted)
        val emerald = ContextCompat.getColor(this, R.color.brand_green)

        tabMyPlants.setBackgroundResource(if (isPlants) R.drawable.bg_linen_tab_active else 0)
        tvTabPlantsLabel.setTextColor(if (isPlants) darkInk else mutedInk)
        ImageViewCompat.setImageTintList(
            ivTabPlantsIcon,
            ColorStateList.valueOf(if (isPlants) emerald else mutedInk),
        )

        tabTimelines.setBackgroundResource(if (isTimelines) R.drawable.bg_linen_tab_active else 0)
        tvTabTimelinesLabel.setTextColor(if (isTimelines) darkInk else mutedInk)
        ImageViewCompat.setImageTintList(
            ivTabTimelinesIcon,
            ColorStateList.valueOf(if (isTimelines) emerald else mutedInk),
        )

        tabCircles.setBackgroundResource(if (isCircles) R.drawable.bg_linen_tab_active else 0)
        tvTabCirclesLabel.setTextColor(if (isCircles) darkInk else mutedInk)
        ImageViewCompat.setImageTintList(
            ivTabCirclesIcon,
            ColorStateList.valueOf(if (isCircles) emerald else mutedInk),
        )

        llSearchBar.visibility = if (isCircles) View.GONE else View.VISIBLE
        llCirclesActionRow.visibility = if (isCircles) View.VISIBLE else View.GONE
        btnAddPlant.visibility = if (isCircles) View.GONE else View.VISIBLE

        tvHeader.setText(
            when (activeTab) {
                DashboardTab.PLANTS -> R.string.dashboard_title
                DashboardTab.TIMELINES -> R.string.tab_timelines
                DashboardTab.CIRCLES -> R.string.tab_circles
            },
        )
        renderHeaderSubtitle()
    }

    private fun renderHeaderSubtitle() {
        tvHeaderSubtitle.text = when (activeTab) {
            DashboardTab.TIMELINES -> getString(R.string.timelines_subtitle_default)
            DashboardTab.CIRCLES -> getString(R.string.circles_subtitle_default)
            DashboardTab.PLANTS -> when {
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
        when (activeTab) {
            DashboardTab.PLANTS -> {
                rvTimelines.visibility = View.GONE
                rvCircles.visibility = View.GONE
                if (isEmptyShowing || latestPlantsCount == 0) {
                    rvPlants.visibility = View.GONE
                    llEmptyState.visibility = View.VISIBLE
                    ivEmptyIcon.setImageResource(R.drawable.ic_plant_placeholder)
                    tvEmptyState.setText(
                        if (latestEmptyWasSearch) R.string.empty_search_plants else R.string.empty_plants,
                    )
                } else {
                    llEmptyState.visibility = View.GONE
                    rvPlants.visibility = View.VISIBLE
                }
            }
            DashboardTab.TIMELINES -> {
                rvPlants.visibility = View.GONE
                rvCircles.visibility = View.GONE
                if (isEmptyShowing || latestTimelinesCount == 0) {
                    rvTimelines.visibility = View.GONE
                    llEmptyState.visibility = View.VISIBLE
                    ivEmptyIcon.setImageResource(R.drawable.ic_sprout)
                    tvEmptyState.setText(
                        if (latestEmptyWasSearch) R.string.empty_search_timelines else R.string.empty_timelines,
                    )
                } else {
                    llEmptyState.visibility = View.GONE
                    rvTimelines.visibility = View.VISIBLE
                }
            }
            DashboardTab.CIRCLES -> {
                rvPlants.visibility = View.GONE
                rvTimelines.visibility = View.GONE
                if (latestCirclesCount == 0) {
                    rvCircles.visibility = View.GONE
                    llEmptyState.visibility = View.VISIBLE
                    ivEmptyIcon.setImageResource(R.drawable.ic_garden_circle)
                    tvEmptyState.setText(R.string.empty_circles)
                } else {
                    llEmptyState.visibility = View.GONE
                    rvCircles.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun showCreateCircleSheet() {
        activeCircleSheet?.dismiss()
        val sheet = BottomSheetDialog(this)
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_create_circle, null)
        sheet.setContentView(view)
        (view.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        val etName = view.findViewById<EditText>(R.id.etCreateCircleName)
        val etDisplay = view.findViewById<EditText>(R.id.etCreateCircleDisplayName)
        val btnConfirm = view.findViewById<Button>(R.id.btnConfirmCreateCircle)
        etDisplay.setText(suggestedDisplayName)

        btnConfirm.setOnClickListener {
            presenter.createCircle(
                name = etName.text?.toString().orEmpty(),
                displayName = etDisplay.text?.toString().orEmpty(),
            )
        }
        activeCircleSheet = sheet
        sheet.setOnDismissListener {
            if (activeCircleSheet === sheet) activeCircleSheet = null
        }
        sheet.show()
    }

    private fun showJoinCircleSheet() {
        activeCircleSheet?.dismiss()
        val sheet = BottomSheetDialog(this)
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_join_circle, null)
        sheet.setContentView(view)
        (view.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        val etCode = view.findViewById<EditText>(R.id.etJoinInviteCode)
        val etDisplay = view.findViewById<EditText>(R.id.etJoinCircleDisplayName)
        val btnConfirm = view.findViewById<Button>(R.id.btnConfirmJoinCircle)
        etDisplay.setText(suggestedDisplayName)

        btnConfirm.setOnClickListener {
            presenter.joinCircle(
                inviteCode = etCode.text?.toString().orEmpty(),
                displayName = etDisplay.text?.toString().orEmpty(),
            )
        }
        activeCircleSheet = sheet
        sheet.setOnDismissListener {
            if (activeCircleSheet === sheet) activeCircleSheet = null
        }
        sheet.show()
    }

    private fun showSettingsSheet() {
        activeSettingsSheet?.dismiss()
        val sheet = BottomSheetDialog(this)
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_settings, null)
        sheet.setContentView(view)
        (view.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        val btnClose = view.findViewById<View>(R.id.btnCloseSettings)
        val tabThemeSystem = view.findViewById<View>(R.id.tabThemeSystem)
        val tabThemeLight = view.findViewById<View>(R.id.tabThemeLight)
        val tabThemeDark = view.findViewById<View>(R.id.tabThemeDark)
        val ivThemeSystemIcon = view.findViewById<ImageView>(R.id.ivThemeSystemIcon)
        val tvThemeSystemLabel = view.findViewById<TextView>(R.id.tvThemeSystemLabel)
        val ivThemeLightIcon = view.findViewById<ImageView>(R.id.ivThemeLightIcon)
        val tvThemeLightLabel = view.findViewById<TextView>(R.id.tvThemeLightLabel)
        val ivThemeDarkIcon = view.findViewById<ImageView>(R.id.ivThemeDarkIcon)
        val tvThemeDarkLabel = view.findViewById<TextView>(R.id.tvThemeDarkLabel)
        val switchWatering = view.findViewById<MaterialSwitch>(R.id.switchWateringReminders)
        val switchPhoto = view.findViewById<MaterialSwitch>(R.id.switchPhotoReminders)
        val rowSystemNotifications = view.findViewById<View>(R.id.rowSystemNotifications)
        val switchHaptics = view.findViewById<MaterialSwitch>(R.id.switchHaptics)
        val tvAvatar = view.findViewById<TextView>(R.id.tvSettingsAvatar)
        val tvDisplayName = view.findViewById<TextView>(R.id.tvSettingsDisplayName)
        val tvEmail = view.findViewById<TextView>(R.id.tvSettingsEmail)
        val btnSignOut = view.findViewById<View>(R.id.btnSettingsSignOut)
        val tvVersion = view.findViewById<TextView>(R.id.tvSettingsVersion)

        GlassMotion.attachSpringPress(btnClose)
        GlassMotion.attachSpringPress(tabThemeSystem)
        GlassMotion.attachSpringPress(tabThemeLight)
        GlassMotion.attachSpringPress(tabThemeDark)
        GlassMotion.attachSpringPress(btnSignOut)

        btnClose.setOnClickListener { sheet.dismiss() }

        val darkInk = ContextCompat.getColor(this, R.color.dark_forest)
        val mutedInk = ContextCompat.getColor(this, R.color.text_muted)
        val emerald = ContextCompat.getColor(this, R.color.brand_green)

        fun renderThemeSelection(selected: AppPreferences.ThemeMode) {
            val isSystem = selected == AppPreferences.ThemeMode.SYSTEM
            val isLight = selected == AppPreferences.ThemeMode.LIGHT
            val isDark = selected == AppPreferences.ThemeMode.DARK

            tabThemeSystem.setBackgroundResource(if (isSystem) R.drawable.bg_linen_tab_active else 0)
            tvThemeSystemLabel.setTextColor(if (isSystem) darkInk else mutedInk)
            ImageViewCompat.setImageTintList(
                ivThemeSystemIcon,
                ColorStateList.valueOf(if (isSystem) emerald else mutedInk),
            )

            tabThemeLight.setBackgroundResource(if (isLight) R.drawable.bg_linen_tab_active else 0)
            tvThemeLightLabel.setTextColor(if (isLight) darkInk else mutedInk)
            ImageViewCompat.setImageTintList(
                ivThemeLightIcon,
                ColorStateList.valueOf(if (isLight) emerald else mutedInk),
            )

            tabThemeDark.setBackgroundResource(if (isDark) R.drawable.bg_linen_tab_active else 0)
            tvThemeDarkLabel.setTextColor(if (isDark) darkInk else mutedInk)
            ImageViewCompat.setImageTintList(
                ivThemeDarkIcon,
                ColorStateList.valueOf(if (isDark) emerald else mutedInk),
            )
        }

        fun onThemePicked(mode: AppPreferences.ThemeMode) {
            if (AppPreferences.getThemeMode(this) == mode) return
            renderThemeSelection(mode)
            AppPreferences.setThemeMode(this, mode)
        }

        renderThemeSelection(AppPreferences.getThemeMode(this))
        tabThemeSystem.setOnClickListener { onThemePicked(AppPreferences.ThemeMode.SYSTEM) }
        tabThemeLight.setOnClickListener { onThemePicked(AppPreferences.ThemeMode.LIGHT) }
        tabThemeDark.setOnClickListener { onThemePicked(AppPreferences.ThemeMode.DARK) }

        switchWatering.isChecked = AppPreferences.isWateringRemindersEnabled(this)
        switchWatering.setOnCheckedChangeListener { _, isChecked ->
            AppPreferences.setWateringRemindersEnabled(this, isChecked)
        }

        switchPhoto.isChecked = AppPreferences.isPhotoRemindersEnabled(this)
        switchPhoto.setOnCheckedChangeListener { _, isChecked ->
            AppPreferences.setPhotoRemindersEnabled(this, isChecked)
        }

        rowSystemNotifications.setOnClickListener {
            openSystemNotificationSettings()
        }

        switchHaptics.isChecked = AppPreferences.isHapticsEnabled(this)
        switchHaptics.setOnCheckedChangeListener { _, isChecked ->
            AppPreferences.setHapticsEnabled(this, isChecked)
        }

        fun bindAccountSummary(displayName: String, email: String?) {
            val resolvedName = displayName.ifBlank { GardenCircleValidator.DEFAULT_DISPLAY_NAME }
            val initial = resolvedName.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "P"
            tvAvatar.text = initial
            tvDisplayName.text = resolvedName
            tvEmail.text = email?.takeIf { it.isNotBlank() }
                ?: getString(R.string.settings_account_local_mode)
        }

        bindAccountSummary(suggestedDisplayName, null)
        lifecycleScope.launch {
            val authRepo = RepositoryProvider.authRepository()
            val name = authRepo.getSuggestedDisplayName()
            val email = authRepo.getCurrentUserEmail()
            if (sheet.isShowing) {
                bindAccountSummary(name, email)
            }
        }

        btnSignOut.setOnClickListener {
            confirmSignOut(sheet)
        }

        tvVersion.text = getString(R.string.settings_version_format, BuildConfig.VERSION_NAME)

        activeSettingsSheet = sheet
        sheet.setOnDismissListener {
            if (activeSettingsSheet === sheet) activeSettingsSheet = null
        }
        sheet.show()
    }

    private fun openSystemNotificationSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            try {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", packageName, null)
                    },
                )
            } catch (_: Exception) {
                // Best-effort system shortcut; ignore if ROM blocks Settings intents.
            }
        }
    }

    private fun confirmSignOut(settingsSheet: BottomSheetDialog) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_sign_out_dialog_title)
            .setMessage(R.string.settings_sign_out_dialog_message)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.settings_btn_sign_out) { _, _ ->
                if (!isLoggingOut) {
                    isLoggingOut = true
                    settingsSheet.dismiss()
                    presenter.logout()
                }
            }
            .show()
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

    private fun openGardenCircle(circleId: String) {
        if (isNavigatingAway) return
        isNavigatingAway = true
        startActivity(GardenCircleActivity.createIntent(this, circleId))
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

    override fun showCircles(circles: List<GardenCircle>, suggestedDisplayName: String) {
        latestCirclesCount = circles.size
        this.suggestedDisplayName = suggestedDisplayName
        circleListAdapter.updateData(circles)
        updateActiveListVisibility()
    }

    override fun onCircleCreatedOrJoined(circle: GardenCircle, wasCreated: Boolean) {
        activeCircleSheet?.dismiss()
        activeCircleSheet = null
        val message = if (wasCreated) {
            getString(R.string.msg_circle_created, circle.name, circle.inviteCode)
        } else {
            getString(R.string.msg_circle_joined, circle.name)
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        openGardenCircle(circle.id)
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
        private const val KEY_SETTINGS_OPEN = "key_settings_open"
        private const val TICK_INTERVAL_MS = 1000L
    }
}
