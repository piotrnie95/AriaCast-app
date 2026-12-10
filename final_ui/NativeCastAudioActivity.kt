package com.aria.ariacast.cast

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaRecorder
import android.os.Bundle
import android.os.SystemClock
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.Chronometer
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.util.Log
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.max

/**
 * MicCast: one-tap direct Opus sender for Google Cast speakers and groups.
 * The user explicitly starts/stops a cast session. Nothing is kept connected.
 * Sends Opus over encrypted Cast RTP, plus RTCP sender reports.
 * This release keeps the field-tested Opus sender intact; retransmissions are not implemented.
 */
class NativeCastAudioActivity : Activity() {
    private val active = AtomicBoolean(false)
    private var worker: Thread? = null
    private lateinit var report: TextView
    private lateinit var start: Button
    private lateinit var stop: Button
    private lateinit var voiceBars: MicCastVoiceBars
    private lateinit var clock: Chronometer
    private var host: String = ""
    private var castPort: Int = 8009
    private var speakerName: String = ""
    @Volatile private var stopRequested: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        host = intent.getStringExtra("cast_host") ?: ""
        castPort = intent.getIntExtra("cast_port", 8009).takeIf { it > 0 } ?: 8009
        speakerName = intent.getStringExtra("cast_name") ?: host
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val p = (24 * resources.displayMetrics.density).toInt()
            setPadding(p, p, p, p)
        }
        val header = TextView(this).apply {
            text = "MicCast"
            textSize = 23f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 28)
        }
        root.addView(header)
        root.addView(TextView(this).apply {
            text = speakerName
            textSize = 29f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 18)
        })
        report = TextView(this).apply {
            text = "Łączenie…"
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 24)
        }
        root.addView(report, LinearLayout.LayoutParams(-1, -2))
        voiceBars = MicCastVoiceBars(this)
        root.addView(
            voiceBars,
            LinearLayout.LayoutParams(-1, (90 * resources.displayMetrics.density).toInt())
        )
        clock = Chronometer(this).apply {
            textSize = 23f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, (22 * resources.displayMetrics.density).toInt())
            base = SystemClock.elapsedRealtime()
        }
        root.addView(clock, LinearLayout.LayoutParams(-1, -2))
        stop = Button(this).apply {
            text = "STOP — rozłącz"
            textSize = 22f
            isAllCaps = false
            isEnabled = false
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(174, 45, 50))
            setTextColor(Color.WHITE)
            setOnClickListener {
                stopRequested = true
                active.set(false)
                isEnabled = false
                voiceBars.setActive(false)
                clock.stop()
                show("Rozłączanie…")
            }
        }
        root.addView(stop, LinearLayout.LayoutParams(-1, (88 * resources.displayMetrics.density).toInt()))
        start = Button(this).apply {
            text = "Spróbuj ponownie"
            isAllCaps = false
            visibility = View.GONE
            setOnClickListener {
                if (host.isBlank()) show("Nieznany adres urządzenia.")
                else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) start()
                else requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 909)
            }
        }
        root.addView(start, LinearLayout.LayoutParams(-1, (60 * resources.displayMetrics.density).toInt()))
        root.addView(TextView(this).apply {
            text = "Mów do telefonu. Zakończenie zwalnia głośnik i mikrofon."
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 0)
        })
        val wrapper = ScrollView(this).apply {
            addView(root)
            isFillViewport = true
        }
        setContentView(wrapper)
        // One tap on an item in the device list initiates the connection.
        window.decorView.post {
            if (host.isBlank()) {
                show("Nieznany adres urządzenia.")
                start.visibility = View.VISIBLE
            } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                start()
            } else {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 909)
            }
        }
    }

    private fun show(message: String) {
        runOnUiThread {
            if (!isFinishing && !isDestroyed && ::report.isInitialized) report.text = message
        }
    }

    private fun start() {
        if (!active.compareAndSet(false, true)) return
        stopRequested = false
        start.visibility = View.GONE
        start.isEnabled = false
        stop.isEnabled = true
        voiceBars.setActive(false)
        clock.stop()
        clock.base = SystemClock.elapsedRealtime()
        show("Łączenie…")
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        worker = Thread({ stream() }, "MicCastNativeOpus").apply { start() }
    }

    private fun stream() {
        var client: CastClient?=null
        var mic: AudioRecord?=null
        var encoder: MediaCodec?=null
        var udp: DatagramSocket?=null
        var frames=0L
        var sendReports=0L
        var ssrc=0
        var seq=SecureRandom().nextInt(65536)
        var rtpPackets=0L
        var octets=0L
        var lastRtp=0
        var frameId=0
        try {
            show("Łączenie TLS $host:$castPort...")
            val codecFormat=MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS,48000,2).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, 64000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 8192)
            }
            val codecName=MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(codecFormat)
                ?: throw IllegalStateException("Pixel nie udostępnia kodera Opus przez MediaCodec")
            val enc=MediaCodec.createByCodecName(codecName)
            encoder=enc
            enc.configure(codecFormat,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE)
            enc.start()
            show("Koder Opus: $codecName. Negocjuję Cast Streaming...")
            client=CastClient(host,castPort)
            client.connect()
            val agreement=client.startRealAudioStream()
            if (!active.get()) return
            ssrc=agreement.senderSsrc
            val sock=DatagramSocket().apply { soTimeout=20 }
            udp=sock
            val peer=InetAddress.getByName(host)
            val targetPort=agreement.udpPort
            show("ANSWER OK, UDP:$targetPort. Otwieram mikrofon...")
            val min=AudioRecord.getMinBufferSize(48000, AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)
            require(min>0) { "AudioRecord nie obsługuje 48 kHz" }
            val recorder=AudioRecord(MediaRecorder.AudioSource.MIC,48000,AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,max(min,1920*2))
            mic=recorder
            check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Nie udało się otworzyć mikrofonu" }
            recorder.startRecording()
            check(recorder.recordingState==AudioRecord.RECORDSTATE_RECORDING) { "Mikrofon nie rozpoczął nagrywania" }
            runOnUiThread {
                if (active.get() && !isFinishing && !isDestroyed) {
                    voiceBars.setActive(true)
                    clock.base = SystemClock.elapsedRealtime()
                    clock.start()
                    report.text = "● NADAJESZ"
                }
            }

            val mono=ByteArray(1920)   // 20ms mono at 48k
            val stereo=ByteArray(3840) // 20ms stereo
            val info=MediaCodec.BufferInfo()
            var inputCount=0L
            var lastSrAt=0L
            var lastMeterAt=0L

            fun reportSender(now: Long) {
                val seconds=(System.currentTimeMillis()/1000L)+2208988800L
                val fraction=((System.currentTimeMillis()%1000L)*4294967296L/1000L)
                val packet=ByteBuffer.allocate(28).order(ByteOrder.BIG_ENDIAN)
                    .put(0x80.toByte()).put(200.toByte()).putShort(6.toShort())
                    .putInt(ssrc).putInt(seconds.toInt()).putInt(fraction.toInt())
                    .putInt(lastRtp).putInt(rtpPackets.toInt()).putInt(octets.toInt())
                    .array()
                sock.send(DatagramPacket(packet,packet.size,peer,targetPort))
                sendReports++
                lastSrAt=now
            }
            fun sendOpus(encoded: ByteArray, presentationUs: Long) {
                val nonce=agreement.ivMask.copyOf()
                val fid=frameId
                for(i in 0..3) nonce[8+i]=(nonce[8+i].toInt() xor ((fid ushr (24-8*i)) and 255)).toByte()
                val cipher=Cipher.getInstance("AES/CTR/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE,SecretKeySpec(agreement.key,"AES"),IvParameterSpec(nonce))
                val encrypted=cipher.doFinal(encoded)
                val timestamp=((presentationUs*48L)/1000L).toInt()
                val packet=ByteBuffer.allocate(19+encrypted.size).order(ByteOrder.BIG_ENDIAN)
                    .put(0x80.toByte()).put(0xff.toByte())
                    .putShort((seq and 65535).toShort())
                    .putInt(timestamp).putInt(ssrc)
                    .put((if (frameId==0) 0xC0 else 0x40).toByte())
                    .put((frameId and 255).toByte())
                    .putShort(0.toShort()).putShort(0.toShort())
                    .put((if (frameId==0) frameId else frameId-1).toByte())
                    .put(encrypted).array()
                sock.send(DatagramPacket(packet,packet.size,peer,targetPort))
                seq=(seq+1) and 65535
                frames++;rtpPackets++;octets+=encrypted.size
                lastRtp=timestamp
                frameId++
            }
            fun drain() {
                while(active.get()) {
                    val out=enc.dequeueOutputBuffer(info,0L)
                    if(out==MediaCodec.INFO_TRY_AGAIN_LATER) break
                    if(out==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) continue
                    if(out<0) break
                    val buffer=enc.getOutputBuffer(out)
                    if(buffer!=null && info.size>0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset+info.size)
                        val bytes=ByteArray(info.size)
                        buffer.get(bytes)
                        sendOpus(bytes,info.presentationTimeUs)
                    }
                    enc.releaseOutputBuffer(out,false)
                }
            }

            val started=SystemClock.elapsedRealtime()
            while(active.get()) {
                val n=recorder.read(mono,0,mono.size,AudioRecord.READ_BLOCKING)
                if(n!=mono.size) throw IllegalStateException("Niepełna ramka mikrofonu $n/${mono.size}")
                // Measure only ~60 samples per 20 ms frame for a cheap, responsive
                // indicator. This never touches the samples sent to the Opus encoder.
                val meterNow = SystemClock.elapsedRealtime()
                if (meterNow - lastMeterAt >= 70L) {
                    var sumSquares = 0.0
                    var count = 0
                    for (i in 0 until 960 step 16) {
                        val sample = ((mono[2 * i + 1].toInt() shl 8) or
                            (mono[2 * i].toInt() and 0xff)).toShort().toInt()
                        val scaled = sample / 32768.0
                        sumSquares += scaled * scaled
                        count++
                    }
                    val rms = kotlin.math.sqrt(sumSquares / count)
                    val db = 20.0 * kotlin.math.log10(rms.coerceAtLeast(0.000001))
                    val level = ((db + 48.0) / 40.0).toFloat().coerceIn(0f, 1f)
                    runOnUiThread {
                        if (active.get() && !isFinishing && !isDestroyed) {
                            voiceBars.setLevel(level)
                        }
                    }
                    lastMeterAt = meterNow
                }
                for(i in 0 until 960) {
                    val low=mono[2*i];val high=mono[2*i+1]
                    stereo[4*i]=low;stereo[4*i+1]=high
                    stereo[4*i+2]=low;stereo[4*i+3]=high
                }
                val input=enc.dequeueInputBuffer(100_000L)
                if(input>=0) {
                    val dst=enc.getInputBuffer(input) ?: throw IllegalStateException("Brak inputBuffer")
                    dst.clear()
                    dst.put(stereo)
                    enc.queueInputBuffer(input,0,stereo.size,inputCount*20_000L,0)
                    inputCount++
                }
                drain()
                val now=SystemClock.elapsedRealtime()
                if(frames>0 && now-lastSrAt>=500) reportSender(now)
            }
        } catch(e: Exception) {
            Log.e("MicCastNative", "Cast Streaming audio failed", e)
            if (!stopRequested) show("Nie udało się połączyć: " + (e.message ?: e.javaClass.simpleName))
        } finally {
            active.set(false)
            try { mic?.stop() } catch (_:Exception) {}
            try { mic?.release() } catch (_:Exception) {}
            try { encoder?.stop() } catch (_:Exception) {}
            try { encoder?.release() } catch (_:Exception) {}
            try { udp?.close() } catch (_:Exception) {}
            try { client?.stop() } catch (_:Exception) {}
            try { client?.close() } catch (_:Exception) {}
            runOnUiThread {
                voiceBars.setActive(false)
                clock.stop()
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                start.isEnabled = true
                stop.isEnabled = false
                if (stopRequested) {
                    finish()
                } else {
                    start.visibility = View.VISIBLE
                }
            }
        }
    }

    override fun onStop() {
        // Never keep recording or hold a Cast session when the user leaves this screen.
        stopRequested = true
        active.set(false)
        if (::voiceBars.isInitialized) voiceBars.setActive(false)
        if (::clock.isInitialized) clock.stop()
        super.onStop()
    }

    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if (code == 909 && results.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            start()
        } else if (code == 909) {
            show("Do nadawania potrzebne jest uprawnienie do mikrofonu.")
            start.visibility = View.VISIBLE
        }
    }
}
