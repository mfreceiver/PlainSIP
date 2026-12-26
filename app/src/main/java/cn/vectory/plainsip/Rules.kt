package cn.vectory.plainsip

import java.text.Collator
import java.util.Locale

internal fun List<Contact>.sortedForDisplay(): List<Contact> {
    val collator = Collator.getInstance(Locale.getDefault())
    return sortedWith { a, b ->
        compareValues(b.pinned, a.pinned).takeIf { it != 0 }
            ?: collator.compare(a.name, b.name).takeIf { it != 0 }
            ?: a.id.compareTo(b.id).takeIf { it != 0 }
            ?: a.number.compareTo(b.number)
    }
}

enum class Category(val label: Int) {
    DIRECT(R.string.direct), INTERNAL(R.string.internal), EXTERNAL(R.string.external), CITY(R.string.city)
}

data class Contact(val name: String, val category: Category, val number: String,
                   val pinned: Boolean = false, val id: String = java.util.UUID.randomUUID().toString()) {
    fun dial(settings: Settings) = when (category) {
        Category.DIRECT -> number
        Category.INTERNAL -> settings.local + number
        Category.EXTERNAL -> settings.externalLine + number
        Category.CITY -> settings.cityPrefix + number
    }
    fun validNumber() = number.matches(Regex(if (category == Category.DIRECT) "[0-9*#]{1,20}" else "[0-9]{1,20}"))
}

data class Endpoint(val host: String, val port: String) {
    val address get() = "$host:$port"
    val input get() = if (port == "5060") host else address
    fun error(): Int? = when {
        !host.matches(Regex("[A-Za-z0-9][A-Za-z0-9.-]*")) -> R.string.invalid_host
        !port.matches(Regex("[0-9]{1,5}")) || port.toIntOrNull() !in 1..65535 -> R.string.invalid_port
        else -> null
    }
    companion object {
        fun parse(input: String) = Endpoint(input.substringBefore(':'),input.substringAfter(':',"5060"))
    }
}

internal fun connectionFailure(code: Int) = code <= 0 || code == 408 || code == 504

data class Settings(val host: String, val port: String, val user: String,
                    val local: String, val externalLine: String,
                    val nickname: String = "", val password: String = "",
                    val cityPrefix: String = "99", val backup: Endpoint? = null,
                    val persistent: Boolean = false) {
    val primary get() = Endpoint(host,port)
    val serverLabel get() = nickname.ifBlank { host }
    fun sameServer(other: Settings) = primary == other.primary && backup == other.backup && user == other.user && password == other.password
    override fun toString() = "Settings(redacted)"
    fun error(server: Boolean = true): Int? {
        if (server) {
            primary.error()?.let { return it }
            if (backup?.error() != null) return R.string.invalid_backup
            if (!user.matches(Regex("[a-zA-Z0-9_.-]+"))) return R.string.invalid_account
        }
        if (listOf(local,externalLine,cityPrefix).any { !it.matches(Regex("[0-9*#]{0,10}")) }) return R.string.invalid_prefix
        return null
    }
}
