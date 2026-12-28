package com.system.plantbuddy.feature.circles

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.RecyclerView
import com.system.plantbuddy.R
import com.system.plantbuddy.data.model.SharedCirclePlant
import com.system.plantbuddy.domain.formatter.CountdownDisplay
import com.system.plantbuddy.domain.formatter.WateringTimeFormatter
import com.system.plantbuddy.ui.PlantImageLoader
import com.system.plantbuddy.ui.glass.GlassMotion

class SharedCirclePlantAdapter(
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val isHorizontalShelf: Boolean = false,
    private val hideOwnerAttribution: Boolean = false,
    private val onPlantClick: (SharedCirclePlant) -> Unit,
    private val onCompareClick: (SharedCirclePlant) -> Unit = {},
    private val onAddToShelfClick: () -> Unit = {},
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var items: List<SharedCirclePlant> = emptyList()
    private var showAddSlot: Boolean = false

    class SharedPlantViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivPhoto: ImageView = view.findViewById(R.id.ivSharedLatestPhoto)
        val tvDayStamp: TextView = view.findViewById(R.id.tvSharedLatestStamp)
        val btnCompare: ImageButton = view.findViewById(R.id.btnSharedCompare)
        val llWaterBadge: View = view.findViewById(R.id.llSharedWaterBadge)
        val ivWaterIcon: ImageView = view.findViewById(R.id.ivSharedWaterIcon)
        val tvWaterText: TextView = view.findViewById(R.id.tvSharedWaterText)
        val tvName: TextView = view.findViewById(R.id.tvSharedPlantName)
        val llOwnerRow: View = view.findViewById(R.id.llSharedOwnerRow)
        val tvOwnerInitial: TextView = view.findViewById(R.id.tvSharedOwnerInitial)
        val tvOwnerBadge: TextView = view.findViewById(R.id.tvSharedOwnerBadge)
        val tvPhotoCount: TextView = view.findViewById(R.id.tvSharedPhotoCount)
        val llCompactMeta: View = view.findViewById(R.id.llSharedCompactMeta)
        val tvCompactPhotos: TextView = view.findViewById(R.id.tvSharedCompactPhotos)
        val tvCompactHealth: TextView = view.findViewById(R.id.tvSharedCompactHealth)
        val tvNote: TextView = view.findViewById(R.id.tvSharedPlantNote)
    }

    class AddSlotViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvTitle: TextView = view.findViewById(R.id.tvGhostSlotTitle)
        val tvSubtitle: TextView = view.findViewById(R.id.tvGhostSlotSubtitle)
    }

    override fun getItemViewType(position: Int): Int =
        if (showAddSlot && position == items.size) VIEW_TYPE_ADD_SLOT else VIEW_TYPE_PLANT

    override fun getItemCount(): Int = items.size + if (showAddSlot) 1 else 0

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == VIEW_TYPE_ADD_SLOT) {
            val view = inflater.inflate(R.layout.item_shared_shelf_add_slot, parent, false)
            applyHorizontalWidthIfNeeded(parent, view)
            AddSlotViewHolder(view).also { holder ->
                GlassMotion.attachSpringPress(holder.itemView)
            }
        } else {
            val view = inflater.inflate(R.layout.item_shared_circle_plant, parent, false)
            applyHorizontalWidthIfNeeded(parent, view)
            SharedPlantViewHolder(view).also { holder ->
                GlassMotion.attachSpringPress(holder.itemView)
                GlassMotion.attachSpringPress(holder.btnCompare)
            }
        }
    }

    private fun applyHorizontalWidthIfNeeded(parent: ViewGroup, itemView: View) {
        if (!isHorizontalShelf) return
        val density = parent.resources.displayMetrics.density
        val parentWidth = parent.measuredWidth.takeIf { it > 0 }
            ?: parent.resources.displayMetrics.widthPixels
        val innerWidth = (parentWidth - (32f * density)).coerceAtLeast(240f * density)
        val cardWidth = (innerWidth * HORIZONTAL_CARD_WIDTH_RATIO).toInt()
            .coerceIn((HORIZONTAL_CARD_MIN_DP * density).toInt(), (HORIZONTAL_CARD_MAX_DP * density).toInt())
        val params = itemView.layoutParams
        if (params != null) {
            params.width = cardWidth
            itemView.layoutParams = params
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is AddSlotViewHolder) {
            holder.tvTitle.setText(R.string.shelf_ghost_place_title)
            holder.tvSubtitle.setText(R.string.shelf_ghost_place_sub)
            holder.itemView.setOnClickListener { onAddToShelfClick() }
            return
        }

        val plantHolder = holder as SharedPlantViewHolder
        val item = items[position]
        val context = plantHolder.itemView.context
        val plant = item.plant
        val summary = item.timelineSummary

        plantHolder.tvName.text = plant.name

        val now = clock()
        val isWatered = plant.isWateredAt(now)
        val waterColor = ContextCompat.getColor(
            context,
            if (isWatered) R.color.status_badge_text else R.color.status_urgent_text,
        )

        if (hideOwnerAttribution) {
            plantHolder.llOwnerRow.visibility = View.GONE
            plantHolder.llCompactMeta.visibility = View.VISIBLE
            plantHolder.tvCompactPhotos.text = when (summary.totalSnapshots) {
                0 -> context.getString(R.string.shelf_photo_count_none)
                1 -> context.getString(R.string.shelf_photo_count_one)
                else -> context.getString(R.string.shelf_photo_count_many, summary.totalSnapshots)
            }
            plantHolder.tvCompactHealth.setText(
                if (isWatered) R.string.shelf_status_thriving else R.string.shelf_status_thirsty,
            )
            plantHolder.tvCompactHealth.setTextColor(
                ContextCompat.getColor(
                    context,
                    if (isWatered) R.color.brand_green_tonal_text else R.color.status_urgent_text,
                ),
            )
        } else {
            plantHolder.llOwnerRow.visibility = View.VISIBLE
            plantHolder.llCompactMeta.visibility = View.GONE
            if (item.isOwnedByCurrentUser) {
                val youLabel = context.getString(R.string.circle_owner_you_short)
                plantHolder.tvOwnerInitial.text = youLabel.first().uppercaseChar().toString()
                plantHolder.tvOwnerInitial.setBackgroundResource(R.drawable.bg_status_badge)
                plantHolder.tvOwnerInitial.setTextColor(ContextCompat.getColor(context, R.color.status_badge_text))
                plantHolder.tvOwnerBadge.text = youLabel
                plantHolder.tvOwnerBadge.setTextColor(ContextCompat.getColor(context, R.color.brand_green_tonal_text))
            } else {
                val initial = item.ownerDisplayName.firstOrNull { it.isLetterOrDigit() }
                    ?.uppercaseChar()
                    ?.toString()
                    ?: "F"
                plantHolder.tvOwnerInitial.text = initial
                plantHolder.tvOwnerInitial.setBackgroundResource(R.drawable.bg_specimen_mat)
                plantHolder.tvOwnerInitial.setTextColor(ContextCompat.getColor(context, R.color.text_muted))
                plantHolder.tvOwnerBadge.text = item.ownerDisplayName
                plantHolder.tvOwnerBadge.setTextColor(ContextCompat.getColor(context, R.color.text_muted))
            }

            if (summary.totalSnapshots > 0) {
                plantHolder.tvPhotoCount.visibility = View.VISIBLE
                plantHolder.tvPhotoCount.text = context.getString(R.string.shelf_photo_count_short, summary.totalSnapshots)
            } else {
                plantHolder.tvPhotoCount.visibility = View.GONE
            }
        }

        plantHolder.llWaterBadge.setBackgroundResource(
            if (isWatered) R.drawable.bg_status_badge else R.drawable.bg_status_badge_urgent,
        )
        plantHolder.tvWaterText.setTextColor(waterColor)
        ImageViewCompat.setImageTintList(plantHolder.ivWaterIcon, ColorStateList.valueOf(waterColor))
        plantHolder.tvWaterText.text = when (
            val countdown = WateringTimeFormatter.computeCountdown(plant.nextWateringTimeMillis, now)
        ) {
            CountdownDisplay.Overdue -> context.getString(R.string.status_needs_water)
            is CountdownDisplay.DaysHours -> context.getString(R.string.status_in_days_hours, countdown.days, countdown.hours)
            is CountdownDisplay.HoursMinutes -> context.getString(R.string.status_in_hours_minutes, countdown.hours, countdown.minutes)
            is CountdownDisplay.MinutesSeconds -> context.getString(R.string.status_in_minutes_seconds, countdown.minutes, countdown.seconds)
            is CountdownDisplay.SecondsOnly -> context.getString(R.string.status_in_seconds, countdown.seconds)
        }

        val heroUri = summary.latestPhoto?.photo?.imageUri
            ?.takeIf { it.isNotBlank() }
            ?: summary.originPhoto?.photo?.imageUri?.takeIf { it.isNotBlank() }
            ?: plant.imageUri
        val thumbPx = (SHELF_THUMB_SIZE_DP * plantHolder.itemView.resources.displayMetrics.density).toInt()
        PlantImageLoader.loadThumbnail(plantHolder.ivPhoto, heroUri, thumbPx)

        val dayNumber = summary.latestPhoto?.dayNumber ?: summary.originPhoto?.dayNumber ?: summary.currentDayNumber
        if (summary.totalSnapshots > 0) {
            plantHolder.tvDayStamp.visibility = View.VISIBLE
            plantHolder.tvDayStamp.text = context.getString(R.string.timeline_stamp_day, dayNumber)
        } else {
            plantHolder.tvDayStamp.visibility = View.GONE
        }

        val canCompare = (summary.totalSnapshots >= 2) &&
            (summary.originPhoto != null) &&
            (summary.latestPhoto != null)
        plantHolder.btnCompare.visibility = if (canCompare) View.VISIBLE else View.GONE
        plantHolder.btnCompare.setOnClickListener {
            val pos = plantHolder.bindingAdapterPosition
            if ((pos != RecyclerView.NO_POSITION) && (pos < items.size)) {
                onCompareClick(items[pos])
            }
        }

        if (summary.featuredNote.isNotBlank()) {
            plantHolder.tvNote.visibility = View.VISIBLE
            plantHolder.tvNote.text = summary.featuredNote
        } else {
            plantHolder.tvNote.visibility = View.INVISIBLE
            plantHolder.tvNote.text = ""
        }

        plantHolder.itemView.setOnClickListener {
            val pos = plantHolder.bindingAdapterPosition
            if ((pos != RecyclerView.NO_POSITION) && (pos < items.size)) {
                onPlantClick(items[pos])
            }
        }
    }

    fun updateData(newItems: List<SharedCirclePlant>, allowAddSlot: Boolean = false) {
        items = newItems.toList()
        showAddSlot = if (isHorizontalShelf) {
            allowAddSlot && items.isNotEmpty()
        } else {
            allowAddSlot && items.isNotEmpty() && (items.size % 2 == 1)
        }
        notifyDataSetChanged()
    }

    companion object {
        private const val VIEW_TYPE_PLANT = 0
        private const val VIEW_TYPE_ADD_SLOT = 1
        private const val SHELF_THUMB_SIZE_DP = 240
        private const val HORIZONTAL_CARD_WIDTH_RATIO = 0.44f
        private const val HORIZONTAL_CARD_MIN_DP = 142f
        private const val HORIZONTAL_CARD_MAX_DP = 188f
    }
}
