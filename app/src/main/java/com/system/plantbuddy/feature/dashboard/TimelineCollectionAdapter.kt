package com.system.plantbuddy.feature.dashboard

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.system.plantbuddy.R
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.domain.formatter.PhotoCheckInStatus
import com.system.plantbuddy.domain.formatter.PlantTimelineSummary
import com.system.plantbuddy.ui.PlantImageLoader

/**
 * Renders the Herbarium Diptych collection cards on the Timelines tab,
 * comparing each plant's Day 1 origin snapshot with its latest update.
 */
class TimelineCollectionAdapter(
    private val onCheckInClick: (Plant) -> Unit,
    private val onOpenDetailClick: (Plant) -> Unit,
    private val onCompareClick: (PlantTimelineSummary) -> Unit = {},
) : RecyclerView.Adapter<TimelineCollectionAdapter.TimelineViewHolder>() {

    private var summaries: List<PlantTimelineSummary> = emptyList()

    class TimelineViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvPlantName: TextView = view.findViewById(R.id.tvTimelinePlantName)
        val tvMeta: TextView = view.findViewById(R.id.tvTimelineMeta)
        val btnCompare: View = view.findViewById(R.id.btnTimelineCompare)
        val btnCheckIn: TextView = view.findViewById(R.id.btnTimelineCheckIn)
        val llDiptychMat: View = view.findViewById(R.id.llDiptychMat)
        val ivOriginPhoto: ImageView = view.findViewById(R.id.ivOriginPhoto)
        val tvOriginStamp: TextView = view.findViewById(R.id.tvOriginStamp)
        val ivVineConnector: View = view.findViewById(R.id.ivVineConnector)
        val cvLatestPhoto: View = view.findViewById(R.id.cvLatestPhoto)
        val ivLatestPhoto: ImageView = view.findViewById(R.id.ivLatestPhoto)
        val tvLatestStamp: TextView = view.findViewById(R.id.tvLatestStamp)
        val llAwaitingNextPhoto: View = view.findViewById(R.id.llAwaitingNextPhoto)
        val llNoPhotosPrompt: View = view.findViewById(R.id.llNoPhotosPrompt)
        val llQuoteStrip: View = view.findViewById(R.id.llQuoteStrip)
        val tvNote: TextView = view.findViewById(R.id.tvTimelineNote)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TimelineViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_plant_timeline, parent, false)
        return TimelineViewHolder(view)
    }

    override fun onBindViewHolder(holder: TimelineViewHolder, position: Int) {
        val summary = summaries[position]
        val context = holder.itemView.context
        val plant = summary.plant

        holder.tvPlantName.text = plant.name

        val rhythmLabel = if (plant.photoIntervalDays > 0) {
            context.getString(R.string.timeline_meta_rhythm, plant.photoIntervalDays)
        } else {
            context.getString(R.string.timeline_meta_rhythm_off)
        }
        val countLabel = when (summary.totalSnapshots) {
            0 -> context.getString(R.string.timeline_meta_none)
            1 -> context.getString(R.string.timeline_meta_single, summary.currentDayNumber)
            else -> context.getString(
                R.string.timeline_meta_multiple,
                summary.totalSnapshots,
                summary.currentDayNumber,
            )
        }
        holder.tvMeta.text = "$countLabel · $rhythmLabel"

        val isDue = summary.checkInStatus == PhotoCheckInStatus.DueNow
        val needsFirst = summary.checkInStatus == PhotoCheckInStatus.NeedsFirstPhoto
        when {
            needsFirst -> {
                holder.btnCheckIn.setText(R.string.timeline_btn_add_day_one)
                holder.btnCheckIn.setBackgroundResource(R.drawable.bg_terracotta_button)
                holder.btnCheckIn.setTextColor(ContextCompat.getColor(context, R.color.white))
            }
            isDue -> {
                holder.btnCheckIn.setText(R.string.timeline_btn_snap_update)
                holder.btnCheckIn.setBackgroundResource(R.drawable.bg_terracotta_button)
                holder.btnCheckIn.setTextColor(ContextCompat.getColor(context, R.color.white))
            }
            else -> {
                holder.btnCheckIn.setText(R.string.timeline_btn_add_photo)
                holder.btnCheckIn.setBackgroundResource(R.drawable.bg_rounded_light_green)
                holder.btnCheckIn.setTextColor(ContextCompat.getColor(context, R.color.brand_green_tonal_text))
            }
        }

        val thumbPx = (DIPTYCH_THUMB_SIZE_DP * holder.itemView.resources.displayMetrics.density).toInt()
        val origin = summary.originPhoto
        val latest = summary.latestPhoto
        when {
            origin == null -> {
                holder.llDiptychMat.visibility = View.GONE
                holder.llNoPhotosPrompt.visibility = View.VISIBLE
            }
            summary.totalSnapshots >= 2 && latest != null -> {
                holder.llDiptychMat.visibility = View.VISIBLE
                holder.llNoPhotosPrompt.visibility = View.GONE
                holder.ivVineConnector.visibility = View.VISIBLE
                holder.cvLatestPhoto.visibility = View.VISIBLE
                holder.tvLatestStamp.visibility = View.VISIBLE
                holder.llAwaitingNextPhoto.visibility = View.GONE

                holder.tvOriginStamp.text = context.getString(R.string.timeline_stamp_day, origin.dayNumber)
                holder.tvLatestStamp.text = context.getString(R.string.timeline_stamp_latest, latest.dayNumber)
                PlantImageLoader.loadThumbnail(holder.ivOriginPhoto, origin.photo.imageUri, thumbPx)
                PlantImageLoader.loadThumbnail(holder.ivLatestPhoto, latest.photo.imageUri, thumbPx)
            }
            else -> {
                holder.llDiptychMat.visibility = View.VISIBLE
                holder.llNoPhotosPrompt.visibility = View.GONE
                holder.ivVineConnector.visibility = View.VISIBLE
                holder.cvLatestPhoto.visibility = View.GONE
                holder.tvLatestStamp.visibility = View.GONE
                holder.llAwaitingNextPhoto.visibility = View.VISIBLE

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

        val canCompare = (summary.totalSnapshots >= 2) && (origin != null) && (latest != null)
        holder.btnCompare.visibility = if (canCompare) View.VISIBLE else View.GONE

        holder.itemView.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) {
                onOpenDetailClick(summaries[pos].plant)
            }
        }
        val compareAction = View.OnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) {
                val target = summaries[pos]
                if ((target.totalSnapshots >= 2) && (target.originPhoto != null) && (target.latestPhoto != null)) {
                    onCompareClick(target)
                } else {
                    onOpenDetailClick(target.plant)
                }
            }
        }
        holder.btnCompare.setOnClickListener(compareAction)
        holder.llDiptychMat.setOnClickListener(compareAction)
        val checkInAction = View.OnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) {
                onCheckInClick(summaries[pos].plant)
            }
        }
        holder.btnCheckIn.setOnClickListener(checkInAction)
        holder.llAwaitingNextPhoto.setOnClickListener(checkInAction)
        holder.llNoPhotosPrompt.setOnClickListener(checkInAction)
    }

    override fun getItemCount(): Int = summaries.size

    fun updateData(newSummaries: List<PlantTimelineSummary>) {
        val oldList = summaries
        val updated = newSummaries.toList()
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
        summaries = updated
        diff.dispatchUpdatesTo(this)
    }

    companion object {
        private const val DIPTYCH_THUMB_SIZE_DP = 220
    }
}
