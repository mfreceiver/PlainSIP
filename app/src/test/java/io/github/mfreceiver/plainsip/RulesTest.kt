package io.github.mfreceiver.plainsip

import org.junit.Assert.*
import org.junit.Test

class RulesTest {
    private val s = Settings("pbx.example.org","5060","10001","0","","9")
    @Test fun keypad() {
        assertEquals("0",s.route("0"))
        assertEquals("234",s.route("234"))
        assertEquals("94567",s.route("4567"))
        assertEquals("94567",s.route("94567"))
        assertEquals("10002",s.route("10002"))
        assertEquals("*#",s.route("*#"))
    }
    @Test fun explicitRules() {
        val custom = s.copy(local="7",externalLine="88",pickup="1234")
        assertEquals("1234",custom.route("1234"))
        assertEquals("7234",custom.route("234"))
        assertEquals("88234",custom.route("234",true))
        assertEquals("74567",custom.route("4567",false))
    }
    @Test fun optionalServerFields() {
        val named = s.copy(nickname="Office", password="test-password")
        assertEquals(s.host,s.serverLabel)
        assertEquals("Office",named.serverLabel)
        assertNull(named.error())
        assertFalse(named.toString().contains(named.password))
        assertFalse(s.sameServer(named))
        assertTrue(named.sameServer(named.copy(nickname="", pickup="7")))
        assertFalse(s.sameServer(s.copy(port="5061")))
    }
    @Test fun invalidCredentialsOrDialStrings() {
        assertNull(s.error())
        assertNotNull(s.copy(user="").error())
        assertNotNull(s.copy(port="65536").error())
        assertNotNull(s.copy(host="host;transport=tcp").error())
        assertNull(s.copy(pickup="").error())
        assertNotNull(s.copy(pickup="1,").error())
        assertNotNull(s.copy(externalLine="9,").error())
    }
}
