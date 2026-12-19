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
import com.system.plantbuddy.ui.PlantImageLoader

class PlantAdapter(
    private val presenter: DashboardContract.Presenter,
) : RecyclerView.Adapter<PlantAdapter.PlantViewHolder>() {

    private var plants: List<Plant> = emptyList()

    class PlantViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvPlantName: TextView = view.findViewById(R.id.tvPlantName)
        val tvStatusText: TextView = view.findViewById(R.id.tvStatusText)
        val ivPlantPhoto: ImageView = view.findViewById(R.id.ivPlantPhoto)
        val btnWaterNow: TextView = view.findViewById(R.id.btnWaterNow)
        val ivDeletePlant: View = view.findViewById(R.id.ivDeletePlant)
        val llStatusBadge: View = view.findViewById(R.id.llStatusBadge)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PlantViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_plant, parent, false)
        return PlantViewHolder(view)
    }

    override fun onBindViewHolder(holder: PlantViewHolder, position: Int) {
        val plant = plants[position]
        holder.tvPlantName.text = plant.name

        val thumbnailSizePx =
            (THUMBNAIL_SIZE_DP * holder.itemView.resources.displayMetrics.density).toInt()
        PlantImageLoader.loadThumbnail(holder.ivPlantPhoto, plant.imageUri, thumbnailSizePx)

        holder.ivDeletePlant.setOnClickListener {
            val adapterPosition = holder.bindingAdapterPosition
            if (adapterPosition != RecyclerView.NO_POSITION) {
                presenter.deletePlant(plants[adapterPosition])
            }
        }

        bindDynamicState(holder, plant)
    }

    override fun onBindViewHolder(
        holder: PlantViewHolder,
        position: Int,
        payloads: MutableList<Any>,
    ) {
        if (payloads.contains(PAYLOAD_TICK)) {
            bindDynamicState(holder, plants[position])
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    private fun bindDynamicState(holder: PlantViewHolder, plant: Plant) {
        val context = holder.itemView.context
        val uiState = presenter.getPlantUiState(plant)

        holder.tvStatusText.text = uiState.statusText
        holder.llStatusBadge.visibility = View.VISIBLE

        if (uiState.isWatered) {
            holder.btnWaterNow.setText(R.string.btn_waiting)
            holder.btnWaterNow.setBackgroundResource(R.drawable.bg_rounded_light_green)
            holder.btnWaterNow.setTextColor(ContextCompat.getColor(context, R.color.status_badge_text))
            holder.btnWaterNow.isEnabled = uiState.canUndoWatering
            holder.btnWaterNow.alpha = if (uiState.canUndoWatering) 1.0f else 0.7f
            holder.btnWaterNow.setOnClickListener {
                val adapterPosition = holder.bindingAdapterPosition
                if (adapterPosition != RecyclerView.NO_POSITION) {
                    val current = plants[adapterPosition]
                    if (presenter.getPlantUiState(current).canUndoWatering) {
                        presenter.redoWatering(current)
                    }
                }
            }
        } else {
            holder.btnWaterNow.setText(R.string.btn_water)
            holder.btnWaterNow.setBackgroundResource(R.drawable.bg_rounded_green)
            holder.btnWaterNow.setTextColor(ContextCompat.getColor(context, R.color.white))
            holder.btnWaterNow.isEnabled = true
            holder.btnWaterNow.alpha = 1.0f
            holder.btnWaterNow.setOnClickListener {
                val adapterPosition = holder.bindingAdapterPosition
                if (adapterPosition != RecyclerView.NO_POSITION) {
                    presenter.waterPlant(plants[adapterPosition])
                }
            }
        }
    }

    override fun getItemCount(): Int = plants.size

    fun updateData(newPlants: List<Plant>) {
        val oldPlants = plants
        val updatedPlants = newPlants.toList()
        val diffResult = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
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
        })
        plants = updatedPlants
        diffResult.dispatchUpdatesTo(this)
    }

    fun notifyTick() {
        if (plants.isNotEmpty()) {
            notifyItemRangeChanged(0, plants.size, PAYLOAD_TICK)
        }
    }

    companion object {
        private const val PAYLOAD_TICK = "payload_tick"
        private const val THUMBNAIL_SIZE_DP = 68
    }
}
