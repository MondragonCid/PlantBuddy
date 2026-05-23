package com.system.plantbuddy.auth

import com.system.plantbuddy.model.DatabaseMock

class LoginPresenter(private val view: LoginContract.View) : LoginContract.Presenter {
    override fun attemptLogin(email: String, password: String) {
        if (email.isEmpty() || password.isEmpty()) {
            view.showLoginError("Fields cannot be empty")
            return
        }

        val isValidUser = DatabaseMock.validateLogin(email, password)

        if (isValidUser) {
            view.showLoginSuccess()
        } else {
            view.showLoginError("Invalid credentials. Please sign up.")
        }
    }
}