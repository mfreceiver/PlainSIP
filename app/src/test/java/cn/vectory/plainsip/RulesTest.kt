package cn.vectory.plainsip

import org.junit.Assert.*
import org.junit.Test

class RulesTest {
    private val s = Settings("pbx.example.org","5060","10001","","9")
    @Test fun explicitRules() {
        val custom = s.copy(local="7",externalLine="88")
        assertEquals("88234",Contact("A",Category.EXTERNAL,"234").dial(custom))
        assertEquals("74567",Contact("B",Category.INTERNAL,"4567").dial(custom))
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
    @Test fun directContacts() {
        val contact = Contact("Pickup",Category.DIRECT,"*8#",pinned=true)
        assertTrue(contact.validNumber())
        assertFalse(contact.copy(category=Category.INTERNAL).validNumber())
        assertFalse(contact.copy(number="12,3").validNumber())
        assertEquals("*8#",contact.dial(s.copy(local="9")))
        assertEquals("1234",contact.copy(number="1234").dial(s))
        assertEquals(contact.id,contact.copy(name="Desk").id)
    }
    @Test fun cityCalls() {
        val city = Contact("City",Category.CITY,"12345678")
        assertEquals("9912345678",city.dial(s))
        assertEquals("12345678",city.dial(s.copy(cityPrefix="")))
        assertEquals("8123",city.copy(number="123").dial(s.copy(cityPrefix="8")))
        assertNotNull(s.copy(cityPrefix="9,").error())
    }
}
