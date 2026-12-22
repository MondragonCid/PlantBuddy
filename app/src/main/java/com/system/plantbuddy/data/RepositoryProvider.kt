package com.system.plantbuddy.data

import android.content.Context
import com.system.plantbuddy.data.supabase.SupabaseAuthRepository
import com.system.plantbuddy.data.supabase.SupabaseCircleChatRepository
import com.system.plantbuddy.data.supabase.SupabaseClientProvider
import com.system.plantbuddy.data.supabase.SupabaseGardenCircleRepository
import com.system.plantbuddy.data.supabase.SupabasePlantJournalRepository
import com.system.plantbuddy.data.supabase.SupabasePlantPhotoStorage
import com.system.plantbuddy.data.supabase.SupabasePlantRepository

object RepositoryProvider {

    fun init(context: Context) {
        val appContext = context.applicationContext
        LocalPlantJournalCache.init(appContext)
        LocalGardenCircleCache.init(appContext)
        LocalCircleChatCache.init(appContext)
    }

    fun authRepository(): AuthRepository =
        if (SupabaseClientProvider.isConfigured) {
            SupabaseAuthRepository()
        } else {
            MockAuthRepository()
        }

    fun plantRepository(): PlantRepository =
        if (SupabaseClientProvider.isConfigured) {
            SupabasePlantRepository()
        } else {
            MockPlantRepository()
        }

    fun plantPhotoStorage(): PlantPhotoStorage =
        if (SupabaseClientProvider.isConfigured) {
            SupabasePlantPhotoStorage()
        } else {
            NoOpPlantPhotoStorage()
        }

    fun plantJournalRepository(): PlantJournalRepository =
        if (SupabaseClientProvider.isConfigured) {
            SupabasePlantJournalRepository()
        } else {
            MockPlantJournalRepository()
        }

    fun gardenCircleRepository(): GardenCircleRepository =
        if (SupabaseClientProvider.isConfigured) {
            SupabaseGardenCircleRepository()
        } else {
            MockGardenCircleRepository()
        }

    fun circleChatRepository(): CircleChatRepository =
        if (SupabaseClientProvider.isConfigured) {
            SupabaseCircleChatRepository()
        } else {
            MockCircleChatRepository()
        }
}
