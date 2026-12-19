package com.system.plantbuddy.data

import com.system.plantbuddy.data.model.User

interface AuthRepository {
    fun registerUser(user: User): Boolean
    fun validateLogin(email: String, password: String): Boolean
}

class MockAuthRepository : AuthRepository {
    override fun registerUser(user: User): Boolean = DatabaseMock.registerUser(user)

    override fun validateLogin(email: String, password: String): Boolean =
        DatabaseMock.validateLogin(email, password)
}
