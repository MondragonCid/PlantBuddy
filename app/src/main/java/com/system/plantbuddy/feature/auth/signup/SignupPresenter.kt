package com.system.plantbuddy.feature.auth.signup

import com.system.plantbuddy.data.AuthRepository
import com.system.plantbuddy.data.MockAuthRepository
import com.system.plantbuddy.data.model.User

class SignupPresenter(
    private val view: SignupContract.View,
    private val authRepository: AuthRepository = MockAuthRepository()
) : SignupContract.Presenter {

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

        if (password != confirmPassword) {
            view.showSignupError("Passwords do not match")
            return
        }

        val isRegistered = authRepository.registerUser(User(trimmedEmail, password))
        if (isRegistered) {
            view.showSignupSuccess()
        } else {
            view.showSignupError("Email is already registered. Please log in.")
        }
    }

    companion object {
        private val EMAIL_REGEX = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    }
}
