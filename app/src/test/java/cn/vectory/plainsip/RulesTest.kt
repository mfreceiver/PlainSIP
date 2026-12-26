package cn.vectory.plainsip

import org.junit.Assert.*
import org.junit.Test

class RulesTest {
    private val s = Settings("pbx.example.org","5060","10001","","9")
    @Test fun keypad() {
        assertEquals("0",s.route("0"))
        assertEquals("234",s.route("234"))
        assertEquals("94567",s.route("4567"))
        assertEquals("94567",s.route("94567"))
        assertEquals("10002",s.route("10002"))
        assertEquals("*#",s.route("*#"))
    }
    @Test fun explicitRules() {
        val custom = s.copy(local="7",externalLine="88")
        assertEquals("881234",custom.route("1234"))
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
        assertTrue(named.sameServer(named.copy(nickname="", local="7")))
        assertFalse(s.sameServer(s.copy(port="5061")))
    }
    @Test fun invalidCredentialsOrDialStrings() {
        assertNull(s.error())
        assertNotNull(s.copy(user="").error())
        assertNotNull(s.copy(port="65536").error())
        assertNotNull(s.copy(host="host;transport=tcp").error())
        assertNotNull(s.copy(externalLine="9,").error())
    }
    @Test fun configurableDigits() {
        val custom = s.copy(internalDigits=2,externalDigits=5,local="7")
        assertEquals("712",custom.route("12"))
        assertEquals("912345",custom.route("12345"))
        assertEquals("123",custom.route("123"))
        assertEquals("*8",custom.route("*8"))
        assertNotNull(custom.copy(internalDigits=5).error())
        assertNotNull(custom.copy(externalDigits=21).error())
        assertNotNull(custom.copy(internalDigits=0).error())
    }
    @Test fun directContacts() {
        val contact = Contact("Pickup",false,"*8#",direct=true,pinned=true)
        assertTrue(contact.validNumber())
        assertFalse(contact.copy(direct=false).validNumber())
        assertFalse(contact.copy(number="12,3").validNumber())
        assertEquals("*8#",contact.dial(s.copy(local="9")))
        assertEquals("1234",contact.copy(number="1234").dial(s))
        assertEquals(contact.id,contact.copy(name="Desk").id)
    }
}
