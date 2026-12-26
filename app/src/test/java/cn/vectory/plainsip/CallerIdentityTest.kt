package cn.vectory.plainsip

import org.junit.Assert.assertEquals
import org.junit.Test

class CallerIdentityTest {
    private val settings = Settings("pbx", "5060", "user", "9", "0", cityPrefix = "99")
    private val alice = Contact("Alice", Category.INTERNAL, "123")
    private fun resolve(username: String?, display: String? = null, contacts: List<Contact> = listOf(alice)) =
        resolveCaller(username, display, contacts, settings, "Unknown")

    @Test fun exactNumberTakesPrecedenceOverDialMatch() {
        val other = Contact("Other", Category.DIRECT, "9123")
        assertEquals(CallerIdentity("Other", "9123"), resolve(" 9123 ", contacts = listOf(alice, other)))
        assertEquals(CallerIdentity("Alice", "123"), resolve("123"))
    }

    @Test fun prefixedDialMatchesContact() {
        assertEquals(CallerIdentity("Alice", "9123"), resolve("9123"))
    }

    @Test fun ambiguousMatchesFallBack() {
        val duplicate = Contact("Bob", Category.INTERNAL, "123")
        assertEquals(CallerIdentity("Caller", "123"), resolve("123", "Caller", listOf(alice, duplicate)))
        assertEquals(CallerIdentity("9123", "9123"), resolve("9123", contacts = listOf(alice, duplicate)))
    }

    @Test fun displayNameIsCleaned() {
        assertEquals(CallerIdentity("Alice Example", "456"), resolve("456", " Alice\n Example<> "))
    }

    @Test fun unsafeUsernamesNeverBecomeCallbackNumbers() {
        for (username in listOf(null, "", "  ", "anonymous", "Anonymous", "alice", "123@example.com", "sip:123@example.com", "123-456")) {
            assertEquals(CallerIdentity("Unknown", ""), resolve(username))
        }
        assertEquals(CallerIdentity("Caller", ""), resolve("sip:123@example.com", "Caller"))
    }
}
