package com.system.plantbuddy.feature.auth.login

import com.system.plantbuddy.data.repository.AuthProvider
import com.system.plantbuddy.data.repository.AuthRepository
import com.system.plantbuddy.data.repository.AuthResult
import com.system.plantbuddy.data.repository.MockAuthRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class LoginPresenter(
    private val view: LoginContract.View,
    private val scope: CoroutineScope,
    private val authRepository: AuthRepository = MockAuthRepository(),
) : LoginContract.Presenter {

    override fun checkExistingSession() {
        scope.launch {
            if (authRepository.hasActiveSession()) {
                view.onExistingSessionFound()
            }
        }
    }

    override fun attemptLogin(email: String, password: String) {
        val trimmedEmail = email.trim()
        if (trimmedEmail.isEmpty() || password.isEmpty()) {
            view.showLoginError("Please enter email and password")
            return
        }

        scope.launch {
            when (val result = authRepository.loginWithEmail(trimmedEmail, password)) {
                is AuthResult.Authenticated -> view.showLoginSuccess(result.provider)
                is AuthResult.Error -> view.showLoginError(result.message)
                is AuthResult.EmailConfirmationRequired ->
                    view.showLoginError("Please confirm your email address before logging in.")
                AuthResult.OAuthLaunched -> view.onOAuthFlowLaunched()
            }
        }
    }

    override fun attemptProviderLogin(provider: AuthProvider) {
        scope.launch {
            when (val result = authRepository.signInWithProvider(provider)) {
                is AuthResult.Authenticated -> view.showLoginSuccess(result.provider)
                AuthResult.OAuthLaunched -> view.onOAuthFlowLaunched()
                is AuthResult.Error -> view.showLoginError(result.message)
                is AuthResult.EmailConfirmationRequired ->
                    view.showLoginError("Please confirm your email address before logging in.")
            }
        }
    }
}
