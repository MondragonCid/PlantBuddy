package com.system.plantbuddy.auth

import com.system.plantbuddy.model.DatabaseMock
import com.system.plantbuddy.model.User

class SignupPresenter(private val view: SignupContract.View) : SignupContract.Presenter {

    override fun attemptSignup(email: String, password: String, confirmPassword: String) {
        if (email.isEmpty() || password.isEmpty() || confirmPassword.isEmpty()) {
            view.showSignupError("Please fill in all fields")
            return
        }

        if (password != confirmPassword) {
            view.showSignupError("Passwords do not match")
            return
        }

        val newUser = User(email, password)
        val isRegistered = DatabaseMock.registerUser(newUser)

        if (isRegistered) {
            view.showSignupSuccess()
        } else {
            view.showSignupError("Email is already registered. Please log in.")
        }
    }
}