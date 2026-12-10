package com.aria.ariacast.miccast

import com.aria.ariacast.ExtraFields
import com.aria.ariacast.Server
import java.util.Locale

/**
 * Google Cast NSD advertises a stable TXT id, including for groups.
 * Prefer this over mutable names and DHCP addresses for local favorites.
 * Fallback is the display name for manually added or older devices.
 */
object MicCastTargetIdentity {
    fun legacyName(server: Server): String =
        server.name.trim().lowercase(Locale.ROOT)

    fun stableKey(server: Server): String {
        val castId = ExtraFields.get(server.extra, "cast_id")
            ?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        return if (castId == null) "name:" + legacyName(server)
               else "cast:" + castId
    }

    /** Favorites created by MicCast 1.0 stored bare display names. */
    fun matchesSavedKey(server: Server, saved: String): Boolean =
        saved == stableKey(server) || saved == legacyName(server)

    fun savedPosition(server: Server, saved: List<String>): Int {
        val id = stableKey(server)
        val oldName = legacyName(server)
        return saved.indexOfFirst { it == id || it == oldName }
    }

    fun sortTargets(
        servers: List<Server>,
        favorites: Set<String>,
        recent: List<String>,
        search: String
    ): List<Server> {
        val needle = search.trim()
        return servers
            .asSequence()
            .filter { it.platform == "Google Cast" && it.host.isNotBlank() }
            .distinctBy { stableKey(it) }
            .filter { needle.isBlank() || it.name.contains(needle, ignoreCase = true) }
            .sortedWith(
                compareBy<Server> { s ->
                    if (favorites.any { matchesSavedKey(s, it) }) 0 else 1
                }
                    .thenBy { s ->
                        savedPosition(s, recent).takeIf { it >= 0 } ?: Int.MAX_VALUE
                    }
                    .thenBy { s -> legacyName(s) }
            )
            .toList()
    }
}
