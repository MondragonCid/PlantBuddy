package com.system.plantbuddy.feature.dashboard

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.system.plantbuddy.R
import com.system.plantbuddy.data.model.GardenCircle

class GardenCircleListAdapter(
    private val onCircleClick: (GardenCircle) -> Unit,
) : RecyclerView.Adapter<GardenCircleListAdapter.CircleViewHolder>() {

    private var circles: List<GardenCircle> = emptyList()

    class CircleViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvCircleCardName)
        val tvOwnerBadge: TextView = view.findViewById(R.id.tvCircleOwnerBadge)
        val tvMeta: TextView = view.findViewById(R.id.tvCircleCardMeta)
        val tvInviteCode: TextView = view.findViewById(R.id.tvCircleInviteCode)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CircleViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_garden_circle, parent, false)
        return CircleViewHolder(view)
    }

    override fun onBindViewHolder(holder: CircleViewHolder, position: Int) {
        val circle = circles[position]
        val context = holder.itemView.context

        holder.tvName.text = circle.name
        holder.tvOwnerBadge.visibility = if (circle.isCurrentUserOwner) View.VISIBLE else View.GONE
        holder.tvInviteCode.text = circle.inviteCode
        holder.tvMeta.text = if (circle.memberCount == 1) {
            context.getString(R.string.circle_card_meta_single_member, circle.sharedPlantCount)
        } else {
            context.getString(R.string.circle_card_meta, circle.memberCount, circle.sharedPlantCount)
        }

        holder.itemView.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) {
                onCircleClick(circles[pos])
            }
        }
    }

    override fun getItemCount(): Int = circles.size

    fun updateData(newCircles: List<GardenCircle>) {
        val oldList = circles
        val updated = newCircles.toList()
        val diff = DiffUtil.calculateDiff(
            object : DiffUtil.Callback() {
                override fun getOldListSize(): Int = oldList.size
                override fun getNewListSize(): Int = updated.size

                override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                    oldList[oldItemPosition].id == updated[newItemPosition].id

                override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                    oldList[oldItemPosition] == updated[newItemPosition]
            },
        )
        circles = updated
        diff.dispatchUpdatesTo(this)
    }
}
