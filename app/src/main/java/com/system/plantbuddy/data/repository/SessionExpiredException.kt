package com.system.plantbuddy.data.repository

class SessionExpiredException(
    message: String = "Please log in to sync your plants.",
) : IllegalStateException(message)
