package com.system.plantbuddy.feature.circles

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.text.InputFilter
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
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
import androidx.core.widget.ImageViewCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.system.plantbuddy.R
import com.system.plantbuddy.data.RepositoryProvider
import com.system.plantbuddy.data.model.CircleMember
import com.system.plantbuddy.data.model.CircleMessage
import com.system.plantbuddy.data.model.SharedCirclePlant
import com.system.plantbuddy.domain.validator.GardenCircleValidator
import com.system.plantbuddy.feature.auth.login.LoginActivity
import com.system.plantbuddy.feature.plantdetail.PlantDetailActivity
import com.system.plantbuddy.ui.BotanicalShelfDecoration
import com.system.plantbuddy.ui.PhotoCheckInSheetController
import com.system.plantbuddy.ui.PlantImageLoader
import com.system.plantbuddy.ui.applyEdgeToEdgePadding
import com.system.plantbuddy.ui.configureEdgeToEdge
import com.system.plantbuddy.ui.glass.GlassMotion
import com.system.plantbuddy.ui.hideKeyboard

class GardenCircleActivity : AppCompatActivity(), GardenCircleContract.View {

    private lateinit var presenter: GardenCircleContract.Presenter
    private lateinit var memberShelfAdapter: MemberShelfSectionAdapter
    private lateinit var verticalGridAdapter: SharedCirclePlantAdapter
    private lateinit var shelfDecoration: BotanicalShelfDecoration
    private lateinit var chatAdapter: CircleChatAdapter

    private lateinit var rootView: View
    private lateinit var tvTitle: TextView
    private lateinit var tvHeaderMeta: TextView
    private lateinit var btnRenameCircle: ImageButton
    private lateinit var btnLeaveOrDeleteCircle: ImageButton

    private lateinit var tabCirclePlants: View
    private lateinit var ivTabCirclePlantsIcon: ImageView
    private lateinit var tvTabCirclePlantsLabel: TextView
    private lateinit var tabCircleChat: View
    private lateinit var ivTabCircleChatIcon: ImageView
    private lateinit var tvTabCircleChatLabel: TextView
    private lateinit var tvCircleChatCountBadge: TextView

    private lateinit var clCirclePlantsPanel: View
    private lateinit var clCircleChatPanel: View

    private lateinit var tvInviteCode: TextView
    private lateinit var llMemberPebbles: LinearLayout
    private lateinit var btnOpenSharePlants: Button
    private lateinit var pbLoading: ProgressBar
    private lateinit var llEmptyFeed: View
    private lateinit var rvSharedPlants: RecyclerView

    private lateinit var llCircleChatEmpty: View
    private lateinit var rvCircleChatMessages: RecyclerView
    private lateinit var llAttachedPlantPreview: View
    private lateinit var tvAttachedPlantLabel: TextView
    private lateinit var btnClearAttachedPlant: ImageButton
    private lateinit var btnAttachSharedPlant: ImageButton
    private lateinit var etCircleChatInput: EditText
    private lateinit var btnSendCircleMessage: ImageButton

    private var circleId: String = ""
    private var latestState: GardenCircleUiState? = null
    private var isNavigatingAway = false
    private var isVerticalGridMode: Boolean? = null
    private var isShelfDecorationAttached = false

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

        rootView = findViewById(R.id.circleRoot)
        rootView.applyEdgeToEdgePadding(includeIme = true)

        tvTitle = findViewById(R.id.tvCircleTitle)
        tvHeaderMeta = findViewById(R.id.tvCircleHeaderMeta)
        btnRenameCircle = findViewById(R.id.btnRenameCircle)
        btnLeaveOrDeleteCircle = findViewById(R.id.btnLeaveOrDeleteCircle)

        tabCirclePlants = findViewById(R.id.tabCirclePlants)
        ivTabCirclePlantsIcon = findViewById(R.id.ivTabCirclePlantsIcon)
        tvTabCirclePlantsLabel = findViewById(R.id.tvTabCirclePlantsLabel)
        tabCircleChat = findViewById(R.id.tabCircleChat)
        ivTabCircleChatIcon = findViewById(R.id.ivTabCircleChatIcon)
        tvTabCircleChatLabel = findViewById(R.id.tvTabCircleChatLabel)
        tvCircleChatCountBadge = findViewById(R.id.tvCircleChatCountBadge)

