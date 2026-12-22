package com.system.plantbuddy.feature.circles

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputFilter
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.system.plantbuddy.R
import com.system.plantbuddy.data.RepositoryProvider
import com.system.plantbuddy.data.model.CircleMember
import com.system.plantbuddy.domain.GardenCircleValidator
import com.system.plantbuddy.feature.auth.login.LoginActivity
import com.system.plantbuddy.feature.plantdetail.PlantDetailActivity
import com.system.plantbuddy.ui.PlantImageLoader
import com.system.plantbuddy.ui.applyEdgeToEdgePadding
import com.system.plantbuddy.ui.configureEdgeToEdge

class GardenCircleActivity : AppCompatActivity(), GardenCircleContract.View {

    private lateinit var presenter: GardenCircleContract.Presenter
    private lateinit var adapter: SharedCirclePlantAdapter
    private lateinit var tvTitle: TextView
    private lateinit var tvHeaderMeta: TextView
    private lateinit var btnRenameCircle: ImageButton
    private lateinit var btnLeaveOrDeleteCircle: ImageButton
    private lateinit var tvInviteCode: TextView
    private lateinit var llMemberPebbles: LinearLayout
    private lateinit var btnOpenSharePlants: Button
    private lateinit var pbLoading: ProgressBar
    private lateinit var llEmptyFeed: View
    private lateinit var rvSharedPlants: RecyclerView

    private var circleId: String = ""
    private var latestState: GardenCircleUiState? = null
    private var isNavigatingAway = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val passedId = intent?.getStringExtra(EXTRA_CIRCLE_ID)
        if (!GardenCircleValidator.isValidCircleId(passedId)) {
            finish()
            return
        }
        circleId = passedId!!

        RepositoryProvider.init(applicationContext)
        configureEdgeToEdge(isDarkBackground = false)
        setContentView(R.layout.activity_garden_circle)

        findViewById<View>(R.id.circleRoot).applyEdgeToEdgePadding(includeIme = true)

        tvTitle = findViewById(R.id.tvCircleTitle)
        tvHeaderMeta = findViewById(R.id.tvCircleHeaderMeta)
        btnRenameCircle = findViewById(R.id.btnRenameCircle)
        btnLeaveOrDeleteCircle = findViewById(R.id.btnLeaveOrDeleteCircle)
        tvInviteCode = findViewById(R.id.tvCircleInviteCodeValue)
        llMemberPebbles = findViewById(R.id.llMemberPebbles)
        btnOpenSharePlants = findViewById(R.id.btnOpenSharePlants)
        pbLoading = findViewById(R.id.pbCircleLoading)
        llEmptyFeed = findViewById(R.id.llCircleEmptyFeed)
        rvSharedPlants = findViewById(R.id.rvCircleSharedPlants)

        presenter = GardenCirclePresenter(
            view = this,
            scope = lifecycleScope,
            circleRepository = RepositoryProvider.gardenCircleRepository(),
            plantRepository = RepositoryProvider.plantRepository(),
        )

        adapter = SharedCirclePlantAdapter { sharedPlant ->
            if (!isNavigatingAway) {
                isNavigatingAway = true
                val detailIntent = if (sharedPlant.isOwnedByCurrentUser) {
                    PlantDetailActivity.createIntent(this, sharedPlant.plant.id)
                } else {
                    PlantDetailActivity.createReadOnlyIntent(
                        context = this,
                        plantId = sharedPlant.plant.id,
                        ownerDisplayName = sharedPlant.ownerDisplayName,
                    )
                }
                startActivity(detailIntent)
            }
        }
        rvSharedPlants.layoutManager = LinearLayoutManager(this)
        rvSharedPlants.adapter = adapter

