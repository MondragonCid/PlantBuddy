package com.system.plantbuddy.feature.auth.login

import com.system.plantbuddy.data.AuthRepository
import com.system.plantbuddy.data.MockAuthRepository

class LoginPresenter(
    private val view: LoginContract.View,
    private val authRepository: AuthRepository = MockAuthRepository()
) : LoginContract.Presenter {

    override fun attemptLogin(email: String, password: String) {
        val trimmedEmail = email.trim()
        if (trimmedEmail.isEmpty() || password.isEmpty()) {
            view.showLoginError("Please enter email and password")
            return
        }

        if (authRepository.validateLogin(trimmedEmail, password)) {
            view.showLoginSuccess()
        } else {
            view.showLoginError("Invalid credentials. Please sign up.")
        }
    }
}
