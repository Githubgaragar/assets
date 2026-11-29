package es.grabadora.llamadas

import android.content.Context
import android.net.Uri
import android.util.Log
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.util.concurrent.Executors

/**
 * Transcribe las grabaciones en el propio teléfono con Vosk (sin enviar nada a internet).
 * Las tareas se ejecutan de una en una en segundo plano.
 */
object Transcriber {
    private const val TAG = "Transcriber"
    private val executor = Executors.newSingleThreadExecutor()
    @Volatile private var model: Model? = null

    fun enqueue(c: Context, id: Long) {
        val app = c.applicationContext
        val db = RecordingsDb.get(app)
        db.setTranscriptStatus(id, TranscriptStatus.PENDING)
        executor.execute { run(app, id) }
    }

    private fun run(c: Context, id: Long) {
        val db = RecordingsDb.get(c)
        val rec = db.get(id) ?: return
        if (!ModelDownloader.isReady(c)) {
            db.setTranscriptStatus(id, TranscriptStatus.NONE)
            return
        }
        db.setTranscriptStatus(id, TranscriptStatus.RUNNING)
        try {
            val text = transcribe(c, Uri.parse(rec.audioUri))
            val body = buildString {
                appendLine("${rec.displayName} · ${Format.kind(rec)} · ${Format.date(rec.startedAt)} · ${Format.duration(rec.durationMs)}")
                appendLine()
                append(if (text.isBlank()) "(No se ha reconocido ninguna voz)" else text)
            }
            val txtName = rec.fileName.removeSuffix(".wav") + ".txt"
            Storage.delete(c, rec.transcriptUri)
            val uri = Storage.saveTranscript(c, txtName, body)
            db.setTranscript(id, text, uri?.toString())
        } catch (e: Throwable) {
            Log.e(TAG, "Error al transcribir", e)
            db.setTranscriptStatus(id, TranscriptStatus.ERROR)
        }
    }

    private fun loadModel(c: Context): Model {
        model?.let { return it }
        LibVosk.setLogLevel(LogLevel.WARNINGS)
        return Model(ModelDownloader.modelDir(c).absolutePath).also { model = it }
    }

    /** Devuelve el texto con una marca de tiempo [mm:ss] al principio de cada frase. */
    private fun transcribe(c: Context, uri: Uri): String {
        val recognizer = Recognizer(loadModel(c), WavRecorder.SAMPLE_RATE.toFloat())
        recognizer.setWords(true)
        val lines = ArrayList<String>()
        fun take(json: String) {
            val o = JSONObject(json)
            val text = o.optString("text").trim()
            if (text.isEmpty()) return
            val start = o.optJSONArray("result")?.optJSONObject(0)?.optDouble("start", 0.0) ?: 0.0
            val s = start.toInt()
            lines.add("[%02d:%02d] %s".format(s / 60, s % 60, text.replaceFirstChar { it.uppercase() }))
        }
        try {
            c.contentResolver.openInputStream(uri)!!.use { input ->
                skipFully(input, 44) // cabecera WAV
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (n > 0 && recognizer.acceptWaveForm(buf, n)) take(recognizer.result)
                }
            }
            take(recognizer.finalResult)
        } finally {
            recognizer.close()
        }
        return lines.joinToString("\n")
    }

    private fun skipFully(input: java.io.InputStream, n: Long) {
        var left = n
        while (left > 0) {
            val s = input.skip(left)
            if (s <= 0) { if (input.read() < 0) return; left-- } else left -= s
        }
    }
}
