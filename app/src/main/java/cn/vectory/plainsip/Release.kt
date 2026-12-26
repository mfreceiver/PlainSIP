package cn.vectory.plainsip

internal object Release {
    private val stableTag = Regex("""v[0-9]+\.[0-9]+\.[0-9]+""")

    fun newer(tag: String, installed: String): Boolean {
        require(stableTag.matches(tag))
        val local = installed.substringBefore('-').split('.').map(String::toInt)
        val remote = tag.drop(1).split('.').map(String::toInt)
        for (i in remote.indices) if (remote[i] != local[i]) return remote[i] > local[i]
        return '-' in installed
    }

    fun asset(tag: String, abis: List<String>): String {
        require(stableTag.matches(tag))
        require("arm64-v8a" in abis)
        return "PlainSIP-${tag.drop(1)}.apk"
    }

    fun checksum(sums: String, file: String): String {
        val line = sums.lineSequence().single { it.endsWith("  $file") }
        return line.removeSuffix("  $file").also { require(it.matches(Regex("[a-f0-9]{64}"))) }
    }
}
