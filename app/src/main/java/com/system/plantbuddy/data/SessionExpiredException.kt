package com.system.plantbuddy.data

class SessionExpiredException(
    message: String = "Please log in to sync your plants.",
) : IllegalStateException(message)
