package com.aria.ariacast.miccast

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.aria.ariacast.DiscoveryManager
import com.aria.ariacast.ProtocolsActivity
import com.aria.ariacast.ui.home.MicCastHomeScreen
import com.aria.ariacast.ui.theme.AriaTheme

/**
 * MicCast-specific main activity. Starts only discovery; unlike AriaCast's full
 * MainActivity it never binds background capture, plugins, media-projection or
 * companion services. No microphone is opened until a user taps a Cast target.
 */
class MicCastMainActivity : ComponentActivity() {
    private lateinit var discovery: DiscoveryManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The existing Google Cast NSD implementation reads these preferences.
        // Set them before starting the first discovery scan.
        getSharedPreferences("AriaCastPrefs", MODE_PRIVATE).edit()
            .putBoolean(ProtocolsActivity.KEY_GOOGLE_CAST_ENABLED, true)
            .putBoolean(ProtocolsActivity.KEY_AIRPLAY_ENABLED, false)
            .putBoolean(ProtocolsActivity.KEY_AIRPLAY2_ENABLED, false)
            .putBoolean(ProtocolsActivity.KEY_DLNA_ENABLED, false)
            .putBoolean(ProtocolsActivity.KEY_SNAPCAST_ENABLED, false)
            .putBoolean(ProtocolsActivity.KEY_VBAN_ENABLED, false)
            .apply()

        discovery = DiscoveryManager(this)
        setContent {
            AriaTheme {
                MicCastHomeScreen(
                    serverFlow = discovery.servers,
                    discoveryFlow = discovery.state,
                    onRefresh = { discovery.startDiscovery() }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        discovery.startDiscovery()
    }

    override fun onStop() {
        discovery.stopDiscovery()
        super.onStop()
    }

    override fun onDestroy() {
        discovery.stopDiscovery()
        super.onDestroy()
    }
}
