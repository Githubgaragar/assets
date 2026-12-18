package es.grabadora.llamadas

import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class RecordingActivity : AppCompatActivity() {

    private var id = 0L
    private var rec: Recording? = null
    private var player: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var seek: SeekBar
    private lateinit var time: TextView
    private lateinit var playBtn: Button
    private val listener: () -> Unit = { bind() }

    private val ticker = object : Runnable {
        override fun run() {
            player?.let {
                seek.progress = it.currentPosition
                time.text = Format.duration(it.currentPosition.toLong())
            }
            handler.postDelayed(this, 300)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_recording)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        id = intent.getLongExtra(EXTRA_ID, 0)
        seek = findViewById(R.id.seek)
        time = findViewById(R.id.time)
        playBtn = findViewById(R.id.btn_play)

        playBtn.setOnClickListener { togglePlay() }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) player?.seekTo(p) }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        findViewById<Button>(R.id.btn_transcribe).setOnClickListener {
            if (!ModelDownloader.isReady(this)) {
                Toast.makeText(this, "Primero descarga el modelo de español en Configuración inicial.", Toast.LENGTH_LONG).show()
                startActivity(Intent(this, SetupActivity::class.java))
            } else Transcriber.enqueue(this, id)
        }
        findViewById<Button>(R.id.btn_share_audio).setOnClickListener {
            val r = rec ?: return@setOnClickListener
            share(Intent(Intent.ACTION_SEND).setType("audio/x-wav").putExtra(Intent.EXTRA_STREAM, Uri.parse(r.audioUri)))
        }
        findViewById<Button>(R.id.btn_share_text).setOnClickListener {
            val r = rec ?: return@setOnClickListener
            val t = r.transcript ?: return@setOnClickListener
            share(Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "Llamada con ${r.displayName} · ${Format.date(r.startedAt)}")
                .putExtra(Intent.EXTRA_TEXT, t))
        }
        findViewById<Button>(R.id.btn_delete).setOnClickListener { confirmDelete() }
        findViewById<Button>(R.id.btn_mic).setOnClickListener { startActivity(Intent(this, MicCheckActivity::class.java)) }
    }

    override fun onStart() {
        super.onStart()
        RecordingsDb.addListener(listener)
        bind()
    }

    override fun onStop() {
        RecordingsDb.removeListener(listener)
        stopPlayer()
        super.onStop()
    }

    private fun bind() {
        val r = RecordingsDb.get(this).get(id) ?: run { finish(); return }
        rec = r
        findViewById<TextView>(R.id.title).text = r.displayName
        findViewById<TextView>(R.id.info).text = buildString {
            append("${Format.kind(r)}\n${Format.date(r.startedAt)} · ${Format.duration(r.durationMs)}")
            if (r.number != null && r.name != null) append("\n${r.number}")
            append("\nArchivo: Recordings/${Storage.FOLDER}/${r.fileName}")
            if (r.silent) append("\n⚠ La grabación no tiene sonido: Android ha bloqueado el audio.")
            r.diag?.let { append("\nDiagnóstico: $it") }
        }
        findViewById<Button>(R.id.btn_mic).visibility = if (r.silent) android.view.View.VISIBLE else android.view.View.GONE
        findViewById<TextView>(R.id.transcript_status).text = when (r.transcriptStatus) {
            TranscriptStatus.DONE -> "Guardada también en Documents/${Storage.FOLDER}"
            TranscriptStatus.RUNNING -> "Transcribiendo… (puede tardar unos minutos)"
            TranscriptStatus.PENDING -> "En cola…"
            TranscriptStatus.ERROR -> "Error al transcribir. Inténtalo de nuevo."
            else -> "Esta grabación aún no se ha transcrito."
        }
        val busy = r.transcriptStatus == TranscriptStatus.RUNNING || r.transcriptStatus == TranscriptStatus.PENDING
        findViewById<Button>(R.id.btn_transcribe).apply {
            isEnabled = !busy
            text = if (r.transcriptStatus == TranscriptStatus.DONE) "Volver a transcribir" else "Transcribir"
        }
        findViewById<Button>(R.id.btn_share_text).isEnabled = r.transcript != null
        findViewById<TextView>(R.id.transcript).text = r.transcript?.ifBlank { "(No se ha reconocido ninguna voz)" } ?: ""
    }

    private fun togglePlay() {
        val p = player
        if (p != null) {
            if (p.isPlaying) { p.pause(); playBtn.text = "▶ Reproducir" } else { p.start(); playBtn.text = "❚❚ Pausa" }
            return
        }
        val r = rec ?: return
        try {
            val mp = MediaPlayer()
            mp.setDataSource(this, Uri.parse(r.audioUri))
            mp.prepare()
            mp.setOnCompletionListener { stopPlayer() }
            seek.max = mp.duration
            mp.start()
            player = mp
            playBtn.text = "❚❚ Pausa"
            handler.post(ticker)
        } catch (e: Exception) {
            Toast.makeText(this, "No se puede reproducir: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun stopPlayer() {
        handler.removeCallbacks(ticker)
        player?.release()
        player = null
        playBtn.text = "▶ Reproducir"
        seek.progress = 0
    }

    private fun share(i: Intent) {
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(i, "Compartir"))
    }

    private fun confirmDelete() {
        val r = rec ?: return
        AlertDialog.Builder(this)
            .setMessage("¿Eliminar esta grabación y su transcripción del teléfono?")
            .setPositiveButton("Eliminar") { _, _ ->
                stopPlayer()
                Storage.delete(this, r.audioUri)
                Storage.delete(this, r.transcriptUri)
                RecordingsDb.get(this).delete(r.id)
                finish()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    companion object {
        const val EXTRA_ID = "id"
    }
}
