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
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import com.system.plantbuddy.notification.PhotoReminderScheduler
import com.system.plantbuddy.notification.WateringScheduler
import com.system.plantbuddy.ui.PhotoCheckInSheetController
import com.system.plantbuddy.ui.PlantImageLoader
import com.system.plantbuddy.ui.applyEdgeToEdgePadding
import com.system.plantbuddy.ui.configureEdgeToEdge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AddPlantActivity : AppCompatActivity(), AddPlantContract.View {

    private lateinit var presenter: AddPlantContract.Presenter
    private lateinit var photoController: PhotoCheckInSheetController
    private lateinit var ivPlantPhoto: ImageView
    private lateinit var etPlantName: EditText
    private lateinit var etIntervalHours: EditText
    private lateinit var etIntervalMinutes: EditText
    private lateinit var etPlantDescription: EditText
    private lateinit var btnSave: Button
    private lateinit var rhythmChips: List<Pair<Int, TextView>>

    private var selectedImageUri: String = ""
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
        etIntervalHours = findViewById(R.id.etIntervalHours)
        etIntervalMinutes = findViewById(R.id.etIntervalMinutes)
        etPlantDescription = findViewById(R.id.etPlantDescription)
        btnSave = findViewById(R.id.btnSavePlant)
        val btnTakePhoto = findViewById<Button>(R.id.btnTakePhoto)
        val btnPickImage = findViewById<Button>(R.id.btnPickImage)
        val btnBack = findViewById<View>(R.id.btnBack)
        val flPhotoRing = findViewById<View>(R.id.flPhotoRing)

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
            chip.setOnClickListener {
                selectedPhotoIntervalDays = days
                renderRhythmChips()
            }
        }

        selectedImageUri = savedInstanceState?.getString(KEY_SELECTED_IMAGE_URI).orEmpty()
        selectedPhotoIntervalDays = savedInstanceState?.getInt(
            KEY_SELECTED_PHOTO_INTERVAL_DAYS,
            GrowthTimelineFormatter.DEFAULT_PHOTO_INTERVAL_DAYS,
        ) ?: GrowthTimelineFormatter.DEFAULT_PHOTO_INTERVAL_DAYS
        renderSelectedImage()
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
        outState.putInt(KEY_SELECTED_PHOTO_INTERVAL_DAYS, selectedPhotoIntervalDays)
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

    private fun submitPlant() {
        if (isSaving) return
        isSaving = true
        val name = etPlantName.text?.toString().orEmpty()
        val hours = etIntervalHours.text?.toString().orEmpty()
        val minutes = etIntervalMinutes.text?.toString().orEmpty()
        val description = etPlantDescription.text?.toString().orEmpty()
        val imageUri = selectedImageUri
        val photoIntervalDays = selectedPhotoIntervalDays
        presenter.savePlant(
            name = name,
            hours = hours,
            minutes = minutes,
            imageUri = imageUri,
            description = description,
            photoIntervalDays = photoIntervalDays,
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
        private const val KEY_SELECTED_PHOTO_INTERVAL_DAYS = "key_selected_photo_interval_days"
        private const val PREVIEW_SIZE_DP = 140
    }
}
