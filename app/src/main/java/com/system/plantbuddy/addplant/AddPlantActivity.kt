package com.system.plantbuddy.addplant

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.system.plantbuddy.R

class AddPlantActivity : AppCompatActivity(), AddPlantContract.View {

    private lateinit var presenter: AddPlantPresenter
    private var selectedImageUri: Uri? = null
    private lateinit var ivPlantPhoto: ImageView

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            selectedImageUri = result.data?.data
            ivPlantPhoto.setImageURI(selectedImageUri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add_plant)

        presenter = AddPlantPresenter(this, this)

        ivPlantPhoto = findViewById(R.id.ivPlantPhoto)
        val etPlantName = findViewById<EditText>(R.id.etPlantName)
        val etIntervalHours = findViewById<EditText>(R.id.etIntervalHours)
        val etIntervalMinutes = findViewById<EditText>(R.id.etIntervalMinutes)
        val btnSave = findViewById<Button>(R.id.btnSavePlant)
        val btnPickImage = findViewById<Button>(R.id.btnPickImage)

        btnPickImage.setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
            }
            pickImageLauncher.launch(intent)
        }

        btnSave.setOnClickListener {
            val name = etPlantName.text.toString()
            val hours = etIntervalHours.text.toString()
            val minutes = etIntervalMinutes.text.toString()
            presenter.savePlant(name, hours, minutes, selectedImageUri?.toString() ?: "")
        }
    }

    override fun showSuccess(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun showError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun requestExactAlarmPermission() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            val intent = Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        }
    }

    override fun closeScreen() {
        finish()
    }
}