package cn.vectory.plainsip

data class Contact(val name: String, val externalLine: Boolean, val number: String,
                   val direct: Boolean = false, val pinned: Boolean = false,
                   val id: String = java.util.UUID.randomUUID().toString()) {
    fun dial(settings: Settings) = if (direct) number else settings.route(number,externalLine)
    fun validNumber() = number.matches(Regex(if (direct) "[0-9*#]{1,20}" else "[0-9]{1,20}"))
}

data class Settings(val host: String, val port: String, val user: String,
                    val local: String, val externalLine: String,
                    val nickname: String = "", val password: String = "",
                    val internalDigits: Int = 3, val externalDigits: Int = 4) {
    val serverLabel get() = nickname.ifBlank { host }
    fun sameServer(other: Settings) = host == other.host && port == other.port && user == other.user && password == other.password
    override fun toString() = "Settings(redacted)"
    fun error(server: Boolean = true): Int? = when {
        server && !host.matches(Regex("[A-Za-z0-9][A-Za-z0-9.-]*")) -> R.string.invalid_host
        server && port.toIntOrNull() !in 1..65535 -> R.string.invalid_port
        server && !user.matches(Regex("[a-zA-Z0-9_.-]+")) -> R.string.invalid_account
        listOf(local,externalLine).any { !it.matches(Regex("[0-9*#]{0,10}")) } -> R.string.invalid_prefix
        internalDigits !in 1..20 || externalDigits !in 1..20 || internalDigits == externalDigits -> R.string.invalid_length
        else -> null
    }

    fun route(number: String, category: Boolean? = null): String {
        if (category == null && number.any { it !in '0'..'9' }) return number
        val kind = category ?: when (number.length) {
            internalDigits -> false
            externalDigits -> true
            else -> return number
        }
        return (if (kind) externalLine else local) + number
    }
}
