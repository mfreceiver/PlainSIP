package cn.vectory.plainsip

internal object Release {
    fun newer(tag: String, installed: String): Boolean {
        require(tag.matches(Regex("""v[0-9]+\.[0-9]+\.[0-9]+""")))
        val local = installed.substringBefore('-').split('.').map(String::toInt)
        val remote = tag.drop(1).split('.').map(String::toInt)
        for (i in remote.indices) if (remote[i] != local[i]) return remote[i] > local[i]
        return '-' in installed
    }

    fun asset(abis: List<String>): String {
        val abi = abis.first { it == "arm64-v8a" || it == "x86_64" }
        return "app-$abi-release.apk"
    }

    fun checksum(sums: String, file: String): String {
        val line = sums.lineSequence().single { it.endsWith("  $file") }
        return line.removeSuffix("  $file").also { require(it.matches(Regex("[a-f0-9]{64}"))) }
    }
}
