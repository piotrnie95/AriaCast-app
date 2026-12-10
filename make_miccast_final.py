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
    MicCastHomeScreen(controller)
}
''', encoding="utf-8")

shutil.copyfile(root / "final_ui/MicCastHomeScreen.kt", screen)
shutil.copyfile(root / "final_ui/NativeCastAudioActivity.kt", native)

manifest = pmanifest.read_text(encoding="utf-8")
manifest = one(manifest,'android:label="MicCast Native Opus"','android:label="MicCast"',pmanifest)
ET.fromstring(manifest)
pmanifest.write_text(manifest, encoding="utf-8")

gradle=pgradle.read_text(encoding="utf-8")
gradle=one(gradle,'applicationIdSuffix = ".nativeopus"','applicationIdSuffix = ".miccast"',pgradle)
gradle=one(gradle,'versionCode = 19','versionCode = 100',pgradle)
gradle=one(gradle,'versionName = "2.0.1"','versionName = "1.0.0"',pgradle)
pgradle.write_text(gradle, encoding="utf-8")
print("MicCast 1.0 UI: native Opus, one-tap device selection, favorites, recents and STOP.")
