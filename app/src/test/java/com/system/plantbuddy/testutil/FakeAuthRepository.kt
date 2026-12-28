package com.system.plantbuddy.testutil

import com.system.plantbuddy.data.model.User
import com.system.plantbuddy.data.repository.AuthProvider
import com.system.plantbuddy.data.repository.AuthRepository
import com.system.plantbuddy.data.repository.AuthResult
import com.system.plantbuddy.domain.validator.GardenCircleValidator

class FakeAuthRepository(
    private val activeSession: Boolean = true,
    private val registerResultProvider: (User) -> AuthResult = { AuthResult.Authenticated(AuthProvider.EMAIL) },
    private val loginResult: AuthResult = AuthResult.Authenticated(AuthProvider.EMAIL),
    private val providerResult: AuthResult = AuthResult.Authenticated(AuthProvider.GOOGLE),
    private val currentUserId: String = "local-user",
    private val suggestedDisplayName: String = GardenCircleValidator.DEFAULT_DISPLAY_NAME,
    private val onSignOut: () -> Unit = {},
) : AuthRepository {
    var signOutCount = 0

    override suspend fun registerUser(user: User): AuthResult = registerResultProvider(user)

    override suspend fun loginWithEmail(email: String, password: String): AuthResult = loginResult

    override suspend fun signInWithProvider(provider: AuthProvider): AuthResult = providerResult

    override suspend fun hasActiveSession(): Boolean = activeSession

    override suspend fun signOut() {
        signOutCount++
        onSignOut()
    }

    override suspend fun getCurrentUserId(): String = currentUserId

    override suspend fun getSuggestedDisplayName(): String = suggestedDisplayName
}
