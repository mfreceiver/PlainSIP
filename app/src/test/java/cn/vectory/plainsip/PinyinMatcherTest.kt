package cn.vectory.plainsip

import org.junit.Assert.*
import org.junit.Test

class PinyinMatcherTest {
    private val readings = mapOf('张' to "zhang", '三' to "san", '李' to "li", '女' to "nǚ")
    private val romanizer = NameRomanizer { name -> name.map { listOf(readings[it] ?: it.toString()) } }
    private val settings = Settings("host", "5060", "user", "9", "0", cityPrefix = "99")
    private fun matcher(vararg contacts: Contact) = PinyinMatcher(romanizer).apply { rebuild(contacts.toList(), settings) }
    private fun contact(name: String, number: String, pinned: Boolean = false, category: Category = Category.DIRECT) = Contact(name, category, number, pinned, name + number)
    @Test fun fullPinyinAndInitials() {
        val m = matcher(contact("张三", "123"))
        assertEquals(MatchKind.FULL_NAME, m.search("94264726").single().kind)
        val initials = m.search("97").single()
        assertEquals(MatchKind.INITIALS, initials.kind)
        assertEquals(listOf(0..0, 1..1), initials.nameRanges)
    }
    @Test fun englishMixedAndUmlaut() {
        val m = matcher(contact("Alice", "12"), contact("李Bob", "13"), contact("女", "14"), contact("Lü", "15"))
        assertEquals("Alice", m.search("25423").single().contact.name)
        assertEquals("李Bob", m.search("54262").single().contact.name)
        assertTrue(m.search("68").any { it.contact.name == "女" })
        assertTrue(m.search("58").any { it.contact.name == "Lü" })
    }
    @Test fun numbersCodesAndLeadingZero() {
        val m = matcher(contact("A", "00123"), contact("B", "*8#"))
        assertEquals(MatchKind.EXACT, m.search("00123").single().kind)
        assertEquals(0..1, m.search("00").single().numberRange)
        assertEquals(MatchKind.EXACT, m.search("*8#").single().kind)
        assertEquals(MatchKind.NUMBER_CONTAINS, m.search("8#").single().kind)
    }
    @Test fun relevanceAndFavoritesWithDuplicateNumbers() {
        val m = matcher(contact("Z", "42", true), contact("A", "42"), contact("B", "421", true))
        assertEquals(listOf("Z", "A", "B"), m.search("42").map { it.contact.name })
        assertEquals(2, m.search("42", 2).size)
    }
    @Test fun rebuildReflectsPrefixChanges() {
        val c = contact("A", "123", category = Category.INTERNAL)
        val m = matcher(c)
        assertEquals(MatchKind.EXACT, m.search("9123").single().kind)
        m.rebuild(listOf(c), settings.copy(local = "8"))
        assertTrue(m.search("9123").isEmpty())
        assertEquals("8123", m.search("8123").single().dialNumber)
    }
    @Test fun supplementaryHanHighlightUsesWholeCodePoint() {
        val han = "\uD840\uDC00"
        val romanizer = NameRomanizer { listOf(listOf("he"), listOf("san")) }
        val m = PinyinMatcher(romanizer).apply { rebuild(listOf(contact(han + "三", "123")), settings) }
        assertEquals(listOf(0..1, 2..2), m.search("47").single().nameRanges)
        assertEquals(listOf(0..1), m.search("43").single().nameRanges)
    }
    @Test fun longPrefixedNumberMatchesRedialQuery() {
        val number = "12345678901234567890"
        val m = matcher(contact("A", number, category = Category.INTERNAL))
        val dial = "9" + number
        val result = m.search(dial).single()
        assertEquals(MatchKind.EXACT, result.kind)
        assertEquals(dial, result.dialNumber)
        assertEquals(MatchKind.PREFIX, m.search(dial.dropLast(1)).single().kind)
    }
}
