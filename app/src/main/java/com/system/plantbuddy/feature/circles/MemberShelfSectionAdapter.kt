package com.system.plantbuddy.feature.circles

import android.os.Parcelable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.system.plantbuddy.R
import com.system.plantbuddy.data.model.SharedCirclePlant

data class MemberShelfSection(
    val ownerUserId: String,
    val ownerDisplayName: String,
    val isOwnedByCurrentUser: Boolean,
    val plants: List<SharedCirclePlant>,
)

/**
 * Outer vertical adapter for Shared Garden Circles ("All" view).
 * Renders one stationary wooden shelf ledge per active member with a horizontal
 * scrolling carousel of potted plants gliding across the wood.
 */
class MemberShelfSectionAdapter(
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val onPlantClick: (SharedCirclePlant) -> Unit,
    private val onCompareClick: (SharedCirclePlant) -> Unit,
    private val onAddToShelfClick: () -> Unit,
    private val onExpandMemberClick: (String) -> Unit,
) : RecyclerView.Adapter<MemberShelfSectionAdapter.ShelfSectionViewHolder>() {

    private var sections: List<MemberShelfSection> = emptyList()
    private val sharedPool = RecyclerView.RecycledViewPool().apply {
        setMaxRecycledViews(0, 14)
        setMaxRecycledViews(1, 4)
    }
    private val horizontalScrollStates = HashMap<String, Parcelable?>()

    inner class ShelfSectionViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val llHeader: View = view.findViewById(R.id.llMemberShelfHeader)
        val tvOwnerInitial: TextView = view.findViewById(R.id.tvShelfOwnerInitial)
        val tvOwnerTitle: TextView = view.findViewById(R.id.tvShelfOwnerTitle)
        val tvPlantCount: TextView = view.findViewById(R.id.tvShelfPlantCount)
        val tvSeeAll: TextView = view.findViewById(R.id.tvShelfSeeAll)
        val rvShelfPlants: RecyclerView = view.findViewById(R.id.rvMemberShelfPlants)

        val layoutManager: LinearLayoutManager = LinearLayoutManager(
            view.context,
            LinearLayoutManager.HORIZONTAL,
            false,
        ).apply {
            initialPrefetchItemCount = 3
        }

        val innerAdapter: SharedCirclePlantAdapter = SharedCirclePlantAdapter(
            clock = clock,
            isHorizontalShelf = true,
            hideOwnerAttribution = true,
            onPlantClick = onPlantClick,
            onCompareClick = onCompareClick,
            onAddToShelfClick = onAddToShelfClick,
        )

        var boundOwnerUserId: String? = null

        init {
            rvShelfPlants.layoutManager = layoutManager
            rvShelfPlants.adapter = innerAdapter
            rvShelfPlants.setRecycledViewPool(sharedPool)
            rvShelfPlants.itemAnimator = null
            rvShelfPlants.addOnScrollListener(
                object : RecyclerView.OnScrollListener() {
                    override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                        if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                            boundOwnerUserId?.let { id ->
                                horizontalScrollStates[id] = layoutManager.onSaveInstanceState()
                            }
                        }
                    }
                },
            )
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ShelfSectionViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_member_shelf_row, parent, false)
        return ShelfSectionViewHolder(view)
    }

    override fun onBindViewHolder(holder: ShelfSectionViewHolder, position: Int) {
        val section = sections[position]
        val context = holder.itemView.context

        holder.boundOwnerUserId?.let { previousOwnerId ->
            horizontalScrollStates[previousOwnerId] = holder.layoutManager.onSaveInstanceState()
        }
        holder.boundOwnerUserId = section.ownerUserId

        if (section.isOwnedByCurrentUser) {
            val youLabel = context.getString(R.string.circle_owner_you_short)
            holder.tvOwnerInitial.text = youLabel.first().uppercaseChar().toString()
            holder.tvOwnerInitial.setBackgroundResource(R.drawable.bg_status_badge)
            holder.tvOwnerInitial.setTextColor(ContextCompat.getColor(context, R.color.status_badge_text))
            holder.tvOwnerTitle.text = context.getString(R.string.circle_shelf_owner_you)
        } else {
            val initial = section.ownerDisplayName.firstOrNull { it.isLetterOrDigit() }
                ?.uppercaseChar()
                ?.toString()
                ?: "F"
            holder.tvOwnerInitial.text = initial
            holder.tvOwnerInitial.setBackgroundResource(R.drawable.bg_specimen_mat)
            holder.tvOwnerInitial.setTextColor(ContextCompat.getColor(context, R.color.text_muted))
            holder.tvOwnerTitle.text = context.getString(
                R.string.circle_shelf_owner_named,
                section.ownerDisplayName,
            )
        }

        holder.tvPlantCount.text = if (section.plants.size == 1) {
            context.getString(R.string.circle_shelf_count_single)
        } else {
            context.getString(R.string.circle_shelf_count_plural, section.plants.size)
        }

        val totalShelfItems = section.plants.size + if (section.isOwnedByCurrentUser) 1 else 0
        holder.tvSeeAll.setText(
            if (totalShelfItems >= 3) {
                R.string.circle_shelf_see_all_swipe
            } else {
                R.string.circle_shelf_see_all
            },
        )

        holder.llHeader.setOnClickListener {
            onExpandMemberClick(section.ownerUserId)
        }

        holder.innerAdapter.updateData(
            newItems = section.plants,
            allowAddSlot = section.isOwnedByCurrentUser,
        )

        val savedState = horizontalScrollStates[section.ownerUserId]
        if (savedState != null) {
            holder.layoutManager.onRestoreInstanceState(savedState)
        } else {
            holder.layoutManager.scrollToPositionWithOffset(0, 0)
        }
    }

    override fun onViewRecycled(holder: ShelfSectionViewHolder) {
        holder.boundOwnerUserId?.let { id ->
            horizontalScrollStates[id] = holder.layoutManager.onSaveInstanceState()
        }
        super.onViewRecycled(holder)
    }

    override fun getItemCount(): Int = sections.size

    fun updateSections(newSections: List<MemberShelfSection>) {
        sections = newSections.toList()
        val activeIds = sections.mapTo(HashSet()) { it.ownerUserId }
        horizontalScrollStates.keys.retainAll(activeIds)
        notifyDataSetChanged()
    }
}
