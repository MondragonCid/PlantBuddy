package com.system.plantbuddy.feature.plantdetail

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.system.plantbuddy.R
import com.system.plantbuddy.data.RepositoryProvider
import com.system.plantbuddy.data.model.SoilPreference
import com.system.plantbuddy.domain.formatter.CountdownDisplay
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import com.system.plantbuddy.domain.formatter.IntervalParts
import com.system.plantbuddy.domain.formatter.PhotoCheckInStatus
import com.system.plantbuddy.domain.formatter.WateringTimeFormatter
import com.system.plantbuddy.domain.validator.IntervalValidationError
import com.system.plantbuddy.domain.validator.IntervalValidationResult
import com.system.plantbuddy.domain.validator.PlantIntervalValidator
import com.system.plantbuddy.feature.auth.login.LoginActivity
import com.system.plantbuddy.notification.PhotoReminderScheduler
import com.system.plantbuddy.notification.WateringScheduler
import com.system.plantbuddy.ui.PhotoCheckInSheetController
import com.system.plantbuddy.ui.PlantImageLoader
import com.system.plantbuddy.ui.SoilPreferenceUi
import com.system.plantbuddy.ui.applyEdgeToEdgePadding
import com.system.plantbuddy.ui.configureEdgeToEdge
import com.system.plantbuddy.ui.glass.GlassMotion
import com.system.plantbuddy.ui.hideKeyboard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PlantDetailActivity : AppCompatActivity(), PlantDetailContract.View {

    private lateinit var presenter: PlantDetailContract.Presenter
    private lateinit var photoController: PhotoCheckInSheetController
    private lateinit var snapshotAdapter: TimelineSnapshotAdapter

    private lateinit var rootScroll: View
    private lateinit var tvTitle: TextView
    private lateinit var btnEdit: View
    private lateinit var btnDelete: View
    private lateinit var pbLoading: ProgressBar
    private lateinit var flPhotoRing: View
    private lateinit var ivPlantPhoto: ImageView
    private lateinit var tvDetailDayStamp: TextView
    private lateinit var llEditPhotoActions: View
    private lateinit var btnReplacePhoto: Button
    private lateinit var btnRemovePhoto: Button
    private lateinit var llViewModeSection: View
    private lateinit var tvPlantName: TextView
    private lateinit var llOwnerAttributionBadge: View
    private lateinit var tvOwnerAttribution: TextView
    private lateinit var llStatusBadge: View
    private lateinit var ivStatusIcon: ImageView
    private lateinit var tvStatusText: TextView
    private lateinit var tvIntervalValue: TextView
    private lateinit var tvLastWateredValue: TextView
    private lateinit var tvDetailJournalStatValue: TextView
    private lateinit var tvDetailSoilTargetTitle: TextView
    private lateinit var tvDetailSoilTargetCue: TextView
    private lateinit var btnPrimaryWater: Button
    private lateinit var btnDetailSnoozeSoil: Button
    private lateinit var flJournalPhotoFrame: View
    private lateinit var ivJournalPhoto: ImageView
    private lateinit var tvJournalWordCount: TextView
    private lateinit var btnQuickEditNote: TextView
    private lateinit var tvDetailDescription: TextView
    private lateinit var btnExpandJournal: TextView
    private lateinit var cvDetailRhythmCard: View
    private lateinit var tvPhotoReminderStatus: TextView
    private lateinit var tvCustomRhythmBadge: TextView
    private lateinit var detailRhythmChips: List<Pair<Int, TextView>>
    private lateinit var btnCompareGrowth: View
    private lateinit var btnSnapTimelinePhoto: Button
    private lateinit var llTimelineEmpty: View
    private lateinit var rvTimelineSnapshots: RecyclerView
    private lateinit var llEditModeSection: View
    private lateinit var etEditName: EditText
    private lateinit var llEditWaterRhythmChips: View
    private lateinit var editWaterPresetChips: List<Pair<Int, TextView>>
    private lateinit var chipEditWaterCustom: TextView
    private lateinit var etEditIntervalDays: EditText
    private lateinit var llEditExactInterval: View
    private lateinit var etEditHours: EditText
    private lateinit var etEditMinutes: EditText
    private lateinit var tvEditToggleExactInterval: TextView
    private lateinit var editSoilTargetChips: List<Pair<SoilPreference, TextView>>
    private lateinit var tvEditSoilTargetCue: TextView
    private lateinit var etEditPhotoIntervalDays: EditText
    private lateinit var etEditDescription: EditText
    private lateinit var btnCancelEdit: Button
    private lateinit var btnSaveEdit: Button

    private var isReadOnlyMode: Boolean = false
    private var ownerNameExtra: String = ""
    private var latestState: PlantDetailUiState? = null
    private var lastRenderedImageUri: String? = null
    private var isBindingState: Boolean = false
    private var isJournalExpanded: Boolean = false
    private var isEditIntervalInitialized: Boolean = false
    private var editUseExactInterval: Boolean = false
    private var editIsCustomWaterDays: Boolean = false
    private var editSelectedWaterDays: Int = DEFAULT_EDIT_WATER_DAYS
    private var activeJournalSheet: BottomSheetDialog? = null

    private val handler = Handler(Looper.getMainLooper())
    private val tickRunnable = object : Runnable {
        override fun run() {
            presenter.onTick()
            handler.postDelayed(this, TICK_INTERVAL_MS)
        }
    }

    private val backPressedCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            hideKeyboard(rootScroll)
            presenter.onCancelEditClicked()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val plantId = intent?.getStringExtra(EXTRA_PLANT_ID)
        if (!PlantIntervalValidator.isValidPlantId(plantId)) {
            finish()
            return
        }
        isReadOnlyMode = intent?.getBooleanExtra(EXTRA_READ_ONLY, false) == true
        ownerNameExtra = intent?.getStringExtra(EXTRA_OWNER_DISPLAY_NAME).orEmpty()

        RepositoryProvider.init(applicationContext)
        configureEdgeToEdge(isDarkBackground = false)
        setContentView(R.layout.activity_plant_detail)

        photoController = PhotoCheckInSheetController(this)
        PhotoReminderScheduler.ensureNotificationChannel(this)

        bindViews()
        rootScroll.applyEdgeToEdgePadding(includeIme = true)
        onBackPressedDispatcher.addCallback(this, backPressedCallback)

        presenter = PlantDetailPresenter(
            view = this,
            scheduler = WateringScheduler(applicationContext),
            scope = lifecycleScope,
            plantRepository = RepositoryProvider.plantRepository(),
            photoStorage = RepositoryProvider.plantPhotoStorage(),
            photoCacheEvictor = { uri ->
                PlantImageLoader.evictUri(uri)
                if (lastRenderedImageUri == uri) {
                    lastRenderedImageUri = null
                }
            },
            journalRepository = RepositoryProvider.plantJournalRepository(),
            photoReminderScheduler = PhotoReminderScheduler(applicationContext),
            isReadOnly = isReadOnlyMode,
            ownerDisplayName = ownerNameExtra,
        )

        snapshotAdapter = TimelineSnapshotAdapter(
            isReadOnly = isReadOnlyMode,
            onSnapshotClick = { annotated ->
                val plantName = latestState?.plantName.orEmpty()
                PhotoCheckInSheetController.showPhotoLightbox(this, annotated, plantName)
            },
            onDeleteSnapshotClick = { annotated ->
                presenter.onDeleteSnapshotClicked(annotated.photo.id)
            },
        )
        rvTimelineSnapshots.layoutManager = LinearLayoutManager(this)
        rvTimelineSnapshots.adapter = snapshotAdapter

        setupListeners()
        restoreDraftIfSaved(savedInstanceState)
        presenter.loadPlant(plantId!!)
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(tickRunnable)
        handler.postDelayed(tickRunnable, TICK_INTERVAL_MS)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tickRunnable)
    }

    override fun onDestroy() {
        activeJournalSheet?.dismiss()
        activeJournalSheet = null
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val state = latestState ?: return
        val isEditing = state.mode == PlantDetailMode.EDIT
        outState.putBoolean(KEY_IS_EDIT_MODE, isEditing)
        if (isEditing) {
            outState.putString(KEY_DRAFT_NAME, etEditName.text?.toString().orEmpty())
            outState.putString(KEY_DRAFT_HOURS, etEditHours.text?.toString().orEmpty())
            outState.putString(KEY_DRAFT_MINUTES, etEditMinutes.text?.toString().orEmpty())
            outState.putString(KEY_DRAFT_DESCRIPTION, etEditDescription.text?.toString().orEmpty())
            outState.putString(
                KEY_DRAFT_PHOTO_INTERVAL_DAYS,
                etEditPhotoIntervalDays.text?.toString().orEmpty(),
            )
            outState.putString(KEY_DRAFT_PHOTO_MODE, state.draftPhotoMode.name)
            outState.putString(KEY_DRAFT_REPLACED_URI, state.draftReplacedUri)
            outState.putString(KEY_DRAFT_SOIL_PREFERENCE, state.editSoilPreference.storageKey)
            outState.putBoolean(KEY_EDIT_USE_EXACT, editUseExactInterval)
            outState.putBoolean(KEY_EDIT_IS_CUSTOM_DAYS, editIsCustomWaterDays)
            outState.putInt(KEY_EDIT_WATER_DAYS, editSelectedWaterDays)
        }
    }

    override fun render(state: PlantDetailUiState) {
        latestState = state
        val isEditMode = state.mode == PlantDetailMode.EDIT
        val showContent = !state.isLoading

        pbLoading.visibility = if (state.isLoading) View.VISIBLE else View.GONE
        flPhotoRing.visibility = if (showContent) View.VISIBLE else View.GONE
        btnEdit.visibility = if (showContent && !isEditMode && !state.isReadOnly) View.VISIBLE else View.GONE
        btnDelete.visibility = if (showContent && !isEditMode && !state.isReadOnly) View.VISIBLE else View.GONE
        llEditPhotoActions.visibility = if (showContent && isEditMode && !state.isReadOnly) View.VISIBLE else View.GONE
        llViewModeSection.visibility = if (showContent && (!isEditMode || state.isReadOnly)) View.VISIBLE else View.GONE
        llEditModeSection.visibility = if (showContent && isEditMode && !state.isReadOnly) View.VISIBLE else View.GONE
        tvDetailDayStamp.visibility = if (showContent && !isEditMode && state.timelineEntries.isNotEmpty()) {
            View.VISIBLE
        } else {
            View.GONE
        }

        tvTitle.setText(if (isEditMode) R.string.plant_edit_title else R.string.plant_detail_title)
        backPressedCallback.isEnabled = showContent && isEditMode && !state.isMutating

        val interactiveEnabled = !state.isMutating
        btnEdit.isEnabled = interactiveEnabled
        btnEdit.alpha = if (interactiveEnabled) ALPHA_ENABLED else ALPHA_DISABLED_ICON
        btnDelete.isEnabled = interactiveEnabled
        btnDelete.alpha = if (interactiveEnabled) ALPHA_ENABLED else ALPHA_DISABLED_ICON

        if (!showContent) return

        val activeImageUri = if (isEditMode) state.editPreviewImageUri else state.imageUri
        renderPhotoIfChanged(activeImageUri)

        if (isEditMode) {
            renderEditControls(state)
        } else {
            isEditIntervalInitialized = false
            renderViewContent(state)
        }
    }

    override fun showNotice(notice: PlantDetailNotice) {
        if (notice == PlantDetailNotice.CHECK_IN_SAVED) {
            Toast.makeText(
                this,
                getString(R.string.msg_checkin_saved, latestState?.plantName.orEmpty()),
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        if (notice == PlantDetailNotice.SOIL_CHECK_SNOOZED) {
            // Detailed toast with plant name and snooze days is handled in showSoilCheckSnoozedNotice.
            return
        }
        if (notice == PlantDetailNotice.WATERING_RHYTHM_UPDATED) {
            val state = latestState
            val plantName = state?.plantName.orEmpty().ifBlank { getString(R.string.notification_default_plant_name) }
            val totalMinutes = ((state?.intervalParts?.hours ?: 0) * MINUTES_PER_HOUR) +
                (state?.intervalParts?.minutes ?: 0)
            val days = WateringTimeFormatter.approxIntervalDays(totalMinutes)
            val message = if (days == 1) {
                getString(R.string.msg_watering_rhythm_updated_single, plantName)
            } else {
                getString(R.string.msg_watering_rhythm_updated, plantName, days)
            }
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            return
        }
        val messageRes = when (notice) {
            PlantDetailNotice.SAVED -> R.string.msg_plant_updated
            PlantDetailNotice.SAVED_INEXACT_REMINDER -> R.string.msg_plant_updated_inexact
            PlantDetailNotice.WATERED -> R.string.msg_plant_watered
            PlantDetailNotice.WATERING_UNDONE -> R.string.msg_plant_watering_undone
            PlantDetailNotice.SOIL_CHECK_SNOOZED -> return
            PlantDetailNotice.WATERING_RHYTHM_UPDATED -> return
            PlantDetailNotice.DELETED -> R.string.msg_plant_deleted
            PlantDetailNotice.CHECK_IN_SAVED -> return
            PlantDetailNotice.DESCRIPTION_SAVED -> R.string.msg_description_saved
            PlantDetailNotice.RHYTHM_UPDATED -> R.string.msg_rhythm_updated
            PlantDetailNotice.SNAPSHOT_DELETED -> R.string.msg_snapshot_deleted
        }
        Toast.makeText(this, messageRes, Toast.LENGTH_SHORT).show()
    }

    override fun showSoilCheckSnoozedNotice(plantName: String, snoozeDays: Int) {
        val message = if (snoozeDays == 1) {
            getString(R.string.msg_soil_check_snoozed_single, plantName)
        } else {
            getString(R.string.msg_soil_check_snoozed, plantName, snoozeDays)
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun showAdaptiveRhythmSuggestion(
        plantName: String,
        currentDays: Int,
        suggestedDays: Int,
    ) {
        if (isFinishing || isDestroyed) return
        val message = if (suggestedDays == 1) {
            getString(R.string.dialog_adaptive_rhythm_message_single, plantName)
        } else {
            getString(R.string.dialog_adaptive_rhythm_message, plantName, suggestedDays)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_adaptive_rhythm_title)
            .setMessage(message)
            .setNegativeButton(getString(R.string.btn_adaptive_keep, currentDays), null)
            .setPositiveButton(getString(R.string.btn_adaptive_update, suggestedDays)) { _, _ ->
                presenter.onApplySuggestedRhythm(suggestedDays)
            }
            .show()
    }

    override fun showError(error: PlantDetailError) {
        val messageRes = when (error) {
            PlantDetailError.PLANT_NOT_FOUND -> R.string.err_plant_not_found
            PlantDetailError.NAME_EMPTY -> R.string.err_plant_name_empty
            PlantDetailError.NAME_TOO_LONG -> R.string.err_plant_name_too_long
            PlantDetailError.INTERVAL_EMPTY -> R.string.err_interval_empty
            PlantDetailError.INTERVAL_INVALID -> R.string.err_interval_invalid
            PlantDetailError.INTERVAL_EXCEEDS_MAX -> R.string.err_interval_exceeds_max
            PlantDetailError.PHOTO_PROCESS_FAILED -> R.string.err_photo_process_failed
            PlantDetailError.PHOTO_TOO_LARGE -> R.string.err_photo_too_large
            PlantDetailError.PHOTO_UPLOAD_FAILED -> R.string.err_photo_upload_failed
            PlantDetailError.LOAD_FAILED -> R.string.err_plant_load_failed
            PlantDetailError.SAVE_FAILED -> R.string.err_plant_save_failed
            PlantDetailError.WATER_FAILED -> R.string.err_plant_water_failed
            PlantDetailError.UNDO_FAILED -> R.string.err_plant_undo_failed
            PlantDetailError.DELETE_FAILED -> R.string.err_plant_delete_failed
            PlantDetailError.DESCRIPTION_TOO_LONG -> R.string.err_description_too_long
            PlantDetailError.PHOTO_INTERVAL_INVALID -> R.string.err_photo_interval_invalid
            PlantDetailError.CAPTION_TOO_LONG -> R.string.err_caption_too_long
            PlantDetailError.SNAPSHOT_DELETE_FAILED -> R.string.err_snapshot_delete_failed
        }
        Toast.makeText(this, messageRes, Toast.LENGTH_SHORT).show()
    }

    override fun showDeleteConfirmation(plantName: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_delete_plant_title)
            .setMessage(getString(R.string.dialog_delete_plant_message, plantName))
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_delete_confirm) { _, _ ->
                presenter.onConfirmDelete()
            }
            .show()
    }

    override fun showDeleteSnapshotConfirmation(photoId: String, dayNumber: Long) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_delete_snapshot_title)
            .setMessage(getString(R.string.dialog_delete_snapshot_message, dayNumber))
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_delete_confirm) { _, _ ->
                presenter.onConfirmDeleteSnapshot(photoId)
            }
            .show()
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

    override fun closeScreen() {
        finish()
    }

    private fun bindViews() {
        rootScroll = findViewById(R.id.scrollPlantDetail)
        tvTitle = findViewById(R.id.tvDetailTitle)
        btnEdit = findViewById(R.id.btnEditPlant)
        btnDelete = findViewById(R.id.btnDeletePlant)
        pbLoading = findViewById(R.id.pbDetailLoading)
        flPhotoRing = findViewById(R.id.flDetailPhotoRing)
        ivPlantPhoto = findViewById(R.id.ivDetailPlantPhoto)
        tvDetailDayStamp = findViewById(R.id.tvDetailDayStamp)
        llEditPhotoActions = findViewById(R.id.llEditPhotoActions)
        btnReplacePhoto = findViewById(R.id.btnReplacePhoto)
        btnRemovePhoto = findViewById(R.id.btnRemovePhoto)
        llViewModeSection = findViewById(R.id.llViewModeSection)
        tvPlantName = findViewById(R.id.tvDetailPlantName)
        llOwnerAttributionBadge = findViewById(R.id.llOwnerAttributionBadge)
        tvOwnerAttribution = findViewById(R.id.tvOwnerAttribution)
        llStatusBadge = findViewById(R.id.llDetailStatusBadge)
        ivStatusIcon = findViewById(R.id.ivDetailStatusIcon)
        tvStatusText = findViewById(R.id.tvDetailStatusText)
        tvIntervalValue = findViewById(R.id.tvDetailIntervalValue)
        tvLastWateredValue = findViewById(R.id.tvDetailLastWateredValue)
        tvDetailJournalStatValue = findViewById(R.id.tvDetailJournalStatValue)
        tvDetailSoilTargetTitle = findViewById(R.id.tvDetailSoilTargetTitle)
        tvDetailSoilTargetCue = findViewById(R.id.tvDetailSoilTargetCue)
        btnPrimaryWater = findViewById(R.id.btnPrimaryWaterAction)
        btnDetailSnoozeSoil = findViewById(R.id.btnDetailSnoozeSoil)
        flJournalPhotoFrame = findViewById(R.id.flJournalPhotoFrame)
        ivJournalPhoto = findViewById(R.id.ivJournalPhoto)
        tvJournalWordCount = findViewById(R.id.tvJournalWordCount)
        btnQuickEditNote = findViewById(R.id.btnQuickEditNote)
        tvDetailDescription = findViewById(R.id.tvDetailDescription)
        btnExpandJournal = findViewById(R.id.btnExpandJournal)
        cvDetailRhythmCard = findViewById(R.id.cvDetailRhythmCard)
        tvPhotoReminderStatus = findViewById(R.id.tvPhotoReminderStatus)
        tvCustomRhythmBadge = findViewById(R.id.tvCustomRhythmBadge)
        btnCompareGrowth = findViewById(R.id.btnCompareGrowth)
        btnSnapTimelinePhoto = findViewById(R.id.btnSnapTimelinePhoto)
        llTimelineEmpty = findViewById(R.id.llTimelineEmpty)
        rvTimelineSnapshots = findViewById(R.id.rvTimelineSnapshots)
        llEditModeSection = findViewById(R.id.llEditModeSection)
        etEditName = findViewById(R.id.etEditPlantName)
        llEditWaterRhythmChips = findViewById(R.id.llEditWaterRhythmChips)
        chipEditWaterCustom = findViewById(R.id.chipEditWaterCustom)
        etEditIntervalDays = findViewById(R.id.etEditIntervalDays)
        llEditExactInterval = findViewById(R.id.llEditExactInterval)
        etEditHours = findViewById(R.id.etEditIntervalHours)
        etEditMinutes = findViewById(R.id.etEditIntervalMinutes)
        tvEditToggleExactInterval = findViewById(R.id.tvEditToggleExactInterval)
        tvEditSoilTargetCue = findViewById(R.id.tvEditSoilTargetCue)
        etEditPhotoIntervalDays = findViewById(R.id.etEditPhotoIntervalDays)
        etEditDescription = findViewById(R.id.etEditDescription)
        btnCancelEdit = findViewById(R.id.btnCancelEdit)
        btnSaveEdit = findViewById(R.id.btnSaveEdit)

        editWaterPresetChips = listOf(
            2 to findViewById(R.id.chipEditWater2d),
            3 to findViewById(R.id.chipEditWater3d),
            5 to findViewById(R.id.chipEditWater5d),
            7 to findViewById(R.id.chipEditWater7d),
            14 to findViewById(R.id.chipEditWater14d),
        )
        editWaterPresetChips.forEach { (days, chip) ->
            chip.text = getString(R.string.rhythm_chip_days, days)
        }

        editSoilTargetChips = listOf(
            SoilPreference.SLIGHTLY_MOIST to findViewById(R.id.chipEditSoilMoist),
            SoilPreference.TOP_TWO_INCHES_DRY to findViewById(R.id.chipEditSoilTopDry),
            SoilPreference.COMPLETELY_DRY to findViewById(R.id.chipEditSoilBoneDry),
        )

        detailRhythmChips = listOf(
            2 to findViewById(R.id.chipDetail2d),
            4 to findViewById(R.id.chipDetail4d),
            7 to findViewById(R.id.chipDetail7d),
            14 to findViewById(R.id.chipDetail14d),
            0 to findViewById(R.id.chipDetailOff),
        )
        detailRhythmChips.forEach { (days, chip) ->
            chip.text = if (days == 0) {
                getString(R.string.rhythm_chip_off)
            } else {
                getString(R.string.rhythm_chip_days, days)
            }
        }
    }

    private fun setupListeners() {
        findViewById<View>(R.id.btnBack).setOnClickListener {
            val state = latestState
            if ((state?.mode == PlantDetailMode.EDIT) && !state.isMutating) {
                hideKeyboard(rootScroll)
                presenter.onCancelEditClicked()
            } else {
                finish()
            }
        }
        btnEdit.setOnClickListener { presenter.onEditClicked() }
        btnDelete.setOnClickListener { presenter.onDeleteClicked() }
        btnPrimaryWater.setOnClickListener { presenter.onPrimaryWaterActionClicked() }
        btnDetailSnoozeSoil.setOnClickListener { presenter.onSnoozeSoilCheckClicked() }
        btnQuickEditNote.setOnClickListener { showFieldJournalSheet() }
        btnExpandJournal.setOnClickListener {
            isJournalExpanded = !isJournalExpanded
            latestState?.let { renderJournalSection(it) }
        }
        btnCompareGrowth.setOnClickListener {
            val state = latestState ?: return@setOnClickListener
            if (state.timelineEntries.size >= 2) {
                PhotoCheckInSheetController.showGrowthCompareDialog(
                    context = this,
                    plantName = state.plantName,
                    originPhoto = state.timelineEntries.last(),
                    latestPhoto = state.timelineEntries.first(),
                )
            }
        }
        btnSnapTimelinePhoto.setOnClickListener { openCheckInSheet() }
        llTimelineEmpty.setOnClickListener { openCheckInSheet() }

        GlassMotion.attachSpringPress(btnPrimaryWater)
        GlassMotion.attachSpringPress(btnDetailSnoozeSoil)
        GlassMotion.attachSpringPress(btnQuickEditNote)
        GlassMotion.attachSpringPress(btnCompareGrowth)
        GlassMotion.attachSpringPress(btnSnapTimelinePhoto)

        editWaterPresetChips.forEach { (days, chip) ->
            GlassMotion.attachSpringPress(chip)
            chip.setOnClickListener {
                editUseExactInterval = false
                editIsCustomWaterDays = false
                editSelectedWaterDays = days
                syncHoursMinutesFromDays(days)
                latestState?.let { renderEditIntervalControls(it.isMutating) }
            }
        }
        GlassMotion.attachSpringPress(chipEditWaterCustom)
        chipEditWaterCustom.setOnClickListener {
            editUseExactInterval = false
            editIsCustomWaterDays = true
            if (etEditIntervalDays.text.isNullOrBlank()) {
                syncTextField(etEditIntervalDays, editSelectedWaterDays.toString())
            }
            latestState?.let { renderEditIntervalControls(it.isMutating) }
            etEditIntervalDays.requestFocus()
        }
        tvEditToggleExactInterval.setOnClickListener {
            editUseExactInterval = !editUseExactInterval
            if (!editUseExactInterval && !editIsCustomWaterDays) {
                syncHoursMinutesFromDays(editSelectedWaterDays)
            }
            latestState?.let { renderEditIntervalControls(it.isMutating) }
            if (editUseExactInterval) {
                etEditHours.requestFocus()
            }
        }
        editSoilTargetChips.forEach { (pref, chip) ->
            GlassMotion.attachSpringPress(chip)
            chip.setOnClickListener {
                presenter.onEditSoilPreferenceSelected(pref)
            }
        }

        etEditIntervalDays.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    if (!isBindingState && !editUseExactInterval && editIsCustomWaterDays) {
                        val (hours, minutes) = resolveCustomDaysToHoursMinutes(s?.toString().orEmpty())
                        isBindingState = true
                        etEditHours.setText(hours)
                        etEditMinutes.setText(minutes)
                        isBindingState = false
                        notifyEditDraftChanged()
                    }
                }
                override fun afterTextChanged(s: Editable?) = Unit
            },
        )

        detailRhythmChips.forEach { (days, chip) ->
            chip.setOnClickListener {
                presenter.onPhotoIntervalPresetSelected(days)
            }
        }

        val openGalleryForEdit = View.OnClickListener {
            if (latestState?.mode == PlantDetailMode.EDIT) {
                photoController.launchDirectGallery { uri ->
                    presenter.onPhotoSelected(uri)
                }
            } else if (latestState?.mode == PlantDetailMode.VIEW) {
                val latestEntry = latestState?.timelineEntries?.firstOrNull()
                if (latestEntry != null) {
                    PhotoCheckInSheetController.showPhotoLightbox(
                        this,
                        latestEntry,
                        latestState?.plantName.orEmpty(),
                    )
                } else if (!isReadOnlyMode) {
                    openCheckInSheet()
                }
            }
        }
        flPhotoRing.setOnClickListener(openGalleryForEdit)
        flJournalPhotoFrame.setOnClickListener(openGalleryForEdit)
        btnReplacePhoto.setOnClickListener(openGalleryForEdit)
        btnRemovePhoto.setOnClickListener { presenter.onRemovePhotoClicked() }

        btnCancelEdit.setOnClickListener {
            hideKeyboard(rootScroll)
            presenter.onCancelEditClicked()
        }
        btnSaveEdit.setOnClickListener { submitEdits() }

        etEditMinutes.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitEdits()
                true
            } else {
                false
            }
        }

        val draftWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!isBindingState) {
                    notifyEditDraftChanged()
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        etEditName.addTextChangedListener(draftWatcher)
        etEditHours.addTextChangedListener(draftWatcher)
        etEditMinutes.addTextChangedListener(draftWatcher)
        etEditPhotoIntervalDays.addTextChangedListener(draftWatcher)
        etEditDescription.addTextChangedListener(draftWatcher)
    }

    private fun openCheckInSheet() {
        val state = latestState ?: return
        photoController.show(
            plantName = state.plantName,
            photoIntervalDays = state.photoIntervalDays,
        ) { localUri, caption, onFinished ->
            presenter.onLogCheckInPhoto(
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

    private fun showFieldJournalSheet() {
        val state = latestState ?: return
        activeJournalSheet?.dismiss()
        val sheet = BottomSheetDialog(this)
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_field_journal, null)
        sheet.setContentView(view)
        (view.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        val ivPhoto = view.findViewById<ImageView>(R.id.ivJournalSheetPhoto)
        val tvSheetTitle = view.findViewById<TextView>(R.id.tvJournalSheetTitle)
        val tvWordCount = view.findViewById<TextView>(R.id.tvJournalSheetWordCount)
        val btnClose = view.findViewById<View>(R.id.btnCloseJournalSheet)
        val btnInsertDate = view.findViewById<TextView>(R.id.btnInsertJournalDate)
        val etInput = view.findViewById<EditText>(R.id.etJournalSheetInput)
        val btnSave = view.findViewById<Button>(R.id.btnSaveJournalSheet)

        GlassMotion.attachSpringPress(btnClose)
        GlassMotion.attachSpringPress(btnInsertDate)
        GlassMotion.attachSpringPress(btnSave)

        val thumbPx = (JOURNAL_THUMB_SIZE_DP * resources.displayMetrics.density).toInt()
        PlantImageLoader.loadThumbnail(ivPhoto, state.imageUri, thumbPx)
        tvSheetTitle.text = state.plantName

        val todayShort = SimpleDateFormat("MMM d", Locale.getDefault()).format(Date())
        btnInsertDate.text = getString(R.string.journal_insert_date, todayShort)

        fun updateLiveWordCount(text: String) {
            tvWordCount.text = getString(R.string.journal_open_meta, formatWordCount(text))
        }

        etInput.setText(state.description)
        etInput.setSelection(etInput.text?.length ?: 0)
        updateLiveWordCount(state.description)

        etInput.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    updateLiveWordCount(s?.toString().orEmpty())
                }
                override fun afterTextChanged(s: Editable?) = Unit
            },
        )

        btnInsertDate.setOnClickListener {
            val editable = etInput.text ?: return@setOnClickListener
            val start = etInput.selectionStart.coerceAtLeast(0).coerceAtMost(editable.length)
            val needsBreak = (start > 0) && (editable[start - 1] != '\n')
            val prefix = if (needsBreak) "\n\n$todayShort — " else "$todayShort — "
            editable.insert(start, prefix)
            etInput.setSelection((start + prefix.length).coerceAtMost(editable.length))
            etInput.requestFocus()
        }

        btnClose.setOnClickListener { sheet.dismiss() }
        btnSave.setOnClickListener {
            hideKeyboard(etInput)
            presenter.onQuickSaveDescription(etInput.text?.toString().orEmpty())
            sheet.dismiss()
        }

        activeJournalSheet = sheet
        sheet.setOnDismissListener {
            if (activeJournalSheet === sheet) activeJournalSheet = null
        }
        sheet.show()
    }

    private fun restoreDraftIfSaved(savedInstanceState: Bundle?) {
        if (savedInstanceState?.getBoolean(KEY_IS_EDIT_MODE, false) != true) return
        val modeName = savedInstanceState.getString(KEY_DRAFT_PHOTO_MODE)
        val photoMode = DraftPhotoMode.entries.firstOrNull { entry -> entry.name == modeName }
            ?: DraftPhotoMode.UNCHANGED
        val restoredSoil = SoilPreference.fromStorageKey(
            savedInstanceState.getString(KEY_DRAFT_SOIL_PREFERENCE),
        )
        editUseExactInterval = savedInstanceState.getBoolean(KEY_EDIT_USE_EXACT, false)
        editIsCustomWaterDays = savedInstanceState.getBoolean(KEY_EDIT_IS_CUSTOM_DAYS, false)
        editSelectedWaterDays = savedInstanceState.getInt(KEY_EDIT_WATER_DAYS, DEFAULT_EDIT_WATER_DAYS)
        isEditIntervalInitialized = true
        presenter.restoreEditDraft(
            name = savedInstanceState.getString(KEY_DRAFT_NAME).orEmpty(),
            hours = savedInstanceState.getString(KEY_DRAFT_HOURS).orEmpty(),
            minutes = savedInstanceState.getString(KEY_DRAFT_MINUTES).orEmpty(),
            photoMode = photoMode,
            replacedUri = savedInstanceState.getString(KEY_DRAFT_REPLACED_URI).orEmpty(),
            description = savedInstanceState.getString(KEY_DRAFT_DESCRIPTION).orEmpty(),
            photoIntervalDays = savedInstanceState.getString(
                KEY_DRAFT_PHOTO_INTERVAL_DAYS,
                GrowthTimelineFormatter.DEFAULT_PHOTO_INTERVAL_DAYS.toString(),
            ).orEmpty(),
            soilPreference = restoredSoil,
        )
    }

    private fun submitEdits() {
        hideKeyboard(rootScroll)
        val name = etEditName.text?.toString().orEmpty()
        val (hours, minutes) = if (!editUseExactInterval && editIsCustomWaterDays) {
            resolveCustomDaysToHoursMinutes(etEditIntervalDays.text?.toString().orEmpty())
        } else if (!editUseExactInterval) {
            (editSelectedWaterDays * HOURS_PER_DAY).toString() to "0"
        } else {
            etEditHours.text?.toString().orEmpty() to etEditMinutes.text?.toString().orEmpty()
        }
        val description = etEditDescription.text?.toString().orEmpty()
        val photoDays = etEditPhotoIntervalDays.text?.toString().orEmpty()
        val soilPreference = latestState?.editSoilPreference ?: SoilPreference.DEFAULT
        presenter.onSaveEditClicked(
            name = name,
            hours = hours,
            minutes = minutes,
            description = description,
            photoIntervalDays = photoDays,
            soilPreference = soilPreference,
        ) { localUri ->
            withContext(Dispatchers.IO) {
                PlantImageLoader.compressForUpload(applicationContext, localUri)
            }
        }
    }

    private fun renderPhotoIfChanged(uriString: String) {
        if (uriString == lastRenderedImageUri) return
        lastRenderedImageUri = uriString
        val heroPx = (HERO_PHOTO_SIZE_DP * resources.displayMetrics.density).toInt()
        val thumbPx = (JOURNAL_THUMB_SIZE_DP * resources.displayMetrics.density).toInt()
        PlantImageLoader.loadThumbnail(ivPlantPhoto, uriString, heroPx)
        PlantImageLoader.loadThumbnail(ivJournalPhoto, uriString, thumbPx)
    }

    private fun renderViewContent(state: PlantDetailUiState) {
        tvPlantName.text = state.plantName
        if (state.isReadOnly) {
            llOwnerAttributionBadge.visibility = View.VISIBLE
            tvOwnerAttribution.text = getString(
                R.string.circle_guest_attribution,
                state.ownerDisplayName.ifBlank { getString(R.string.notification_default_plant_name) },
            )
            btnPrimaryWater.visibility = View.GONE
            btnDetailSnoozeSoil.visibility = View.GONE
            btnQuickEditNote.visibility = View.GONE
            cvDetailRhythmCard.visibility = View.GONE
            btnSnapTimelinePhoto.visibility = View.GONE
            llTimelineEmpty.isClickable = false
        } else {
            llOwnerAttributionBadge.visibility = View.GONE
            btnPrimaryWater.visibility = View.VISIBLE
            btnQuickEditNote.visibility = View.VISIBLE
            cvDetailRhythmCard.visibility = View.VISIBLE
            btnSnapTimelinePhoto.visibility = View.VISIBLE
            llTimelineEmpty.isClickable = true
        }
        tvDetailSoilTargetTitle.setText(SoilPreferenceUi.titleRes(state.soilPreference))
        tvDetailSoilTargetCue.setText(SoilPreferenceUi.cueRes(state.soilPreference))
        tvStatusText.text = formatCountdown(state.countdown)
        tvDetailDayStamp.text = getString(R.string.timeline_stamp_day, state.currentDayNumber)

        val badgeBgRes = if (state.isWatered) {
            R.drawable.bg_status_badge
        } else {
            R.drawable.bg_status_badge_urgent
        }
        val badgeColorRes = if (state.isWatered) {
            R.color.status_badge_text
        } else {
            R.color.status_urgent_text
        }
        val badgeColor = ContextCompat.getColor(this, badgeColorRes)
        llStatusBadge.setBackgroundResource(badgeBgRes)
        tvStatusText.setTextColor(badgeColor)
        ImageViewCompat.setImageTintList(ivStatusIcon, ColorStateList.valueOf(badgeColor))

        tvIntervalValue.text = formatInterval(state.intervalParts)
        tvLastWateredValue.text = state.lastWateredTimeMillis?.let { timestamp ->
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                .format(Date(timestamp))
        } ?: getString(R.string.detail_never_watered)

        renderPrimaryWaterAction(state)

        // Field Journal
        renderJournalSection(state)

        // Growth Check-In Rhythm
        renderRhythmSection(state)

        // Growth Timeline
        btnSnapTimelinePhoto.isEnabled = !state.isMutating
        btnCompareGrowth.visibility = if (state.timelineEntries.size >= 2) View.VISIBLE else View.GONE
        if (state.timelineEntries.isEmpty()) {
            llTimelineEmpty.visibility = View.VISIBLE
            rvTimelineSnapshots.visibility = View.GONE
            snapshotAdapter.updateData(emptyList())
        } else {
            llTimelineEmpty.visibility = View.GONE
            rvTimelineSnapshots.visibility = View.VISIBLE
            snapshotAdapter.updateData(state.timelineEntries)
        }
    }

    private fun renderJournalSection(state: PlantDetailUiState) {
        val wordLabel = formatWordCount(state.description)
        tvDetailJournalStatValue.text = wordLabel
        tvJournalWordCount.text = getString(R.string.journal_open_meta, wordLabel)

        if (state.description.isNotBlank()) {
            tvDetailDescription.text = state.description
            tvDetailDescription.setTextColor(ContextCompat.getColor(this, R.color.dark_forest))
            btnQuickEditNote.setText(R.string.journal_btn_write)
            val isLong = (state.description.length > JOURNAL_COLLAPSE_THRESHOLD) ||
                (state.description.count { it == '\n' } >= JOURNAL_PREVIEW_MAX_LINES)
            if (isLong) {
                btnExpandJournal.visibility = View.VISIBLE
                tvDetailDescription.maxLines =
                    if (isJournalExpanded) Int.MAX_VALUE else JOURNAL_PREVIEW_MAX_LINES
                btnExpandJournal.setText(
                    if (isJournalExpanded) R.string.journal_show_less else R.string.journal_read_more,
                )
            } else {
                btnExpandJournal.visibility = View.GONE
                tvDetailDescription.maxLines = Int.MAX_VALUE
            }
        } else {
            tvDetailDescription.setText(R.string.empty_field_notes)
            tvDetailDescription.setTextColor(ContextCompat.getColor(this, R.color.text_muted))
            tvDetailDescription.maxLines = Int.MAX_VALUE
            btnExpandJournal.visibility = View.GONE
            btnQuickEditNote.setText(R.string.journal_btn_write)
        }
        btnQuickEditNote.isEnabled = !state.isMutating
    }

    private fun formatWordCount(text: String): String = when (val words = GrowthTimelineFormatter.countWords(text)) {
        0 -> getString(R.string.journal_word_count_empty)
        1 -> getString(R.string.journal_word_count_single)
        else -> getString(R.string.journal_word_count, words)
    }

    private fun renderRhythmSection(state: PlantDetailUiState) {
        when (val status = state.photoCheckInStatus) {
            PhotoCheckInStatus.Disabled -> {
                tvPhotoReminderStatus.setText(R.string.rhythm_status_off)
                tvPhotoReminderStatus.setBackgroundResource(R.drawable.bg_specimen_mat)
                tvPhotoReminderStatus.setTextColor(ContextCompat.getColor(this, R.color.text_muted))
            }
            PhotoCheckInStatus.NeedsFirstPhoto -> {
                tvPhotoReminderStatus.setText(R.string.rhythm_status_first)
                tvPhotoReminderStatus.setBackgroundResource(R.drawable.bg_terracotta_badge)
                tvPhotoReminderStatus.setTextColor(ContextCompat.getColor(this, R.color.terracotta_tonal_text))
            }
            PhotoCheckInStatus.DueNow -> {
                tvPhotoReminderStatus.setText(R.string.rhythm_status_due)
                tvPhotoReminderStatus.setBackgroundResource(R.drawable.bg_terracotta_badge)
                tvPhotoReminderStatus.setTextColor(ContextCompat.getColor(this, R.color.terracotta_tonal_text))
            }
            is PhotoCheckInStatus.Upcoming -> {
                tvPhotoReminderStatus.text = if (status.days > 0L) {
                    getString(R.string.rhythm_status_upcoming_days, status.days, status.hours)
                } else {
                    getString(R.string.rhythm_status_upcoming_hours, status.hours.coerceAtLeast(1L))
                }
                tvPhotoReminderStatus.setBackgroundResource(R.drawable.bg_status_badge)
                tvPhotoReminderStatus.setTextColor(ContextCompat.getColor(this, R.color.status_badge_text))
            }
        }

        val matchesPreset = detailRhythmChips.any { (days, _) -> days == state.photoIntervalDays }
        detailRhythmChips.forEach { (days, chip) ->
            val selected = days == state.photoIntervalDays
            chip.setBackgroundResource(
                if (selected) R.drawable.bg_rhythm_chip_selected else R.drawable.bg_rhythm_chip_unselected,
            )
            chip.setTextColor(
                ContextCompat.getColor(this, if (selected) R.color.white else R.color.dark_forest),
            )
            chip.isEnabled = !state.isMutating
        }

        if (!matchesPreset && state.photoIntervalDays > 0) {
            tvCustomRhythmBadge.visibility = View.VISIBLE
            tvCustomRhythmBadge.text = getString(R.string.timeline_meta_rhythm, state.photoIntervalDays)
        } else {
            tvCustomRhythmBadge.visibility = View.GONE
        }
    }

    private fun renderPrimaryWaterAction(state: PlantDetailUiState) {
        val action = state.primaryAction
        val isMutating = state.isMutating
        when (action) {
            PrimaryWaterAction.WATER_NOW -> {
                btnPrimaryWater.setText(R.string.btn_water)
                btnPrimaryWater.setBackgroundResource(R.drawable.bg_rounded_green)
                btnPrimaryWater.setTextColor(ContextCompat.getColor(this, R.color.white))
                btnPrimaryWater.isEnabled = !isMutating
                btnPrimaryWater.alpha = if (isMutating) ALPHA_DISABLED_BUTTON else ALPHA_ENABLED
            }
            PrimaryWaterAction.UNDO_WATERING -> {
                btnPrimaryWater.setText(R.string.btn_waiting_undo)
                btnPrimaryWater.setBackgroundResource(R.drawable.bg_rounded_light_green)
                btnPrimaryWater.setTextColor(
                    ContextCompat.getColor(this, R.color.brand_green_tonal_text),
                )
                btnPrimaryWater.isEnabled = !isMutating
                btnPrimaryWater.alpha = if (isMutating) ALPHA_DISABLED_BUTTON else ALPHA_ENABLED
            }
            PrimaryWaterAction.WAITING_LOCKED -> {
                btnPrimaryWater.setText(R.string.btn_waiting)
                btnPrimaryWater.setBackgroundResource(R.drawable.bg_rounded_light_green)
                btnPrimaryWater.setTextColor(
                    ContextCompat.getColor(this, R.color.brand_green_tonal_text),
                )
                btnPrimaryWater.isEnabled = false
                btnPrimaryWater.alpha = ALPHA_DISABLED_BUTTON
            }
        }

        val showSnooze = !state.isReadOnly && (action == PrimaryWaterAction.WATER_NOW)
        btnDetailSnoozeSoil.visibility = if (showSnooze) View.VISIBLE else View.GONE
        if (showSnooze) {
            btnDetailSnoozeSoil.text = getString(R.string.btn_still_damp_format, state.snoozeDays)
            btnDetailSnoozeSoil.isEnabled = !isMutating
            btnDetailSnoozeSoil.alpha = if (isMutating) ALPHA_DISABLED_BUTTON else ALPHA_ENABLED
        }
    }

    private fun renderEditControls(state: PlantDetailUiState) {
        syncTextField(etEditName, state.editNameInput)
        syncTextField(etEditHours, state.editHoursInput)
        syncTextField(etEditMinutes, state.editMinutesInput)
        syncTextField(etEditPhotoIntervalDays, state.editPhotoIntervalDaysInput)
        syncTextField(etEditDescription, state.editDescriptionInput)

        if (!isEditIntervalInitialized) {
            initializeEditIntervalMode(state.editHoursInput, state.editMinutesInput)
            isEditIntervalInitialized = true
        }
        renderEditIntervalControls(state.isMutating)
        renderEditSoilTargetChips(state.editSoilPreference, state.isMutating)

        val enabled = !state.isMutating
        etEditName.isEnabled = enabled
        etEditIntervalDays.isEnabled = enabled
        etEditHours.isEnabled = enabled
        etEditMinutes.isEnabled = enabled
        tvEditToggleExactInterval.isEnabled = enabled
        etEditPhotoIntervalDays.isEnabled = enabled
        etEditDescription.isEnabled = enabled
        btnReplacePhoto.isEnabled = enabled
        btnReplacePhoto.alpha = if (enabled) ALPHA_ENABLED else ALPHA_DISABLED_BUTTON
        btnRemovePhoto.isEnabled = state.canRemovePhotoInEdit
        btnRemovePhoto.alpha = if (state.canRemovePhotoInEdit) ALPHA_ENABLED else ALPHA_DISABLED_BUTTON
        btnCancelEdit.isEnabled = enabled
        btnCancelEdit.alpha = if (enabled) ALPHA_ENABLED else ALPHA_DISABLED_BUTTON
        btnSaveEdit.isEnabled = enabled
        btnSaveEdit.alpha = if (enabled) ALPHA_ENABLED else ALPHA_DISABLED_BUTTON
        btnSaveEdit.setText(if (state.isMutating) R.string.btn_saving_plant else R.string.btn_save_changes)
    }

    private fun initializeEditIntervalMode(rawHours: String, rawMinutes: String) {
        val trimmedH = rawHours.trim()
        val trimmedM = rawMinutes.trim()
        val hours = trimmedH.toIntOrNull() ?: 0
        val minutes = trimmedM.toIntOrNull() ?: 0
        when {
            (minutes == 0) && (hours >= HOURS_PER_DAY) && (hours % HOURS_PER_DAY == 0) -> {
                val days = hours / HOURS_PER_DAY
                editUseExactInterval = false
                if (days in EDIT_WATER_PRESET_DAYS) {
                    editIsCustomWaterDays = false
                    editSelectedWaterDays = days
                } else {
                    editIsCustomWaterDays = true
                    editSelectedWaterDays = days
                    syncTextField(etEditIntervalDays, days.toString())
                }
            }
            trimmedH.isEmpty() && trimmedM.isEmpty() -> {
                editUseExactInterval = false
                editIsCustomWaterDays = true
                syncTextField(etEditIntervalDays, "")
            }
            else -> {
                editUseExactInterval = true
            }
        }
    }

    private fun renderEditIntervalControls(isMutating: Boolean) {
        llEditWaterRhythmChips.visibility = if (editUseExactInterval) View.GONE else View.VISIBLE
        etEditIntervalDays.visibility =
            if (!editUseExactInterval && editIsCustomWaterDays) View.VISIBLE else View.GONE
        llEditExactInterval.visibility = if (editUseExactInterval) View.VISIBLE else View.GONE
        tvEditToggleExactInterval.setText(
            if (editUseExactInterval) R.string.toggle_use_days_presets else R.string.toggle_use_hours_minutes,
        )

        val selectedColor = ContextCompat.getColor(this, R.color.white)
        val unselectedColor = ContextCompat.getColor(this, R.color.dark_forest)
        editWaterPresetChips.forEach { (days, chip) ->
            val selected = !editUseExactInterval && !editIsCustomWaterDays && (days == editSelectedWaterDays)
            chip.setBackgroundResource(
                if (selected) R.drawable.bg_rhythm_chip_selected else R.drawable.bg_rhythm_chip_unselected,
            )
            chip.setTextColor(if (selected) selectedColor else unselectedColor)
            chip.isEnabled = !isMutating
        }
        val customSelected = !editUseExactInterval && editIsCustomWaterDays
        chipEditWaterCustom.setBackgroundResource(
            if (customSelected) R.drawable.bg_rhythm_chip_selected else R.drawable.bg_rhythm_chip_unselected,
        )
        chipEditWaterCustom.setTextColor(if (customSelected) selectedColor else unselectedColor)
        chipEditWaterCustom.isEnabled = !isMutating
    }

    private fun renderEditSoilTargetChips(selected: SoilPreference, isMutating: Boolean) {
        val selectedColor = ContextCompat.getColor(this, R.color.white)
        val unselectedColor = ContextCompat.getColor(this, R.color.dark_forest)
        editSoilTargetChips.forEach { (pref, chip) ->
            val isSelected = pref == selected
            chip.setBackgroundResource(
                if (isSelected) R.drawable.bg_rhythm_chip_selected else R.drawable.bg_rhythm_chip_unselected,
            )
            chip.setTextColor(if (isSelected) selectedColor else unselectedColor)
            chip.isEnabled = !isMutating
        }
        tvEditSoilTargetCue.setText(SoilPreferenceUi.cueRes(selected))
    }

    private fun syncHoursMinutesFromDays(days: Int) {
        isBindingState = true
        etEditHours.setText((days * HOURS_PER_DAY).toString())
        etEditMinutes.setText("0")
        isBindingState = false
        notifyEditDraftChanged()
    }

    private fun resolveCustomDaysToHoursMinutes(rawDays: String): Pair<String, String> =
        when (val result = PlantIntervalValidator.validateIntervalDays(rawDays)) {
            is IntervalValidationResult.Valid -> (result.totalMinutes / MINUTES_PER_HOUR).toString() to "0"
            is IntervalValidationResult.Invalid -> when (result.error) {
                IntervalValidationError.EMPTY -> "" to ""
                IntervalValidationError.INVALID_VALUE -> "0" to "0"
                IntervalValidationError.EXCEEDS_MAX -> "9999" to "0"
            }
        }

    private fun notifyEditDraftChanged() {
        presenter.onEditDraftChanged(
            name = etEditName.text?.toString().orEmpty(),
            hours = etEditHours.text?.toString().orEmpty(),
            minutes = etEditMinutes.text?.toString().orEmpty(),
            description = etEditDescription.text?.toString().orEmpty(),
            photoIntervalDays = etEditPhotoIntervalDays.text?.toString().orEmpty(),
            soilPreference = latestState?.editSoilPreference,
        )
    }

    private fun syncTextField(field: EditText, targetValue: String) {
        if (field.text?.toString() == targetValue) return
        isBindingState = true
        field.setText(targetValue)
        field.setSelection(targetValue.length)
        isBindingState = false
    }

    private fun formatCountdown(countdown: CountdownDisplay): String = when (countdown) {
        CountdownDisplay.Overdue -> getString(R.string.status_needs_water)
        is CountdownDisplay.DaysHours ->
            getString(R.string.status_in_days_hours, countdown.days, countdown.hours)
        is CountdownDisplay.HoursMinutes ->
            getString(R.string.status_in_hours_minutes, countdown.hours, countdown.minutes)
        is CountdownDisplay.MinutesSeconds ->
            getString(R.string.status_in_minutes_seconds, countdown.minutes, countdown.seconds)
        is CountdownDisplay.SecondsOnly ->
            getString(R.string.status_in_seconds, countdown.seconds)
    }

    private fun formatInterval(parts: IntervalParts): String = when {
        (parts.hours >= HOURS_PER_DAY) && (parts.hours % HOURS_PER_DAY == 0) && (parts.minutes == 0) ->
            getString(R.string.interval_days_only_format, parts.hours / HOURS_PER_DAY)
        (parts.hours >= HOURS_PER_DAY) && (parts.minutes == 0) ->
            getString(R.string.interval_days_hours_format, parts.hours / HOURS_PER_DAY, parts.hours % HOURS_PER_DAY)
        (parts.hours > 0) && (parts.minutes > 0) ->
            getString(R.string.interval_hours_minutes_format, parts.hours, parts.minutes)
        parts.hours > 0 ->
            getString(R.string.interval_hours_only_format, parts.hours)
        else ->
            getString(R.string.interval_minutes_only_format, parts.minutes)
    }

    companion object {
        const val EXTRA_PLANT_ID = "extra_plant_id"
        const val EXTRA_READ_ONLY = "extra_read_only"
        const val EXTRA_OWNER_DISPLAY_NAME = "extra_owner_display_name"

        private const val KEY_IS_EDIT_MODE = "key_is_edit_mode"
        private const val KEY_DRAFT_NAME = "key_draft_name"
        private const val KEY_DRAFT_HOURS = "key_draft_hours"
        private const val KEY_DRAFT_MINUTES = "key_draft_minutes"
        private const val KEY_DRAFT_DESCRIPTION = "key_draft_description"
        private const val KEY_DRAFT_PHOTO_INTERVAL_DAYS = "key_draft_photo_interval_days"
        private const val KEY_DRAFT_PHOTO_MODE = "key_draft_photo_mode"
        private const val KEY_DRAFT_REPLACED_URI = "key_draft_replaced_uri"
        private const val KEY_DRAFT_SOIL_PREFERENCE = "key_draft_soil_preference"
        private const val KEY_EDIT_USE_EXACT = "key_edit_use_exact"
        private const val KEY_EDIT_IS_CUSTOM_DAYS = "key_edit_is_custom_days"
        private const val KEY_EDIT_WATER_DAYS = "key_edit_water_days"
        private const val DEFAULT_EDIT_WATER_DAYS = 5
        private const val HOURS_PER_DAY = 24
        private const val MINUTES_PER_HOUR = 60
        private val EDIT_WATER_PRESET_DAYS = setOf(2, 3, 5, 7, 14)
        private const val TICK_INTERVAL_MS = 1_000L
        private const val HERO_PHOTO_SIZE_DP = 440
        private const val JOURNAL_THUMB_SIZE_DP = 112
        private const val JOURNAL_COLLAPSE_THRESHOLD = 220
        private const val JOURNAL_PREVIEW_MAX_LINES = 6
        private const val ALPHA_ENABLED = 1.0f
        private const val ALPHA_DISABLED_BUTTON = 0.7f
        private const val ALPHA_DISABLED_ICON = 0.4f

        /**
         * Creates an explicit internal intent to display and manage [plantId].
         */
        fun createIntent(context: Context, plantId: String): Intent =
            Intent(context, PlantDetailActivity::class.java).apply {
                putExtra(EXTRA_PLANT_ID, plantId)
            }

        /**
         * Creates a strict view-only intent for browsing a friend's shared plant journal.
         */
        fun createReadOnlyIntent(
            context: Context,
            plantId: String,
            ownerDisplayName: String,
        ): Intent = Intent(context, PlantDetailActivity::class.java).apply {
            putExtra(EXTRA_PLANT_ID, plantId)
            putExtra(EXTRA_READ_ONLY, true)
            putExtra(EXTRA_OWNER_DISPLAY_NAME, ownerDisplayName)
        }
    }
}
