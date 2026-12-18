package es.grabadora.llamadas

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import android.view.accessibility.AccessibilityNodeInfo
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.Executors

/**
 * Servicio de accesibilidad: Android solo deja grabar audio durante una llamada a
 * las apps que tienen un servicio de accesibilidad activo. Aquí se detecta:
 *  - Llamadas de teléfono: con el estado de la línea (TelephonyCallback).
 *  - Llamadas de WhatsApp: cuando el audio entra en "modo comunicación" con WhatsApp en pantalla.
 */
class CallRecorderService : AccessibilityService() {

    private class Active(
        val kind: String,
        val recorder: WavRecorder,
        val file: File,
        val startedAt: Long,
        val callRef: Long,
        val pkg: String?,
        val wakeLock: PowerManager.WakeLock,
        val overlayShown: Boolean,
        var name: String? = null,
    )

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var settings: Settings
    private lateinit var telephony: TelephonyManager
    private lateinit var audio: AudioManager

    private var callbackRegistered = false
    private var modeListenerRegistered = false
    private var phoneState = TelephonyManager.CALL_STATE_IDLE
    private var callRef = 0L

    private var lastForegroundPkg: String? = null
    private var lastVoipPkg: String? = null
    private var lastVoipAt = 0L
    private var lastNameScan = 0L

    private var active: Active? = null
    private var overlay: View? = null

