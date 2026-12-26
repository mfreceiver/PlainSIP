package io.github.mfreceiver.plainsip

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RetentionTest {
    @get:Rule val temp = TemporaryFolder()
    private val now = 1_800_000_000_000L
    private val cutoff = now - 72L * 3600 * 1000

    @Test fun onlyExpiredInactiveRecordingsAreRemoved() {
        fun sample(name: String, modified: Long) = temp.newFile(name).apply {
            assertTrue(setLastModified(modified))
        }
        val expired = sample("pickup.wav",cutoff-1)
        val ordinary = sample("dial.m4a",cutoff-60000)
        val boundary = sample("boundary.m4a",cutoff)
        val recent = sample("recent.wav",cutoff+1)
        val active = sample("active.wav",cutoff-5000)
        val other = sample("history.xml",cutoff-5000)
        assertEquals(2,pruneRecordings(temp.root,active,now))
        assertFalse(expired.exists())
        assertFalse(ordinary.exists())
        for (kept in listOf(boundary,recent,active,other)) assertTrue(kept.exists())
        assertEquals(0,pruneRecordings(temp.root,active,now))
        assertEquals(1,pruneRecordings(temp.root,active,now+1))
        assertFalse(boundary.exists())
        assertTrue(recent.exists())
    }

    @Test fun missingDirectoryIsFine() {
        assertEquals(0,pruneRecordings(temp.root.resolve("audio"),null,now))
    }

    private fun audio(name: String, size: Long, modified: Long) = temp.newFile("$name.m4a").apply {
        java.io.RandomAccessFile(this,"rw").use { it.setLength(size) }
        assertTrue(setLastModified(modified))
    }

    @Test fun oldestNonFavoriteIsRemovedFirstEvenWithAgeDisabled() {
        val favorite = audio("star",400000,cutoff-10000)
        val older = audio("older",600000,cutoff-5000)
        val newer = audio("newer",600000,now)
        assertEquals(1,pruneRecordings(temp.root,null,now,0,1,setOf("star")))
        assertTrue(favorite.exists())
        assertFalse(older.exists())
        assertTrue(newer.exists())
    }

    @Test fun favoriteSurvivesBothLimitsAndActiveCaptureIsSkipped() {
        val favorite = audio("pinned",2000000,cutoff-1)
        val active = audio("active",2000000,cutoff-1)
        val ordinary = audio("recent",200,now)
        assertEquals(1,pruneRecordings(temp.root,active,now,24,1,setOf("pinned")))
        assertTrue(favorite.exists())
        assertTrue(active.exists())
        assertFalse(ordinary.exists())
    }

    @Test fun neverAndUnlimitedPreserveAllFiles() {
        audio("old",200000000,cutoff-100)
        assertEquals(0,pruneRecordings(temp.root,null,now,0,0))
    }

    @Test fun storageIsLimitedToFixedStepsAndRoundsUpOldValues() {
        assertEquals(listOf(0,20,40,60,80,100),storageLimits)
        for (limit in storageLimits) assertEquals(limit,storageLimitFor(limit))
        assertEquals(20,storageLimitFor(1))
        assertEquals(60,storageLimitFor(49))
        assertEquals(100,storageLimitFor(99))
    }

    @Test fun selectableExpirationIsStrict() {
        for (hours in listOf(24,48,72)) {
            val at = now - hours*3600000L
            val justExpired = audio("expired$hours",5,at-1)
            val live = audio("live$hours",5,at)
            assertEquals(1,pruneRecordings(temp.root,null,now,hours))
            assertFalse(justExpired.exists())
            assertTrue(live.exists())
        }
    }
}
