package cn.vectory.plainsip

import org.junit.Assert.*
import org.junit.Test

class CallsInteractionTest {
    @Test fun flingPreservesFineControlAndDirection() {
        fun fling(v: Int) = listFlingVelocity(v, 2f, 10000)
        assertEquals(2400, fling(2400))
        assertEquals(5088, fling(4800))
        assertEquals(8064, fling(7200))
        assertEquals(10000, fling(9600))
        for (v in 1..10000) {
            assertTrue(fling(v) >= fling(v - 1))
            assertEquals(-fling(v), fling(-v))
        }
    }

    @Test fun retryRequiresSavedAccountAndInactiveRegistration() {
        for (state in Registration.entries) {
            val snapshot = RegistrationSnapshot(state)
            assertFalse(snapshot.canRetry(false))
            assertFalse(snapshot.copy(testing = true).canRetry(true))
            assertEquals(state != Registration.READY && state != Registration.WAITING, snapshot.canRetry(true))
        }
        assertTrue(RegistrationSnapshot(Registration.FAILED, retryExhausted = true).canRetry(true))
    }
}
