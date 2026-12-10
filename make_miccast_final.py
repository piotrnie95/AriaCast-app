#!/usr/bin/env python3
"""MicCast everyday UI patch: apply after base, Cast Streaming probe and native Opus patches.
Preserves field-tested Opus/AES Cast RTP transmitter and Google Cast mDNS discovery.
"""
from pathlib import Path
import sys
import shutil
import xml.etree.ElementTree as ET

root = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else Path.cwd()
papp = root / "app/src/main/java/com/aria/ariacast/ui/AriaApp.kt"
pmain = root / "app/src/main/java/com/aria/ariacast/miccast/MicCastMainActivity.kt"
pidentity = root / "app/src/main/java/com/aria/ariacast/miccast/MicCastTargetIdentity.kt"
pmanifest = root / "app/src/main/AndroidManifest.xml"
pgradle = root / "app/build.gradle.kts"
native = root / "app/src/main/java/com/aria/ariacast/cast/NativeCastAudioActivity.kt"
cast = root / "app/src/main/java/com/aria/ariacast/cast/CastClient.kt"
screen = root / "app/src/main/java/com/aria/ariacast/ui/home/MicCastHomeScreen.kt"

def one(s: str, original: str, replacement: str, path: Path) -> str:
    n=s.count(original)
    if n != 1:
        raise RuntimeError(f"Patch mismatch in {path.name}: {original[:65]!r}, matches={n}")
    return s.replace(original, replacement)

assert "fun startRealAudioStream()" in cast.read_text(encoding="utf-8"), "Missing Native Opus support"
assert native.exists(), "Apply native Opus patch before final patch"

papp.write_text('''package com.aria.ariacast.ui

import androidx.compose.runtime.Composable
import com.aria.ariacast.ui.home.MicCastHomeScreen

/** One-screen MicCast UI: Cast speakers and groups, recent and favorite targets. */
@Composable
fun AriaApp(controller: AppController) {
    MicCastHomeScreen(
        serverFlow = controller.servers,
        discoveryFlow = controller.discoveryState,
        onRefresh = { controller.refreshDiscovery() }
    )
}
''', encoding="utf-8")

shutil.copyfile(root / "final_ui/MicCastHomeScreen.kt", screen)
shutil.copyfile(root / "final_ui/NativeCastAudioActivity.kt", native)
voice_bars = root / "app/src/main/java/com/aria/ariacast/cast/MicCastVoiceBars.kt"
shutil.copyfile(root / "final_ui/MicCastVoiceBars.kt", voice_bars)
pmain.parent.mkdir(parents=True, exist_ok=True)
shutil.copyfile(root / "final_ui/MicCastMainActivity.kt", pmain)
shutil.copyfile(root / "final_ui/MicCastTargetIdentity.kt", pidentity)
test = root / "app/src/test/java/com/aria/ariacast/miccast/MicCastTargetIdentityTest.kt"
test.parent.mkdir(parents=True, exist_ok=True)
shutil.copyfile(root / "final_ui/MicCastTargetIdentityTest.kt", test)

manifest = pmanifest.read_text(encoding="utf-8")
manifest = one(manifest,'android:label="MicCast Native Opus"','android:label="MicCast"',pmanifest)
manifest = one(manifest,'android:icon="@mipmap/ic_launcher"','android:icon="@mipmap/miccast_launcher"',pmanifest)
# MicCast deliberately runs in the foreground only: no background microphone
# services, system notification access, BOOT listener, or companion daemon.
manifest = one(manifest, 'android:name=".AriaCastApp"', '', pmanifest)
manifest = one(manifest, 'android:name=".MainActivity"', 'android:name=".miccast.MicCastMainActivity"', pmanifest)
manifest = one(manifest, '''        <service android:name=".AudioCastService"
            android:foregroundServiceType="microphone"
            android:exported="false" />
''', '', pmanifest)
for permission in (
    'FOREGROUND_SERVICE', 'FOREGROUND_SERVICE_MICROPHONE',
    'POST_NOTIFICATIONS', 'WAKE_LOCK'
):
    line = f'    <uses-permission android:name="android.permission.{permission}" />'
    # Templated exact XML declarations in make_miccast.py
    manifest = one(manifest, line, '', pmanifest)
# The upstream dependencies may merge WorkManager's background permissions
# even though MicCast has no boot receiver or background worker.
# Explicitly discard these merged permissions for this foreground-only app.
manifest = one(
    manifest,
    '<manifest xmlns:android="http://schemas.android.com/apk/res/android">',
    '<manifest xmlns:android="http://schemas.android.com/apk/res/android" xmlns:tools="http://schemas.android.com/tools">',
    pmanifest
)
markers = ''.join(
    '    <uses-permission android:name="android.permission.' + p + '" tools:node="remove" />' + chr(10)
    for p in (
        'RECEIVE_BOOT_COMPLETED', 'WAKE_LOCK', 'POST_NOTIFICATIONS',
        'FOREGROUND_SERVICE', 'FOREGROUND_SERVICE_MICROPHONE',
        'FOREGROUND_SERVICE_MEDIA_PLAYBACK', 'FOREGROUND_SERVICE_CONNECTED_DEVICE',
        'FOREGROUND_SERVICE_MEDIA_PROJECTION'
    )
)
manifest = manifest.replace('    <application', markers + '    <application', 1)
ET.fromstring(manifest)
pmanifest.write_text(manifest, encoding="utf-8")

gradle=pgradle.read_text(encoding="utf-8")
# Keep debug/release package identity stable. Version 1.0 used
# com.aria.ariacast.miccast via a debug suffix; moving to defaultConfig
# prevents the first signed release from conflicting with AriaCast upstream.
gradle=one(gradle,'applicationId = "com.aria.ariacast"','applicationId = "com.aria.ariacast.miccast"',pgradle)
gradle=one(gradle,'applicationIdSuffix = ".nativeopus"','applicationIdSuffix = ""',pgradle)
gradle=one(gradle,'versionCode = 19','versionCode = 120',pgradle)
gradle=one(gradle,'versionName = "2.0.1"','versionName = "1.2.0"',pgradle)
pgradle.write_text(gradle, encoding="utf-8")
print("MicCast 1.2: native Opus + minimal UI with responsive level bars and timer.")