    private val callCallback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
        override fun onCallStateChanged(state: Int) = onCallState(state)
    }
    private val modeListener = AudioManager.OnModeChangedListener { mode -> onModeChanged(mode) }
    private val stopVoip = Runnable { if (active?.kind == Kind.WHATSAPP) stopRecording() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        settings = Settings(this)
        telephony = getSystemService(TelephonyManager::class.java)
        audio = getSystemService(AudioManager::class.java)
        refresh()
        worker.execute { recoverInterrupted() }
        RecordingsDb.get(this).interruptedTranscriptions().forEach { Transcriber.enqueue(this, it.id) }
    }

    /** Registra los detectores (se vuelve a llamar cuando el usuario concede permisos). */
    fun refresh() {
        if (!callbackRegistered && has(Manifest.permission.READ_PHONE_STATE)) {
            try {
                telephony.registerTelephonyCallback(mainExecutor, callCallback)
                callbackRegistered = true
            } catch (e: SecurityException) {
                Log.w(TAG, "Sin permiso de teléfono", e)
            }
        }
        if (!modeListenerRegistered) {
            audio.addOnModeChangedListener(mainExecutor, modeListener)
            modeListenerRegistered = true
            onModeChanged(audio.mode)
        }
    }

    // ---------- Llamadas de teléfono ----------

    private fun onCallState(state: Int) {
        val prev = phoneState
        phoneState = state
        val now = System.currentTimeMillis()
        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> if (prev == TelephonyManager.CALL_STATE_IDLE) callRef = now
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                if (prev == TelephonyManager.CALL_STATE_IDLE) callRef = now // llamada saliente
                if (!settings.recordPhone) return
                if (active?.kind == Kind.WHATSAPP) stopRecording()
                if (active == null) startRecording(Kind.PHONE, null)
            }
            TelephonyManager.CALL_STATE_IDLE -> if (active?.kind == Kind.PHONE) stopRecording()
        }
    }

    // ---------- Llamadas de WhatsApp ----------

    private fun onModeChanged(mode: Int) {
        if (mode == AudioManager.MODE_IN_COMMUNICATION) {
            main.removeCallbacks(stopVoip)
            if (active == null && phoneState == TelephonyManager.CALL_STATE_IDLE && settings.recordWhatsapp) {
                val pkg = detectVoipPackage() ?: return
                startRecording(Kind.WHATSAPP, pkg)
            }
        } else if (active?.kind == Kind.WHATSAPP) {
            // WhatsApp a veces cambia de modo un instante; esperamos antes de cortar.
            main.removeCallbacks(stopVoip)
            main.postDelayed(stopVoip, 2500)
        }
    }

    private fun detectVoipPackage(): String? {
        try {
            for (w in windows) {
                val p = w.root?.packageName?.toString()
                if (p in VOIP_PACKAGES) return p
            }
        } catch (_: Exception) {}
        lastForegroundPkg?.takeIf { it in VOIP_PACKAGES }?.let { return it }
        if (lastVoipPkg != null && SystemClock.elapsedRealtime() - lastVoipAt < 20_000) return lastVoipPkg
        return null
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            lastForegroundPkg = pkg
        }
        if (pkg in VOIP_PACKAGES) {
            lastVoipPkg = pkg
            lastVoipAt = SystemClock.elapsedRealtime()
            val a = active
            if (a != null && a.kind == Kind.WHATSAPP && a.name == null) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastNameScan > 1000) {
                    lastNameScan = now
                    a.name = findContactName(pkg)
                    a.name?.let { Notifier.recording(this, "WhatsApp · $it") }
                }
            }
        }
    }

    /** Intenta leer el nombre del contacto de la pantalla de llamada de WhatsApp. */
    private fun findContactName(pkg: String): String? {
        val roots = try { windows.mapNotNull { it.root }.filter { it.packageName == pkg } } catch (_: Exception) { emptyList() }
        for (root in roots) {
            val stack = ArrayDeque<AccessibilityNodeInfo>()
            stack.add(root)
            var visited = 0
            while (stack.isNotEmpty() && visited < 400) {
                val n = stack.removeLast()
                visited++
                val id = n.viewIdResourceName?.lowercase() ?: ""
                val text = n.text?.toString()?.trim()
                if (!text.isNullOrEmpty() && (id.endsWith("/name") || id.contains("contact_name") || id.contains("call_name") || id.endsWith("/title")) &&
                    !text.contains("cifrad", true) && !text.contains("llamada", true) && !text.contains("encrypt", true)
                ) return text
                for (i in 0 until n.childCount) n.getChild(i)?.let { stack.add(it) }
            }
        }
        return null
    }

    // ---------- Grabación ----------

    private fun startRecording(kind: String, pkg: String?) {
        if (!has(Manifest.permission.RECORD_AUDIO)) {
            Notifier.info(this, "No se ha grabado la llamada", "Falta el permiso de micrófono. Abre la app para concederlo.")
            return
        }
        val label = if (kind == Kind.PHONE) "Llamada de teléfono" else "Llamada de WhatsApp"
        // Indicador en pantalla + servicio en primer plano: así Android deja captar el audio.
        val overlayShown = showOverlay()
        RecordingService.start(this, label)
        val file = File(filesDir, "en_curso_${System.currentTimeMillis()}.wav")
        val rec = WavRecorder(settings.audioSource, settings.gain)
        if (!rec.start(file)) {
            file.delete()
            hideOverlay()
            RecordingService.stop(this)
            Notifier.info(this, "No se ha podido grabar", "El micrófono está ocupado o bloqueado por el sistema.")
            return
        }
        val ref = if (kind == Kind.PHONE) callRef else System.currentTimeMillis()
        val wl = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "grabadora:llamada")
            .apply { acquire(4 * 60 * 60 * 1000L) }
        active = Active(kind, rec, file, System.currentTimeMillis(), ref, pkg, wl, overlayShown)
    }

    private fun stopRecording() {
        val a = active ?: return
        active = null
        main.removeCallbacks(stopVoip)
        val fgsMode = RecordingService.mode
        hideOverlay()
        worker.execute {
            try { finish(a, fgsMode) } catch (e: Exception) { Log.e(TAG, "Error al guardar", e) }
            main.post {
                if (active == null) {
                    RecordingService.stop(this)
                    Notifier.cancelRecording(this)
                }
            }
            if (a.wakeLock.isHeld) a.wakeLock.release()
        }
    }

    private fun finish(a: Active, fgsMode: String) {
        val durationMs = a.recorder.stop()
        val working = a.recorder.workingSource
        // Recuerda la fuente que ha funcionado para empezar con ella la próxima vez.
        if (working != null && working != settings.audioSource) settings.audioSource = working
        val tried = synchronized(a.recorder.triedSources) { a.recorder.triedSources.toList() }
        val diag = "fuente que funcionó: ${WavRecorder.sourceName(working)}" +
            "; probadas: ${tried.joinToString(", ") { WavRecorder.sourceName(it) }}" +
            "; servicio: $fgsMode; indicador: ${if (a.overlayShown) "sí" else "no"}" +
            "; pico: ${a.recorder.maxAmplitude}"
        if (durationMs < settings.minSeconds * 1000L) {
            a.file.delete()
            return
        }
        var number: String? = null
        var name = a.name
        var direction: String? = null
        if (a.kind == Kind.PHONE) {
            // El sistema tarda un poco en escribir la llamada en el registro.
            var info: CallInfo? = null
            for (i in 0 until 8) {
                Thread.sleep(1000)
                info = CallLogLookup.lastCall(this, a.callRef)
                if (info != null) break
            }
            number = info?.number
            name = info?.name
            direction = info?.direction
        }
        if (Exclusions.isExcluded(this, number, name)) {
            a.file.delete()
            return
        }
        save(a.file, a.kind, direction, number, name, a.startedAt, durationMs, working == null, diag)
    }

    private fun save(file: File, kind: String, direction: String?, number: String?, name: String?, startedAt: Long, durationMs: Long, silent: Boolean, diag: String? = null) {
        val label = name ?: number ?: if (kind == Kind.WHATSAPP) "WhatsApp" else "Desconocido"
        val typeLabel = if (kind == Kind.WHATSAPP) "WhatsApp" else "Telefono"
        val fileName = "${Format.fileStamp(startedAt)}_${typeLabel}_${Format.safeFileName(label)}.wav"
        val uri = Storage.saveAudio(this, file, fileName)
        file.delete()
        if (uri == null) {
            Notifier.info(this, "Error al guardar la grabación", "No se ha podido escribir en la carpeta Recordings.")
            return
        }
        val db = RecordingsDb.get(this)
        val id = db.insert(
            Recording(0, uri.toString(), fileName, kind, direction, number, name, startedAt, durationMs, null, TranscriptStatus.NONE, null, silent, diag)
        )
        if (silent) {
            Notifier.info(this, "Grabación sin sonido", "Android ha bloqueado el audio de esta llamada con todas las fuentes. Abre la grabación para ver el diagnóstico.", id)
        } else if (settings.autoTranscribe && ModelDownloader.isReady(this)) {
            Transcriber.enqueue(this, id)
        }
    }

    /** Si el servicio se cortó a mitad de una llamada, guarda lo que se llegó a grabar. */
    private fun recoverInterrupted() {
        val files = filesDir.listFiles { f -> f.name.startsWith("en_curso_") } ?: return
        for (f in files) {
            if (active?.file == f) continue
            val dataLen = f.length() - 44
            if (dataLen < WavRecorder.SAMPLE_RATE * 2L * maxOf(1, settings.minSeconds)) { f.delete(); continue }
            RandomAccessFile(f, "rw").use { it.seek(0); it.write(WavRecorder.wavHeader(dataLen)) }
            val started = f.name.removePrefix("en_curso_").removeSuffix(".wav").toLongOrNull() ?: f.lastModified()
            save(f, Kind.PHONE, null, null, "Recuperada", started, dataLen * 1000 / (WavRecorder.SAMPLE_RATE * 2L), false)
        }
    }

    /** Pastilla «● REC» en pantalla durante la grabación (ventana de accesibilidad). */
    private fun showOverlay(): Boolean {
        if (overlay != null) return true
        val tv = TextView(this).apply {
            text = "● REC"
            setTextColor(Color.WHITE)
            textSize = 11f
            setPadding(18, 6, 18, 6)
            background = GradientDrawable().apply {
                setColor(0xD9C62828.toInt())
                cornerRadius = 40f
            }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 160
        }
        return try {
            getSystemService(WindowManager::class.java).addView(tv, lp)
            overlay = tv
            true
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo mostrar el indicador", e)
            false
        }
    }

    private fun hideOverlay() {
        overlay?.let { v ->
            try { getSystemService(WindowManager::class.java).removeView(v) } catch (_: Exception) {}
        }
        overlay = null
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        stopRecording()
        if (callbackRegistered) telephony.unregisterTelephonyCallback(callCallback)
        if (modeListenerRegistered) audio.removeOnModeChangedListener(modeListener)
        callbackRegistered = false
        modeListenerRegistered = false
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    companion object {
        private const val TAG = "CallRecorderService"
        val VOIP_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")

        @Volatile var instance: CallRecorderService? = null
            private set
    }
}
