package es.grabadora.llamadas

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs

/**
 * Graba audio mono a 16 kHz en un archivo WAV (el formato que necesita el transcriptor).
 *
 * Si la fuente de audio elegida solo devuelve silencio (Android la está bloqueando),
 * prueba automáticamente las siguientes fuentes sin cortar la grabación.
 */
class WavRecorder(preferredSource: Int, private val gain: Int) {

    private val candidates = (listOf(preferredSource) + AUTO_ORDER).distinct()
    private val bufSize = maxOf(
        AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT),
        SAMPLE_RATE // ~0,5 s
    )
    private var record: AudioRecord? = null
    private var idx = -1
    private var switching = true
    private var thread: Thread? = null
    @Volatile private var running = false
    private var startedAt = 0L

    /** Pico de volumen (sin amplificar) de toda la grabación. */
    @Volatile var maxAmplitude = 0
        private set
    /** Fuente que está grabando ahora mismo. */
    @Volatile var currentSource = preferredSource
        private set
    /** Primera fuente que ha dado sonido real (null = todo silencio). */
    @Volatile var workingSource: Int? = null
        private set
    /** Fuentes que se han probado, en orden. */
    val triedSources = ArrayList<Int>()

    fun start(out: File): Boolean {
        if (!openNext()) return false
        running = true
        startedAt = SystemClock.elapsedRealtime()
        thread = Thread({ loop(out) }, "grabacion").apply { start() }
        return true
    }

    @SuppressLint("MissingPermission")
    private fun openNext(): Boolean {
        record?.let { r ->
            try { r.stop() } catch (_: Exception) {}
            r.release()
        }
        record = null
        while (++idx < candidates.size) {
            val src = candidates[idx]
            try {
                val r = AudioRecord(src, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize)
                if (r.state == AudioRecord.STATE_INITIALIZED) {
                    r.startRecording()
                    if (r.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        record = r
                        currentSource = src
                        synchronized(triedSources) { triedSources.add(src) }
                        return true
                    }
                }
                r.release()
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo abrir la fuente de audio $src", e)
            }
        }
        return false
    }

    private fun loop(out: File) {
        val buf = ByteArray(bufSize)
        var dataLen = 0L
        var silentBytes = 0L
        RandomAccessFile(out, "rw").use { f ->
            f.setLength(0)
            f.write(ByteArray(44)) // cabecera provisional
            while (running) {
                val r = record ?: break
                val n = r.read(buf, 0, buf.size)
                if (n <= 0) {
                    if (n < 0) Thread.sleep(20)
                    continue
                }
                val peak = process(buf, n)
                f.write(buf, 0, n)
                dataLen += n
                if (workingSource == null && peak > SOUND_PEAK) workingSource = currentSource
                if (workingSource == null && switching) {
                    silentBytes += n
                    if (silentBytes >= SAMPLE_RATE * 2L * SILENCE_SWITCH_SECONDS) {
                        silentBytes = 0
                        Log.i(TAG, "Fuente $currentSource en silencio; probando la siguiente")
                        if (!openNext()) {
                            // Ninguna fuente da sonido: volvemos a la preferida y dejamos de cambiar.
                            switching = false
                            idx = -1
                            if (!openNext()) break
                        }
                    }
                }
            }
            f.seek(0)
            f.write(wavHeader(dataLen))
        }
    }

    /** Aplica la ganancia y devuelve el pico (antes de amplificar) de este trozo. */
    private fun process(buf: ByteArray, n: Int): Int {
        var i = 0
        var peak = 0
        while (i + 1 < n) {
            var s = (buf[i].toInt() and 0xFF) or (buf[i + 1].toInt() shl 8)
            val a = abs(s)
            if (a > peak) peak = a
            if (gain > 1) {
                s = (s * gain).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                buf[i] = (s and 0xFF).toByte()
                buf[i + 1] = ((s shr 8) and 0xFF).toByte()
            }
            i += 2
        }
        if (peak > maxAmplitude) maxAmplitude = peak
        return peak
    }

    /** Detiene la grabación y devuelve su duración en milisegundos. */
    fun stop(): Long {
        running = false
        thread?.join(3000)
        record?.let { r ->
            try { r.stop() } catch (_: Exception) {}
            r.release()
        }
        record = null
        return SystemClock.elapsedRealtime() - startedAt
    }

    companion object {
        const val SAMPLE_RATE = 16000
        private const val TAG = "WavRecorder"
        private const val SOUND_PEAK = 2
        private const val SILENCE_SWITCH_SECONDS = 3

        val AUTO_ORDER = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.UNPROCESSED,
            MediaRecorder.AudioSource.CAMCORDER,
            MediaRecorder.AudioSource.DEFAULT,
            MediaRecorder.AudioSource.VOICE_CALL,
        )

        fun sourceName(src: Int?): String = when (src) {
            null -> "ninguna"
            MediaRecorder.AudioSource.VOICE_RECOGNITION -> "Reconocimiento de voz"
            MediaRecorder.AudioSource.MIC -> "Micrófono"
            MediaRecorder.AudioSource.VOICE_COMMUNICATION -> "Comunicación de voz"
            MediaRecorder.AudioSource.UNPROCESSED -> "Sin procesar"
            MediaRecorder.AudioSource.CAMCORDER -> "Videocámara"
            MediaRecorder.AudioSource.DEFAULT -> "Predeterminada"
            MediaRecorder.AudioSource.VOICE_CALL -> "Línea de llamada"
            else -> "Fuente $src"
        }

        fun wavHeader(dataLen: Long, sampleRate: Int = SAMPLE_RATE): ByteArray {
            val channels = 1
            val bits = 16
            val byteRate = sampleRate * channels * bits / 8
            val h = ByteArray(44)
            fun putInt(off: Int, v: Long) { for (k in 0 until 4) h[off + k] = ((v shr (8 * k)) and 0xFF).toByte() }
            fun putShort(off: Int, v: Int) { h[off] = (v and 0xFF).toByte(); h[off + 1] = ((v shr 8) and 0xFF).toByte() }
            "RIFF".toByteArray().copyInto(h, 0)
            putInt(4, 36 + dataLen)
            "WAVE".toByteArray().copyInto(h, 8)
            "fmt ".toByteArray().copyInto(h, 12)
            putInt(16, 16)
            putShort(20, 1)
            putShort(22, channels)
            putInt(24, sampleRate.toLong())
            putInt(28, byteRate.toLong())
            putShort(32, channels * bits / 8)
            putShort(34, bits)
            "data".toByteArray().copyInto(h, 36)
            putInt(40, dataLen)
            return h
        }
    }
}
