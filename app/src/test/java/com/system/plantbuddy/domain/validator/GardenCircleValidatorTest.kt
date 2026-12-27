package com.system.plantbuddy.domain.validator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GardenCircleValidatorTest {

    @Test
    fun generateInviteCode_producesSixCharsFromReadableAlphabet() {
        val code = GardenCircleValidator.generateInviteCode(Random(42))
        assertEquals(6, code.length)
        assertTrue(code.all { ch -> ch in GardenCircleValidator.CODE_ALPHABET })
        assertTrue(GardenCircleValidator.isValidInviteCode(code))
    }

    @Test
    fun normalizeAndValidateInviteCode_stripsSeparatorsAndUppercases() {
        assertEquals("K8M4P2", GardenCircleValidator.normalizeInviteCode("  k8m-4p2 "))
        assertTrue(GardenCircleValidator.isValidInviteCode("k8m 4p2"))
        assertFalse(GardenCircleValidator.isValidInviteCode("AB12"))
        assertFalse(GardenCircleValidator.isValidInviteCode("ABCDEFGH"))
    }

    @Test
    fun validateCircleName_enforcesLengthAndSanitizesWhitespace() {
        assertEquals(
            CircleNameValidationResult.Valid("Plant Squad"),
            GardenCircleValidator.validateCircleName("  Plant\t  Squad  "),
        )
        assertEquals(
            CircleNameValidationResult.Invalid,
            GardenCircleValidator.validateCircleName("   "),
        )
        assertEquals(
            CircleNameValidationResult.Invalid,
            GardenCircleValidator.validateCircleName("A".repeat(51)),
        )
    }

    @Test
    fun deriveDisplayNameFromEmail_formatsHumanNameWithFallback() {
        assertEquals("Max Rivera", GardenCircleValidator.deriveDisplayNameFromEmail("max.rivera@example.com"))
        assertEquals("Alex K", GardenCircleValidator.deriveDisplayNameFromEmail("alex_k@domain.io"))
        assertEquals("Gardener", GardenCircleValidator.deriveDisplayNameFromEmail(""))
        assertEquals("Gardener", GardenCircleValidator.deriveDisplayNameFromEmail(null))
    }
}
