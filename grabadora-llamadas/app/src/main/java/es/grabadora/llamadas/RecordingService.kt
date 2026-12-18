package es.grabadora.llamadas

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log

/**
 * Servicio en primer plano que solo existe mientras se graba. Mantiene el proceso
 * con prioridad de "micrófono en uso" para que Android no silencie la grabación.
 */
class RecordingService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val label = intent?.getStringExtra(EXTRA_LABEL) ?: "Llamada"
        val n = Notifier.buildRecording(this, label)
        mode = try {
            startForeground(Notifier.ID_RECORDING, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            "micrófono"
        } catch (e: Exception) {
            Log.w(TAG, "No se permite el servicio de micrófono; uso el genérico", e)
            try {
                startForeground(Notifier.ID_RECORDING, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                "genérico"
            } catch (e2: Exception) {
                Log.e(TAG, "No se pudo iniciar el servicio en primer plano", e2)
                "falló"
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        mode = "no"
        super.onDestroy()
    }

    companion object {
        private const val TAG = "RecordingService"
        private const val EXTRA_LABEL = "label"

        /** Cómo se inició el servicio en la última grabación (para el diagnóstico). */
        @Volatile var mode = "no"
            private set

        fun start(c: Context, label: String) {
            try {
                c.startForegroundService(Intent(c, RecordingService::class.java).putExtra(EXTRA_LABEL, label))
            } catch (e: Exception) {
                Log.w(TAG, "Android no deja iniciar el servicio desde segundo plano", e)
                mode = "bloqueado"
            }
        }

        fun stop(c: Context) {
            c.stopService(Intent(c, RecordingService::class.java))
        }
    }
}
