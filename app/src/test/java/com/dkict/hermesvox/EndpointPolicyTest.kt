package com.dkict.hermesvox
import org.junit.Assert.*
import org.junit.Test
class EndpointPolicyTest {
    @Test fun rejectsCleartextOutsideExplicitDebugLoopback() {
        for ((url, debug) in listOf("http://example.com" to true, "http://localhost" to false, "https://user:pass@example.com" to false, "https://example.com?q=x" to false)) {
            assertThrows(IllegalArgumentException::class.java) { EndpointPolicy.validate(url, debug) }
        }
        assertEquals("https://example.com", EndpointPolicy.validate("https://example.com/", false))
        assertEquals("http://127.0.0.1:8080", EndpointPolicy.validate("http://127.0.0.1:8080", true))
    }
}
