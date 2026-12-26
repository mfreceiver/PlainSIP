package cn.vectory.plainsip

import org.junit.Assert.*
import org.junit.Test

class ReleaseTest {
    @Test fun versions() {
        assertTrue(Release.newer("v0.10.0","0.9.1"))
        assertFalse(Release.newer("v0.6.0","0.6.0"))
        assertFalse(Release.newer("v0.5.9","0.6.0"))
        assertThrows(IllegalArgumentException::class.java) { Release.newer("v1.0.0-beta","0.6.0") }
    }
    @Test fun exactAsset() {
        assertThrows(IllegalArgumentException::class.java) { Release.asset("v0.8.0",listOf("x86_64")) }
        val name = Release.asset("v0.8.0",listOf("arm64-v8a"))
        assertEquals("PlainSIP-0.8.0.apk",name)
        assertEquals("PlainSIP-1.10.12.apk",Release.asset("v1.10.12",listOf("arm64-v8a")))
        assertThrows(IllegalArgumentException::class.java) { Release.asset("v0.8.0/other",listOf("arm64-v8a")) }
        val line = "a".repeat(64) + "  $name"
        assertEquals("a".repeat(64),Release.checksum(line,name))
        assertTrue(runCatching { Release.checksum("$line\n$line",name) }.isFailure)
        assertTrue(runCatching { Release.checksum(line,"app-x86_64-release.apk") }.isFailure)
        assertTrue(runCatching { Release.checksum("bad  $name",name) }.isFailure)
    }
}
