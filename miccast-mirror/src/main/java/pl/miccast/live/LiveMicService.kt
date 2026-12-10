package pl.miccast.live

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.util.Log
import kotlin.math.max

/**
 * Experimental mic-to-media-output bridge. It does NOT send mic audio over the
 * regular Google Cast WAV receiver. Users enable Google Home's "Cast audio"
 * separately, allowing Google Play Services to mirror the MEDIA output.
 *
 * Google Home capture support / practical latency are not guaranteed.
 */
class LiveMicService : Service() {
    companion object {
        const val ACTION_START = "pl.miccast.live.START"
        const val ACTION_STOP = "pl.miccast.live.STOP"
        private const val CHANNEL_ID = "miccast.live.microphone"
        private const val NOTIFICATION_ID = 207
        private const val SR = 48000
        private const val FRAME_BYTES = 1920 // 20ms, 48kHz x mono x 16-bit
        @Volatile var isRunning: Boolean = false
            private set
    }

    @Volatile private var enabled = false
    private var worker: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "MicCast Live", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (enabled) return START_STICKY
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            val openIntent = PendingIntent.getActivity(
                this, 0, Intent(this, LiveActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val stopIntent = PendingIntent.getService(
                this, 1, Intent(this, LiveMicService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notification = Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("MicCast Live: mikrofon aktywny")
                .setContentText("Google Home → Przesyłaj dźwięk")
                .setContentIntent(openIntent)
                .setOngoing(true)
                .addAction(Notification.Action.Builder(
                    android.R.drawable.ic_media_pause, "Zatrzymaj", stopIntent
                ).build())
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            enabled = true
            worker = Thread({ relay() }, "MicCastLiveAudio").apply { start() }
            return START_STICKY
        } catch (e: Exception) {
            Log.e("MicCastLive", "Cannot start microphone foreground service", e)
            stopSelf()
            return START_NOT_STICKY
        }
    }

    private fun relay() {
        var recorder: AudioRecord? = null
        var player: AudioTrack? = null
        try {
            val format = AudioFormat.ENCODING_PCM_16BIT
            val recordMin = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO, format)
            val playMin = AudioTrack.getMinBufferSize(SR, AudioFormat.CHANNEL_OUT_MONO, format)
            require(recordMin > 0 && playMin > 0) { "Unsupported PCM format" }

            recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SR, AudioFormat.CHANNEL_IN_MONO, format, max(recordMin, FRAME_BYTES * 2)
            )
            check(recorder.state == AudioRecord.STATE_INITIALIZED) { "AudioRecord init failed" }

            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_ALL)
                .build()
            player = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(AudioFormat.Builder()
                    .setEncoding(format)
                    .setSampleRate(SR)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build())
                .setBufferSizeInBytes(max(playMin, FRAME_BYTES * 2))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            check(player.state == AudioTrack.STATE_INITIALIZED) { "AudioTrack init failed" }

            player.play()
            recorder.startRecording()
            isRunning = true
            val packet = ByteArray(FRAME_BYTES)
            while (enabled) {
                val n = recorder.read(packet, 0, packet.size, AudioRecord.READ_BLOCKING)
                if (n <= 0) {
                    if (enabled) Log.w("MicCastLive", "AudioRecord read returned " + n)
                    break
                }
                var offset = 0
                while (offset < n && enabled) {
                    val count = player.write(packet, offset, n - offset, AudioTrack.WRITE_BLOCKING)
                    if (count <= 0) break
                    offset += count
                }
            }
        } catch (e: Exception) {
            Log.e("MicCastLive", "Audio bridge stopped", e)
        } finally {
            isRunning = false
            enabled = false
            try { recorder?.stop() } catch (_: Exception) {}
            try { recorder?.release() } catch (_: Exception) {}
            try { player?.pause() } catch (_: Exception) {}
            try { player?.flush() } catch (_: Exception) {}
            try { player?.release() } catch (_: Exception) {}
            stopSelf()
        }
    }

    override fun onDestroy() {
        enabled = false
        isRunning = false
        worker?.interrupt()
        super.onDestroy()
    }
}
