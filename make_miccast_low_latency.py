#!/usr/bin/env python3
"""Experimental latency tuning layered on top of make_miccast.py.
This is A/B testing, NOT a workaround for Google Cast receiver buffering.
"""
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

root = Path(sys.argv[1]).resolve() if len(sys.argv)>1 else Path.cwd()

def one(path, old, new):
    p=root/path
    src=p.read_text(encoding="utf-8")
    n=src.count(old)
    if n != 1:
        raise RuntimeError(f"Expected one occurrence, got {n} in {path}: {old[:90]}")
    return p,src.replace(old,new)

# 20-ms frames; baseline gives slow receivers up to 10 seconds queued audio.
# Four frames cap backlog to approximately 80 ms on the sending side.
a,b=one("app/src/main/java/com/aria/ariacast/AudioCastService.kt",
    "extraBufferCapacity = 500,", "extraBufferCapacity = 4,")
# Ask AudioRecord for 40-ms internal buffer instead of 80ms (Android may require
# a larger minimum buffer; coerceAtLeast retains that platform minimum).
c,d=one("app/src/main/java/com/aria/ariacast/pipeline/MicrophoneSource.kt",
    ".setBufferSizeInBytes((PcmFormat.FRAME_BYTES * 4).coerceAtLeast(minBuf))",
    ".setBufferSizeInBytes((PcmFormat.FRAME_BYTES * 2).coerceAtLeast(minBuf))")
# Keep the stable build installed: each GitHub Actions runner may use a different
# ephemeral debug keystore. Install this experiment as a separate application.
e,f=one("app/build.gradle.kts",
    'applicationIdSuffix = ".test"', 'applicationIdSuffix = ".lowlatency"')
g,h=one("app/src/main/AndroidManifest.xml",
    'android:label="MicCast"', 'android:label="MicCast LL (test)"')
ET.fromstring(h)
for p,value in [(a,b),(c,d),(e,f),(g,h)]:
    p.write_text(value,encoding="utf-8")
print("MicCast experimental low-latency patch applied. Independent package ID.")
