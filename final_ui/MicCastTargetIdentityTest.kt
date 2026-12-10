package com.aria.ariacast.miccast

import com.aria.ariacast.Server
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MicCastTargetIdentityTest {
    private fun cast(
        name: String,
        host: String,
        stableId: String? = null,
        platform: String = "Google Cast"
    ) = Server(
        name = name,
        host = host,
        port = 8009,
        version = "1.0",
        codecs = listOf("opus"),
        sampleRate = 48000,
        channels = 2,
        platform = platform,
        extra = stableId?.let { "cast_id=$it" }
    )

    @Test fun sameSpeakerRetainsIdentityAfterDhcpChangeOrRename() {
        val old = cast("Kitchen", "192.168.1.10", "ABC-12")
        val renamed = cast("Kuchnia", "192.168.1.99", "abc-12")
        assertEquals(MicCastTargetIdentity.stableKey(old), MicCastTargetIdentity.stableKey(renamed))
        assertEquals("cast:abc-12", MicCastTargetIdentity.stableKey(old))
    }

    @Test fun missingCastIdFallsBackToName() {
        assertEquals("name:group 1", MicCastTargetIdentity.stableKey(cast(" Group 1 ", "192.168.1.2")))
    }

    @Test fun versionOneFavoritesAndRecentsStillMatch() {
        val speaker = cast("Kitchen", "192.168.1.2", "id-1")
        assertTrue(MicCastTargetIdentity.matchesSavedKey(speaker, "kitchen"))
        assertTrue(MicCastTargetIdentity.matchesSavedKey(speaker, "cast:id-1"))
        assertFalse(MicCastTargetIdentity.matchesSavedKey(speaker, "bathroom"))
        assertEquals(0, MicCastTargetIdentity.savedPosition(speaker, listOf("kitchen")))
    }

    @Test fun favoritesSortBeforeRecentAndDuplicateCastIdsAreCollapsed() {
        val a = cast("Office", "192.168.1.2", "speaker-a")
        val sameA = cast("Office", "192.168.1.22", "speaker-a")
        val b = cast("Kitchen", "192.168.1.3", "speaker-b")
        val c = cast("Bathroom", "192.168.1.4", "speaker-c")
        val ignored = cast("AirPlay", "192.168.1.5", "airplay", "AirPlay")
        val result = MicCastTargetIdentity.sortTargets(
            listOf(a,b,c,ignored,sameA),
            favorites = setOf("cast:speaker-c"),
            recent = listOf("cast:speaker-b"),
            search = ""
        )
        assertEquals(listOf("Bathroom", "Kitchen", "Office"), result.map { it.name })
    }

    @Test fun searchIsCaseInsensitiveAndIncludesGroups() {
        val group = cast("Dom cały", "192.168.1.15", "group-1")
        val kitchen = cast("Kuchnia", "192.168.1.16", "speaker-1")
        val result = MicCastTargetIdentity.sortTargets(
            listOf(group,kitchen), emptySet(), emptyList(), "DOM"
        )
        assertEquals(listOf(group), result)
    }
}
