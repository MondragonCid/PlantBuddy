package com.system.plantbuddy.dashboard

import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.system.plantbuddy.R
import com.system.plantbuddy.model.Plant

class PlantAdapter(
    private var plants: List<Plant>,
    private val presenter: DashboardContract.Presenter
) : RecyclerView.Adapter<PlantAdapter.PlantViewHolder>() {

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
        
        if (plant.imageUri.isNotEmpty()) {
            holder.ivPlantPhoto.setImageURI(Uri.parse(plant.imageUri))
        } else {
            holder.ivPlantPhoto.setImageResource(android.R.drawable.ic_menu_gallery)
        }

        val status = presenter.getUpdatedStatus(plant)
        holder.tvStatusText.text = status

        if (plant.isWatered) {
            holder.btnWaterNow.text = "Waiting.."
            holder.btnWaterNow.setBackgroundResource(R.drawable.bg_rounded_light_green)
            holder.btnWaterNow.setTextColor(android.graphics.Color.parseColor("#4A8C5C"))
            holder.llStatusBadge.visibility = View.VISIBLE // Keep visible but paused
            holder.btnWaterNow.setOnClickListener {
                presenter.redoWatering(plant)
            }
        } else {
            holder.btnWaterNow.text = "Water"
            holder.btnWaterNow.setBackgroundResource(R.drawable.bg_rounded_green)
            holder.btnWaterNow.setTextColor(android.graphics.Color.WHITE)
            holder.llStatusBadge.visibility = View.VISIBLE
            holder.btnWaterNow.setOnClickListener {
                presenter.waterPlant(plant)
            }
        }

        holder.ivDeletePlant.setOnClickListener {
            presenter.deletePlant(plant)
        }
    }

    override fun getItemCount() = plants.size

    fun updateData(newPlants: List<Plant>) {
        plants = newPlants
        notifyDataSetChanged()
    }
}