        findViewById<View>(R.id.btnCircleBack).setOnClickListener { finish() }
        btnRenameCircle.setOnClickListener { showRenameDialog() }
        btnLeaveOrDeleteCircle.setOnClickListener { showLeaveOrDeleteDialog() }
        findViewById<View>(R.id.btnCopyInviteCode).setOnClickListener { copyInviteCode() }
        findViewById<View>(R.id.btnShareInviteCode).setOnClickListener { shareInviteCode() }
        btnOpenSharePlants.setOnClickListener { showSharePlantsSheet() }
    }

    override fun onResume() {
        super.onResume()
        isNavigatingAway = false
        presenter.loadCircle(circleId)
    }

    override fun render(state: GardenCircleUiState) {
        latestState = state
        pbLoading.visibility = if (state.isLoading) View.VISIBLE else View.GONE
        val circle = state.circle ?: return

        tvTitle.text = circle.name
        tvHeaderMeta.text = if (state.members.size == 1) {
            getString(R.string.circle_header_meta_single)
        } else {
            getString(R.string.circle_header_meta, state.members.size)
        }
        tvInviteCode.text = circle.inviteCode

        btnRenameCircle.visibility = if (circle.isCurrentUserOwner) View.VISIBLE else View.GONE
        btnLeaveOrDeleteCircle.setImageResource(
            if (circle.isCurrentUserOwner) R.drawable.ic_delete else R.drawable.ic_logout,
        )
        btnLeaveOrDeleteCircle.contentDescription = getString(
            if (circle.isCurrentUserOwner) R.string.content_desc_delete_circle else R.string.content_desc_leave_circle,
        )
        btnOpenSharePlants.text = getString(R.string.circle_btn_share_plants, state.mySharedPlantIds.size)
        btnOpenSharePlants.isEnabled = !state.isMutating

        renderMemberPebbles(state.members, state.selectedMemberUserId)

        if (!state.isLoading && state.visiblePlants.isEmpty()) {
            llEmptyFeed.visibility = View.VISIBLE
            rvSharedPlants.visibility = View.GONE
            adapter.updateData(emptyList())
        } else {
            llEmptyFeed.visibility = View.GONE
            rvSharedPlants.visibility = View.VISIBLE
            adapter.updateData(state.visiblePlants)
        }
    }

    private fun renderMemberPebbles(members: List<CircleMember>, selectedUserId: String?) {
        llMemberPebbles.removeAllViews()
        addPebbleChip(
            label = getString(R.string.circle_filter_all),
            isSelected = selectedUserId == null,
        ) {
            presenter.onMemberFilterSelected(null)
        }
        members.forEach { member ->
            addPebbleChip(
                label = member.displayName,
                isSelected = selectedUserId == member.userId,
            ) {
                presenter.onMemberFilterSelected(member.userId)
            }
        }
    }

    private fun addPebbleChip(label: String, isSelected: Boolean, onClick: () -> Unit) {
        val density = resources.displayMetrics.density
        val chip = TextView(this).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setBackgroundResource(
                if (isSelected) R.drawable.bg_rhythm_chip_selected else R.drawable.bg_rhythm_chip_unselected,
            )
            setTextColor(
                ContextCompat.getColor(
                    this@GardenCircleActivity,
                    if (isSelected) R.color.white else R.color.dark_forest,
                ),
            )
            val hPad = (12 * density).toInt()
            val vPad = (6 * density).toInt()
            setPadding(hPad, vPad, hPad, vPad)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginEnd = (6 * density).toInt()
            }
            setOnClickListener { onClick() }
        }
        llMemberPebbles.addView(chip)
    }

    private fun copyInviteCode() {
        val code = latestState?.circle?.inviteCode ?: return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Garden Circle Invite Code", code))
        Toast.makeText(this, getString(R.string.msg_code_copied, code), Toast.LENGTH_SHORT).show()
    }

    private fun shareInviteCode() {
        val circle = latestState?.circle ?: return
        val message = getString(R.string.circle_share_message, circle.name, circle.inviteCode)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
        }
        startActivity(Intent.createChooser(shareIntent, getString(R.string.circle_share_chooser_title)))
    }

    private fun showRenameDialog() {
        val circle = latestState?.circle ?: return
        if (!circle.isCurrentUserOwner) return
        val paddingPx = (20 * resources.displayMetrics.density).toInt()
        val input = EditText(this).apply {
            setText(circle.name)
            setSelection(text?.length ?: 0)
            hint = getString(R.string.hint_circle_name)
            setBackgroundResource(R.drawable.bg_input_field)
            setPadding(paddingPx, paddingPx / 2, paddingPx, paddingPx / 2)
            filters = arrayOf(InputFilter.LengthFilter(GardenCircleValidator.MAX_CIRCLE_NAME_LENGTH))
            setTextColor(ContextCompat.getColor(this@GardenCircleActivity, R.color.dark_forest))
            setHintTextColor(ContextCompat.getColor(this@GardenCircleActivity, R.color.text_hint))
            isSingleLine = true
        }
        val container = FrameLayout(this).apply {
            setPadding(paddingPx, paddingPx / 2, paddingPx, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_rename_circle_title)
            .setView(container)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_save_circle_name) { _, _ ->
                presenter.onRenameCircle(input.text?.toString().orEmpty())
            }
            .show()
    }

    private fun showSharePlantsSheet() {
        val state = latestState ?: return
        val sheet = BottomSheetDialog(this)
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_share_plants, null)
        sheet.setContentView(view)
        (view.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        val tvEmpty = view.findViewById<TextView>(R.id.tvNoShareablePlants)
        val container = view.findViewById<LinearLayout>(R.id.llShareablePlantsContainer)
        val btnSave = view.findViewById<Button>(R.id.btnSaveSharedPlants)
        val selectedIds = state.mySharedPlantIds.toMutableSet()

        if (state.myPlants.isEmpty()) {
            tvEmpty.visibility = View.VISIBLE
            container.visibility = View.GONE
            btnSave.setText(R.string.btn_cancel)
            btnSave.setOnClickListener { sheet.dismiss() }
        } else {
            tvEmpty.visibility = View.GONE
            container.visibility = View.VISIBLE
            val thumbPx = (42 * resources.displayMetrics.density).toInt()
            val inflater = LayoutInflater.from(this)

            state.myPlants.forEach { plant ->
                val row = inflater.inflate(R.layout.item_shareable_plant_choice, container, false)
                val ivPhoto = row.findViewById<ImageView>(R.id.ivShareChoicePhoto)
                val tvName = row.findViewById<TextView>(R.id.tvShareChoiceName)
                val tvStatus = row.findViewById<TextView>(R.id.tvShareChoiceStatus)
                tvName.text = plant.name
                PlantImageLoader.loadThumbnail(ivPhoto, plant.imageUri, thumbPx)

                fun bindSelection() {
                    val isShared = plant.id in selectedIds
                    row.setBackgroundResource(
                        if (isShared) R.drawable.bg_status_badge else R.drawable.bg_rhythm_chip_unselected,
                    )
                    tvStatus.setText(
                        if (isShared) R.string.share_status_shared else R.string.share_status_private,
                    )
                    tvStatus.setTextColor(
                        ContextCompat.getColor(
                            this@GardenCircleActivity,
                            if (isShared) R.color.brand_green else R.color.text_hint,
                        ),
                    )
                }

                bindSelection()
                row.setOnClickListener {
                    if (plant.id in selectedIds) {
                        selectedIds.remove(plant.id)
                    } else {
                        selectedIds.add(plant.id)
                    }
                    bindSelection()
                }
                container.addView(row)
            }

            btnSave.setOnClickListener {
                presenter.onUpdateSharedPlants(selectedIds)
                sheet.dismiss()
            }
        }

        sheet.show()
    }

    private fun showLeaveOrDeleteDialog() {
        val circle = latestState?.circle ?: return
        if (circle.isCurrentUserOwner) {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.dialog_delete_circle_title)
                .setMessage(getString(R.string.dialog_delete_circle_message, circle.name))
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.btn_delete_confirm) { _, _ ->
                    presenter.onLeaveOrDeleteConfirmed()
                }
                .show()
        } else {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.dialog_leave_circle_title)
                .setMessage(getString(R.string.dialog_leave_circle_message, circle.name))
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.btn_leave_confirm) { _, _ ->
                    presenter.onLeaveOrDeleteConfirmed()
                }
                .show()
        }
    }

    override fun showNotice(notice: GardenCircleNotice, detail: String) {
        val message = when (notice) {
            GardenCircleNotice.RENAMED -> getString(R.string.msg_circle_renamed, detail)
            GardenCircleNotice.SHARED_PLANTS_UPDATED -> getString(R.string.msg_shared_plants_updated)
            GardenCircleNotice.LEFT_CIRCLE -> getString(R.string.msg_circle_left)
            GardenCircleNotice.DELETED_CIRCLE -> getString(R.string.msg_circle_deleted)
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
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

    override fun closeScreen() {
        finish()
    }

    companion object {
        const val EXTRA_CIRCLE_ID = "extra_circle_id"

        fun createIntent(context: Context, circleId: String): Intent =
            Intent(context, GardenCircleActivity::class.java).apply {
                putExtra(EXTRA_CIRCLE_ID, circleId)
            }
    }
}
