package com.system.plantbuddy.domain.validator

data class PasswordValidationResult(
    val hasMinLength: Boolean,
    val hasUppercase: Boolean,
    val hasLowercase: Boolean,
    val hasDigit: Boolean,
    val hasSpecialChar: Boolean,
) {
    val isValid: Boolean
        get() = hasMinLength && hasUppercase && hasLowercase && hasDigit && hasSpecialChar
}

object PasswordValidator {

    const val MIN_LENGTH = 8

    fun validate(password: String): PasswordValidationResult = PasswordValidationResult(
        hasMinLength = password.length >= MIN_LENGTH,
        hasUppercase = password.any { it.isUpperCase() },
        hasLowercase = password.any { it.isLowerCase() },
        hasDigit = password.any { it.isDigit() },
        hasSpecialChar = password.any { !it.isLetterOrDigit() && !it.isWhitespace() },
    )

    fun firstErrorMessage(result: PasswordValidationResult): String? = when {
        !result.hasMinLength -> "Password must be at least $MIN_LENGTH characters"
        !result.hasUppercase -> "Password must include at least 1 uppercase letter"
        !result.hasLowercase -> "Password must include at least 1 lowercase letter"
        !result.hasDigit -> "Password must include at least 1 number"
        !result.hasSpecialChar -> "Password must include at least 1 special character"
        else -> null
    }
}
