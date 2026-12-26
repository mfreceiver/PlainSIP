package io.github.mfreceiver.plainsip

data class Settings(val host: String, val port: String, val user: String,
                    val pickup: String, val local: String, val externalLine: String,
                    val nickname: String = "", val password: String = "") {
    val serverLabel get() = nickname.ifBlank { host }
    fun sameServer(other: Settings) = host == other.host && port == other.port && user == other.user && password == other.password
    override fun toString() = "Settings($user@$host:$port)"
    fun error(): String? = when {
        !host.matches(Regex("[A-Za-z0-9][A-Za-z0-9.-]*")) -> "请填写服务器 IP 或域名"
        port.toIntOrNull() !in 1..65535 -> "端口范围为 1–65535"
        !user.matches(Regex("[a-zA-Z0-9_.-]+")) -> "请检查 SIP 账号"
        !pickup.matches(Regex("[0-9*#]{0,20}")) || listOf(local,externalLine).any { !it.matches(Regex("[0-9*#]{0,10}")) } -> "请检查抢接号码和加拨前缀"
        else -> null
    }

    // Only the keypad infers a category. A contact always uses its explicit category.
    fun route(number: String, category: Boolean? = null): String {
        if (category == null && number == pickup) return pickup
        val kind = category ?: when {
            number.matches(Regex("[0-9]{3}")) -> false
            number.matches(Regex("[0-9]{4}")) -> true
            else -> return number
        }
        return (if (kind) externalLine else local) + number
    }
}
