package com.jetpackduba.gitnuro.updates

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class UpdateTest {
    @Test fun onlyPublishedMadiGitControlsUpdates() {
        val upstreamOnly = Update("2.3.0", "v2.4.0")
        assertTrue(upstreamOnly.upstreamAhead)
        assertFalse(upstreamOnly.updateAvailable)
        val forkOnly = Update("v2.10.0", "2.9.9")
        assertTrue(forkOnly.updateAvailable)
        assertFalse(forkOnly.upstreamAhead)
        assertEquals("https://github.com/Madirex/MadiGit/releases/tag/v2.10.0", forkOnly.downloadUrl)
    }

    @Test fun hideInfoForEqualMissingOrInvalidUpstream() {
        for (tag in listOf("v2.3.0", "2.2.9", "2.4.0-beta", null, "unknown")) {
            assertFalse(Update("2.3.0", tag).upstreamAhead)
        }
        assertTrue(Update("2.4.0", "2.4.1").upstreamAhead)
        assertTrue(Update("2.4.0", null).updateAvailable)
    }
}
