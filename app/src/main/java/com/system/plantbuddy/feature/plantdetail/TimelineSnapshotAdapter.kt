package com.system.plantbuddy.feature.plantdetail

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.system.plantbuddy.R
import com.system.plantbuddy.domain.formatter.AnnotatedPlantPhoto
import com.system.plantbuddy.ui.PlantImageLoader
import java.text.DateFormat
import java.util.Date

/**
 * Renders the continuous vertical botanical vine Growth Timeline inside [PlantDetailActivity].
 */
class TimelineSnapshotAdapter(
    private val isReadOnly: Boolean = false,
    private val onSnapshotClick: (AnnotatedPlantPhoto) -> Unit,
    private val onDeleteSnapshotClick: (AnnotatedPlantPhoto) -> Unit,
) : RecyclerView.Adapter<TimelineSnapshotAdapter.SnapshotViewHolder>() {

    private var entries: List<AnnotatedPlantPhoto> = emptyList()

    class SnapshotViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val viewVineTop: View = view.findViewById(R.id.viewVineTop)
        val viewVineBottom: View = view.findViewById(R.id.viewVineBottom)
        val viewVineNode: View = view.findViewById(R.id.viewVineNode)
        val ivPhoto: ImageView = view.findViewById(R.id.ivSnapshotPhoto)
        val tvDay: TextView = view.findViewById(R.id.tvSnapshotDay)
        val tvTag: TextView = view.findViewById(R.id.tvSnapshotTag)
        val tvDate: TextView = view.findViewById(R.id.tvSnapshotDate)
        val tvCaption: TextView = view.findViewById(R.id.tvSnapshotCaption)
        val btnDelete: ImageButton = view.findViewById(R.id.btnDeleteSnapshot)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SnapshotViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_timeline_snapshot, parent, false)
        return SnapshotViewHolder(view)
    }

    override fun onBindViewHolder(holder: SnapshotViewHolder, position: Int) {
        val item = entries[position]
        val context = holder.itemView.context

        holder.viewVineTop.visibility = if (position == 0) View.INVISIBLE else View.VISIBLE
        holder.viewVineBottom.visibility = if (position == entries.lastIndex) View.INVISIBLE else View.VISIBLE
        holder.viewVineNode.setBackgroundResource(
            if (item.isLatest) R.drawable.bg_timeline_node_latest else R.drawable.bg_timeline_node_past,
        )

        val dayBadgeLabel = context.getString(R.string.timeline_stamp_day, item.dayNumber)
        holder.tvDay.text = dayBadgeLabel
        if (item.isLatest) {
            holder.tvDay.setBackgroundResource(R.drawable.bg_status_badge)
            holder.tvDay.setTextColor(ContextCompat.getColor(context, R.color.status_badge_text))
        } else {
            holder.tvDay.setBackgroundResource(R.drawable.bg_specimen_mat)
            holder.tvDay.setTextColor(ContextCompat.getColor(context, R.color.text_muted))
        }

        when {
            item.isLatest && entries.size > 1 -> {
                holder.tvTag.visibility = View.VISIBLE
                holder.tvTag.setText(R.string.timeline_entry_latest_tag)
                holder.tvTag.setTextColor(ContextCompat.getColor(context, R.color.terracotta_tonal_text))
            }
            item.isOrigin -> {
                holder.tvTag.visibility = View.VISIBLE
                holder.tvTag.setText(R.string.timeline_entry_origin_tag)
                holder.tvTag.setTextColor(ContextCompat.getColor(context, R.color.botanical_stem))
            }
            else -> {
                holder.tvTag.visibility = View.GONE
            }
        }

        holder.tvDate.text = DateFormat.getDateInstance(DateFormat.MEDIUM)
            .format(Date(item.photo.takenAtMillis))

        if (item.photo.caption.isNotBlank()) {
            holder.tvCaption.text = item.photo.caption
            holder.tvCaption.setTextColor(ContextCompat.getColor(context, R.color.dark_forest))
        } else {
            holder.tvCaption.setText(R.string.timeline_entry_no_caption)
            holder.tvCaption.setTextColor(ContextCompat.getColor(context, R.color.text_hint))
        }

        val thumbPx = (SNAPSHOT_THUMB_DP * holder.itemView.resources.displayMetrics.density).toInt()
        PlantImageLoader.loadThumbnail(holder.ivPhoto, item.photo.imageUri, thumbPx)

        holder.itemView.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) {
                onSnapshotClick(entries[pos])
            }
        }
        holder.btnDelete.visibility = if (isReadOnly) View.GONE else View.VISIBLE
        holder.btnDelete.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (!isReadOnly && (pos != RecyclerView.NO_POSITION)) {
                onDeleteSnapshotClick(entries[pos])
            }
        }
    }

    override fun getItemCount(): Int = entries.size

    fun updateData(newEntries: List<AnnotatedPlantPhoto>) {
        val oldList = entries
        val updated = newEntries.toList()
        val diff = DiffUtil.calculateDiff(
            object : DiffUtil.Callback() {
                override fun getOldListSize(): Int = oldList.size
                override fun getNewListSize(): Int = updated.size

                override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                    oldList[oldItemPosition].photo.id == updated[newItemPosition].photo.id

                override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                    oldList[oldItemPosition] == updated[newItemPosition]
            },
        )
        entries = updated
        diff.dispatchUpdatesTo(this)
    }

    companion object {
        private const val SNAPSHOT_THUMB_DP = 112
    }
}
