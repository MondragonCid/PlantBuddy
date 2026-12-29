package com.system.plantbuddy.feature.addplant

import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.system.plantbuddy.R
import com.system.plantbuddy.data.RepositoryProvider
import com.system.plantbuddy.data.model.SoilPreference
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import com.system.plantbuddy.domain.validator.IntervalValidationError
import com.system.plantbuddy.domain.validator.IntervalValidationResult
import com.system.plantbuddy.domain.validator.PlantIntervalValidator
import com.system.plantbuddy.notification.PhotoReminderScheduler
import com.system.plantbuddy.notification.WateringScheduler
import com.system.plantbuddy.ui.PhotoCheckInSheetController
import com.system.plantbuddy.ui.PlantImageLoader
import com.system.plantbuddy.ui.SoilPreferenceUi
import com.system.plantbuddy.ui.applyEdgeToEdgePadding
import com.system.plantbuddy.ui.configureEdgeToEdge
import com.system.plantbuddy.ui.glass.GlassMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AddPlantActivity : AppCompatActivity(), AddPlantContract.View {

    private lateinit var presenter: AddPlantContract.Presenter
    private lateinit var photoController: PhotoCheckInSheetController
    private lateinit var ivPlantPhoto: ImageView
    private lateinit var etPlantName: EditText
    private lateinit var llWaterRhythmChips: View
    private lateinit var etIntervalDays: EditText
    private lateinit var llExactIntervalInputs: View
    private lateinit var etIntervalHours: EditText
    private lateinit var etIntervalMinutes: EditText
    private lateinit var tvToggleExactInterval: TextView
    private lateinit var tvSoilTargetCue: TextView
    private lateinit var etPlantDescription: EditText
    private lateinit var btnSave: Button
    private lateinit var waterPresetChips: List<Pair<Int, TextView>>
    private lateinit var chipWaterCustom: TextView
    private lateinit var soilTargetChips: List<Pair<SoilPreference, TextView>>
    private lateinit var rhythmChips: List<Pair<Int, TextView>>

    private var selectedImageUri: String = ""
    private var selectedWaterIntervalDays: Int = DEFAULT_WATER_INTERVAL_DAYS
    private var isCustomWaterDays: Boolean = false
    private var useExactInterval: Boolean = false
    private var selectedSoilPreference: SoilPreference = SoilPreference.DEFAULT
    private var selectedPhotoIntervalDays: Int = GrowthTimelineFormatter.DEFAULT_PHOTO_INTERVAL_DAYS
    private var isSaving = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RepositoryProvider.init(applicationContext)
        configureEdgeToEdge(isDarkBackground = false)
        setContentView(R.layout.activity_add_plant)

        photoController = PhotoCheckInSheetController(this)
        PhotoReminderScheduler.ensureNotificationChannel(this)

        presenter = AddPlantPresenter(
            view = this,
            scheduler = WateringScheduler(applicationContext),
            scope = lifecycleScope,
            plantRepository = RepositoryProvider.plantRepository(),
            photoStorage = RepositoryProvider.plantPhotoStorage(),
            journalRepository = RepositoryProvider.plantJournalRepository(),
            photoReminderScheduler = PhotoReminderScheduler(applicationContext),
        )

        findViewById<View>(R.id.scrollAddPlant).applyEdgeToEdgePadding(includeIme = true)

        ivPlantPhoto = findViewById(R.id.ivPlantPhoto)
        etPlantName = findViewById(R.id.etPlantName)
        llWaterRhythmChips = findViewById(R.id.llWaterRhythmChips)
        etIntervalDays = findViewById(R.id.etIntervalDays)
        llExactIntervalInputs = findViewById(R.id.llExactIntervalInputs)
        etIntervalHours = findViewById(R.id.etIntervalHours)
        etIntervalMinutes = findViewById(R.id.etIntervalMinutes)
        tvToggleExactInterval = findViewById(R.id.tvToggleExactInterval)
        tvSoilTargetCue = findViewById(R.id.tvSoilTargetCue)
        etPlantDescription = findViewById(R.id.etPlantDescription)
        btnSave = findViewById(R.id.btnSavePlant)
        val btnTakePhoto = findViewById<Button>(R.id.btnTakePhoto)
        val btnPickImage = findViewById<Button>(R.id.btnPickImage)
        val btnBack = findViewById<View>(R.id.btnBack)
        val flPhotoRing = findViewById<View>(R.id.flPhotoRing)

        chipWaterCustom = findViewById(R.id.chipWaterCustom)
        waterPresetChips = listOf(
            2 to findViewById(R.id.chipWater2d),
            3 to findViewById(R.id.chipWater3d),
            5 to findViewById(R.id.chipWater5d),
            7 to findViewById(R.id.chipWater7d),
            14 to findViewById(R.id.chipWater14d),
        )
        waterPresetChips.forEach { (days, chip) ->
            chip.text = getString(R.string.rhythm_chip_days, days)
            GlassMotion.attachSpringPress(chip)
            chip.setOnClickListener {
                selectedWaterIntervalDays = days
                isCustomWaterDays = false
                useExactInterval = false
                renderWaterIntervalControls()
            }
        }
        GlassMotion.attachSpringPress(chipWaterCustom)
        chipWaterCustom.setOnClickListener {
            isCustomWaterDays = true
            useExactInterval = false
            renderWaterIntervalControls()
            etIntervalDays.requestFocus()
        }
        tvToggleExactInterval.setOnClickListener {
            useExactInterval = !useExactInterval
            renderWaterIntervalControls()
            if (useExactInterval) {
                etIntervalHours.requestFocus()
            }
        }

        soilTargetChips = listOf(
            SoilPreference.SLIGHTLY_MOIST to findViewById(R.id.chipSoilMoist),
            SoilPreference.TOP_TWO_INCHES_DRY to findViewById(R.id.chipSoilTopDry),
            SoilPreference.COMPLETELY_DRY to findViewById(R.id.chipSoilBoneDry),
        )
        soilTargetChips.forEach { (pref, chip) ->
            GlassMotion.attachSpringPress(chip)
            chip.setOnClickListener {
                selectedSoilPreference = pref
                renderSoilTargetChips()
            }
        }

        rhythmChips = listOf(
            2 to findViewById(R.id.chipAdd2d),
            4 to findViewById(R.id.chipAdd4d),
            7 to findViewById(R.id.chipAdd7d),
            14 to findViewById(R.id.chipAdd14d),
            0 to findViewById(R.id.chipAddOff),
        )
        rhythmChips.forEach { (days, chip) ->
            chip.text = if (days == 0) {
                getString(R.string.rhythm_chip_off)
            } else {
                getString(R.string.rhythm_chip_days, days)
            }
            GlassMotion.attachSpringPress(chip)
            chip.setOnClickListener {
                selectedPhotoIntervalDays = days
                renderRhythmChips()
            }
        }

        selectedImageUri = savedInstanceState?.getString(KEY_SELECTED_IMAGE_URI).orEmpty()
        selectedWaterIntervalDays = savedInstanceState?.getInt(
            KEY_SELECTED_WATER_DAYS,
            DEFAULT_WATER_INTERVAL_DAYS,
        ) ?: DEFAULT_WATER_INTERVAL_DAYS
        isCustomWaterDays = savedInstanceState?.getBoolean(KEY_IS_CUSTOM_WATER_DAYS, false) ?: false
        useExactInterval = savedInstanceState?.getBoolean(KEY_USE_EXACT_INTERVAL, false) ?: false
        selectedSoilPreference = SoilPreference.fromStorageKey(
            savedInstanceState?.getString(KEY_SELECTED_SOIL_PREFERENCE),
        )
        selectedPhotoIntervalDays = savedInstanceState?.getInt(
            KEY_SELECTED_PHOTO_INTERVAL_DAYS,
            GrowthTimelineFormatter.DEFAULT_PHOTO_INTERVAL_DAYS,
        ) ?: GrowthTimelineFormatter.DEFAULT_PHOTO_INTERVAL_DAYS
        renderSelectedImage()
        renderWaterIntervalControls()
        renderSoilTargetChips()
        renderRhythmChips()

        btnBack.setOnClickListener { finish() }

        val onPhotoPicked: (String) -> Unit = { uri ->
            selectedImageUri = uri
            renderSelectedImage()
        }
        btnTakePhoto.setOnClickListener {
            photoController.launchDirectCamera(onPhotoPicked)
        }
        flPhotoRing.setOnClickListener {
            photoController.launchDirectCamera(onPhotoPicked)
        }
        btnPickImage.setOnClickListener {
            photoController.launchDirectGallery(onPhotoPicked)
        }

        btnSave.setOnClickListener { submitPlant() }

        etIntervalMinutes.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitPlant()
                true
            } else {
                false
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SELECTED_IMAGE_URI, selectedImageUri)
        outState.putInt(KEY_SELECTED_WATER_DAYS, selectedWaterIntervalDays)
        outState.putBoolean(KEY_IS_CUSTOM_WATER_DAYS, isCustomWaterDays)
        outState.putBoolean(KEY_USE_EXACT_INTERVAL, useExactInterval)
        outState.putString(KEY_SELECTED_SOIL_PREFERENCE, selectedSoilPreference.storageKey)
        outState.putInt(KEY_SELECTED_PHOTO_INTERVAL_DAYS, selectedPhotoIntervalDays)
    }

    private fun renderWaterIntervalControls() {
        llWaterRhythmChips.visibility = if (useExactInterval) View.GONE else View.VISIBLE
        etIntervalDays.visibility = if (!useExactInterval && isCustomWaterDays) View.VISIBLE else View.GONE
        llExactIntervalInputs.visibility = if (useExactInterval) View.VISIBLE else View.GONE
        tvToggleExactInterval.setText(
            if (useExactInterval) R.string.toggle_use_days_presets else R.string.toggle_use_hours_minutes,
        )

        val selectedColor = ContextCompat.getColor(this, R.color.white)
        val unselectedColor = ContextCompat.getColor(this, R.color.dark_forest)
        waterPresetChips.forEach { (days, chip) ->
            val selected = !useExactInterval && !isCustomWaterDays && (days == selectedWaterIntervalDays)
            chip.setBackgroundResource(
                if (selected) R.drawable.bg_rhythm_chip_selected else R.drawable.bg_rhythm_chip_unselected,
            )
            chip.setTextColor(if (selected) selectedColor else unselectedColor)
        }
        val customSelected = !useExactInterval && isCustomWaterDays
        chipWaterCustom.setBackgroundResource(
            if (customSelected) R.drawable.bg_rhythm_chip_selected else R.drawable.bg_rhythm_chip_unselected,
        )
        chipWaterCustom.setTextColor(if (customSelected) selectedColor else unselectedColor)
    }

    private fun renderSoilTargetChips() {
        val selectedColor = ContextCompat.getColor(this, R.color.white)
        val unselectedColor = ContextCompat.getColor(this, R.color.dark_forest)
        soilTargetChips.forEach { (pref, chip) ->
            val selected = pref == selectedSoilPreference
            chip.setBackgroundResource(
                if (selected) R.drawable.bg_rhythm_chip_selected else R.drawable.bg_rhythm_chip_unselected,
            )
            chip.setTextColor(if (selected) selectedColor else unselectedColor)
        }
        tvSoilTargetCue.setText(SoilPreferenceUi.cueRes(selectedSoilPreference))
    }

    private fun renderRhythmChips() {
        rhythmChips.forEach { (days, chip) ->
            val selected = days == selectedPhotoIntervalDays
            chip.setBackgroundResource(
                if (selected) R.drawable.bg_rhythm_chip_selected else R.drawable.bg_rhythm_chip_unselected,
            )
            chip.setTextColor(
                ContextCompat.getColor(this, if (selected) R.color.white else R.color.dark_forest),
            )
        }
    }

    private fun resolveSubmittedInterval(): Pair<String, String> {
        if (useExactInterval) {
            return etIntervalHours.text?.toString().orEmpty() to
                etIntervalMinutes.text?.toString().orEmpty()
        }
        if (!isCustomWaterDays) {
            return (selectedWaterIntervalDays * HOURS_PER_DAY).toString() to "0"
        }
        val rawDays = etIntervalDays.text?.toString().orEmpty()
        return when (val result = PlantIntervalValidator.validateIntervalDays(rawDays)) {
            is IntervalValidationResult.Valid -> (result.totalMinutes / MINUTES_PER_HOUR).toString() to "0"
            is IntervalValidationResult.Invalid -> when (result.error) {
                IntervalValidationError.EMPTY -> "" to ""
                IntervalValidationError.INVALID_VALUE -> "0" to "0"
                IntervalValidationError.EXCEEDS_MAX -> "9999" to "0"
            }
        }
    }

    private fun submitPlant() {
        if (isSaving) return
        isSaving = true
        val name = etPlantName.text?.toString().orEmpty()
        val (hours, minutes) = resolveSubmittedInterval()
        val description = etPlantDescription.text?.toString().orEmpty()
        val imageUri = selectedImageUri
        val photoIntervalDays = selectedPhotoIntervalDays
        val soilPreference = selectedSoilPreference
        presenter.savePlant(
            name = name,
            hours = hours,
            minutes = minutes,
            imageUri = imageUri,
            description = description,
            photoIntervalDays = photoIntervalDays,
            soilPreference = soilPreference,
        ) {
            withContext(Dispatchers.IO) {
                PlantImageLoader.compressForUpload(applicationContext, imageUri)
            }
        }
    }

    private fun renderSelectedImage() {
        val targetSizePx = (PREVIEW_SIZE_DP * resources.displayMetrics.density).toInt()
        PlantImageLoader.loadThumbnail(ivPlantPhoto, selectedImageUri, targetSizePx)
    }

    override fun setSaving(isSaving: Boolean) {
        this.isSaving = isSaving
        btnSave.isEnabled = !isSaving
        btnSave.setText(if (isSaving) R.string.btn_saving_plant else R.string.btn_save_plant)
    }

    override fun showSuccess(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun showError(message: String) {
        setSaving(isSaving = false)
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun closeScreen() {
        finish()
    }

    companion object {
        private const val KEY_SELECTED_IMAGE_URI = "key_selected_image_uri"
        private const val KEY_SELECTED_WATER_DAYS = "key_selected_water_days"
        private const val KEY_IS_CUSTOM_WATER_DAYS = "key_is_custom_water_days"
        private const val KEY_USE_EXACT_INTERVAL = "key_use_exact_interval"
        private const val KEY_SELECTED_SOIL_PREFERENCE = "key_selected_soil_preference"
        private const val KEY_SELECTED_PHOTO_INTERVAL_DAYS = "key_selected_photo_interval_days"
        private const val DEFAULT_WATER_INTERVAL_DAYS = 5
        private const val HOURS_PER_DAY = 24
        private const val MINUTES_PER_HOUR = 60
        private const val PREVIEW_SIZE_DP = 140
    }
}
