package com.system.plantbuddy.feature.plantdetail

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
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
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.system.plantbuddy.R
import com.system.plantbuddy.data.RepositoryProvider
import com.system.plantbuddy.domain.CountdownDisplay
import com.system.plantbuddy.domain.IntervalParts
import com.system.plantbuddy.domain.PlantIntervalValidator
import com.system.plantbuddy.feature.auth.login.LoginActivity
import com.system.plantbuddy.notification.WateringScheduler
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
    private lateinit var rootScroll: View
    private lateinit var tvTitle: TextView
    private lateinit var btnEdit: View
    private lateinit var btnDelete: View
    private lateinit var pbLoading: ProgressBar
    private lateinit var flPhotoRing: View
    private lateinit var ivPlantPhoto: ImageView
    private lateinit var llEditPhotoActions: View
    private lateinit var btnReplacePhoto: Button
    private lateinit var btnRemovePhoto: Button
    private lateinit var llViewModeSection: View
    private lateinit var tvPlantName: TextView
    private lateinit var llStatusBadge: View
    private lateinit var ivStatusIcon: ImageView
    private lateinit var tvStatusText: TextView
    private lateinit var tvIntervalValue: TextView
    private lateinit var tvLastWateredValue: TextView
    private lateinit var btnPrimaryWater: Button
    private lateinit var llEditModeSection: View
    private lateinit var etEditName: EditText
    private lateinit var etEditHours: EditText
    private lateinit var etEditMinutes: EditText
    private lateinit var btnCancelEdit: Button
    private lateinit var btnSaveEdit: Button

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

    private val pickImageLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                } catch (_: SecurityException) {
                    // Best-effort persistable grant; URI remains usable for the current session.
                }
                presenter.onPhotoSelected(uri.toString())
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val plantId = intent?.getStringExtra(EXTRA_PLANT_ID)
        if (!PlantIntervalValidator.isValidPlantId(plantId)) {
            finish()
            return
        }

        configureEdgeToEdge(isDarkBackground = false)
        setContentView(R.layout.activity_plant_detail)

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
        )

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
        btnEdit.visibility = if (showContent && !isEditMode) View.VISIBLE else View.GONE
        btnDelete.visibility = if (showContent && !isEditMode) View.VISIBLE else View.GONE
        llEditPhotoActions.visibility = if (showContent && isEditMode) View.VISIBLE else View.GONE
        llViewModeSection.visibility = if (showContent && !isEditMode) View.VISIBLE else View.GONE
        llEditModeSection.visibility = if (showContent && isEditMode) View.VISIBLE else View.GONE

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
        val messageRes = when (notice) {
            PlantDetailNotice.SAVED -> R.string.msg_plant_updated
            PlantDetailNotice.SAVED_INEXACT_REMINDER -> R.string.msg_plant_updated_inexact
            PlantDetailNotice.WATERED -> R.string.msg_plant_watered
            PlantDetailNotice.WATERING_UNDONE -> R.string.msg_plant_watering_undone
            PlantDetailNotice.DELETED -> R.string.msg_plant_deleted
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
        llEditPhotoActions = findViewById(R.id.llEditPhotoActions)
        btnReplacePhoto = findViewById(R.id.btnReplacePhoto)
        btnRemovePhoto = findViewById(R.id.btnRemovePhoto)
        llViewModeSection = findViewById(R.id.llViewModeSection)
        tvPlantName = findViewById(R.id.tvDetailPlantName)
        llStatusBadge = findViewById(R.id.llDetailStatusBadge)
        ivStatusIcon = findViewById(R.id.ivDetailStatusIcon)
        tvStatusText = findViewById(R.id.tvDetailStatusText)
        tvIntervalValue = findViewById(R.id.tvDetailIntervalValue)
        tvLastWateredValue = findViewById(R.id.tvDetailLastWateredValue)
        btnPrimaryWater = findViewById(R.id.btnPrimaryWaterAction)
        llEditModeSection = findViewById(R.id.llEditModeSection)
        etEditName = findViewById(R.id.etEditPlantName)
        etEditHours = findViewById(R.id.etEditIntervalHours)
        etEditMinutes = findViewById(R.id.etEditIntervalMinutes)
        btnCancelEdit = findViewById(R.id.btnCancelEdit)
        btnSaveEdit = findViewById(R.id.btnSaveEdit)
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

        val openPhotoPicker = View.OnClickListener {
            if (latestState?.mode == PlantDetailMode.EDIT) {
                pickImageLauncher.launch(arrayOf(IMAGE_MIME_FILTER))
            }
        }
        flPhotoRing.setOnClickListener(openPhotoPicker)
        btnReplacePhoto.setOnClickListener(openPhotoPicker)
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
                    )
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        etEditName.addTextChangedListener(draftWatcher)
        etEditHours.addTextChangedListener(draftWatcher)
        etEditMinutes.addTextChangedListener(draftWatcher)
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
        )
    }

    private fun submitEdits() {
        hideKeyboard(rootScroll)
        val name = etEditName.text?.toString().orEmpty()
        val hours = etEditHours.text?.toString().orEmpty()
        val minutes = etEditMinutes.text?.toString().orEmpty()
        presenter.onSaveEditClicked(name = name, hours = hours, minutes = minutes) { localUri ->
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
        tvStatusText.text = formatCountdown(state.countdown)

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

        val enabled = !state.isMutating
        etEditName.isEnabled = enabled
        etEditHours.isEnabled = enabled
        etEditMinutes.isEnabled = enabled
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

        private const val KEY_IS_EDIT_MODE = "key_is_edit_mode"
        private const val KEY_DRAFT_NAME = "key_draft_name"
        private const val KEY_DRAFT_HOURS = "key_draft_hours"
        private const val KEY_DRAFT_MINUTES = "key_draft_minutes"
        private const val KEY_DRAFT_PHOTO_MODE = "key_draft_photo_mode"
        private const val KEY_DRAFT_REPLACED_URI = "key_draft_replaced_uri"
        private const val IMAGE_MIME_FILTER = "image/*"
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
    }
}
