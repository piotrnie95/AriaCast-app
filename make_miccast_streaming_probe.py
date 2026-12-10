#!/usr/bin/env python3
"""MicCast Stream Probe: non-default experimental Cast Streaming capability tests.

Build on upstream sources, apply make_miccast.py first. This tool deliberately does
NOT claim to transmit live microphone audio yet: Cast Streaming also needs Opus,
encrypted Cast RTP, RTCP, retransmissions and clock synchronization.
"""
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

root = Path(sys.argv[1]).resolve() if len(sys.argv)>1 else Path.cwd()
pcast = root / "app/src/main/java/com/aria/ariacast/cast/CastClient.kt"
pui = root / "app/src/main/java/com/aria/ariacast/ui/home/SendScreen.kt"
pgradle = root / "app/build.gradle.kts"
pmanifest = root / "app/src/main/AndroidManifest.xml"
sources = {p: p.read_text(encoding="utf-8") for p in (pcast,pui,pgradle,pmanifest)}
def rep(path,old,new):
    s=sources[path]
    n=s.count(old)
    if n!=1:
        raise RuntimeError(f"Patch mismatch in {path.name}: {old[:80]} (found {n})")
    sources[path]=s.replace(old,new)

rep(pcast,'        const val NS_MEDIA = "urn:x-cast:com.google.cast.media"',
    '''        const val NS_MEDIA = "urn:x-cast:com.google.cast.media"
        const val NS_WEBRTC = "urn:x-cast:com.google.cast.webrtc"
        const val AUDIO_STREAMING_APP = "85CDB22F"
        const val VIDEO_STREAMING_APP = "0F5096E8"''')
rep(pcast,'    @Volatile var transportId: String? = null; private set',
    '''    @Volatile var transportId: String? = null; private set
    @Volatile private var currentAppId: String = DEFAULT_MEDIA_RECEIVER
    @Volatile private var streamingAnswer: java.util.concurrent.CompletableFuture<JsonObject>? = null''')
rep(pcast,'            NS_MEDIA -> {\n                if (type == "MEDIA_STATUS") handleMediaStatus(obj)\n            }',
    '''            NS_MEDIA -> {
                if (type == "MEDIA_STATUS") handleMediaStatus(obj)
            }
            NS_WEBRTC -> {
                if (type == "ANSWER") streamingAnswer?.complete(obj)
            }''')
rep(pcast,'        val ours = apps?.firstOrNull { it.jsonObject.str("appId") == DEFAULT_MEDIA_RECEIVER }?.jsonObject',
    '        val ours = apps?.firstOrNull { it.jsonObject.str("appId") == currentAppId }?.jsonObject')
rep(pcast, '    /** Launches (or joins) the Default Media Receiver and connects to it. */\n    fun launch(appId: String = DEFAULT_MEDIA_RECEIVER) {\n',
    '''    /** Launches (or joins) the requested receiver. */
    fun launch(appId: String = DEFAULT_MEDIA_RECEIVER) {
        currentAppId = appId
''')
rep(pcast,'    fun getStatus(): JsonObject = request(RECEIVER_ID, NS_RECEIVER, buildJsonObject { put("type", "GET_STATUS") })',
    '''    fun getStatus(): JsonObject = request(RECEIVER_ID, NS_RECEIVER, buildJsonObject { put("type", "GET_STATUS") })

    /** Non-destructive Cast v2 GET_APP_AVAILABILITY request; does not launch anything. */
    fun streamingAvailability(): Map<String, String> {
        val ids = listOf(AUDIO_STREAMING_APP, VIDEO_STREAMING_APP)
        val reply = request(RECEIVER_ID, NS_RECEIVER, buildJsonObject {
            put("type", "GET_APP_AVAILABILITY")
            put("appId", buildJsonArray { ids.forEach { add(JsonPrimitive(it)) } })
        })
        val availability = reply["availability"]?.jsonObject
        return ids.associateWith { id ->
            availability?.get(id)?.jsonPrimitive?.content ?: "BRAK_ODPOWIEDZI"
        }
    }

    /**
     * Active, short protocol test. Launches the audio-only built-in receiver,
     * sends an Opus OFFER and awaits ANSWER. NEVER claims playback; no RTP is sent.
     * This interrupts any currently playing audio on the selected speaker.
     * Always STOP the session we launched after the test.
     */
    fun probeAudioOffer(): String {
        if (streamingAvailability()[AUDIO_STREAMING_APP] != "APP_AVAILABLE")
            return "Odbiornik nie udostępnia aplikacji Cast Streaming Audio ($AUDIO_STREAMING_APP)."
        var launched = false
        try {
            launch(AUDIO_STREAMING_APP)
            launched = true
            val transport = transportId ?: return "Nie otrzymano transportId po LAUNCH."
            val rng = SecureRandom()
            fun keyHex(): String = ByteArray(16).also(rng::nextBytes)
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            val seq = rng.nextInt(Int.MAX_VALUE - 1) + 1
            val answer = java.util.concurrent.CompletableFuture<JsonObject>()
            streamingAnswer = answer
            val offer = buildJsonObject {
                put("type", "OFFER")
                put("seqNum", seq)
                put("offer", buildJsonObject {
                    put("castMode", "mirroring")
                    put("supportedStreams", buildJsonArray {
                        add(buildJsonObject {
                            put("index", 0)
                            put("type", "audio_source")
                            put("codecName", "opus")
                            put("rtpProfile", "cast")
                            put("rtpPayloadType", 127)
                            put("ssrc", rng.nextInt(Int.MAX_VALUE - 1) + 1)
                            put("targetDelay", 400)
                            put("aesKey", keyHex())
                            put("aesIvMask", keyHex())
                            put("timeBase", "1/48000")
                            put("bitRate", 64000)
                            put("channels", 2)
                        })
                    })
                })
            }
            send(transport, NS_WEBRTC, offer)
            val reply = try { answer.get(8, TimeUnit.SECONDS) }
                catch (e: java.util.concurrent.TimeoutException) {
                    return "LAUNCH działa, ale brak ANSWER dla OFFER (8 s)."
                }
            val result = reply["result"]?.jsonPrimitive?.content ?: "brak"
            val details = if (result == "ok") {
                val a = reply["answer"]?.jsonObject
                "udpPort=\${a?.get("udpPort")}, sendIndexes=\${a?.get("sendIndexes")}, ssrcs=\${a?.get("ssrcs")}"
            } else reply["error"]?.toString()?.take(500) ?: "brak szczegółów"
            return "ANSWER: result=$result; $details"
        } finally {
            streamingAnswer = null
            if (launched) stop()
        }
    }''')