        clCirclePlantsPanel = findViewById(R.id.clCirclePlantsPanel)
        clCircleChatPanel = findViewById(R.id.clCircleChatPanel)

        tvInviteCode = findViewById(R.id.tvCircleInviteCodeValue)
        llMemberPebbles = findViewById(R.id.llMemberPebbles)
        btnOpenSharePlants = findViewById(R.id.btnOpenSharePlants)
        pbLoading = findViewById(R.id.pbCircleLoading)
        llEmptyFeed = findViewById(R.id.llCircleEmptyFeed)
        rvSharedPlants = findViewById(R.id.rvCircleSharedPlants)

        llCircleChatEmpty = findViewById(R.id.llCircleChatEmpty)
        rvCircleChatMessages = findViewById(R.id.rvCircleChatMessages)
        llAttachedPlantPreview = findViewById(R.id.llAttachedPlantPreview)
        tvAttachedPlantLabel = findViewById(R.id.tvAttachedPlantLabel)
        btnClearAttachedPlant = findViewById(R.id.btnClearAttachedPlant)
        btnAttachSharedPlant = findViewById(R.id.btnAttachSharedPlant)
        etCircleChatInput = findViewById(R.id.etCircleChatInput)
        btnSendCircleMessage = findViewById(R.id.btnSendCircleMessage)

        presenter = GardenCirclePresenter(
            view = this,
            scope = lifecycleScope,
            circleRepository = RepositoryProvider.gardenCircleRepository(),
            plantRepository = RepositoryProvider.plantRepository(),
            chatRepository = RepositoryProvider.circleChatRepository(),
        )

        shelfDecoration = BotanicalShelfDecoration(this)
        memberShelfAdapter = MemberShelfSectionAdapter(
            onPlantClick = { sharedPlant -> openSharedPlantDetail(sharedPlant) },
            onCompareClick = { sharedPlant -> openGrowthCompare(sharedPlant) },
            onAddToShelfClick = { showSharePlantsSheet() },
            onExpandMemberClick = { ownerUserId -> presenter.onMemberFilterSelected(ownerUserId) },
        )
        verticalGridAdapter = SharedCirclePlantAdapter(
            isHorizontalShelf = false,
            hideOwnerAttribution = true,
            onPlantClick = { sharedPlant -> openSharedPlantDetail(sharedPlant) },
            onCompareClick = { sharedPlant -> openGrowthCompare(sharedPlant) },
            onAddToShelfClick = { showSharePlantsSheet() },
        )
        applyShelfDisplayMode(verticalGrid = false)

