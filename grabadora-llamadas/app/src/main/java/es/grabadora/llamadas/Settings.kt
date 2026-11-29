package es.grabadora.llamadas

import android.content.Context
import android.media.MediaRecorder

/** Ajustes del usuario guardados en el teléfono. */
class Settings(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    var recordPhone: Boolean
        get() = sp.getBoolean("record_phone", true)
        set(v) = sp.edit().putBoolean("record_phone", v).apply()

    var recordWhatsapp: Boolean
        get() = sp.getBoolean("record_whatsapp", true)
        set(v) = sp.edit().putBoolean("record_whatsapp", v).apply()

    var autoTranscribe: Boolean
        get() = sp.getBoolean("auto_transcribe", true)
        set(v) = sp.edit().putBoolean("auto_transcribe", v).apply()

    var showRecordingNotification: Boolean
        get() = sp.getBoolean("show_notification", true)
        set(v) = sp.edit().putBoolean("show_notification", v).apply()

    var audioSource: Int
        get() = sp.getInt("audio_source", MediaRecorder.AudioSource.VOICE_RECOGNITION)
        set(v) = sp.edit().putInt("audio_source", v).apply()

    /** Multiplicador de volumen aplicado al grabar (1 = sin cambios). */
    var gain: Int
        get() = sp.getInt("gain", 2)
        set(v) = sp.edit().putInt("gain", v).apply()

    /** Grabaciones más cortas que esto se descartan. */
    var minSeconds: Int
        get() = sp.getInt("min_seconds", 5)
        set(v) = sp.edit().putInt("min_seconds", v).apply()

    companion object {
        val AUDIO_SOURCES = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION to "Reconocimiento de voz (recomendado)",
            MediaRecorder.AudioSource.MIC to "Micrófono",
            MediaRecorder.AudioSource.VOICE_COMMUNICATION to "Comunicación de voz",
            MediaRecorder.AudioSource.CAMCORDER to "Videocámara",
            MediaRecorder.AudioSource.UNPROCESSED to "Sin procesar",
        )
        val GAINS = listOf(1, 2, 3, 4)
        val MIN_SECONDS = listOf(0, 3, 5, 10, 20)
    }
}
