package com.system.plantbuddy.feature.auth.login

import com.system.plantbuddy.data.repository.AuthProvider

interface LoginContract {
    interface View {
        fun showLoginSuccess(provider: AuthProvider)
        fun onExistingSessionFound()
        fun onOAuthFlowLaunched()
        fun showLoginError(message: String)
    }

    interface Presenter {
        fun checkExistingSession()
        fun attemptLogin(email: String, password: String)
        fun attemptProviderLogin(provider: AuthProvider)
    }
}
