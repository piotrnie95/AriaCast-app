package pl.miccast.live

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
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
    private lateinit var status: TextView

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
        status = info("", 16f)
        root.addView(status)

        action("1. Włącz mikrofon") {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                begin()
            } else {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 12)
            }
        }
        action("2. Otwórz Google Home") {
            val home = packageManager.getLaunchIntentForPackage("com.google.android.apps.chromecast.app")
            if (home != null) {
                startActivity(home)
            } else {
                Toast.makeText(this, "Otwórz aplikację Google Home ręcznie", Toast.LENGTH_LONG).show()
            }
        }
        action("Zatrzymaj mikrofon") {
            startService(Intent(this, LiveMicService::class.java).setAction(LiveMicService.ACTION_STOP))
            status.text = "Mikrofon zatrzymany"
        }

        root.addView(info("W Google Home: wybierz Kitchen/Bathroom → Przesyłaj dźwięk → Przesyłaj audio. Potem mów do Pixela. Najlepiej testuj z dala od głośnika, aby uniknąć sprzężenia.", 15f))
        root.addView(info("To nie jest zwykłe odtwarzanie WAV. Google Home może przesyłać dźwięk z wyjścia multimedialnego systemu innym protokołem. Ten tryb jest eksperymentalny i wymaga testu na Nest.", 13f))
        root.addView(info("Ważne: przed rozpoczęciem transmisji usłyszysz swój mikrofon także w głośniku telefonu. Po rozpoczęciu przesyłania Google Home powinien skierować dźwięk na wybrany Nest. Jeśli telefon zacznie piszczeć, natychmiast zatrzymaj mikrofon.", 13f, Color.rgb(135, 57, 0)))

        val scroller = ScrollView(this).apply {
            addView(root)
            isFillViewport = true
        }
        setContentView(scroller)
    }

    private fun begin() {
        try {
            startForegroundService(Intent(this, LiveMicService::class.java).setAction(LiveMicService.ACTION_START))
            status.text = "Włączanie mikrofonu…"
        } catch (e: Exception) {
            status.text = "Błąd uruchamiania: " + e.message
        }
    }

    override fun onResume() {
        super.onResume()
        if (::status.isInitialized) {
            status.text = if (LiveMicService.isRunning) "Mikrofon aktywny" else "Mikrofon wyłączony"
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 12 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            begin()
        } else if (requestCode == 12) {
            status.text = "Bez dostępu do mikrofonu nie można nadawać."
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()
}
