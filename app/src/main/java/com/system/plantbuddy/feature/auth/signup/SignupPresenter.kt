package com.system.plantbuddy.feature.auth.signup

import com.system.plantbuddy.data.model.User
import com.system.plantbuddy.data.repository.AuthProvider
import com.system.plantbuddy.data.repository.AuthRepository
import com.system.plantbuddy.data.repository.AuthResult
import com.system.plantbuddy.data.repository.MockAuthRepository
import com.system.plantbuddy.domain.validator.PasswordValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class SignupPresenter(
    private val view: SignupContract.View,
    private val scope: CoroutineScope,
    private val authRepository: AuthRepository = MockAuthRepository(),
) : SignupContract.Presenter {

    override fun onPasswordChanged(password: String) {
        view.updatePasswordRequirements(PasswordValidator.validate(password))
    }

    override fun attemptSignup(email: String, password: String, confirmPassword: String) {
        val trimmedEmail = email.trim()
        if (trimmedEmail.isEmpty() || password.isEmpty() || confirmPassword.isEmpty()) {
            view.showSignupError("Please fill in all fields")
            return
        }

        if (!EMAIL_REGEX.matches(trimmedEmail)) {
            view.showSignupError("Please enter a valid email address")
            return
        }

        val passwordResult = PasswordValidator.validate(password)
        view.updatePasswordRequirements(passwordResult)
        PasswordValidator.firstErrorMessage(passwordResult)?.let { error ->
            view.showSignupError(error)
            return
        }

        if (password != confirmPassword) {
            view.showSignupError("Passwords do not match")
            return
        }

        scope.launch {
            when (val result = authRepository.registerUser(User(trimmedEmail, password))) {
                is AuthResult.Authenticated -> view.showSignupSuccess(requiresEmailConfirmation = false)
                is AuthResult.EmailConfirmationRequired ->
                    view.showSignupSuccess(requiresEmailConfirmation = true)
                is AuthResult.Error -> view.showSignupError(result.message)
                AuthResult.OAuthLaunched -> view.onOAuthFlowLaunched()
            }
        }
    }

    override fun attemptProviderSignup(provider: AuthProvider) {
        scope.launch {
            when (val result = authRepository.signInWithProvider(provider)) {
                is AuthResult.Authenticated -> view.showProviderSignupSuccess(result.provider)
                AuthResult.OAuthLaunched -> view.onOAuthFlowLaunched()
                is AuthResult.Error -> view.showSignupError(result.message)
                is AuthResult.EmailConfirmationRequired ->
                    view.showSignupSuccess(requiresEmailConfirmation = true)
            }
        }
    }

    companion object {
        private val EMAIL_REGEX = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    }
}
