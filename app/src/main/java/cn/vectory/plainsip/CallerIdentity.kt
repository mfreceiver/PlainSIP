package cn.vectory.plainsip

internal data class CallerIdentity(val title: String, val number: String)

internal fun resolveCaller(
    username: String?, displayName: String?, contacts: List<Contact>, settings: Settings, unknown: String
): CallerIdentity {
    val raw = username?.trim().orEmpty()
    val number = raw.takeIf { it.matches(Regex("[0-9*#]{1,30}")) && !it.equals("anonymous", ignoreCase = true) }.orEmpty()
    if (number.isNotEmpty()) {
        val exact = contacts.filter { it.number == number }
        val matches = if (exact.isNotEmpty()) exact else contacts.filter { it.dial(settings) == number }
        if (matches.size == 1) return CallerIdentity(matches.single().name, number)
    }
    val display = displayName.orEmpty().filterNot { it.isISOControl() || it in setOf(':', '@', '<', '>', '/', ';', '?', '\\', '"') }.trim()
    return CallerIdentity(display.ifBlank { number.ifBlank { unknown } }, number)
}
