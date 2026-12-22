package com.system.plantbuddy.data

import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.User

object DatabaseMock {
    private val userList = mutableListOf<User>()
    private val plantList = mutableListOf<Plant>()
    private var activeSession: Boolean = false

    fun registerUser(newUser: User): Boolean {
        val normalizedEmail = normalizeEmail(newUser.email)
        if (userList.any { (email) -> email == normalizedEmail }) {
            return false
        }
        userList.add(newUser.copy(email = normalizedEmail))
        activeSession = true
        return true
    }

    fun validateLogin(email: String, password: String): Boolean {
        val normalizedEmail = normalizeEmail(email)
        val matched = userList.any { (storedEmail, storedPassword) ->
            (storedEmail == normalizedEmail) && (storedPassword == password)
        }
        if (matched) {
            activeSession = true
        }
        return matched
    }

    fun startProviderSession() {
        activeSession = true
    }

    fun hasActiveSession(): Boolean = activeSession

    fun signOut() {
        activeSession = false
    }

    fun addPlant(plant: Plant) {
        plantList.add(plant)
    }

    fun updatePlant(updatedPlant: Plant) {
        val index = plantList.indexOfFirst { it.id == updatedPlant.id }
        if (index != -1) {
            plantList[index] = updatedPlant
        }
    }

    fun getPlants(): List<Plant> = plantList.toList()

    fun getPlantById(plantId: String): Plant? =
        plantList.firstOrNull { item -> item.id == plantId }

    fun deletePlant(plantId: String) {
        plantList.removeAll { it.id == plantId }
    }

    fun clear() {
        userList.clear()
        plantList.clear()
        activeSession = false
    }

    private fun normalizeEmail(email: String): String = email.trim().lowercase()
}