        chatAdapter = CircleChatAdapter(
            onTaggedPlantClick = { _, linkedPlant ->
                if (linkedPlant != null) {
                    openSharedPlantDetail(linkedPlant)
                } else {
                    Toast.makeText(
                        this,
                        getString(R.string.circle_chat_plant_unshared_notice),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            onDeleteMessageClick = { message ->
                showDeleteMessageDialog(message)
            },
        )
        rvCircleChatMessages.layoutManager = LinearLayoutManager(this).apply {
            stackFromEnd = true
        }
        rvCircleChatMessages.adapter = chatAdapter

        val initialTab = savedInstanceState?.getString(KEY_ACTIVE_TAB)
            ?.let { runCatching { CircleSectionTab.valueOf(it) }.getOrNull() }
            ?: CircleSectionTab.PLANTS
        presenter.onTabSelected(initialTab)

        findViewById<View>(R.id.btnCircleBack).setOnClickListener { finish() }
        btnRenameCircle.setOnClickListener { showRenameDialog() }
        btnLeaveOrDeleteCircle.setOnClickListener { showLeaveOrDeleteDialog() }
        findViewById<View>(R.id.btnCopyInviteCode).setOnClickListener { copyInviteCode() }
        findViewById<View>(R.id.btnShareInviteCode).setOnClickListener { shareInviteCode() }
        btnOpenSharePlants.setOnClickListener { showSharePlantsSheet() }

        tabCirclePlants.setOnClickListener {
            hideKeyboard(rootView)
            presenter.onTabSelected(CircleSectionTab.PLANTS)
        }
        tabCircleChat.setOnClickListener {
            presenter.onTabSelected(CircleSectionTab.CHAT)
        }

        btnAttachSharedPlant.setOnClickListener { showTagSharedPlantSheet() }
        btnClearAttachedPlant.setOnClickListener { presenter.onTagPlantSelected(null) }
        btnSendCircleMessage.setOnClickListener { submitChatMessage() }
        GlassMotion.attachSpringPress(tabCirclePlants)
        GlassMotion.attachSpringPress(tabCircleChat)
        GlassMotion.attachSpringPress(btnOpenSharePlants)
        GlassMotion.attachSpringPress(btnAttachSharedPlant)
        GlassMotion.attachSpringPress(btnSendCircleMessage)
        etCircleChatInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submitChatMessage()
                true
            } else {
                false
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        latestState?.activeTab?.name?.let { outState.putString(KEY_ACTIVE_TAB, it) }
    }

    override fun onResume() {
        super.onResume()
        isNavigatingAway = false
        presenter.loadCircle(circleId)
    }

    override fun onStop() {
        presenter.stopRealtimeUpdates()
        super.onStop()
    }

    private fun openSharedPlantDetail(sharedPlant: SharedCirclePlant) {
        if (isNavigatingAway) return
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

    private fun openGrowthCompare(sharedPlant: SharedCirclePlant) {
        val origin = sharedPlant.timelineSummary.originPhoto
        val latest = sharedPlant.timelineSummary.latestPhoto
        if ((origin != null) && (latest != null)) {
            PhotoCheckInSheetController.showGrowthCompareDialog(
                context = this,
                plantName = sharedPlant.plant.name,
                originPhoto = origin,
                latestPhoto = latest,
            )
        }
    }

    private fun applyShelfDisplayMode(verticalGrid: Boolean) {
        if (isVerticalGridMode == verticalGrid) return
        isVerticalGridMode = verticalGrid
        val density = resources.displayMetrics.density
        if (verticalGrid) {
            val padH = (15f * density).toInt()
            rvSharedPlants.setPadding(padH, rvSharedPlants.paddingTop, padH, rvSharedPlants.paddingBottom)
            if (!isShelfDecorationAttached) {
                rvSharedPlants.addItemDecoration(shelfDecoration)
                isShelfDecorationAttached = true
            }
            rvSharedPlants.layoutManager = GridLayoutManager(this, 2)
            rvSharedPlants.adapter = verticalGridAdapter
        } else {
            rvSharedPlants.setPadding(0, rvSharedPlants.paddingTop, 0, rvSharedPlants.paddingBottom)
            if (isShelfDecorationAttached) {
                rvSharedPlants.removeItemDecoration(shelfDecoration)
                isShelfDecorationAttached = false
            }
            rvSharedPlants.layoutManager = LinearLayoutManager(this)
            rvSharedPlants.adapter = memberShelfAdapter
        }
    }

    private fun buildMemberShelfSections(state: GardenCircleUiState): List<MemberShelfSection> {
        if (state.allSharedPlants.isEmpty()) return emptyList()
        val plantsByOwner = state.allSharedPlants.groupBy { it.ownerUserId }
        val memberOrder = state.members.withIndex().associate { (index, member) -> member.userId to index }

        return plantsByOwner.entries
            .map { (ownerUserId, ownerPlants) ->
                val first = ownerPlants.first()
                val memberName = state.members.firstOrNull { it.userId == ownerUserId }?.displayName
                    ?: first.ownerDisplayName
                MemberShelfSection(
                    ownerUserId = ownerUserId,
                    ownerDisplayName = memberName,
                    isOwnedByCurrentUser = ownerPlants.any { it.isOwnedByCurrentUser },
                    plants = ownerPlants,
                )
            }
            .sortedWith(
                compareByDescending<MemberShelfSection> { it.isOwnedByCurrentUser }
                    .thenBy { memberOrder[it.ownerUserId] ?: Int.MAX_VALUE }
                    .thenBy { it.ownerDisplayName.lowercase() },
            )
    }

    private fun submitChatMessage() {
        presenter.onSendMessage(etCircleChatInput.text?.toString().orEmpty())
    }

    override fun render(state: GardenCircleUiState) {
        latestState = state
        pbLoading.visibility = if (state.isLoading && state.circle == null) View.VISIBLE else View.GONE
        renderTabState(state.activeTab, state.messages.size)

        val circle = state.circle ?: return

        tvTitle.text = circle.name
        tvHeaderMeta.text = if (state.members.size == 1) {
            getString(R.string.circle_header_meta_live_single)
        } else {
            getString(R.string.circle_header_meta_live, state.members.size)
        }
        tvInviteCode.text = circle.inviteCode
        etCircleChatInput.hint = getString(R.string.circle_chat_composer_hint, circle.name)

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

        val isSingleMemberSelected = state.selectedMemberUserId != null
        if (!state.isLoading && state.visiblePlants.isEmpty()) {
            llEmptyFeed.visibility = View.VISIBLE
            rvSharedPlants.visibility = View.GONE
            memberShelfAdapter.updateSections(emptyList())
            verticalGridAdapter.updateData(emptyList(), allowAddSlot = false)
        } else {
            llEmptyFeed.visibility = View.GONE
            rvSharedPlants.visibility = View.VISIBLE
            applyShelfDisplayMode(verticalGrid = isSingleMemberSelected)
            if (isSingleMemberSelected) {
                val allowAddSlot = state.allSharedPlants.any {
                    it.isOwnedByCurrentUser && (it.ownerUserId == state.selectedMemberUserId)
                }
                verticalGridAdapter.updateData(state.visiblePlants, allowAddSlot = allowAddSlot)
            } else {
                memberShelfAdapter.updateSections(buildMemberShelfSections(state))
            }
        }

        // Chat Panel state
        if (!state.isLoading && state.messages.isEmpty()) {
            llCircleChatEmpty.visibility = View.VISIBLE
            rvCircleChatMessages.visibility = View.INVISIBLE
            chatAdapter.updateData(emptyList(), state.allSharedPlants)
        } else {
            llCircleChatEmpty.visibility = View.GONE
            rvCircleChatMessages.visibility = View.VISIBLE
            chatAdapter.updateData(state.messages, state.allSharedPlants)
        }

        val draft = state.taggedPlantDraft
        if (draft != null) {
            llAttachedPlantPreview.visibility = View.VISIBLE
            tvAttachedPlantLabel.text = getString(R.string.circle_chat_tagged_prefix, draft.plantName)
        } else {
            llAttachedPlantPreview.visibility = View.GONE
        }

        btnSendCircleMessage.isEnabled = !state.isSendingMessage
        btnSendCircleMessage.alpha = if (state.isSendingMessage) 0.55f else 1f
        btnAttachSharedPlant.isEnabled = !state.isSendingMessage
    }

    private fun renderTabState(activeTab: CircleSectionTab, messageCount: Int) {
        val isPlants = activeTab == CircleSectionTab.PLANTS
        clCirclePlantsPanel.visibility = if (isPlants) View.VISIBLE else View.GONE
        clCircleChatPanel.visibility = if (isPlants) View.GONE else View.VISIBLE

        val activeColor = ContextCompat.getColor(this, R.color.dark_forest)
        val inactiveColor = ContextCompat.getColor(this, R.color.text_muted)

        tabCirclePlants.setBackgroundResource(if (isPlants) R.drawable.bg_linen_tab_active else 0)
        tvTabCirclePlantsLabel.setTextColor(if (isPlants) activeColor else inactiveColor)
        ImageViewCompat.setImageTintList(
            ivTabCirclePlantsIcon,
            ColorStateList.valueOf(if (isPlants) activeColor else inactiveColor),
        )

        tabCircleChat.setBackgroundResource(if (!isPlants) R.drawable.bg_linen_tab_active else 0)
        tvTabCircleChatLabel.setTextColor(if (!isPlants) activeColor else inactiveColor)
        ImageViewCompat.setImageTintList(
            ivTabCircleChatIcon,
            ColorStateList.valueOf(if (!isPlants) activeColor else inactiveColor),
        )

        if (messageCount > 0) {
            tvCircleChatCountBadge.visibility = View.VISIBLE
            tvCircleChatCountBadge.text = messageCount.toString()
        } else {
            tvCircleChatCountBadge.visibility = View.GONE
        }
    }

    override fun clearChatComposerInput() {
        etCircleChatInput.text?.clear()
    }

    override fun scrollChatToBottom() {
        val count = chatAdapter.itemCount
        if (count > 0) {
            rvCircleChatMessages.post {
                val targetIndex = (chatAdapter.itemCount - 1).coerceAtLeast(0)
                if (chatAdapter.itemCount > 0) {
                    rvCircleChatMessages.smoothScrollToPosition(targetIndex)
                }
            }
        }
    }

    private fun showTagSharedPlantSheet() {
        val state = latestState ?: return
        val sheet = BottomSheetDialog(this)
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_tag_shared_plant, null)
        sheet.setContentView(view)
        (view.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        val tvEmpty = view.findViewById<TextView>(R.id.tvNoTaggablePlants)
        val container = view.findViewById<LinearLayout>(R.id.llTaggablePlantsContainer)
        val btnSecondary = view.findViewById<Button>(R.id.btnTagPickerSecondaryAction)

        val mySharedPlants = state.allSharedPlants.filter { it.isOwnedByCurrentUser }
        if (mySharedPlants.isEmpty()) {
            tvEmpty.visibility = View.VISIBLE
            container.visibility = View.GONE
            btnSecondary.setText(R.string.circle_chat_picker_open_share)
            btnSecondary.setOnClickListener {
                sheet.dismiss()
                showSharePlantsSheet()
            }
        } else {
            tvEmpty.visibility = View.GONE
            container.visibility = View.VISIBLE
            val thumbPx = (42 * resources.displayMetrics.density).toInt()
            val inflater = LayoutInflater.from(this)
            val currentTagId = state.taggedPlantDraft?.plantId

            mySharedPlants.forEach { shared ->
                val row = inflater.inflate(R.layout.item_shareable_plant_choice, container, false)
                val ivPhoto = row.findViewById<ImageView>(R.id.ivShareChoicePhoto)
                val tvName = row.findViewById<TextView>(R.id.tvShareChoiceName)
                val tvStatus = row.findViewById<TextView>(R.id.tvShareChoiceStatus)
                tvName.text = shared.plant.name

                val bestPhotoUri = shared.timelineSummary.latestPhoto?.photo?.imageUri
                    ?.takeIf { it.isNotBlank() }
                    ?: shared.plant.imageUri
                PlantImageLoader.loadThumbnail(ivPhoto, bestPhotoUri, thumbPx)

                val isSelected = shared.plant.id == currentTagId
                row.setBackgroundResource(
                    if (isSelected) R.drawable.bg_status_badge else R.drawable.bg_rhythm_chip_unselected,
                )
                tvStatus.text = if (shared.timelineSummary.totalSnapshots > 0) {
                    getString(R.string.circle_chat_plant_card_yours_photos, shared.timelineSummary.totalSnapshots)
                } else {
                    getString(R.string.share_status_shared)
                }
                tvStatus.setTextColor(
                    ContextCompat.getColor(
                        this,
                        if (isSelected) R.color.brand_green else R.color.text_muted,
                    ),
                )

                row.setOnClickListener {
                    presenter.onTagPlantSelected(shared.plant.id)
                    sheet.dismiss()
                    etCircleChatInput.requestFocus()
                }
                container.addView(row)
            }

            btnSecondary.setText(R.string.btn_cancel)
            btnSecondary.setOnClickListener { sheet.dismiss() }
        }

        sheet.show()
    }

    private fun showDeleteMessageDialog(message: CircleMessage) {
        if (!message.isMine) return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_delete_message_title)
            .setMessage(R.string.dialog_delete_message_body)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_delete_confirm) { _, _ ->
                presenter.onDeleteMessage(message.id)
            }
            .show()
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
            GardenCircleNotice.MESSAGE_DELETED -> getString(R.string.msg_chat_message_deleted)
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
        private const val KEY_ACTIVE_TAB = "key_active_circle_tab"

        fun createIntent(context: Context, circleId: String): Intent =
            Intent(context, GardenCircleActivity::class.java).apply {
                putExtra(EXTRA_CIRCLE_ID, circleId)
            }
    }
}
