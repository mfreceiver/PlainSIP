package cn.vectory.plainsip

import org.junit.Assert.*
import org.junit.Test

class RegistrationRetryTest {
    @Test fun delaysAndBoundaries() {
        assertEquals(listOf(2000L, 4000L, 8000L, 16000L, 32000L, 64000L, 64000L),
            (0..6).map { RegistrationRetry.nextDelayMs(it, 180000) })
        assertEquals(2000L, RegistrationRetry.nextDelayMs(-1, 2001))
        assertNull(RegistrationRetry.nextDelayMs(0, 2000))
        assertNull(RegistrationRetry.nextDelayMs(0, 0))
        assertEquals(9000L, RegistrationRetry.nextDelayMs(0, 9001, 9000))
        assertNull(RegistrationRetry.nextDelayMs(0, 9000, 9000))
        assertNull(RegistrationRetry.nextDelayMs(Int.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE))
    }
    @Test fun codes() {
        listOf(-1, 0, 408, 500, 502, 503, 504).forEach { assertTrue(RegistrationRetry.retryable(it)) }
        listOf(401, 403, 407, 404, 423, 501).forEach { assertFalse(RegistrationRetry.retryable(it)) }
    }
}
