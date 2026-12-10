#!/usr/bin/env python3
"""MicCast Native Audio experiment applied after base and Cast Streaming probe.
Copies a standalone Android Activity and adds a real Opus/AES/RTP sender.
No Google Home, no persistent cast session, microphone only while UI is open.
"""
from pathlib import Path
import xml.etree.ElementTree as ET
import sys
import shutil

root = Path(sys.argv[1]).resolve() if len(sys.argv)>1 else Path.cwd()
pcast = root / "app/src/main/java/com/aria/ariacast/cast/CastClient.kt"
pui = root / "app/src/main/java/com/aria/ariacast/ui/home/SendScreen.kt"
pgradle = root / "app/build.gradle.kts"
pmanifest = root / "app/src/main/AndroidManifest.xml"
changes = {p:p.read_text(encoding="utf-8") for p in (pcast,pui,pgradle,pmanifest)}
def rep(path, before, after):
    content=changes[path]
    n=content.count(before)
    if n!=1:
        raise RuntimeError(f"Native audio patch mismatch: {path} pattern={before[:90]!r}, matches={n}")
    changes[path]=content.replace(before,after)

rep(pcast, 'class CastClient(\n',
'''/** Parameters negotiated with a real Cast Streaming receiver. Keys are never logged. */
data class CastAudioAgreement(
    val udpPort: Int,
    val senderSsrc: Int,
    val key: ByteArray,
    val ivMask: ByteArray
)

class CastClient(
''')

rep(pcast, '    fun probeAudioOffer(): String {',
'''    /**
     * Negotiate one real microphone Opus stream.
     * Caller MUST send encrypted Cast RTP and RTCP to udpPort then call stop().
     */
    fun startRealAudioStream(): CastAudioAgreement {
        val available = streamingAvailability()
        check(available[AUDIO_STREAMING_APP] == "APP_AVAILABLE") {
            "Audio Cast Streaming unavailable on $host"
        }
        launch(AUDIO_STREAMING_APP)
        val transport = transportId ?: error("No transport ID from receiver")
        val rng = SecureRandom()
        val key = ByteArray(16).also(rng::nextBytes)
        val iv = ByteArray(16).also(rng::nextBytes)
        fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val ssrc = rng.nextInt(Int.MAX_VALUE - 1) + 1
        val answer = java.util.concurrent.CompletableFuture<JsonObject>()
        streamingAnswer = answer
        try {
            send(transport, NS_WEBRTC, buildJsonObject {
                put("type", "OFFER")
                put("seqNum", rng.nextInt(Int.MAX_VALUE - 1) + 1)
                put("offer", buildJsonObject {
                    put("castMode", "mirroring")
                    put("supportedStreams", buildJsonArray {
                        add(buildJsonObject {
                            put("index", 0)
                            put("type", "audio_source")
                            put("codecName", "opus")
                            put("rtpProfile", "cast")
                            put("rtpPayloadType", 127)
                            put("ssrc", ssrc)
                            put("targetDelay", 250)
                            put("aesKey", hex(key))
                            put("aesIvMask", hex(iv))
                            put("timeBase", "1/48000")
                            put("bitRate", 64000)
                            put("channels", 2)
                        })
                    })
                })
            })
            val response = answer.get(8, TimeUnit.SECONDS)
            val result = response["result"]?.jsonPrimitive?.content
            check(result == "ok") {
                "Cast Streaming OFFER rejected: \${response["error"] ?: response["result"]}"
            }
            val configuration = response["answer"]?.jsonObject
                ?: error("No answer payload in receiver response")
            val port = configuration["udpPort"]?.jsonPrimitive?.intOrNull
                ?: error("Missing receiver UDP port")
            val accepted = configuration["sendIndexes"]?.jsonArray
                ?.any { it.jsonPrimitive.intOrNull == 0 } ?: false
            check(accepted) { "Receiver did not select audio stream #0" }
            check(port in 1..65535) { "Invalid receiver UDP port: $port" }
            return CastAudioAgreement(port,ssrc,key,iv)
        } finally {
            streamingAnswer = null
        }
    }

    fun probeAudioOffer(): String {''')

rep(pui,'import com.aria.ariacast.cast.CastClient',
'''import com.aria.ariacast.cast.CastClient
import com.aria.ariacast.cast.NativeCastAudioActivity
import android.content.Intent''')
rep(pui,'''                        TextButton(onClick = { runProbe(server, false) }) {
                            Text("Test Cast Streaming (bez odtwarzania)")
                        }''',
'''                        TextButton(onClick = { runProbe(server, false) }) {
                            Text("Test Cast Streaming (bez odtwarzania)")
                        }
                        TextButton(onClick = {
                            context.startActivity(Intent(context, NativeCastAudioActivity::class.java).apply {
                                putExtra("cast_host", server.host)
                                putExtra("cast_port", server.port)
                                putExtra("cast_name", server.name)
                            })
                        }) {
                            Text("🎙 Opus LIVE — mikrofon (eksperyment)")
                        }''')
rep(pmanifest, '        <activity\n            android:name=".MainActivity"',
'''        <activity android:name=".cast.NativeCastAudioActivity"
            android:exported="false" />
        <activity
            android:name=".MainActivity"''')
rep(pmanifest, 'android:label="MicCast Stream Probe"', 'android:label="MicCast Native Opus"')
rep(pgradle,'applicationIdSuffix = ".streamprobe"',
    'applicationIdSuffix = ".nativeopus"')
ET.fromstring(changes[pmanifest])
for p,s in changes.items(): p.write_text(s,encoding="utf-8")
source = root / "native_stream/NativeCastAudioActivity.kt"
dest = root / "app/src/main/java/com/aria/ariacast/cast/NativeCastAudioActivity.kt"
assert source.exists(), f"Missing native audio source: {source}"
shutil.copyfile(source, dest)
print("MicCast Native Opus experiment applied: Cast Streaming OFFER+RTP+RTCP.")
