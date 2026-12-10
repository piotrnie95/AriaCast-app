package pl.miccast.live

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.media.AudioTrack
import android.media.AudioFormat
import android.media.AudioAttributes
import android.widget.ProgressBar
import kotlin.math.PI
import kotlin.math.sin
import android.net.Uri
import android.provider.Settings
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.util.TypedValue

class LiveActivity : Activity() {
    companion object { const val EXTRA_TOGGLE_FROM_TILE = "pl.miccast.live.TOGGLE_FROM_TILE" }
    private var openHomeAfterPermission = false
    private lateinit var status: TextView
    private lateinit var details: TextView
    private lateinit var levelMeter: ProgressBar
    private val uiHandler = Handler(Looper.getMainLooper())
    private val refreshTask = object : Runnable {
        override fun run() {
            if (::status.isInitialized && ::details.isInitialized && ::levelMeter.isInitialized) {
                val error = LiveMicService.lastError
                val recording = LiveMicService.isRunning
                status.text = when {
                    error != null -> "BŁĄD: $error"
                    recording && LiveMicService.isMicUnmuted -> "MÓWISZ — mikrofon aktywny"
                    recording -> "WYCISZONO — połączenie nadal aktywne"
                    else -> LiveMicService.stage
                }
                levelMeter.progress = if (recording && LiveMicService.isMicUnmuted)
                    LiveMicService.audioLevel else 0
                details.text = if (recording) {
                    "Sygnał: ${LiveMicService.audioLevel}% | wejście: ${LiveMicService.readFrames} ramek | wyjście: ${LiveMicService.writeFrames} ramek\nWyjście MEDIA: ${LiveMicService.outputDevice}" +
                        if (!LiveMicService.isMicUnmuted) "\nMikrofon nie nagrywa. Wysyłana jest cisza." else ""
                } else {
                    if (error != null) "Powyżej widać przyczynę zatrzymania usługi."
                    else "Po uruchomieniu mów do mikrofonu: wskaźnik powinien reagować."
                }
            }
            uiHandler.postDelayed(this, 250L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(28), dp(22), dp(20))
        }
        fun info(value: String, size: Float, color: Int = Color.DKGRAY): TextView =
            TextView(this).apply {
                text = value
                setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
                setTextColor(color)
                setPadding(0, dp(7), 0, dp(7))
            }
        fun action(label: String, click: () -> Unit) {
            root.addView(Button(this).apply {
                text = label
                isAllCaps = false
                setOnClickListener { click() }
            }, LinearLayout.LayoutParams(-1, dp(58)).apply { topMargin = dp(8) })
        }

        root.addView(info("MicCast Live", 27f, Color.BLACK))
        root.addView(info("TEST: mikrofon Pixela → systemowe audio → Google Home → Nest", 16f))
        status = info("Mikrofon wyłączony", 16f)
        root.addView(status)
        levelMeter = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        root.addView(levelMeter, LinearLayout.LayoutParams(-1, dp(18)))
        details = info("Poziom sygnału pojawi się po włączeniu mikrofonu.", 14f)
        root.addView(details)

        action("1. START — mikrofon + Google Home (pierwszy raz)") {
            startMicrophone(openHome = true)
        }
        action("2. MÓW / WYCISZ — bez rozłączania Nesta") {
            if (LiveMicService.isRunning) toggleMicrophone()
            else startMicrophone(openHome = false)
        }
        action("ZAKOŃCZ SESJĘ — całkowicie wyłącz") {
            stopMicrophone()
        }
        action("Otwórz Google Home — wybierz głośnik") {
            openGoogleHome()
        }
        action("Test dźwięku — krótki ton") {
            playTestTone()
        }

        root.addView(info("PIERWSZE POŁĄCZENIE: START → Google Home → Kitchen/Bathroom → Przesyłaj dźwięk → tylko ta aplikacja → zatwierdź. To nadal wymaga ręcznych kroków.", 15f))
        root.addView(info("POTEM: MÓW / WYCISZ albo kafelek szybkich ustawień. Wyciszenie zatrzymuje nagrywanie mikrofonu, ale wysyła ciszę, by Google Home nie utracił sesji. Możesz nadawać kolejne komunikaty bez ponownego łączenia.", 15f))
        root.addView(info("WAŻNE: połączenie i ciche odtwarzanie pozostają włączone nawet przy wyciszonym mikrofonie. Zużywa to energię. Zakończ sesję, gdy nie potrzebujesz interkomu, a następnie zatrzymaj Cast w Google Home.", 14f))
        root.addView(info("To nie jest zwykłe odtwarzanie WAV. Google Home może przesyłać dźwięk z wyjścia multimedialnego systemu innym protokołem. Ten tryb jest eksperymentalny i wymaga testu na Nest.", 13f))
        root.addView(info("Ważne: przed rozpoczęciem transmisji usłyszysz swój mikrofon także w głośniku telefonu. Po rozpoczęciu przesyłania Google Home powinien skierować dźwięk na wybrany Nest. Jeśli telefon zacznie piszczeć, natychmiast zatrzymaj mikrofon.", 13f, Color.rgb(135, 57, 0)))

        val scroller = ScrollView(this).apply {
            addView(root)
            isFillViewport = true
        }
        setContentView(scroller)
        handleTileAction(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleTileAction(intent)
    }

    private fun handleTileAction(entry: Intent?) {
        if (entry?.getBooleanExtra(EXTRA_TOGGLE_FROM_TILE, false) != true) return
        entry.removeExtra(EXTRA_TOGGLE_FROM_TILE)
        if (LiveMicService.isRunning) toggleMicrophone()
        else startMicrophone(openHome = false)
    }

    private fun toggleMicrophone() {
        startService(Intent(this, LiveMicService::class.java).setAction(LiveMicService.ACTION_TOGGLE_MIC))
    }

    private fun stopMicrophone() {
        startService(Intent(this, LiveMicService::class.java).setAction(LiveMicService.ACTION_STOP))
        status.text = "Zamykanie sesji…"
    }

    private fun startMicrophone(openHome: Boolean) {
        openHomeAfterPermission = openHome
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startApproved()
        } else {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 12)
        }
    }

    private fun startApproved() {
        begin()
        if (openHomeAfterPermission) {
            uiHandler.postDelayed({ openGoogleHome() }, 500L)
        }
        openHomeAfterPermission = false
    }

    private fun openGoogleHome() {
        val home = packageManager.getLaunchIntentForPackage("com.google.android.apps.chromecast.app")
        if (home != null) startActivity(home)
        else Toast.makeText(this, "Otwórz Google Home ręcznie", Toast.LENGTH_LONG).show()
    }

    override fun onResume() {
        super.onResume()
        uiHandler.removeCallbacks(refreshTask)
        uiHandler.post(refreshTask)
    }

    override fun onPause() {
        uiHandler.removeCallbacks(refreshTask)
        super.onPause()
    }

    private fun playTestTone() {
        Toast.makeText(this, "Odtwarzam krótki cichy ton (MEDIA)", Toast.LENGTH_SHORT).show()
        Thread({
            var track: AudioTrack? = null
            try {
                val rate = 48000
                val count = rate / 2
                val pcm = ByteArray(count * 2)
                for (i in 0 until count) {
                    val sample = (sin(2.0 * PI * 660.0 * i / rate) * 2800.0).toInt().toShort().toInt()
                    pcm[i * 2] = (sample and 0xFF).toByte()
                    pcm[i * 2 + 1] = ((sample shr 8) and 0xFF).toByte()
                }
                val format = AudioFormat.ENCODING_PCM_16BIT
                val minBuffer = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, format)
                check(minBuffer > 0) { "Wyjście MEDIA jest niedostępne" }
                val attributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_ALL)
                    .build()
                track = AudioTrack.Builder()
                    .setAudioAttributes(attributes)
                    .setAudioFormat(AudioFormat.Builder()
                        .setSampleRate(rate)
                        .setEncoding(format)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(maxOf(minBuffer, pcm.size))
                    .build()
                check(track.state == AudioTrack.STATE_INITIALIZED) { "Nie udało się otworzyć AudioTrack" }
                val n = track.write(pcm, 0, pcm.size)
                check(n == pcm.size) { "Zapis tonu niepełny: $n" }
                track.play()
                Thread.sleep(800L)
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Błąd testu dźwięku: ${e.message}", Toast.LENGTH_LONG).show()
                }
            } finally {
                try { track?.stop() } catch (_: Exception) {}
                try { track?.release() } catch (_: Exception) {}
            }
        }, "MicCastAudioProbe").start()
    }

    private fun begin() {
        try {
            startForegroundService(Intent(this, LiveMicService::class.java).setAction(LiveMicService.ACTION_START))
            status.text = "Włączanie mikrofonu…"
        } catch (e: Exception) {
            status.text = "Błąd uruchamiania: " + e.message
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 12 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            startApproved()
        } else if (requestCode == 12) {
            openHomeAfterPermission = false
            status.text = "Bez dostępu do mikrofonu nie można nadawać."
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()
}
