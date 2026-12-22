package com.system.plantbuddy.feature.addplant

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.system.plantbuddy.R
import com.system.plantbuddy.data.RepositoryProvider
import com.system.plantbuddy.notification.WateringScheduler
import com.system.plantbuddy.ui.PlantImageLoader
import com.system.plantbuddy.ui.applyEdgeToEdgePadding
import com.system.plantbuddy.ui.configureEdgeToEdge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class git sAddPlantActivity : AppCompatActivity(), AddPlantContract.View {

    private lateinit var presenter: AddPlantContract.Presenter
    private lateinit var ivPlantPhoto: ImageView
    private lateinit var etPlantName: EditText
    private lateinit var etIntervalHours: EditText
    private lateinit var etIntervalMinutes: EditText
    private lateinit var btnSave: Button
    private var selectedImageUri: String = ""
    private var isSaving = false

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
                selectedImageUri = uri.toString()
                renderSelectedImage()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureEdgeToEdge(isDarkBackground = false)
        setContentView(R.layout.activity_add_plant)

        presenter = AddPlantPresenter(
            view = this,
            scheduler = WateringScheduler(applicationContext),
            scope = lifecycleScope,
            plantRepository = RepositoryProvider.plantRepository(),
            photoStorage = RepositoryProvider.plantPhotoStorage(),
        )

        findViewById<View>(R.id.scrollAddPlant).applyEdgeToEdgePadding(includeIme = true)

        ivPlantPhoto = findViewById(R.id.ivPlantPhoto)
        etPlantName = findViewById(R.id.etPlantName)
        etIntervalHours = findViewById(R.id.etIntervalHours)
        etIntervalMinutes = findViewById(R.id.etIntervalMinutes)
        btnSave = findViewById(R.id.btnSavePlant)
        val btnPickImage = findViewById<Button>(R.id.btnPickImage)
        val btnBack = findViewById<View>(R.id.btnBack)
        val flPhotoRing = findViewById<View>(R.id.flPhotoRing)

        selectedImageUri = savedInstanceState?.getString(KEY_SELECTED_IMAGE_URI).orEmpty()
        renderSelectedImage()

        btnBack.setOnClickListener {
            finish()
        }

        val openPhotoPicker = View.OnClickListener {
            pickImageLauncher.launch(arrayOf("image/*"))
        }
        btnPickImage.setOnClickListener(openPhotoPicker)
        flPhotoRing.setOnClickListener(openPhotoPicker)

        btnSave.setOnClickListener {
            submitPlant()
        }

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
    }

    private fun submitPlant() {
        if (isSaving) return
        isSaving = true
        val name = etPlantName.text?.toString().orEmpty()
        val hours = etIntervalHours.text?.toString().orEmpty()
        val minutes = etIntervalMinutes.text?.toString().orEmpty()
        val imageUri = selectedImageUri
        presenter.savePlant(
            name = name,
            hours = hours,
            minutes = minutes,
            imageUri = imageUri,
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
        private const val PREVIEW_SIZE_DP = 140
    }
}
