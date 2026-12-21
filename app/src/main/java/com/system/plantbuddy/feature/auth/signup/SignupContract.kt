package com.system.plantbuddy.feature.auth.signup

import com.system.plantbuddy.data.AuthProvider
import com.system.plantbuddy.feature.auth.PasswordValidationResult

interface SignupContract {
    interface View {
        fun updatePasswordRequirements(result: PasswordValidationResult)
        fun showSignupSuccess(requiresEmailConfirmation: Boolean)
        fun showProviderSignupSuccess(provider: AuthProvider)
        fun onOAuthFlowLaunched()
        fun showSignupError(message: String)
    }

    interface Presenter {
        fun onPasswordChanged(password: String)
        fun attemptSignup(email: String, password: String, confirmPassword: String)
        fun attemptProviderSignup(provider: AuthProvider)
    }
}
