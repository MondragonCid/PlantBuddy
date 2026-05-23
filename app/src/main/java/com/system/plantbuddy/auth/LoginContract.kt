package com.system.plantbuddy.auth

interface LoginContract {
    interface View {
        fun showLoginSuccess()
        fun showLoginError(message: String)
    }
    interface Presenter {
        fun attemptLogin(email: String, password: String)
    }
}