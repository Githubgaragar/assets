package es.grabadora.llamadas

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.net.Uri
import android.os.Bundle
import android.provider.Settings as SystemSettings
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.abs

/**
 * Ayuda a encontrar qué está ocupando el micrófono (en Vivo, por ejemplo,
 * «Device Integration Service») y abre su pantalla para detenerlo.
 */
class MicCheckActivity : AppCompatActivity() {

    private data class Suspect(val label: String, val pkg: String, val reason: String, val priority: Int)

    private lateinit var result: TextView
    private lateinit var testBtn: Button
    private var suspects: List<Suspect> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_mic_check)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        result = findViewById(R.id.test_result)
        testBtn = findViewById(R.id.btn_test)
        testBtn.setOnClickListener { runTest() }

        val list = findViewById<ListView>(R.id.list)
        list.setOnItemClickListener { _, _, pos, _ ->
            startActivity(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + suspects[pos].pkg)))
        }
    }

    override fun onResume() {
        super.onResume()
        loadSuspects()
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    private fun loadSuspects() {
        val pm = packageManager
        val apps = try { pm.getInstalledApplications(PackageManager.GET_META_DATA) } catch (_: Exception) { emptyList() }
        val found = ArrayList<Suspect>()
        for (ai in apps) {
            if (ai.packageName == packageName) continue
            val label = try { pm.getApplicationLabel(ai).toString() } catch (_: Exception) { ai.packageName }
            val l = label.lowercase()
            val p = ai.packageName.lowercase()
            val system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val s = when {
                l.contains("device integration") || l.contains("integración de dispositivos") || l.contains("integracion de dispositivos") ->
                    Suspect(label, ai.packageName, "Es el que bloquea la grabación en tus llamadas", 0)
                l.contains("integration") || l.contains("integraci") || p.contains("integration") ->
                    Suspect(label, ai.packageName, "Servicio de integración", 1)
                l.contains("multipantalla") || l.contains("multi-screen") || l.contains("multiscreen") ||
                    p.contains("pcconnect") || p.contains("multiscreen") || p.contains("easyshare.pc") ->
                    Suspect(label, ai.packageName, "Conexión con el PC", 1)
                p == "com.catalinagroup.callrecorder" -> Suspect(label, ai.packageName, "Otra grabadora de llamadas (Cube ACR)", 2)
                p.startsWith("com.callapp") -> Suspect(label, ai.packageName, "CallApp: tiene su propia grabadora", 2)
                !system && (l.contains("call recorder") || l.contains("grabador") || p.contains("callrecorder")) ->
                    Suspect(label, ai.packageName, "Otra grabadora de llamadas", 2)
                else -> null
            }
            if (s != null) found.add(s)
        }
        suspects = found.sortedWith(compareBy({ it.priority }, { it.label.lowercase() }))
        val list = findViewById<ListView>(R.id.list)
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1,
            suspects.map { "${it.label}\n${it.reason} · toca para abrir" })
        findViewById<TextView>(R.id.empty).visibility = if (suspects.isEmpty()) View.VISIBLE else View.GONE
    }

    @SuppressLint("MissingPermission")
    private fun runTest() {
        testBtn.isEnabled = false
        result.text = "Probando… (unos 5 segundos, habla un poco)"
        Thread {
            val am = getSystemService(AudioManager::class.java)
            val othersBefore = try { am.activeRecordingConfigurations.size } catch (_: Exception) { -1 }
            val lines = ArrayList<String>()
            val sources = WavRecorder.AUTO_ORDER.filter { it != android.media.MediaRecorder.AudioSource.VOICE_CALL }
            for (src in sources) {
                lines.add("${WavRecorder.sourceName(src)}: ${testSource(src)}")
            }
            val text = buildString {
                if (othersBefore > 0) appendLine("⚠ Ahora mismo hay $othersBefore grabación(es) activa(s) de otras apps.\n")
                else if (othersBefore == 0) appendLine("Ninguna otra app está grabando ahora mismo.\n")
                lines.forEach { appendLine(it) }
                appendLine()
                append(
                    if (lines.any { it.contains("OK") })
                        "El micrófono funciona fuera de las llamadas. Si en las llamadas sale en silencio, detén el servicio de la lista de abajo y prueba otra llamada."
                    else
                        "El micrófono no da sonido ni siquiera ahora: otra app lo tiene ocupado todo el tiempo. Detén las apps de la lista de abajo."
                )
            }
            runOnUiThread {
                result.text = text
                testBtn.isEnabled = true
            }
        }.start()
    }

    @SuppressLint("MissingPermission")
    private fun testSource(src: Int): String {
        val rate = WavRecorder.SAMPLE_RATE
        val size = maxOf(AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), rate / 2)
        return try {
            val r = AudioRecord(src, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
            if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); return "no disponible" }
            r.startRecording()
            val buf = ShortArray(size / 2)
            var peak = 0
            val end = System.currentTimeMillis() + 800
            while (System.currentTimeMillis() < end) {
                val n = r.read(buf, 0, buf.size)
                for (i in 0 until maxOf(0, n)) { val a = abs(buf[i].toInt()); if (a > peak) peak = a }
            }
            val silenced = try {
                r.activeRecordingConfiguration?.isClientSilenced == true
            } catch (_: Exception) { false }
            r.stop()
            r.release()
            when {
                silenced -> "bloqueado por el sistema"
                peak > 2 -> "OK (nivel $peak)"
                else -> "silencio"
            }
        } catch (e: Exception) {
            "error (${e.javaClass.simpleName})"
        }
    }
}
