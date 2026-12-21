package com.system.plantbuddy.data

import com.system.plantbuddy.data.model.User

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
}
