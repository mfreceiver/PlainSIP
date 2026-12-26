package cn.vectory.plainsip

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

data class Settings(val host: String, val port: String, val user: String,
                    val local: String, val externalLine: String,
                    val nickname: String = "", val password: String = "",
                    val cityPrefix: String = "99") {
    val serverLabel get() = nickname.ifBlank { host }
    fun sameServer(other: Settings) = host == other.host && port == other.port && user == other.user && password == other.password
    override fun toString() = "Settings(redacted)"
    fun error(server: Boolean = true): Int? = when {
        server && !host.matches(Regex("[A-Za-z0-9][A-Za-z0-9.-]*")) -> R.string.invalid_host
        server && port.toIntOrNull() !in 1..65535 -> R.string.invalid_port
        server && !user.matches(Regex("[a-zA-Z0-9_.-]+")) -> R.string.invalid_account
        listOf(local,externalLine,cityPrefix).any { !it.matches(Regex("[0-9*#]{0,10}")) } -> R.string.invalid_prefix
        else -> null
    }
}
