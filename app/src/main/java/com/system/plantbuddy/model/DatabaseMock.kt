package com.system.plantbuddy.model

object DatabaseMock {
    // --- USER DATA ---
    private val userList = ArrayList<User>()

    fun registerUser(newUser: User): Boolean {
        for (user in userList) {
            if (user.email == newUser.email) {
                return false // Email taken
            }
        }
        userList.add(newUser)
        return true
    }

    fun validateLogin(email: String, password: String): Boolean {
        for (user in userList) {
            if (user.email == email && user.password == password) {
                return true
            }
        }
        return false
    }

    // --- PLANT DATA ---
    private val plantList = ArrayList<Plant>()

    fun addPlant(plant: Plant) {
        plantList.add(plant)
    }

    fun getPlants(): ArrayList<Plant> {
        return plantList
    }

    fun deletePlant(plantId: String) {
        plantList.removeIf { it.id == plantId }
    }
}