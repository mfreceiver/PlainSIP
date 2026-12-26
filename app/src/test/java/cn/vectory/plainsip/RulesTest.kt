package cn.vectory.plainsip

import org.junit.Assert.*
import org.junit.Test

class RulesTest {
    private val s = Settings("pbx.example.org","5060","10001","","9")
    @Test fun displayOrderPinsThenUsesLocaleAndStableTies() {
        val original = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.US)
            val rows = listOf(
                Contact("Zoe",Category.DIRECT,"4",id="d"),
                Contact("Amy",Category.DIRECT,"2",id="b"),
                Contact("Zoe",Category.DIRECT,"3",pinned=true,id="c"),
                Contact("Amy",Category.DIRECT,"1",id="a"),
                Contact("Amy",Category.DIRECT,"0",id="a")
            )
            assertEquals(listOf("3","0","1","2","4"),rows.sortedForDisplay().map { it.number })
        } finally { java.util.Locale.setDefault(original) }
    }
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
    @Test fun persistentDefaultsOffAndDoesNotChangeServer() {
        assertFalse(s.persistent)
        assertTrue(s.sameServer(s.copy(persistent=true)))
        assertTrue(s.copy(persistent=true).sameServer(s))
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
    @Test fun addressAndDefaultPort() {
        assertEquals(s.primary,Endpoint.parse("pbx.example.org"))
        assertEquals("pbx.example.org",s.primary.input)
        val explicit = Endpoint.parse("100.64.0.9:5070")
        assertEquals("5070",explicit.port)
        assertEquals("100.64.0.9:5070",explicit.input)
        assertNull(explicit.error())
        assertEquals("100.64.0.9:5060",Endpoint.parse("100.64.0.9").address)
    }

    @Test fun invalidServerInput() {
        for (input in listOf(":5070","pbx:","pbx:-1","pbx:+5","pbx:0","pbx:65536","pbx:1:2","sip:pbx","pbx/path")) {
            val endpoint = Endpoint.parse(input)
            assertNotNull(input,endpoint.error())
            assertNotNull(input,s.copy(backup=endpoint).error())
        }
    }

    @Test fun backupIsPartOfRegistration() {
        val backup = Endpoint.parse("backup.example.org:5080")
        val both = s.copy(backup=backup)
        assertNull(both.error())
        assertFalse(s.sameServer(both))
        assertFalse(both.sameServer(both.copy(backup=backup.copy(port="5070"))))
        assertTrue(both.sameServer(both.copy(nickname="Office")))
    }

    @Test fun failoverOnlyForConnectionFailures() {
        for (code in listOf(0,408,504)) assertTrue(connectionFailure(code))
        for (code in listOf(401,403,404,407,423,486,500)) assertFalse(connectionFailure(code))
    }
}
