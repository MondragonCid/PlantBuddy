package com.system.plantbuddy.ui

import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.system.plantbuddy.R
import com.system.plantbuddy.domain.formatter.AnnotatedPlantPhoto
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.UUID

/**
 * Reusable, lifecycle-safe bottom sheet controller supporting both system camera capture
 * (via [FileProvider], requiring zero CAMERA runtime permission) and gallery document selection.
 *
 * Instantiate during [AppCompatActivity.onCreate] so activity result launchers register safely.
 */
class PhotoCheckInSheetController(
    private val activity: AppCompatActivity,
) {
    private var activeSheet: BottomSheetDialog? = null
    private var activePreviewView: ImageView? = null
    private var activeSaveButton: Button? = null
    private var selectedPhotoUri: String = ""
    private var pendingCameraFile: File? = null
    private var pendingCameraUri: Uri? = null
    private var onDirectImagePicked: ((String) -> Unit)? = null

    private val takePictureLauncher: ActivityResultLauncher<Uri> =
        activity.registerForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
            val file = pendingCameraFile
            val uri = pendingCameraUri
            pendingCameraFile = null
            pendingCameraUri = null
            if (captured && (uri != null)) {
                val uriString = uri.toString()
                val directCallback = onDirectImagePicked
                if (directCallback != null) {
                    onDirectImagePicked = null
                    directCallback(uriString)
                } else {
                    selectedPhotoUri = uriString
                    updatePreview(uriString)
                }
            } else {
                file?.delete()
                onDirectImagePicked = null
            }
        }

    private val pickGalleryLauncher: ActivityResultLauncher<Array<String>> =
        activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                try {
                    activity.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                } catch (_: SecurityException) {
                    // Best-effort persistable grant; URI remains readable for the session.
                }
                val uriString = uri.toString()
                val directCallback = onDirectImagePicked
                if (directCallback != null) {
                    onDirectImagePicked = null
                    directCallback(uriString)
                } else {
                    selectedPhotoUri = uriString
                    updatePreview(uriString)
                }
            } else {
                onDirectImagePicked = null
            }
        }

    fun launchDirectCamera(onResult: (String) -> Unit) {
        onDirectImagePicked = onResult
        launchCameraInternal(fallbackToGallery = true)
    }

    fun launchDirectGallery(onResult: (String) -> Unit) {
        onDirectImagePicked = onResult
        pickGalleryLauncher.launch(arrayOf(IMAGE_MIME_FILTER))
    }

    fun show(
        plantName: String,
        photoIntervalDays: Int,
        onSubmit: (localUri: String, caption: String, onFinished: (Boolean) -> Unit) -> Unit,
    ) {
        activeSheet?.dismiss()
        selectedPhotoUri = ""
        onDirectImagePicked = null

        val sheet = BottomSheetDialog(activity)
        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_photo_check_in, null)
        sheet.setContentView(view)
        (view.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        val tvSubtitle = view.findViewById<TextView>(R.id.tvCheckInSubtitle)
        val btnClose = view.findViewById<ImageButton>(R.id.btnCloseCheckIn)
        val ivPreview = view.findViewById<ImageView>(R.id.ivCheckInPreview)
        val flPreview = view.findViewById<View>(R.id.flCheckInPreview)
        val btnTakePhoto = view.findViewById<Button>(R.id.btnSheetTakePhoto)
        val btnPickGallery = view.findViewById<Button>(R.id.btnSheetPickGallery)
        val etCaption = view.findViewById<EditText>(R.id.etCheckInCaption)
        val btnSave = view.findViewById<Button>(R.id.btnConfirmCheckIn)

        activeSheet = sheet
        activePreviewView = ivPreview
        activeSaveButton = btnSave

        tvSubtitle.text = if (photoIntervalDays > 0) {
            activity.getString(R.string.checkin_sheet_subtitle_with_rhythm, plantName, photoIntervalDays)
        } else {
            activity.getString(R.string.checkin_sheet_subtitle, plantName)
        }

        btnClose.setOnClickListener { sheet.dismiss() }
        val takePhotoAction = View.OnClickListener {
            onDirectImagePicked = null
            launchCameraInternal(fallbackToGallery = true)
        }
        btnTakePhoto.setOnClickListener(takePhotoAction)
        flPreview.setOnClickListener(takePhotoAction)
        btnPickGallery.setOnClickListener {
            onDirectImagePicked = null
            pickGalleryLauncher.launch(arrayOf(IMAGE_MIME_FILTER))
        }

        btnSave.setOnClickListener {
            if (selectedPhotoUri.isBlank()) {
                Toast.makeText(activity, R.string.err_checkin_choose_photo, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val caption = etCaption.text?.toString().orEmpty()
            btnSave.isEnabled = false
            btnSave.alpha = DISABLED_ALPHA
            btnSave.setText(R.string.btn_saving_to_journal)
            btnTakePhoto.isEnabled = false
            btnPickGallery.isEnabled = false
            onSubmit(selectedPhotoUri, caption) { succeeded ->
                if (succeeded) {
                    sheet.dismiss()
                } else {
                    btnSave.isEnabled = true
                    btnSave.alpha = 1f
                    btnSave.setText(R.string.btn_save_to_journal)
                    btnTakePhoto.isEnabled = true
                    btnPickGallery.isEnabled = true
                }
            }
        }

        sheet.setOnDismissListener {
            if (activeSheet === sheet) {
                activeSheet = null
                activePreviewView = null
                activeSaveButton = null
            }
        }

        sheet.show()
    }

    private fun launchCameraInternal(fallbackToGallery: Boolean) {
        val capturesDir = File(activity.cacheDir, CAMERA_CAPTURE_DIR).apply { mkdirs() }
        val outputFile = File(capturesDir, "snap_${UUID.randomUUID()}.jpg")
        val contentUri = try {
            FileProvider.getUriForFile(
                activity,
                "${activity.packageName}.fileprovider",
                outputFile,
            )
        } catch (_: Exception) {
            outputFile.delete()
            Toast.makeText(activity, R.string.err_camera_unavailable, Toast.LENGTH_SHORT).show()
            if (fallbackToGallery) {
                pickGalleryLauncher.launch(arrayOf(IMAGE_MIME_FILTER))
            }
            return
        }

        pendingCameraFile = outputFile
        pendingCameraUri = contentUri
        try {
            takePictureLauncher.launch(contentUri)
        } catch (_: ActivityNotFoundException) {
            outputFile.delete()
            pendingCameraFile = null
            pendingCameraUri = null
            Toast.makeText(activity, R.string.err_camera_unavailable, Toast.LENGTH_SHORT).show()
            if (fallbackToGallery) {
                pickGalleryLauncher.launch(arrayOf(IMAGE_MIME_FILTER))
            }
        }
    }

    private fun updatePreview(uriString: String) {
        val preview = activePreviewView ?: return
        val sizePx = (PREVIEW_SIZE_DP * activity.resources.displayMetrics.density).toInt()
        PlantImageLoader.loadThumbnail(preview, uriString, sizePx)
    }

    companion object {
        private const val CAMERA_CAPTURE_DIR = "camera_captures"
        private const val IMAGE_MIME_FILTER = "image/*"
        private const val PREVIEW_SIZE_DP = 148
        private const val LIGHTBOX_SIZE_PX = 1024
        private const val DISABLED_ALPHA = 0.72f

        fun showPhotoLightbox(
            context: Context,
            annotatedPhoto: AnnotatedPlantPhoto,
            plantName: String,
        ) {
            val dialog = Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
            val view = LayoutInflater.from(context).inflate(R.layout.dialog_photo_viewer, null)
            dialog.setContentView(view)
            dialog.window?.apply {
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }

            view.findViewById<TextView>(R.id.tvViewerPlantName).text = plantName
            val dateText = DateFormat.getDateInstance(DateFormat.MEDIUM)
                .format(Date(annotatedPhoto.photo.takenAtMillis))
            view.findViewById<TextView>(R.id.tvViewerDayDate).text =
                context.getString(R.string.timeline_entry_day_date, annotatedPhoto.dayNumber, dateText)
            val tvCaption = view.findViewById<TextView>(R.id.tvViewerCaption)
            if (annotatedPhoto.photo.caption.isNotBlank()) {
                tvCaption.text = annotatedPhoto.photo.caption
            } else {
                tvCaption.setText(R.string.timeline_entry_no_caption)
            }
            val ivPhoto = view.findViewById<ImageView>(R.id.ivViewerPhoto)
            PlantImageLoader.loadThumbnail(ivPhoto, annotatedPhoto.photo.imageUri, LIGHTBOX_SIZE_PX)
            view.findViewById<ImageButton>(R.id.btnCloseViewer).setOnClickListener { dialog.dismiss() }
            ivPhoto.setOnClickListener { dialog.dismiss() }
            dialog.show()
        }

        fun showGrowthCompareDialog(
            context: Context,
            plantName: String,
            originPhoto: AnnotatedPlantPhoto,
            latestPhoto: AnnotatedPlantPhoto,
        ) {
            val dialog = Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
            val view = LayoutInflater.from(context).inflate(R.layout.dialog_growth_compare, null)
            dialog.setContentView(view)
            dialog.window?.apply {
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }

            view.findViewById<TextView>(R.id.tvComparePlantName).text = plantName
            val daySpan = (latestPhoto.dayNumber - originPhoto.dayNumber).coerceAtLeast(0L)
            view.findViewById<TextView>(R.id.tvCompareGrowthSpan).text = if (daySpan > 0L) {
                context.getString(R.string.compare_growth_span_days, daySpan)
            } else {
                context.getString(R.string.compare_growth_span_single)
            }

            view.findViewById<TextView>(R.id.tvCompareBeforeBadge).text =
                context.getString(R.string.compare_badge_before, originPhoto.dayNumber)
            view.findViewById<TextView>(R.id.tvCompareLatestBadge).text =
                context.getString(R.string.compare_badge_latest, latestPhoto.dayNumber)

            val fallbackCaption = context.getString(R.string.compare_caption_fallback)
            view.findViewById<TextView>(R.id.tvCompareOriginCaption).text = context.getString(
                R.string.compare_caption_before_prefix,
                originPhoto.dayNumber,
                originPhoto.photo.caption.ifBlank { fallbackCaption },
            )
            view.findViewById<TextView>(R.id.tvCompareLatestCaption).text = context.getString(
                R.string.compare_caption_latest_prefix,
                latestPhoto.dayNumber,
                latestPhoto.photo.caption.ifBlank { fallbackCaption },
            )

            val compareView = view.findViewById<BeforeAfterCompareView>(R.id.beforeAfterCompareView)
            val seekBar = view.findViewById<SeekBar>(R.id.seekBarCompare)
            PlantImageLoader.loadThumbnail(compareView.beforeImageView, originPhoto.photo.imageUri, LIGHTBOX_SIZE_PX)
            PlantImageLoader.loadThumbnail(compareView.latestImageView, latestPhoto.photo.imageUri, LIGHTBOX_SIZE_PX)

            var isSyncingSlider = false
            compareView.onSplitChangedListener = { fraction ->
                if (!isSyncingSlider) {
                    isSyncingSlider = true
                    val progress = ((fraction - BeforeAfterCompareView.MIN_SPLIT) * 100f)
                        .toInt()
                        .coerceIn(0, seekBar.max)
                    seekBar.progress = progress
                    isSyncingSlider = false
                }
            }
            seekBar.setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        if (fromUser && !isSyncingSlider) {
                            isSyncingSlider = true
                            val fraction = BeforeAfterCompareView.MIN_SPLIT + (progress / 100f)
                            compareView.setSplitFraction(fraction, notifyListener = false)
                            isSyncingSlider = false
                        }
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar?) = Unit
                },
            )

            view.findViewById<ImageButton>(R.id.btnCloseCompare).setOnClickListener { dialog.dismiss() }
            dialog.show()
        }
    }
}
