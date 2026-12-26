package cn.vectory.plainsip

import java.text.Normalizer
import java.util.Locale

internal enum class MatchKind { EXACT, PREFIX, INITIALS, FULL_NAME, NUMBER_CONTAINS, NAME_CONTAINS }
internal data class DialMatch(val contact: Contact, val dialNumber: String, val kind: MatchKind,
    val nameRanges: List<IntRange> = emptyList(), val numberRange: IntRange? = null)
internal fun interface NameRomanizer { fun readings(name: String): List<List<String>> }

private fun ascii(value: String): String = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
    .replace("u\u0308", "v").filter { it in 'a'..'z' || it in '0'..'9' }
private fun t9(value: String): String = buildString {
    for (c in ascii(value)) append(when (c) {
        in 'a'..'c' -> '2'; in 'd'..'f' -> '3'; in 'g'..'i' -> '4'; in 'j'..'l' -> '5'
        in 'm'..'o' -> '6'; in 'p'..'s' -> '7'; in 't'..'v' -> '8'; in 'w'..'z' -> '9'; else -> c
    })
}

internal class PinyinMatcher(private val romanizer: NameRomanizer) {
    private data class Index(val contact: Contact, val dial: String, val full: String, val initials: String,
        val fullPositions: List<IntRange>, val initialPositions: List<IntRange>)
    private var index = emptyList<Index>()
    private val cache = mutableMapOf<String, List<List<String>>>()
    fun rebuild(contacts: List<Contact>, settings: Settings) {
        index = contacts.map { contact ->
            val readings = cache.getOrPut(contact.name) { romanizer.readings(contact.name) }
            val full = StringBuilder(); val initials = StringBuilder()
            val fp = mutableListOf<IntRange>(); val ip = mutableListOf<IntRange>()
            // A reading corresponds to each code point; an ASCII word contributes one initial.
            var inLatinWord = false
            var offset = 0
            var readingIndex = 0
            while (offset < contact.name.length) {
                val codePoint = Character.codePointAt(contact.name, offset)
                val count = Character.charCount(codePoint)
                val range = offset until offset + count
                val character = contact.name.substring(offset, offset + count)
                val syllable = readings.getOrNull(readingIndex)?.firstOrNull().orEmpty().ifBlank { character }
                val code = t9(syllable)
                code.forEach { full.append(it); fp.add(range) }
                val latin = codePoint < 128 && Character.isLetterOrDigit(codePoint)
                if (code.isNotEmpty() && (!latin || !inLatinWord)) { initials.append(code[0]); ip.add(range) }
                inLatinWord = latin
                offset += count
                readingIndex++
            }
            Index(contact, contact.dial(settings), full.toString(), initials.toString(), fp, ip)
        }
    }
    fun search(query: String, limit: Int = 12): List<DialMatch> {
        if (query.isEmpty() || limit <= 0) return emptyList()
        return index.mapNotNull { item ->
            val number = item.contact.number
            val candidates = listOf(number, item.dial).distinct()
            val exact = candidates.any { it == query }; val prefix = candidates.any { it.startsWith(query) }
            val contains = candidates.any { it.contains(query) }
            val numericOnly = query.any { it == '*' || it == '#' }
            val initial = !numericOnly && item.initials.startsWith(query)
            val full = !numericOnly && item.full.startsWith(query)
            val nameAt = if (numericOnly) -1 else item.full.indexOf(query)
            val kind = when { exact -> MatchKind.EXACT; prefix -> MatchKind.PREFIX; initial -> MatchKind.INITIALS
                full -> MatchKind.FULL_NAME; contains -> MatchKind.NUMBER_CONTAINS; nameAt >= 0 -> MatchKind.NAME_CONTAINS
                else -> return@mapNotNull null }
            val positions = when (kind) { MatchKind.INITIALS -> item.initialPositions.take(query.length)
                MatchKind.FULL_NAME -> item.fullPositions.take(query.length)
                MatchKind.NAME_CONTAINS -> item.fullPositions.drop(nameAt).take(query.length)
                else -> emptyList() }
            val at = number.indexOf(query)
            DialMatch(item.contact, item.dial, kind, positions.distinct(),
                if (at >= 0) at until at + query.length else null)
        }.sortedWith(compareBy<DialMatch> { it.kind.ordinal }.thenByDescending { it.contact.pinned }
            .thenBy { it.contact.name.lowercase(Locale.ROOT) }.thenBy { it.contact.name }
            .thenBy { it.contact.number }.thenBy { it.contact.id }).take(limit)
    }
}

internal fun createPlatformRomanizer(): NameRomanizer {
    val transliterators = runCatching {
        val ids = android.icu.text.Transliterator.getAvailableIDs().toList()
        val id = if ("Han-Latin/Names" in ids) "Han-Latin/Names" else "Han-Latin"
        // Keep the accented intermediate form so ü maps to v before ASCII folding.
        android.icu.text.Transliterator.getInstance("$id; Latin-ASCII") to
            android.icu.text.Transliterator.getInstance(id)
    }.getOrNull()
    val cache = mutableMapOf<String, List<List<String>>>()
    return NameRomanizer { name -> cache.getOrPut(name) {
        buildList {
            var offset = 0
            while (offset < name.length) {
                val count = Character.charCount(Character.codePointAt(name, offset))
                val character = name.substring(offset, offset + count)
                add(listOf(runCatching { transliterators?.second?.transliterate(character) ?: character }.getOrDefault(character)))
                offset += count
            }
        }
    } }
}
