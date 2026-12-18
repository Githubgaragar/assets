package es.grabadora.llamadas

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings as SystemSettings
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class SetupActivity : AppCompatActivity() {

    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (SetupState.missingPermissions(this).isNotEmpty()) {
            Toast.makeText(this, "Si no aparece la ventana, concede los permisos en «Información de la app» › Permisos.", Toast.LENGTH_LONG).show()
        }
        CallRecorderService.instance?.refresh()
        update()
    }

    private var downloading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setup)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        findViewById<Button>(R.id.btn_perm).setOnClickListener {
            val missing = SetupState.missingPermissions(this)
            if (missing.isEmpty()) update() else askPermissions.launch(missing.toTypedArray())
        }
        findViewById<Button>(R.id.btn_acc).setOnClickListener {
            startActivity(Intent(SystemSettings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(this, "Busca «Grabadora de llamadas» (puede estar en «Apps instaladas» o «Servicios descargados») y actívalo.", Toast.LENGTH_LONG).show()
        }
        findViewById<Button>(R.id.btn_appinfo).setOnClickListener {
            startActivity(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        findViewById<Button>(R.id.btn_bat).setOnClickListener { requestBattery() }
        findViewById<Button>(R.id.btn_model).setOnClickListener { downloadModel() }
        findViewById<Button>(R.id.btn_mic).setOnClickListener { startActivity(Intent(this, MicCheckActivity::class.java)) }
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    override fun onResume() {
        super.onResume()
        CallRecorderService.instance?.refresh()
        update()
    }

    @SuppressLint("BatteryLife")
    private fun requestBattery() {
        try {
            startActivity(Intent(SystemSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (_: Exception) {
            startActivity(Intent(SystemSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun status(id: Int, ok: Boolean, okText: String, badText: String) {
        val t = findViewById<TextView>(id)
        t.text = if (ok) "✓ $okText" else "✗ $badText"
        t.setTextColor(ContextCompat.getColor(this, if (ok) R.color.ok else R.color.bad))
    }

    private fun update() {
        val missing = SetupState.missingPermissions(this)
        status(R.id.perm_status, missing.isEmpty(), "Permisos concedidos",
            "Faltan: " + missing.joinToString(", ") { SetupState.permissionLabel(it) })
        status(R.id.acc_status, SetupState.accessibilityEnabled(this), "Servicio activado", "Servicio desactivado")
        status(R.id.bat_status, SetupState.batteryUnrestricted(this), "Batería sin restricciones", "Optimización de batería activa")
        if (!downloading) {
            val ready = ModelDownloader.isReady(this)
            status(R.id.model_status, ready, "Modelo de español instalado", "Modelo no descargado")
            findViewById<Button>(R.id.btn_model).text = if (ready) "Volver a descargar el modelo" else "Descargar modelo de español (${ModelDownloader.MODEL_SIZE_MB} MB)"
        }
    }

    private fun downloadModel() {
        if (downloading) return
        downloading = true
        val btn = findViewById<Button>(R.id.btn_model)
        val bar = findViewById<ProgressBar>(R.id.model_progress)
        val st = findViewById<TextView>(R.id.model_status)
        btn.isEnabled = false
        bar.visibility = View.VISIBLE
        st.text = "Descargando…"
        val app = applicationContext
        Thread {
            val result = runCatching {
                ModelDownloader.download(app) { p ->
                    Notifier.modelProgress(app, p)
                    runOnUiThread {
                        bar.isIndeterminate = p < 0
                        if (p >= 0) { bar.progress = p; st.text = if (p < 100) "Descargando… $p %" else "Descomprimiendo…" }
                    }
                }
            }
            Notifier.modelProgress(app, null)
            runOnUiThread {
                downloading = false
                btn.isEnabled = true
                bar.visibility = View.GONE
                result.exceptionOrNull()?.let {
                    Toast.makeText(this, "No se pudo descargar: ${it.message}", Toast.LENGTH_LONG).show()
                }
                if (!isDestroyed) update()
            }
        }.start()
    }
}
