package com.system.plantbuddy.data.supabase.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SupabasePlantPhotoStorageSecurityTest {

    @Test
    fun parseValidatedStorageRef_acceptsOwnedPlantPhotoPath() {
        val ref = SupabasePlantPhotoStorage.parseValidatedStorageRef(
            storageRef = "supabase-storage://plant-photos/user-1/plant-1.jpg",
            expectedOwnerUserId = "user-1",
        )

        assertNotNull(ref)
        assertEquals("plant-photos", ref?.bucket)
        assertEquals("user-1/plant-1.jpg", ref?.path)
    }

    @Test
    fun parseValidatedStorageRef_rejectsWrongBucketTraversalAndCrossUserPaths() {
        assertNull(
            SupabasePlantPhotoStorage.parseValidatedStorageRef(
                storageRef = "supabase-storage://other-bucket/user-1/plant-1.jpg",
                expectedOwnerUserId = "user-1",
            ),
        )
        assertNull(
            SupabasePlantPhotoStorage.parseValidatedStorageRef(
                storageRef = "supabase-storage://plant-photos/../user-2/plant-1.jpg",
                expectedOwnerUserId = "user-1",
            ),
        )
        assertNull(
            SupabasePlantPhotoStorage.parseValidatedStorageRef(
                storageRef = "supabase-storage://plant-photos/user-1/../user-2/plant-1.jpg",
                expectedOwnerUserId = "user-1",
            ),
        )
        assertNull(
            SupabasePlantPhotoStorage.parseValidatedStorageRef(
                storageRef = "supabase-storage://plant-photos/user-1/plant-1.jpg",
                expectedOwnerUserId = "user-2",
            ),
        )
        assertNull(
            SupabasePlantPhotoStorage.parseValidatedStorageRef(
                storageRef = "supabase-storage://plant-photos/user-1/nested/plant-1.jpg",
                expectedOwnerUserId = "user-1",
            ),
        )
        assertNull(
            SupabasePlantPhotoStorage.parseValidatedStorageRef(
                storageRef = "supabase-storage://plant-photos/user-1/plant-1.jpg",
                expectedOwnerUserId = "",
            ),
        )
        assertNull(
            SupabasePlantPhotoStorage.parseValidatedStorageRef(
                storageRef = "content://media/external/images/1",
            ),
        )
    }

    @Test
    fun isSafeObjectPath_rejectsSlashesBackslashesTraversalAndControlChars() {
        assertTrue(SupabasePlantPhotoStorage.isSafeObjectPath("user-1/plant-1.jpg"))

        assertFalse(SupabasePlantPhotoStorage.isSafeObjectPath(""))
        assertFalse(SupabasePlantPhotoStorage.isSafeObjectPath("/user-1/plant-1.jpg"))
        assertFalse(SupabasePlantPhotoStorage.isSafeObjectPath("user-1/plant-1.jpg/"))
        assertFalse(SupabasePlantPhotoStorage.isSafeObjectPath("user-1\\plant-1.jpg"))
        assertFalse(SupabasePlantPhotoStorage.isSafeObjectPath("user-1//plant-1.jpg"))
        assertFalse(SupabasePlantPhotoStorage.isSafeObjectPath("user-1/../secret.jpg"))
        assertFalse(SupabasePlantPhotoStorage.isSafeObjectPath("user-1/plant\u0000.jpg"))
    }
}
