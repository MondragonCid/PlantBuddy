package com.system.plantbuddy.feature.circles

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
import com.system.plantbuddy.data.model.SharedCirclePlant
import com.system.plantbuddy.domain.formatter.CountdownDisplay
import com.system.plantbuddy.domain.formatter.WateringTimeFormatter
import com.system.plantbuddy.ui.PlantImageLoader

class SharedCirclePlantAdapter(
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val onPlantClick: (SharedCirclePlant) -> Unit,
) : RecyclerView.Adapter<SharedCirclePlantAdapter.SharedPlantViewHolder>() {

    private var items: List<SharedCirclePlant> = emptyList()

    class SharedPlantViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvSharedPlantName)
        val tvOwnerBadge: TextView = view.findViewById(R.id.tvSharedOwnerBadge)
        val llViewOnlyHint: View = view.findViewById(R.id.llViewOnlyHint)
        val llWaterBadge: View = view.findViewById(R.id.llSharedWaterBadge)
        val ivWaterIcon: ImageView = view.findViewById(R.id.ivSharedWaterIcon)
        val tvWaterText: TextView = view.findViewById(R.id.tvSharedWaterText)
        val llDiptych: View = view.findViewById(R.id.llSharedDiptych)
        val ivOriginPhoto: ImageView = view.findViewById(R.id.ivSharedOriginPhoto)
        val tvOriginStamp: TextView = view.findViewById(R.id.tvSharedOriginStamp)
        val cvLatestPhoto: View = view.findViewById(R.id.cvSharedLatestPhoto)
        val ivLatestPhoto: ImageView = view.findViewById(R.id.ivSharedLatestPhoto)
        val tvLatestStamp: TextView = view.findViewById(R.id.tvSharedLatestStamp)
        val llAwaitingLatest: View = view.findViewById(R.id.llSharedAwaitingLatest)
        val llQuoteStrip: View = view.findViewById(R.id.llSharedQuoteStrip)
        val tvNote: TextView = view.findViewById(R.id.tvSharedPlantNote)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SharedPlantViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_shared_circle_plant, parent, false)
        return SharedPlantViewHolder(view)
    }

    override fun onBindViewHolder(holder: SharedPlantViewHolder, position: Int) {
        val item = items[position]
        val context = holder.itemView.context
        val plant = item.plant
        val summary = item.timelineSummary

        holder.tvName.text = plant.name
        if (item.isOwnedByCurrentUser) {
            holder.tvOwnerBadge.setText(R.string.circle_tended_by_you)
            holder.tvOwnerBadge.setBackgroundResource(R.drawable.bg_status_badge)
            holder.tvOwnerBadge.setTextColor(ContextCompat.getColor(context, R.color.status_badge_text))
            holder.llViewOnlyHint.visibility = View.GONE
        } else {
            holder.tvOwnerBadge.text = context.getString(R.string.circle_tended_by, item.ownerDisplayName)
            holder.tvOwnerBadge.setBackgroundResource(R.drawable.bg_specimen_mat)
            holder.tvOwnerBadge.setTextColor(ContextCompat.getColor(context, R.color.text_muted))
            holder.llViewOnlyHint.visibility = View.VISIBLE
        }

        val now = clock()
        val isWatered = plant.isWateredAt(now)
        val waterColor = ContextCompat.getColor(
            context,
            if (isWatered) R.color.status_badge_text else R.color.status_urgent_text,
        )
        holder.llWaterBadge.setBackgroundResource(
            if (isWatered) R.drawable.bg_status_badge else R.drawable.bg_status_badge_urgent,
        )
        holder.tvWaterText.setTextColor(waterColor)
        ImageViewCompat.setImageTintList(holder.ivWaterIcon, ColorStateList.valueOf(waterColor))
        holder.tvWaterText.text = when (
            val countdown = WateringTimeFormatter.computeCountdown(plant.nextWateringTimeMillis, now)
        ) {
            CountdownDisplay.Overdue -> context.getString(R.string.status_needs_water)
            is CountdownDisplay.DaysHours -> context.getString(R.string.status_in_days_hours, countdown.days, countdown.hours)
            is CountdownDisplay.HoursMinutes -> context.getString(R.string.status_in_hours_minutes, countdown.hours, countdown.minutes)
            is CountdownDisplay.MinutesSeconds -> context.getString(R.string.status_in_minutes_seconds, countdown.minutes, countdown.seconds)
            is CountdownDisplay.SecondsOnly -> context.getString(R.string.status_in_seconds, countdown.seconds)
        }

        val thumbPx = (DIPTYCH_THUMB_SIZE_DP * holder.itemView.resources.displayMetrics.density).toInt()
        val origin = summary.originPhoto
        val latest = summary.latestPhoto
        when {
            origin == null -> {
                holder.llDiptych.visibility = View.GONE
            }
            summary.totalSnapshots >= 2 && latest != null -> {
                holder.llDiptych.visibility = View.VISIBLE
                holder.cvLatestPhoto.visibility = View.VISIBLE
                holder.tvLatestStamp.visibility = View.VISIBLE
                holder.llAwaitingLatest.visibility = View.GONE
                holder.tvOriginStamp.text = context.getString(R.string.timeline_stamp_day, origin.dayNumber)
                holder.tvLatestStamp.text = context.getString(R.string.timeline_stamp_latest, latest.dayNumber)
                PlantImageLoader.loadThumbnail(holder.ivOriginPhoto, origin.photo.imageUri, thumbPx)
                PlantImageLoader.loadThumbnail(holder.ivLatestPhoto, latest.photo.imageUri, thumbPx)
            }
            else -> {
                holder.llDiptych.visibility = View.VISIBLE
                holder.cvLatestPhoto.visibility = View.GONE
                holder.tvLatestStamp.visibility = View.GONE
                holder.llAwaitingLatest.visibility = View.VISIBLE
                holder.tvOriginStamp.text = context.getString(R.string.timeline_stamp_day, origin.dayNumber)
                PlantImageLoader.loadThumbnail(holder.ivOriginPhoto, origin.photo.imageUri, thumbPx)
            }
        }

        if (summary.featuredNote.isNotBlank()) {
            holder.llQuoteStrip.visibility = View.VISIBLE
            holder.tvNote.text = summary.featuredNote
        } else {
            holder.llQuoteStrip.visibility = View.GONE
        }

        holder.itemView.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) {
                onPlantClick(items[pos])
            }
        }
    }

    override fun getItemCount(): Int = items.size

    fun updateData(newItems: List<SharedCirclePlant>) {
        val oldList = items
        val updated = newItems.toList()
        val diff = DiffUtil.calculateDiff(
            object : DiffUtil.Callback() {
                override fun getOldListSize(): Int = oldList.size
                override fun getNewListSize(): Int = updated.size

                override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                    oldList[oldItemPosition].plant.id == updated[newItemPosition].plant.id

                override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                    oldList[oldItemPosition] == updated[newItemPosition]
            },
        )
        items = updated
        diff.dispatchUpdatesTo(this)
    }

    companion object {
        private const val DIPTYCH_THUMB_SIZE_DP = 200
    }
}
