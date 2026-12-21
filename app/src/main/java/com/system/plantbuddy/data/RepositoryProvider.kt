package com.system.plantbuddy.data

import com.system.plantbuddy.data.supabase.SupabaseAuthRepository
import com.system.plantbuddy.data.supabase.SupabaseClientProvider
import com.system.plantbuddy.data.supabase.SupabasePlantPhotoStorage
import com.system.plantbuddy.data.supabase.SupabasePlantRepository

object RepositoryProvider {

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
}
