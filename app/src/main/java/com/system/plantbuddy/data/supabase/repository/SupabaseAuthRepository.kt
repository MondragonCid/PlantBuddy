package com.system.plantbuddy.data.supabase.repository

import com.system.plantbuddy.data.model.User
import com.system.plantbuddy.data.repository.AuthProvider
import com.system.plantbuddy.data.repository.AuthRepository
import com.system.plantbuddy.data.repository.AuthResult
import com.system.plantbuddy.data.repository.SessionExpiredException
import com.system.plantbuddy.data.supabase.SupabaseClientProvider
import com.system.plantbuddy.domain.validator.GardenCircleValidator
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Facebook
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.Email
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SupabaseAuthRepository(
    private val client: SupabaseClient = SupabaseClientProvider.client,
) : AuthRepository {

    override suspend fun registerUser(user: User): AuthResult = withContext(Dispatchers.IO) {
        try {
            val normalizedEmail = user.email.trim().lowercase()
            client.auth.signUpWith(Email) {
                email = normalizedEmail
                password = user.password
            }
            if (client.auth.currentSessionOrNull() != null) {
                AuthResult.Authenticated(AuthProvider.EMAIL)
            } else {
                AuthResult.EmailConfirmationRequired(normalizedEmail)
            }
        } catch (e: Exception) {
            AuthResult.Error(friendlyAuthError(e, "Unable to create account. Please try again."))
        }
    }

    override suspend fun loginWithEmail(email: String, password: String): AuthResult =
        withContext(Dispatchers.IO) {
            try {
                val normalizedEmail = email.trim().lowercase()
                client.auth.signInWith(Email) {
                    this.email = normalizedEmail
                    this.password = password
                }
                AuthResult.Authenticated(AuthProvider.EMAIL)
            } catch (e: Exception) {
                AuthResult.Error(friendlyAuthError(e, "Invalid email or password."))
            }
        }

    override suspend fun signInWithProvider(provider: AuthProvider): AuthResult =
        withContext(Dispatchers.IO) {
            try {
                when (provider) {
                    AuthProvider.GOOGLE -> {
                        client.auth.signInWith(Google)
                        AuthResult.OAuthLaunched
                    }
                    AuthProvider.FACEBOOK -> {
                        client.auth.signInWith(Facebook)
                        AuthResult.OAuthLaunched
                    }
                    AuthProvider.EMAIL -> AuthResult.Error("Unsupported provider")
                }
            } catch (e: Exception) {
                AuthResult.Error(
                    friendlyAuthError(e, "Unable to open ${provider.displayName} sign-in."),
                )
            }
        }

    override suspend fun hasActiveSession(): Boolean = withContext(Dispatchers.IO) {
        try {
            client.auth.awaitInitialization()
            client.auth.currentSessionOrNull() != null
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun signOut() {
        withContext(Dispatchers.IO) {
            try {
                client.auth.signOut()
            } catch (_: Exception) {
                // Best-effort sign-out; local session is still cleared by SDK when possible.
            }
        }
    }

    override suspend fun getCurrentUserId(): String = withContext(Dispatchers.IO) {
        client.auth.awaitInitialization()
        client.auth.currentUserOrNull()?.id ?: throw SessionExpiredException()
    }

    override suspend fun getSuggestedDisplayName(): String = withContext(Dispatchers.IO) {
        try {
            client.auth.awaitInitialization()
            val user = client.auth.currentUserOrNull()
                ?: return@withContext GardenCircleValidator.DEFAULT_DISPLAY_NAME
            val metaName = (user.userMetadata?.get("full_name") ?: user.userMetadata?.get("name"))
                ?.toString()
                ?.trim('"')
                ?.takeIf { it.isNotBlank() }
            if (metaName != null) {
                GardenCircleValidator.sanitizeDisplayName(metaName)
            } else {
                GardenCircleValidator.deriveDisplayNameFromEmail(user.email)
            }
        } catch (_: Exception) {
            GardenCircleValidator.DEFAULT_DISPLAY_NAME
        }
    }

    private fun friendlyAuthError(error: Exception, fallback: String): String {
        val raw = error.message.orEmpty()
        return when {
            raw.contains("Invalid login credentials", ignoreCase = true) ->
                "Invalid email or password."
            raw.contains("Email not confirmed", ignoreCase = true) ->
                "Please confirm your email address before logging in."
            raw.contains("User already registered", ignoreCase = true) ->
                "Email is already registered. Please log in."
            raw.contains("provider is not enabled", ignoreCase = true) ->
                "This sign-in provider is not enabled in Supabase yet."
            raw.isNotBlank() -> raw.lineSequence().first().take(120)
            else -> fallback
        }
    }
}
