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
 * Graba audio mono a 16 kHz en un archivo WAV. Es el formato que necesita el
 * transcriptor, así que no hace falta convertir nada después.
 */
class WavRecorder(private val audioSource: Int, private val gain: Int) {

    private var record: AudioRecord? = null
    private var thread: Thread? = null
    @Volatile private var running = false
    private var startedAt = 0L
    @Volatile var maxAmplitude = 0
        private set
    var usedSource = audioSource
        private set

    @SuppressLint("MissingPermission")
    fun start(out: File): Boolean {
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val bufSize = maxOf(minBuf, SAMPLE_RATE) // ~0,5 s
        val sources = listOf(audioSource, MediaRecorder.AudioSource.MIC).distinct()
        for (src in sources) {
            try {
                val r = AudioRecord(src, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize)
                if (r.state == AudioRecord.STATE_INITIALIZED) {
                    r.startRecording()
                    if (r.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        record = r
                        usedSource = src
                        break
                    }
                }
                r.release()
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo abrir la fuente de audio $src", e)
            }
        }
        val r = record ?: return false
        running = true
        startedAt = SystemClock.elapsedRealtime()
        thread = Thread({ loop(r, out, bufSize) }, "grabacion").apply { start() }
        return true
    }

    private fun loop(r: AudioRecord, out: File, bufSize: Int) {
        val buf = ByteArray(bufSize)
        var dataLen = 0L
        RandomAccessFile(out, "rw").use { f ->
            f.setLength(0)
            f.write(ByteArray(44)) // cabecera provisional
            while (running) {
                val n = r.read(buf, 0, buf.size)
                if (n <= 0) continue
                applyGainAndMeasure(buf, n)
                f.write(buf, 0, n)
                dataLen += n
            }
            f.seek(0)
            f.write(wavHeader(dataLen))
        }
    }

    private fun applyGainAndMeasure(buf: ByteArray, n: Int) {
        var i = 0
        var peak = maxAmplitude
        while (i + 1 < n) {
            var s = (buf[i].toInt() and 0xFF) or (buf[i + 1].toInt() shl 8)
            if (gain > 1) {
                s = (s * gain).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                buf[i] = (s and 0xFF).toByte()
                buf[i + 1] = ((s shr 8) and 0xFF).toByte()
            }
            val a = abs(s)
            if (a > peak) peak = a
            i += 2
        }
        maxAmplitude = peak
    }

    /** Detiene la grabación y devuelve su duración en milisegundos. */
    fun stop(): Long {
        running = false
        try { record?.stop() } catch (_: Exception) {}
        thread?.join(3000)
        record?.release()
        record = null
        return SystemClock.elapsedRealtime() - startedAt
    }

    companion object {
        const val SAMPLE_RATE = 16000
        private const val TAG = "WavRecorder"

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
