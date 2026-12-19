package com.system.plantbuddy.feature.auth.signup

interface SignupContract {
    interface View {
        fun showSignupSuccess()
        fun showSignupError(message: String)
    }

    interface Presenter {
        fun attemptSignup(email: String, password: String, confirmPassword: String)
    }
}