rep(pui,'import android.content.Context',
    '''import android.content.Context
import android.os.Handler
import android.os.Looper
import com.aria.ariacast.cast.CastClient''')
rep(pui,'''    var addDialog by remember { mutableStateOf(false) }
    fun isActive(s: Server)''',
    '''    var addDialog by remember { mutableStateOf(false) }
    var probeTarget by remember { mutableStateOf<Server?>(null) }
    var probeMessage by remember { mutableStateOf<String?>(null) }
    var probeIsBusy by remember { mutableStateOf(false) }
    var audioOnlyAvailable by remember { mutableStateOf(false) }

    fun runProbe(server: Server, activeOffer: Boolean) {
        probeTarget = server
        probeMessage = "Łączenie przez TLS z \${server.name}..."
        probeIsBusy = true
        Thread({
            var client: CastClient? = null
            val response = try {
                client = CastClient(server.host, if (server.port > 0) server.port else 8009)
                client.connect()
                if (activeOffer) {
                    "NEGOCJACJA: \${client.probeAudioOffer()}\\n\\nTo tylko OFFER/ANSWER, jeszcze bez dźwięku RTP."
                } else {
                    val availability = client.streamingAvailability()
                    "Audio Cast Streaming 85CDB22F: \${availability[CastClient.AUDIO_STREAMING_APP]}\\n" +
                    "A/V Cast Streaming 0F5096E8: \${availability[CastClient.VIDEO_STREAMING_APP]}\\n\\n" +
                    "APP_AVAILABLE oznacza, że można spróbować uruchomienia. Nie oznacza jeszcze działającego audio."
                }
            } catch (e: Exception) {
                "BŁĄD: \${e.javaClass.simpleName}: \${e.message ?: "Nieznany błąd"}"
            } finally { try { client?.close() } catch (_: Exception) {} }
            Handler(Looper.getMainLooper()).post {
                probeIsBusy = false
                probeMessage = response
                audioOnlyAvailable = !activeOffer && response.contains("85CDB22F: APP_AVAILABLE")
            }
        }, "MicCast-Streaming-Probe").start()
    }

    fun isActive(s: Server)''')
rep(pui,'''                    SpeakerRow(server, isActive(server),
                        onClick = { controller.castTo(listOf(server), selection.source, selection.inputDeviceId) },
                        onRemove = { controller.removeServer(server) },
                        onReport = if (SpeakerFeedback.isAskable(server.platform)) {
                            { reportSpeaker(context, service, server.platform, server.name, server.host, server.extra) }
                        } else null,
                        onShareLog = { shareSpeakerLog(context, service, server.platform, server.name, server.host, server.extra) })
''',
    '''                    SpeakerRow(server, isActive(server),
                        onClick = { controller.castTo(listOf(server), selection.source, selection.inputDeviceId) },
                        onRemove = { controller.removeServer(server) },
                        onReport = if (SpeakerFeedback.isAskable(server.platform)) {
                            { reportSpeaker(context, service, server.platform, server.name, server.host, server.extra) }
                        } else null,
                        onShareLog = { shareSpeakerLog(context, service, server.platform, server.name, server.host, server.extra) })
                    if (server.platform == "Google Cast") {
                        TextButton(onClick = { runProbe(server, false) }) {
                            Text("Test Cast Streaming (bez odtwarzania)")
                        }
                    }
''')
rep(pui,'''    if (addDialog) AddSpeakerDialog(controller) { addDialog = false }
}''',
    '''    if (addDialog) AddSpeakerDialog(controller) { addDialog = false }
    if (probeTarget != null) {
        AlertDialog(
            onDismissRequest = { if (!probeIsBusy) probeTarget = null },
            title = { Text("Cast Streaming — \${probeTarget?.name ?: "głośnik"}") },
            text = { Text(probeMessage ?: "Wykrywanie...") },
            confirmButton = {
                if (!probeIsBusy && audioOnlyAvailable) {
                    TextButton(onClick = {
                        // Explicit user action: briefly starts streaming app and interrupts
                        // any playback; always sends STOP afterward.
                        probeTarget?.let { runProbe(it, true) }
                    }) { Text("Test OFFER (przerwie odtwarzanie)") }
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!probeIsBusy) probeTarget = null }) {
                    Text(if (probeIsBusy) "Trwa test…" else "Zamknij")
                }
            }
        )
    }
}''')
rep(pgradle,'applicationIdSuffix = ".test"', 'applicationIdSuffix = ".streamprobe"')
rep(pmanifest,'android:label="MicCast"','android:label="MicCast Stream Probe"')
ET.fromstring(sources[pmanifest])
for p,s in sources.items():
    p.write_text(s,encoding="utf-8")
print("MicCast Cast Streaming probe applied; no microphone RTP transmission is claimed.")
