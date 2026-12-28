package com.system.plantbuddy.domain.formatter

object ErrorMessageFormatter {
    const val DEFAULT_MAX_LENGTH = 120

    fun friendlyMessage(
        error: Throwable,
        fallback: String,
        maxLength: Int = DEFAULT_MAX_LENGTH,
    ): String {
        if (maxLength <= 0) return fallback
        return error.message
            ?.lineSequence()
            ?.firstOrNull()
            ?.take(maxLength)
            ?.takeIf { it.isNotBlank() }
            ?: fallback
    }
}
