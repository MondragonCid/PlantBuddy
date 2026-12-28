package com.system.plantbuddy.data.supabase

import com.system.plantbuddy.data.repository.SessionExpiredException
import com.system.plantbuddy.domain.validator.GardenCircleValidator
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.user.UserInfo

internal suspend fun SupabaseClient.requireAuthenticatedUserId(): String {
    auth.awaitInitialization()
    return auth.currentUserOrNull()?.id ?: throw SessionExpiredException()
}

internal fun UserInfo?.extractGardenDisplayName(): String {
    val user = this ?: return GardenCircleValidator.DEFAULT_DISPLAY_NAME
    val metaName = (user.userMetadata?.get("full_name") ?: user.userMetadata?.get("name"))
        ?.toString()
        ?.trim('"')
        ?.takeIf { it.isNotBlank() }
    return if (metaName != null) {
        GardenCircleValidator.sanitizeDisplayName(metaName)
    } else {
        GardenCircleValidator.deriveDisplayNameFromEmail(user.email)
    }
}
