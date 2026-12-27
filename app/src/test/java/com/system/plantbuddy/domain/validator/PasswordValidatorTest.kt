package com.system.plantbuddy.domain.validator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordValidatorTest {

    @Test
    fun validate_acceptsStrongPassword() {
        val result = PasswordValidator.validate("Plant@123")

        assertTrue(result.hasMinLength)
        assertTrue(result.hasUppercase)
        assertTrue(result.hasLowercase)
        assertTrue(result.hasDigit)
        assertTrue(result.hasSpecialChar)
        assertTrue(result.isValid)
        assertNull(PasswordValidator.firstErrorMessage(result))
    }

    @Test
    fun validate_rejectsShortPassword() {
        val result = PasswordValidator.validate("Pl@1a")

        assertFalse(result.hasMinLength)
        assertFalse(result.isValid)
        assertEquals("Password must be at least 8 characters", PasswordValidator.firstErrorMessage(result))
    }

    @Test
    fun validate_rejectsMissingUppercase() {
        val result = PasswordValidator.validate("plant@123")

        assertFalse(result.hasUppercase)
        assertFalse(result.isValid)
        assertEquals("Password must include at least 1 uppercase letter", PasswordValidator.firstErrorMessage(result))
    }

    @Test
    fun validate_rejectsMissingLowercase() {
        val result = PasswordValidator.validate("PLANT@123")

        assertFalse(result.hasLowercase)
        assertFalse(result.isValid)
        assertEquals("Password must include at least 1 lowercase letter", PasswordValidator.firstErrorMessage(result))
    }

    @Test
    fun validate_rejectsMissingDigit() {
        val result = PasswordValidator.validate("Plant@abc")

        assertFalse(result.hasDigit)
        assertFalse(result.isValid)
        assertEquals("Password must include at least 1 number", PasswordValidator.firstErrorMessage(result))
    }

    @Test
    fun validate_rejectsMissingSpecialChar() {
        val result = PasswordValidator.validate("Plant1234")

        assertFalse(result.hasSpecialChar)
        assertFalse(result.isValid)
        assertEquals("Password must include at least 1 special character", PasswordValidator.firstErrorMessage(result))
    }
}
