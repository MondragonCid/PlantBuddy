package com.system.plantbuddy.feature.dashboard

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.system.plantbuddy.R
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.domain.formatter.PhotoCheckInStatus
import com.system.plantbuddy.domain.formatter.WateringTimeFormatter
import com.system.plantbuddy.ui.PlantImageLoader
import com.system.plantbuddy.ui.SoilPreferenceUi
import com.system.plantbuddy.ui.glass.GlassMotion

class PlantAdapter(
    private val presenter: DashboardContract.Presenter,
    private val onPhotoCheckInClick: (Plant) -> Unit = {},
    private val onPlantClick: (Plant) -> Unit = {},
    private val onAddPlantClick: () -> Unit = {},
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var plants: List<Plant> = emptyList()
    private var isGridMode: Boolean = true
    private var allowAddSlot: Boolean = true

    private val shouldShowAddSlot: Boolean
        get() = isGridMode && allowAddSlot && plants.isNotEmpty() && (plants.size % 2 == 1)

    class PlantViewHolder(
        view: View,
        val isGrid: Boolean,
    ) : RecyclerView.ViewHolder(view) {
        val tvPlantName: TextView = view.findViewById(R.id.tvPlantName)
        val tvPlantSubMeta: TextView? = view.findViewById(R.id.tvPlantSubMeta)
        val tvStatusText: TextView = view.findViewById(R.id.tvStatusText)
        val ivStatusIcon: ImageView = view.findViewById(R.id.ivStatusIcon)
        val ivPlantPhoto: ImageView = view.findViewById(R.id.ivPlantPhoto)
        val flPhotoDueDot: View = view.findViewById(R.id.flPhotoDueDot)
        val llPhotoStatusChip: View = view.findViewById(R.id.llPhotoStatusChip)
        val ivPhotoChipIcon: ImageView = view.findViewById(R.id.ivPhotoChipIcon)
        val tvPhotoChipText: TextView = view.findViewById(R.id.tvPhotoChipText)
        val btnWaterNow: TextView = view.findViewById(R.id.btnWaterNow)
        val btnSnoozeSoil: TextView? = view.findViewById(R.id.btnSnoozeSoil)
        val ivDeletePlant: View = view.findViewById(R.id.ivDeletePlant)
        val llStatusBadge: View = view.findViewById(R.id.llStatusBadge)
    }

    class AddSlotViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvTitle: TextView = view.findViewById(R.id.tvGhostSlotTitle)
        val tvSubtitle: TextView = view.findViewById(R.id.tvGhostSlotSubtitle)
    }

    override fun getItemViewType(position: Int): Int = when {
        shouldShowAddSlot && (position == plants.size) -> VIEW_TYPE_ADD_SLOT
        isGridMode -> VIEW_TYPE_GRID
        else -> VIEW_TYPE_LIST
    }

    fun setGridMode(enabled: Boolean) {
        if (isGridMode == enabled) return
        isGridMode = enabled
        notifyDataSetChanged()
    }

    fun setAllowAddSlot(enabled: Boolean) {
        val before = shouldShowAddSlot
        allowAddSlot = enabled
        val after = shouldShowAddSlot
        if (before != after) {
            notifyDataSetChanged()
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        if (viewType == VIEW_TYPE_ADD_SLOT) {
            val view = inflater.inflate(R.layout.item_shared_shelf_add_slot, parent, false)
            view.minimumHeight = (DASHBOARD_SLOT_MIN_HEIGHT_DP * view.resources.displayMetrics.density).toInt()
            return AddSlotViewHolder(view).also { holder ->
                GlassMotion.attachSpringPress(holder.itemView)
            }
        }
        val grid = viewType == VIEW_TYPE_GRID
        val layoutRes = if (grid) R.layout.item_plant_grid else R.layout.item_plant
        val view = inflater.inflate(layoutRes, parent, false)
        return PlantViewHolder(view, isGrid = grid).also { holder ->
            GlassMotion.attachSpringPress(holder.btnWaterNow)
            holder.btnSnoozeSoil?.let { GlassMotion.attachSpringPress(it) }
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is AddSlotViewHolder) {
            holder.tvTitle.setText(R.string.shelf_ghost_add_title)
            holder.tvSubtitle.setText(R.string.shelf_ghost_add_sub)
            holder.itemView.setOnClickListener { onAddPlantClick() }
            return
        }

        val plantHolder = holder as PlantViewHolder
        val plant = plants[position]
        plantHolder.tvPlantName.text = plant.name

        bindThumbnail(plantHolder, plant)

        plantHolder.itemView.setOnClickListener {
            val adapterPosition = plantHolder.bindingAdapterPosition
            if ((adapterPosition != RecyclerView.NO_POSITION) && (adapterPosition < plants.size)) {
                val current = plants[adapterPosition]
                if (!presenter.isPlantActionInFlight(current.id)) {
                    onPlantClick(current)
                }
            }
        }

        plantHolder.llPhotoStatusChip.setOnClickListener {
            val adapterPosition = plantHolder.bindingAdapterPosition
            if ((adapterPosition != RecyclerView.NO_POSITION) && (adapterPosition < plants.size)) {
                val current = plants[adapterPosition]
                if (!presenter.isPlantActionInFlight(current.id)) {
                    onPhotoCheckInClick(current)
                }
            }
        }

        plantHolder.ivDeletePlant.setOnClickListener {
            val adapterPosition = plantHolder.bindingAdapterPosition
            if ((adapterPosition != RecyclerView.NO_POSITION) && (adapterPosition < plants.size)) {
                val current = plants[adapterPosition]
                if (!presenter.isPlantActionInFlight(current.id)) {
                    plantHolder.ivDeletePlant.isEnabled = false
                    plantHolder.ivDeletePlant.alpha = DISABLED_DELETE_ALPHA
                    plantHolder.btnWaterNow.isEnabled = false
                    presenter.deletePlant(current)
                }
            }
        }

        bindDynamicState(plantHolder, plant)
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
        payloads: MutableList<Any>,
    ) {
        if (payloads.isEmpty() || holder !is PlantViewHolder || (position >= plants.size)) {
            super.onBindViewHolder(holder, position, payloads)
            return
        }
        val plant = plants[position]
        var handled = false
        if (payloads.contains(PAYLOAD_REFRESH_THUMBNAIL)) {
            bindThumbnail(holder, plant)
            handled = true
        }
        if (payloads.contains(PAYLOAD_TICK)) {
            bindDynamicState(holder, plant)
            handled = true
        }
        if (!handled) {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    private fun bindThumbnail(holder: PlantViewHolder, plant: Plant) {
        val thumbnailSizePx =
            (THUMBNAIL_SIZE_DP * holder.itemView.resources.displayMetrics.density).toInt()
        PlantImageLoader.loadThumbnail(holder.ivPlantPhoto, plant.imageUri, thumbnailSizePx)
    }

    private fun bindDynamicState(holder: PlantViewHolder, plant: Plant) {
        val context = holder.itemView.context
        val uiState = presenter.getPlantUiState(plant)
        val isBusy = presenter.isPlantActionInFlight(plant.id)

        holder.tvStatusText.text = uiState.statusText
        holder.llStatusBadge.visibility = View.VISIBLE
        holder.ivDeletePlant.isEnabled = !isBusy
        holder.ivDeletePlant.alpha = if (isBusy) DISABLED_DELETE_ALPHA else 1.0f

        val shortSoilCue = context.getString(SoilPreferenceUi.shortLabelRes(plant.soilPreference))
        val compactRhythm = formatCompactInterval(plant.intervalMinutes)
        holder.tvPlantSubMeta?.text = when {
            !uiState.isWatered && holder.isGrid -> shortSoilCue
            !uiState.isWatered -> "$shortSoilCue, ${compactRhythm.lowercase()}"
            else -> compactRhythm
        }

        bindPhotoStatusChip(holder, uiState.photoStatus, isBusy)

        if (uiState.isWatered) {
            val statusColor = ContextCompat.getColor(context, R.color.status_badge_text)
            holder.llStatusBadge.setBackgroundResource(R.drawable.bg_status_badge)
            holder.tvStatusText.setTextColor(statusColor)
            ImageViewCompat.setImageTintList(holder.ivStatusIcon, ColorStateList.valueOf(statusColor))

            holder.btnSnoozeSoil?.visibility = View.GONE
            holder.btnSnoozeSoil?.setOnClickListener(null)

            holder.btnWaterNow.setText(R.string.btn_waiting)
            holder.btnWaterNow.setBackgroundResource(R.drawable.bg_rounded_light_green)
            holder.btnWaterNow.setTextColor(ContextCompat.getColor(context, R.color.brand_green_tonal_text))
            holder.btnWaterNow.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
            val canTap = !isBusy && uiState.canUndoWatering
            holder.btnWaterNow.isEnabled = canTap
            holder.btnWaterNow.alpha = if (canTap) 1.0f else DISABLED_BUTTON_ALPHA
            holder.btnWaterNow.setOnClickListener {
                val adapterPosition = holder.bindingAdapterPosition
                if ((adapterPosition != RecyclerView.NO_POSITION) && (adapterPosition < plants.size)) {
                    val current = plants[adapterPosition]
                    if (!presenter.isPlantActionInFlight(current.id) &&
                        presenter.getPlantUiState(current).canUndoWatering
                    ) {
                        holder.btnWaterNow.isEnabled = false
                        holder.btnWaterNow.alpha = DISABLED_BUTTON_ALPHA
                        holder.ivDeletePlant.isEnabled = false
                        holder.ivDeletePlant.alpha = DISABLED_DELETE_ALPHA
                        presenter.redoWatering(current)
                    }
                }
            }
        } else {
            val urgentColor = ContextCompat.getColor(context, R.color.status_urgent_text)
            holder.llStatusBadge.setBackgroundResource(R.drawable.bg_status_badge_urgent)
            holder.tvStatusText.setTextColor(urgentColor)
            ImageViewCompat.setImageTintList(holder.ivStatusIcon, ColorStateList.valueOf(urgentColor))

            holder.btnSnoozeSoil?.let { snoozeBtn ->
                snoozeBtn.visibility = View.VISIBLE
                snoozeBtn.text = context.getString(
                    if (holder.isGrid) R.string.btn_still_damp_short_format else R.string.btn_still_damp_format,
                    uiState.snoozeDays,
                )
                snoozeBtn.isEnabled = !isBusy
                snoozeBtn.alpha = if (isBusy) DISABLED_BUTTON_ALPHA else 1.0f
                snoozeBtn.setOnClickListener {
                    val adapterPosition = holder.bindingAdapterPosition
                    if ((adapterPosition != RecyclerView.NO_POSITION) && (adapterPosition < plants.size)) {
                        val current = plants[adapterPosition]
                        if (!presenter.isPlantActionInFlight(current.id)) {
                            snoozeBtn.isEnabled = false
                            snoozeBtn.alpha = DISABLED_BUTTON_ALPHA
                            holder.btnWaterNow.isEnabled = false
                            holder.btnWaterNow.alpha = DISABLED_BUTTON_ALPHA
                            holder.ivDeletePlant.isEnabled = false
                            holder.ivDeletePlant.alpha = DISABLED_DELETE_ALPHA
                            presenter.snoozeSoilCheck(current)
                        }
                    }
                }
            }

            holder.btnWaterNow.setText(R.string.btn_water)
            holder.btnWaterNow.setBackgroundResource(R.drawable.bg_rounded_green)
            holder.btnWaterNow.setTextColor(ContextCompat.getColor(context, R.color.white))
            holder.btnWaterNow.setCompoundDrawablesRelativeWithIntrinsicBounds(
                R.drawable.ic_water_drop_white,
                0,
                0,
                0,
            )
            holder.btnWaterNow.isEnabled = !isBusy
            holder.btnWaterNow.alpha = if (isBusy) DISABLED_BUTTON_ALPHA else 1.0f
            holder.btnWaterNow.setOnClickListener {
                val adapterPosition = holder.bindingAdapterPosition
                if ((adapterPosition != RecyclerView.NO_POSITION) && (adapterPosition < plants.size)) {
                    val current = plants[adapterPosition]
                    if (!presenter.isPlantActionInFlight(current.id)) {
                        holder.btnWaterNow.isEnabled = false
                        holder.btnWaterNow.alpha = DISABLED_BUTTON_ALPHA
                        holder.btnSnoozeSoil?.isEnabled = false
                        holder.btnSnoozeSoil?.alpha = DISABLED_BUTTON_ALPHA
                        holder.ivDeletePlant.isEnabled = false
                        holder.ivDeletePlant.alpha = DISABLED_DELETE_ALPHA
                        presenter.waterPlant(current)
                    }
                }
            }
        }
    }

    private fun bindPhotoStatusChip(
        holder: PlantViewHolder,
        photoStatus: PhotoCheckInStatus,
        isBusy: Boolean,
    ) {
        val context = holder.itemView.context
        when (photoStatus) {
            PhotoCheckInStatus.Disabled -> {
                holder.llPhotoStatusChip.visibility = View.GONE
                holder.flPhotoDueDot.visibility = View.GONE
            }
            PhotoCheckInStatus.DueNow -> {
                val color = ContextCompat.getColor(context, R.color.terracotta_tonal_text)
                holder.flPhotoDueDot.visibility = View.GONE
                holder.llPhotoStatusChip.visibility = View.VISIBLE
                holder.llPhotoStatusChip.setBackgroundResource(R.drawable.bg_terracotta_badge)
                holder.tvPhotoChipText.visibility = if (holder.isGrid) View.GONE else View.VISIBLE
                holder.tvPhotoChipText.setText(R.string.photo_chip_due)
                holder.tvPhotoChipText.setTextColor(color)
                ImageViewCompat.setImageTintList(holder.ivPhotoChipIcon, ColorStateList.valueOf(color))
                holder.llPhotoStatusChip.isEnabled = !isBusy
            }
            PhotoCheckInStatus.NeedsFirstPhoto -> {
                val color = ContextCompat.getColor(context, R.color.terracotta_tonal_text)
                holder.flPhotoDueDot.visibility = View.GONE
                holder.llPhotoStatusChip.visibility = View.VISIBLE
                holder.llPhotoStatusChip.setBackgroundResource(R.drawable.bg_terracotta_badge)
                holder.tvPhotoChipText.visibility = if (holder.isGrid) View.GONE else View.VISIBLE
                holder.tvPhotoChipText.setText(R.string.photo_chip_first)
                holder.tvPhotoChipText.setTextColor(color)
                ImageViewCompat.setImageTintList(holder.ivPhotoChipIcon, ColorStateList.valueOf(color))
                holder.llPhotoStatusChip.isEnabled = !isBusy
            }
            is PhotoCheckInStatus.Upcoming -> {
                holder.flPhotoDueDot.visibility = View.GONE
                if (holder.isGrid) {
                    holder.llPhotoStatusChip.visibility = View.GONE
                } else {
                    val color = ContextCompat.getColor(context, R.color.text_muted)
                    holder.llPhotoStatusChip.visibility = View.VISIBLE
                    holder.llPhotoStatusChip.setBackgroundResource(R.drawable.bg_rhythm_chip_unselected)
                    holder.tvPhotoChipText.visibility = View.VISIBLE
                    holder.tvPhotoChipText.text = if (photoStatus.days > 0L) {
                        context.getString(R.string.photo_chip_upcoming_days, photoStatus.days)
                    } else {
                        context.getString(R.string.photo_chip_upcoming_hours, photoStatus.hours.coerceAtLeast(1L))
                    }
                    holder.tvPhotoChipText.setTextColor(color)
                    ImageViewCompat.setImageTintList(holder.ivPhotoChipIcon, ColorStateList.valueOf(color))
                    holder.llPhotoStatusChip.isEnabled = !isBusy
                }
            }
        }
    }

    override fun getItemCount(): Int = plants.size + if (shouldShowAddSlot) 1 else 0

    fun updateData(newPlants: List<Plant>) {
        val oldPlants = plants
        val hadAddSlot = shouldShowAddSlot
        val updatedPlants = newPlants.toList()
        plants = updatedPlants
        val hasAddSlot = shouldShowAddSlot

        if (hadAddSlot != hasAddSlot) {
            notifyDataSetChanged()
            return
        }

        val diffResult = DiffUtil.calculateDiff(
            object : DiffUtil.Callback() {
                override fun getOldListSize(): Int = oldPlants.size
                override fun getNewListSize(): Int = updatedPlants.size

                override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                    oldPlants[oldItemPosition].id == updatedPlants[newItemPosition].id

                override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                    oldPlants[oldItemPosition] == updatedPlants[newItemPosition]

                override fun getChangePayload(oldItemPosition: Int, newItemPosition: Int): Any? {
                    val old = oldPlants[oldItemPosition]
                    val new = updatedPlants[newItemPosition]
                    return if ((old.name == new.name) && (old.imageUri == new.imageUri)) {
                        PAYLOAD_TICK
                    } else {
                        null
                    }
                }
            },
        )
        diffResult.dispatchUpdatesTo(this)
    }

    fun notifyTick() {
        if (plants.isNotEmpty()) {
            notifyItemRangeChanged(0, plants.size, PAYLOAD_TICK)
        }
    }

    fun refreshThumbnails() {
        if (plants.isNotEmpty()) {
            notifyItemRangeChanged(0, plants.size, PAYLOAD_REFRESH_THUMBNAIL)
        }
    }

    private fun formatCompactInterval(intervalMinutes: Int): String {
        val parts = WateringTimeFormatter.splitIntervalMinutes(intervalMinutes)
        return when {
            (parts.hours >= 24) && (parts.hours % 24 == 0) && (parts.minutes == 0) ->
                "Every ${parts.hours / 24}d"
            parts.hours >= 24 ->
                "Every ${parts.hours / 24}d ${parts.hours % 24}h"
            (parts.hours > 0) && (parts.minutes > 0) ->
                "Every ${parts.hours}h ${parts.minutes}m"
            parts.hours > 0 ->
                "Every ${parts.hours}h"
            else ->
                "Every ${parts.minutes.coerceAtLeast(1)}m"
        }
    }

    companion object {
        private const val VIEW_TYPE_LIST = 0
        private const val VIEW_TYPE_GRID = 1
        private const val VIEW_TYPE_ADD_SLOT = 2
        private const val DASHBOARD_SLOT_MIN_HEIGHT_DP = 228
        private const val PAYLOAD_TICK = "payload_tick"
        private const val PAYLOAD_REFRESH_THUMBNAIL = "payload_refresh_thumbnail"
        private const val THUMBNAIL_SIZE_DP = 360
        private const val DISABLED_BUTTON_ALPHA = 0.7f
        private const val DISABLED_DELETE_ALPHA = 0.4f
    }
}
