package com.system.plantbuddy.data

import android.content.Context
import com.system.plantbuddy.data.local.LocalCircleChatCache
import com.system.plantbuddy.data.local.LocalGardenCircleCache
import com.system.plantbuddy.data.local.LocalPlantJournalCache
import com.system.plantbuddy.data.repository.AuthRepository
import com.system.plantbuddy.data.repository.CircleChatRepository
import com.system.plantbuddy.data.repository.GardenCircleRepository
import com.system.plantbuddy.data.repository.MockAuthRepository
import com.system.plantbuddy.data.repository.MockCircleChatRepository
import com.system.plantbuddy.data.repository.MockGardenCircleRepository
import com.system.plantbuddy.data.repository.MockPlantJournalRepository
import com.system.plantbuddy.data.repository.MockPlantRepository
import com.system.plantbuddy.data.repository.NoOpPlantPhotoStorage
import com.system.plantbuddy.data.repository.PlantJournalRepository
import com.system.plantbuddy.data.repository.PlantPhotoStorage
import com.system.plantbuddy.data.repository.PlantRepository
import com.system.plantbuddy.data.supabase.SupabaseClientProvider
import com.system.plantbuddy.data.supabase.repository.SupabaseAuthRepository
import com.system.plantbuddy.data.supabase.repository.SupabaseCircleChatRepository
import com.system.plantbuddy.data.supabase.repository.SupabaseGardenCircleRepository
import com.system.plantbuddy.data.supabase.repository.SupabasePlantJournalRepository
import com.system.plantbuddy.data.supabase.repository.SupabasePlantPhotoStorage
import com.system.plantbuddy.data.supabase.repository.SupabasePlantRepository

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
