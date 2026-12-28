package com.system.plantbuddy.domain.formatter

import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorMessageFormatterTest {

    @Test
    fun friendlyMessage_returnsFallbackWhenMessageIsNullOrBlank() {
        val fallback = "Something went wrong."
        assertEquals(fallback, ErrorMessageFormatter.friendlyMessage(RuntimeException(), fallback))
        assertEquals(fallback, ErrorMessageFormatter.friendlyMessage(RuntimeException("   \n\t  "), fallback))
        assertEquals(fallback, ErrorMessageFormatter.friendlyMessage(RuntimeException("\nSecond line"), fallback))
    }

    @Test
    fun friendlyMessage_returnsFirstLineOnlyAndCapsAtMaxLength() {
        val multiLine = RuntimeException("First line error\nSecond line stack detail")
        assertEquals("First line error", ErrorMessageFormatter.friendlyMessage(multiLine, "Fallback"))

        val overDefaultMax = RuntimeException("a".repeat(150))
        assertEquals("a".repeat(120), ErrorMessageFormatter.friendlyMessage(overDefaultMax, "Fallback"))

        val customMax = RuntimeException("Too long message here")
        assertEquals(
            "Too long messag",
            ErrorMessageFormatter.friendlyMessage(customMax, "Fallback", maxLength = 15),
        )
    }
}
