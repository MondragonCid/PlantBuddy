package com.system.plantbuddy.dashboard

import com.system.plantbuddy.model.Plant

interface DashboardContract {
    interface View {
        fun showPlants(plants: List<Plant>)
        fun showEmptyState()
        fun requestExactAlarmPermission()
    }
    interface Presenter {
        fun loadPlants()
        fun calculateTimeRemaining(nextWateringTimeMillis: Long): String
        fun getUpdatedStatus(plant: Plant): String
        fun waterPlant(plant: Plant)
        fun redoWatering(plant: Plant)
        fun deletePlant(plant: Plant)
        fun searchPlants(query: String)
    }
}