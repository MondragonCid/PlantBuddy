package com.system.plantbuddy.feature.plantdetail

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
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
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.system.plantbuddy.R
import com.system.plantbuddy.data.RepositoryProvider
import com.system.plantbuddy.domain.formatter.CountdownDisplay
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import com.system.plantbuddy.domain.formatter.IntervalParts
import com.system.plantbuddy.domain.formatter.PhotoCheckInStatus
import com.system.plantbuddy.domain.validator.PlantIntervalValidator
import com.system.plantbuddy.feature.auth.login.LoginActivity
import com.system.plantbuddy.notification.PhotoReminderScheduler
import com.system.plantbuddy.notification.WateringScheduler
import com.system.plantbuddy.ui.PhotoCheckInSheetController
import com.system.plantbuddy.ui.PlantImageLoader
import com.system.plantbuddy.ui.applyEdgeToEdgePadding
import com.system.plantbuddy.ui.configureEdgeToEdge
import com.system.plantbuddy.ui.hideKeyboard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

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
    private lateinit var btnPrimaryWater: Button
    private lateinit var btnQuickEditNote: TextView
    private lateinit var tvDetailDescription: TextView
    private lateinit var cvDetailRhythmCard: View
    private lateinit var tvPhotoReminderStatus: TextView
    private lateinit var tvCustomRhythmBadge: TextView
    private lateinit var detailRhythmChips: List<Pair<Int, TextView>>
    private lateinit var btnSnapTimelinePhoto: Button
    private lateinit var llTimelineEmpty: View
    private lateinit var rvTimelineSnapshots: RecyclerView
    private lateinit var llEditModeSection: View
    private lateinit var etEditName: EditText
    private lateinit var etEditHours: EditText
    private lateinit var etEditMinutes: EditText
    private lateinit var etEditPhotoIntervalDays: EditText
    private lateinit var etEditDescription: EditText
    private lateinit var btnCancelEdit: Button
    private lateinit var btnSaveEdit: Button

    private var isReadOnlyMode: Boolean = false
    private var ownerNameExtra: String = ""
    private var latestState: PlantDetailUiState? = null
    private var lastRenderedImageUri: String? = null
    private var isBindingState: Boolean = false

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
        val messageRes = when (notice) {
            PlantDetailNotice.SAVED -> R.string.msg_plant_updated
            PlantDetailNotice.SAVED_INEXACT_REMINDER -> R.string.msg_plant_updated_inexact
            PlantDetailNotice.WATERED -> R.string.msg_plant_watered
            PlantDetailNotice.WATERING_UNDONE -> R.string.msg_plant_watering_undone
            PlantDetailNotice.DELETED -> R.string.msg_plant_deleted
            PlantDetailNotice.CHECK_IN_SAVED -> return
            PlantDetailNotice.DESCRIPTION_SAVED -> R.string.msg_description_saved
            PlantDetailNotice.RHYTHM_UPDATED -> R.string.msg_rhythm_updated
            PlantDetailNotice.SNAPSHOT_DELETED -> R.string.msg_snapshot_deleted
        }
        Toast.makeText(this, messageRes, Toast.LENGTH_SHORT).show()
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
        btnPrimaryWater = findViewById(R.id.btnPrimaryWaterAction)
        btnQuickEditNote = findViewById(R.id.btnQuickEditNote)
        tvDetailDescription = findViewById(R.id.tvDetailDescription)
        cvDetailRhythmCard = findViewById(R.id.cvDetailRhythmCard)
        tvPhotoReminderStatus = findViewById(R.id.tvPhotoReminderStatus)
        tvCustomRhythmBadge = findViewById(R.id.tvCustomRhythmBadge)
        btnSnapTimelinePhoto = findViewById(R.id.btnSnapTimelinePhoto)
        llTimelineEmpty = findViewById(R.id.llTimelineEmpty)
        rvTimelineSnapshots = findViewById(R.id.rvTimelineSnapshots)
        llEditModeSection = findViewById(R.id.llEditModeSection)
        etEditName = findViewById(R.id.etEditPlantName)
        etEditHours = findViewById(R.id.etEditIntervalHours)
        etEditMinutes = findViewById(R.id.etEditIntervalMinutes)
        etEditPhotoIntervalDays = findViewById(R.id.etEditPhotoIntervalDays)
        etEditDescription = findViewById(R.id.etEditDescription)
        btnCancelEdit = findViewById(R.id.btnCancelEdit)
        btnSaveEdit = findViewById(R.id.btnSaveEdit)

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
        btnQuickEditNote.setOnClickListener { showQuickEditNoteDialog() }
        btnSnapTimelinePhoto.setOnClickListener { openCheckInSheet() }
        llTimelineEmpty.setOnClickListener { openCheckInSheet() }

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
                    presenter.onEditDraftChanged(
                        name = etEditName.text?.toString().orEmpty(),
                        hours = etEditHours.text?.toString().orEmpty(),
                        minutes = etEditMinutes.text?.toString().orEmpty(),
                        description = etEditDescription.text?.toString().orEmpty(),
                        photoIntervalDays = etEditPhotoIntervalDays.text?.toString().orEmpty(),
                    )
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

    private fun showQuickEditNoteDialog() {
        val state = latestState ?: return
        val paddingPx = (20 * resources.displayMetrics.density).toInt()
        val input = EditText(this).apply {
            setText(state.description)
            setSelection(text?.length ?: 0)
            hint = getString(R.string.dialog_edit_note_hint)
            setBackgroundResource(R.drawable.bg_input_field)
            setPadding(paddingPx, paddingPx / 2, paddingPx, paddingPx / 2)
            minLines = 3
            maxLines = 6
            filters = arrayOf(InputFilter.LengthFilter(GrowthTimelineFormatter.MAX_DESCRIPTION_LENGTH))
            setTextColor(ContextCompat.getColor(this@PlantDetailActivity, R.color.dark_forest))
            setHintTextColor(ContextCompat.getColor(this@PlantDetailActivity, R.color.text_hint))
        }
        val container = android.widget.FrameLayout(this).apply {
            setPadding(paddingPx, paddingPx / 2, paddingPx, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_edit_note_title)
            .setView(container)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_save_changes) { _, _ ->
                presenter.onQuickSaveDescription(input.text?.toString().orEmpty())
            }
            .show()
    }

    private fun restoreDraftIfSaved(savedInstanceState: Bundle?) {
        if (savedInstanceState?.getBoolean(KEY_IS_EDIT_MODE, false) != true) return
        val modeName = savedInstanceState.getString(KEY_DRAFT_PHOTO_MODE)
        val photoMode = DraftPhotoMode.entries.firstOrNull { entry -> entry.name == modeName }
            ?: DraftPhotoMode.UNCHANGED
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
        )
    }

    private fun submitEdits() {
        hideKeyboard(rootScroll)
        val name = etEditName.text?.toString().orEmpty()
        val hours = etEditHours.text?.toString().orEmpty()
        val minutes = etEditMinutes.text?.toString().orEmpty()
        val description = etEditDescription.text?.toString().orEmpty()
        val photoDays = etEditPhotoIntervalDays.text?.toString().orEmpty()
        presenter.onSaveEditClicked(
            name = name,
            hours = hours,
            minutes = minutes,
            description = description,
            photoIntervalDays = photoDays,
        ) { localUri ->
            withContext(Dispatchers.IO) {
                PlantImageLoader.compressForUpload(applicationContext, localUri)
            }
        }
    }

    private fun renderPhotoIfChanged(uriString: String) {
        if (uriString == lastRenderedImageUri) return
        lastRenderedImageUri = uriString
        val targetSizePx = (HERO_PHOTO_SIZE_DP * resources.displayMetrics.density).toInt()
        PlantImageLoader.loadThumbnail(ivPlantPhoto, uriString, targetSizePx)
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

        renderPrimaryWaterAction(state.primaryAction, state.isMutating)

        // Field Notes
        if (state.description.isNotBlank()) {
            tvDetailDescription.text = state.description
            tvDetailDescription.setTextColor(ContextCompat.getColor(this, R.color.dark_forest))
            btnQuickEditNote.setText(R.string.btn_edit_note)
        } else {
            tvDetailDescription.setText(R.string.empty_field_notes)
            tvDetailDescription.setTextColor(ContextCompat.getColor(this, R.color.text_muted))
            btnQuickEditNote.setText(R.string.btn_add_note)
        }
        btnQuickEditNote.isEnabled = !state.isMutating

        // Growth Check-In Rhythm
        renderRhythmSection(state)

        // Growth Timeline
        btnSnapTimelinePhoto.isEnabled = !state.isMutating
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

    private fun renderPrimaryWaterAction(action: PrimaryWaterAction, isMutating: Boolean) {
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
    }

    private fun renderEditControls(state: PlantDetailUiState) {
        syncTextField(etEditName, state.editNameInput)
        syncTextField(etEditHours, state.editHoursInput)
        syncTextField(etEditMinutes, state.editMinutesInput)
        syncTextField(etEditPhotoIntervalDays, state.editPhotoIntervalDaysInput)
        syncTextField(etEditDescription, state.editDescriptionInput)

        val enabled = !state.isMutating
        etEditName.isEnabled = enabled
        etEditHours.isEnabled = enabled
        etEditMinutes.isEnabled = enabled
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
        private const val TICK_INTERVAL_MS = 1_000L
        private const val HERO_PHOTO_SIZE_DP = 176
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
