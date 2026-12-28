package com.system.plantbuddy.data.repository

import com.system.plantbuddy.data.mock.DatabaseMock
import com.system.plantbuddy.data.model.User
import com.system.plantbuddy.domain.validator.GardenCircleValidator

enum class AuthProvider(val displayName: String) {
    EMAIL("Email"),
    GOOGLE("Google"),
    FACEBOOK("Facebook"),
}

sealed class AuthResult {
    data class Authenticated(val provider: AuthProvider) : AuthResult()
    data object OAuthLaunched : AuthResult()
    data class EmailConfirmationRequired(val email: String) : AuthResult()
    data class Error(val message: String) : AuthResult()
}

interface AuthRepository {
    suspend fun registerUser(user: User): AuthResult
    suspend fun loginWithEmail(email: String, password: String): AuthResult
    suspend fun signInWithProvider(provider: AuthProvider): AuthResult
    suspend fun hasActiveSession(): Boolean
    suspend fun signOut()
    suspend fun getCurrentUserId(): String = "local-user"
    suspend fun getCurrentUserEmail(): String? = null
    suspend fun getSuggestedDisplayName(): String = GardenCircleValidator.DEFAULT_DISPLAY_NAME

}

class MockAuthRepository : AuthRepository {
    override suspend fun registerUser(user: User): AuthResult {
        return if (DatabaseMock.registerUser(user)) {
            AuthResult.Authenticated(AuthProvider.EMAIL)
        } else {
            AuthResult.Error("Email is already registered. Please log in.")
        }
    }

    override suspend fun loginWithEmail(email: String, password: String): AuthResult {
        return if (DatabaseMock.validateLogin(email, password)) {
            AuthResult.Authenticated(AuthProvider.EMAIL)
        } else {
            AuthResult.Error("Invalid credentials. Please sign up.")
        }
    }

    override suspend fun signInWithProvider(provider: AuthProvider): AuthResult {
        return if (provider == AuthProvider.EMAIL) {
            AuthResult.Error("Unsupported provider")
        } else {
            DatabaseMock.startProviderSession()
            AuthResult.Authenticated(provider)
        }
    }

    override suspend fun hasActiveSession(): Boolean = DatabaseMock.hasActiveSession()

    override suspend fun signOut() {
        DatabaseMock.signOut()
    }

    override suspend fun getCurrentUserId(): String = DatabaseMock.getCurrentUserId()

    override suspend fun getCurrentUserEmail(): String? = DatabaseMock.getCurrentUserEmail()

    override suspend fun getSuggestedDisplayName(): String = DatabaseMock.getSuggestedDisplayName()
}
