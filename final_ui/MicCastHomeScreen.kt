package com.aria.ariacast.ui.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aria.ariacast.DiscoveryState
import com.aria.ariacast.Server
import com.aria.ariacast.ExtraFields
import com.aria.ariacast.miccast.MicCastTargetIdentity
import com.aria.ariacast.cast.NativeCastAudioActivity
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray

/**
 * MicCast everyday-use screen. Reuses proven AriaCast Google Cast mDNS discovery,
 * including native Cast speaker groups; no hardcoded device names or IP addresses.
 *
 * One tap on any discovered target opens the Opus sender and starts the microphone
 * (after the standard Android RECORD_AUDIO consent when needed).
 */
private const val PREFS_NAME = "miccast_preferences"
private const val PREF_FAVORITES = "favorite_devices"
private const val PREF_RECENT = "recent_devices"

private fun key(server: Server): String = MicCastTargetIdentity.stableKey(server)
private fun legacy(server: Server): String = MicCastTargetIdentity.legacyName(server)

@Composable
fun MicCastHomeScreen(
    serverFlow: StateFlow<List<Server>>,
    discoveryFlow: StateFlow<DiscoveryState>,
    onRefresh: () -> Unit
) {
    val context = LocalContext.current
    val preferences = remember(context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    val rawServers by serverFlow.collectAsState()
    val discovery by discoveryFlow.collectAsState()
    var favorites by remember {
        mutableStateOf(preferences.getStringSet(PREF_FAVORITES, emptySet())?.toSet() ?: emptySet())
    }
    var recent by remember {
        mutableStateOf(runCatching {
            val arr = JSONArray(preferences.getString(PREF_RECENT, "[]") ?: "[]")
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { value -> value.isNotBlank() } }
        }.getOrDefault(emptyList()))
    }
    var search by remember { mutableStateOf("") }

    val devices = remember(rawServers, favorites, recent, search) {
        MicCastTargetIdentity.sortTargets(rawServers, favorites, recent, search)
    }

    fun toggleFavorite(device: Server) {
        val id = key(device)
        val isCurrentlyFavorite = favorites.any { MicCastTargetIdentity.matchesSavedKey(device, it) }
        val newValue = if (isCurrentlyFavorite) favorites.filterNot {
            MicCastTargetIdentity.matchesSavedKey(device, it)
        }.toSet() else favorites + id
        favorites = newValue
        preferences.edit().putStringSet(PREF_FAVORITES, newValue.toSet()).apply()
    }

    fun start(device: Server) {
        val id = key(device)
        recent = (listOf(id) + recent.filterNot {
            MicCastTargetIdentity.matchesSavedKey(device, it)
        }).take(8)
        preferences.edit().putString(
            PREF_RECENT, JSONArray().apply { recent.forEach { put(it) } }.toString()
        ).apply()
        context.startActivity(Intent(context, NativeCastAudioActivity::class.java).apply {
            putExtra("cast_host", device.host)
            putExtra("cast_port", device.port)
            putExtra("cast_name", device.name)
        })
    }

    Scaffold { insets ->
        Column(
            modifier = Modifier.fillMaxSize().padding(insets).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("MicCast", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Mów na żywo przez głośniki Google Cast",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Odśwież urządzenia")
                }
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text("Szukaj głośnika lub grupy") },
                singleLine = true
            )

            if (devices.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (discovery == DiscoveryState.SCANNING) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        Spacer(modifier = Modifier.size(12.dp))
                        Text("Wyszukiwanie urządzeń Cast...")
                    } else {
                        Text(
                            if (search.isNotBlank()) "Brak pasujących głośników lub grup."
                            else "Brak urządzeń Google Cast w sieci."
                        )
                        Text(
                            "Sprawdź połączenie Wi-Fi i naciśnij Odśwież.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Text(
                    "Wybierz głośnik lub grupę. Gwiazdka przypina ulubione.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(devices, key = { key(it) }) { device ->
                        val isFavorite = favorites.any { MicCastTargetIdentity.matchesSavedKey(device, it) }
                        val isRecent = MicCastTargetIdentity.savedPosition(device, recent) >= 0
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { start(device) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Cast,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        device.name,
                                        fontWeight = FontWeight.SemiBold,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        when {
                                            isFavorite -> "Ulubione"
                                            isRecent -> "Ostatnio używane"
                                            ExtraFields.get(device.extra, "model")?.contains("group", ignoreCase = true) == true -> "Grupa Google Cast"
                                            else -> "Google Cast"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { toggleFavorite(device) }) {
                                    Icon(
                                        if (isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                                        contentDescription = if (isFavorite) "Usuń z ulubionych" else "Dodaj do ulubionych",
                                        tint = if (isFavorite) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
            TextButton(
                modifier = Modifier.align(Alignment.CenterHorizontally),
                onClick = {
                    context.startActivity(Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://github.com/piotrnie95/AriaCast-app/blob/main/MICCAST_README_PL.md")
                    ))
                }
            ) {
                Text("O MicCast · kod źródłowy · GPL-3.0", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
